#!/usr/bin/env bash
# ============================================================================
# Deploy the latest code from GitHub on this EC2 server.
#
#   bash ~/spotify/deploy/deploy.sh
#
# Steps: git pull → docker build (Maven compiles inside) → replace the running
# container → wait until /actuator/health says UP.
# Settings and secrets come from ~/app.env (see deploy/app.env.example).
# ============================================================================
set -euo pipefail

APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$HOME/app.env}"
IMAGE="spotify-api"
CONTAINER="spotify-api"

if [ ! -f "$ENV_FILE" ]; then
  echo "ERROR: $ENV_FILE not found."
  echo "Create it: cp $APP_DIR/deploy/app.env.example $ENV_FILE && nano $ENV_FILE && chmod 600 $ENV_FILE"
  exit 1
fi
if grep -q "REPLACE-WITH" "$ENV_FILE"; then
  echo "ERROR: $ENV_FILE still has REPLACE-WITH placeholders. Fill in the real values first."
  exit 1
fi

# Read a value from the env file (used for the log settings below).
env_value() { grep -E "^$1=" "$ENV_FILE" | tail -n1 | cut -d= -f2- || true; }
REGION="$(env_value AWS_REGION)"; REGION="${REGION:-ap-south-1}"

echo "==> 1/4 Pulling latest code"
cd "$APP_DIR"
git pull --ff-only
COMMIT="$(git rev-parse --short HEAD)"
echo "    now at commit $COMMIT: $(git log -1 --pretty=%s)"

echo "==> 2/4 Building image $IMAGE:$COMMIT (first build downloads dependencies: a few minutes)"
docker build -t "$IMAGE:$COMMIT" -t "$IMAGE:latest" .

echo "==> 3/4 Replacing the running container"
docker rm -f "$CONTAINER" >/dev/null 2>&1 || true

LOG_OPTS=()
if [ "$(env_value CLOUDWATCH_LOGS)" = "true" ]; then
  echo "    logs → CloudWatch Logs group /spotify/app"
  LOG_OPTS=(--log-driver awslogs
            --log-opt "awslogs-region=$REGION"
            --log-opt "awslogs-group=/spotify/app"
            --log-opt "awslogs-create-group=true")
fi

docker run -d \
  --name "$CONTAINER" \
  -p 8080:8080 \
  --restart unless-stopped \
  --env-file "$ENV_FILE" \
  "${LOG_OPTS[@]}" \
  "$IMAGE:$COMMIT" >/dev/null

echo "==> 4/4 Waiting for the app to become healthy (up to 3 minutes)"
for i in $(seq 1 36); do
  if curl -fs http://localhost:8080/actuator/health >/dev/null 2>&1; then
    echo
    curl -s http://localhost:8080/actuator/health; echo
    PUBLIC_IP="$(TOKEN=$(curl -s -X PUT http://169.254.169.254/latest/api/token -H 'X-aws-ec2-metadata-token-ttl-seconds: 60'); \
                 curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/public-ipv4 || true)"
    echo
    echo "DEPLOYED $COMMIT"
    echo "Swagger UI: http://${PUBLIC_IP:-<public-ip>}:8080/swagger-ui.html"
    docker image prune -f >/dev/null 2>&1 || true   # delete old unused images to save disk
    exit 0
  fi
  if [ "$(docker inspect -f '{{.State.Running}}' "$CONTAINER" 2>/dev/null)" != "true" ]; then
    echo
    echo "ERROR: the container stopped. Last 60 log lines:"
    docker logs --tail 60 "$CONTAINER" || true
    exit 1
  fi
  printf "."
  sleep 5
done

echo
echo "ERROR: not healthy after 3 minutes. Health response and last 60 log lines:"
curl -s http://localhost:8080/actuator/health || true; echo
docker logs --tail 60 "$CONTAINER" || true
exit 1
