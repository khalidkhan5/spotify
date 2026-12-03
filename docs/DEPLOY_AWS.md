# Phase 9: Deploy to AWS, step by step

> You do these steps yourself, in a web browser, on any laptop. **Nothing needs to be installed on the laptop.**
> Every click happens in the **AWS Console** (aws.amazon.com → Sign in) or on **github.com**.
> Every command runs **on the EC2 server**, in a terminal the AWS Console opens in your browser.
>
> When something fails, copy the error (or the last lines of `docker logs spotify-api`) back to Claude.
> Words in **bold** are explained in [GLOSSARY.md](GLOSSARY.md).

## What you'll build

```
                       your browser (Swagger UI)
                                │ http://<public-ip>:8080
                                ▼
 ┌─────────── EC2 "spotify-server" (t3.small) ── security group: spotify-app-sg ───┐
 │   Docker container "spotify-api"  ← built from GitHub code, settings in ~/app.env │
 │   IAM role "spotify-ec2-role" gives it S3 (+ logs) access: no keys anywhere      │
 └──────────────┬───────────────────────────────────────────────┬──────────────────┘
                │ port 3306 (only from spotify-app-sg)          │ S3 API
                ▼                                               ▼
   RDS MySQL "spotify-db" (private)                  S3 bucket (private)
   security group: spotify-db-sg                     audio files
```

## Write these down as you go

Keep a private note (NOT in Git). You'll need these values in step 11:

| What | Example | Your value |
|---|---|---|
| Region | `ap-south-1` (Mumbai) | |
| S3 bucket name | `spotify-clone-audio-khalid-2026` | |
| RDS endpoint | `spotify-db.abc123xyz.ap-south-1.rds.amazonaws.com` | |
| RDS master user / password | `admin` / *(you choose)* | |
| App DB user / password | `spotify_app` / *(you choose)* | |
| EC2 public IP | `13.233.x.x` | |

## About the "other laptop" and .gitignore

- **The laptop you deploy from needs nothing from this one.** The *server* downloads the code from GitHub. The laptop is just a browser.
- **The files `.gitignore` leaves out aren't needed anywhere:** `target/` (build output: Docker rebuilds it), IDE folders (`.idea/`, `.vscode/`), logs, `.env`. None of them hold anything the app needs.
- **The only secret file is `~/app.env`**, and it's created **on the server** in step 11, from the template [deploy/app.env.example](../deploy/app.env.example). It never goes into Git.
- To **edit code** on the other laptop too: `git clone git@github.com:khalidkhan5/spotify.git` (that laptop's SSH key must be added to your GitHub account). Not needed just to deploy.

---

## Step 1: Pick the region (1 min)

1. Sign in to the AWS Console.
2. Top-right corner, region dropdown → **Asia Pacific (Mumbai) ap-south-1**.
3. **Always check this dropdown** before creating anything. Resources in another region are invisible here, which looks like "it disappeared."

*(Recommended once: turn on MFA for the root user, and do daily work as an IAM user with admin rights. See the glossary: root user, IAM user.)*

---

## Step 2: Create two security groups (firewalls) (5 min)

Console search bar → **EC2** → left menu **Network & Security → Security Groups** → **Create security group**.

**2a. `spotify-app-sg`** (for the server)
- Name: `spotify-app-sg`, Description: `Spotify API server`, VPC: the default one
- **Inbound rules → Add rule** (twice):

| Type | Port | Source | Why |
|---|---|---|---|
| Custom TCP | `8080` | Anywhere-IPv4 (`0.0.0.0/0`) | so your browser can reach Swagger |
| SSH | `22` | Custom → type `ec2-instance-connect` and pick the **prefix list** `com.amazonaws.ap-south-1.ec2-instance-connect` | lets the console's "Connect" button open a terminal. Nobody else can SSH in |

- Outbound: leave the default (all allowed). → **Create**

**2b. `spotify-db-sg`** (for the database)
- Name: `spotify-db-sg`, Description: `Spotify MySQL`, VPC: default
- Inbound rule: Type **MYSQL/Aurora** (port 3306), Source **Custom → `spotify-app-sg`** (pick the group, not an IP)
- → **Create**

> 💡 The DB accepts connections **only from machines in `spotify-app-sg`**. Even with the password, nobody on the internet can reach it. That's **defense in depth**.

---

## Step 3: Create the S3 bucket (3 min)

Console → **S3** → **Create bucket**
- Bucket type: General purpose
- **Bucket name**: must be unique in the whole world, lowercase, e.g. `spotify-clone-audio-khalid-2026` → write it down
- Region: `ap-south-1`
- **Block all public access: ON** (default, leave it). Songs are only reachable through signed URLs.
- Versioning: Disable · Encryption: SSE-S3 (default)
- → **Create bucket**

**Lifecycle rule (auto-delete failed uploads):** open the bucket → **Management** tab → **Create lifecycle rule**
- Name: `cleanup-pending`
- Scope: **Limit the scope using filters** → Prefix: `pending/`
- Actions: tick **Expire current versions of objects** → Days: `1`
- → **Create rule**

---

## Step 4: Create the IAM role for the server (5 min)

This role is how the app gets S3 access **without any access keys**.

Console → **IAM** → **Roles** → **Create role**
1. Trusted entity: **AWS service** → Use case: **EC2** → Next
2. Permissions: search and tick **`AmazonSSMManagedInstanceCore`** (enables Session Manager, a backup way to open a terminal) → Next
3. Role name: `spotify-ec2-role` → **Create role**

Now add the S3 + logs permissions: open `spotify-ec2-role` → **Add permissions → Create inline policy** → **JSON** tab → paste, replacing **both** `YOUR-BUCKET` with your bucket name:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "ListTheBucket",
      "Effect": "Allow",
      "Action": "s3:ListBucket",
      "Resource": "arn:aws:s3:::YOUR-BUCKET"
    },
    {
      "Sid": "ReadWriteAudioFiles",
      "Effect": "Allow",
      "Action": ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"],
      "Resource": "arn:aws:s3:::YOUR-BUCKET/*"
    },
    {
      "Sid": "ShipContainerLogs",
      "Effect": "Allow",
      "Action": ["logs:CreateLogGroup", "logs:CreateLogStream", "logs:PutLogEvents", "logs:DescribeLogStreams"],
      "Resource": "*"
    }
  ]
}
```
→ Next → Policy name: `spotify-s3-and-logs` → **Create policy**

> 💡 **Least privilege**: the server can touch only *this* bucket and only these actions. `ListBucket` is needed for the health check; copy = Get + Put.

---

## Step 5: Create the MySQL database (RDS) (5 min of clicks + ~10 min waiting)

Console → **RDS** → **Create database**
- **Standard create** · Engine: **MySQL** · Version: latest **MySQL 8.4** (or 8.0)
- Templates: **Dev/Test** (or Free tier)
- Availability: **Single-AZ DB instance**
- **DB instance identifier**: `spotify-db`
- **Master username**: `admin`
- Credentials management: **Self managed** → type a strong **master password** → write it down
- Instance class: **Burstable → `db.t4g.micro`** (or `db.t3.micro`)
- Storage: gp3, **20 GiB**, untick storage autoscaling
- **Connectivity**
  - Compute resource: **Don't connect to an EC2 compute resource**
  - VPC: default
  - **Public access: No** ← the DB gets no internet address
  - VPC security group: **Choose existing** → select `spotify-db-sg`, and **remove `default`**
- **Additional configuration** (scroll down, it's collapsed):
  - **Initial database name: `spotify`** ← easy to miss. Without it there is no `spotify` database and the app fails with *Unknown database*
  - Backups: leave the default (automatic, 7 days)
- → **Create database**

While it's being created, continue with steps 6–8. When status = **Available**: click `spotify-db` → **Connectivity & security** → copy the **Endpoint** → write it down.

---

## Step 6: Launch the EC2 server (5 min)

Console → **EC2** → **Launch instance**
- **Name**: `spotify-server`
- **AMI**: **Amazon Linux 2023** (64-bit x86)
- **Instance type**: **`t3.small`** (2 GB RAM. 1 GB isn't enough for the Maven build inside Docker)
- **Key pair**: *Proceed without a key pair* (the browser "Connect" button doesn't need one)
- **Network settings → Edit**
  - VPC: default · Auto-assign public IP: **Enable**
  - Firewall: **Select existing security group** → `spotify-app-sg`
- **Storage**: `20` GiB gp3
- **Advanced details** (expand)
  - **IAM instance profile**: `spotify-ec2-role` ← without this the app can't reach S3
  - **Metadata version**: V2 only (default) · **Metadata response hop limit: `2`** ← the app runs *inside a container*, one network "hop" further away. With hop limit 1 the AWS SDK can't fetch the role's credentials and S3 calls fail
  - **User data**: paste this. It runs once on first boot and installs everything:
    ```bash
    #!/bin/bash
    dnf install -y docker git mariadb105
    systemctl enable --now docker
    usermod -aG docker ec2-user
    ```
- → **Launch instance**

Instances list → select `spotify-server` → copy the **Public IPv4 address** → write it down.

> ⚠️ The public IP **changes if you Stop and Start** the instance (a reboot keeps it). For a fixed address: EC2 → **Elastic IPs** → Allocate → Associate with `spotify-server`.

---

## Step 7: Open a terminal on the server (2 min)

EC2 → Instances → select `spotify-server` → **Connect** → tab **EC2 Instance Connect** → user `ec2-user` → **Connect**.
A black terminal opens in a browser tab. **All commands from here on run in it.**

Check the user-data script worked (give it ~2 minutes after launch):
```bash
docker --version
git --version
mysql --version
docker ps          # should print an empty table, NOT "permission denied"
```
- `command not found` → user data didn't run. Run its 3 commands yourself with `sudo` in front, then disconnect and reconnect.
- `permission denied` on `docker ps` → disconnect and reconnect (the docker group applies to new logins).

*Connect button fails?* Check the port 22 rule from step 2a. Backup: **Connect → Session Manager** tab, then type `sudo su - ec2-user` first.

---

## Step 8: Let the server download the code from GitHub (5 min)

If the repo is **public**, skip to the clone command and use `https://github.com/khalidkhan5/spotify.git`.
If it's **private**, give the server its own read-only key (a **deploy key**):

```bash
ssh-keygen -t ed25519 -f ~/.ssh/github_deploy -N "" -C "spotify-ec2"
cat ~/.ssh/github_deploy.pub          # copy the whole line it prints
```
On github.com: repo **khalidkhan5/spotify → Settings → Deploy keys → Add deploy key** → Title `spotify-ec2`, paste the line, leave **Allow write access unticked** → Add key.

Back on the server:
```bash
cat >> ~/.ssh/config <<'EOF'
Host github.com
  IdentityFile ~/.ssh/github_deploy
  IdentitiesOnly yes
EOF
chmod 600 ~/.ssh/config

ssh -T git@github.com                 # type "yes" once. Expect: "Hi khalidkhan5/spotify! You've successfully authenticated"
git clone git@github.com:khalidkhan5/spotify.git ~/spotify
ls ~/spotify                          # Dockerfile, pom.xml, src, docs, deploy ...
```

---

## Step 9: Check the server can reach MySQL (2 min)

Needs the RDS status = **Available** (step 5).
```bash
mysql -h YOUR-RDS-ENDPOINT -u admin -p spotify
# enter the master password
```
You should get a `mysql>` prompt. Try:
```sql
SELECT VERSION();
SHOW TABLES;        -- empty for now: Flyway creates the tables when the app starts
```
Stay in this prompt for step 10.

| Error | Meaning |
|---|---|
| hangs, then `Can't connect … (110)` | network blocked: check `spotify-db-sg` allows 3306 from `spotify-app-sg`, and that the server uses `spotify-app-sg` |
| `Access denied for user 'admin'` | wrong password |
| `Unknown database 'spotify'` | step 5's initial DB name was skipped: run `mysql -h … -u admin -p`, then `CREATE DATABASE spotify;` |

---

## Step 10: Create a separate DB user for the app (3 min, recommended)

`admin` can do *everything* on the server. The app should get only what it needs (**least privilege**). In the same `mysql>` prompt, pick a password and run:

```sql
CREATE USER 'spotify_app'@'%' IDENTIFIED BY 'CHOOSE-A-STRONG-PASSWORD';
GRANT SELECT, INSERT, UPDATE, DELETE,              -- normal app work
      CREATE, ALTER, INDEX, DROP, REFERENCES       -- Flyway needs these to create/change tables
  ON spotify.* TO 'spotify_app'@'%';
FLUSH PRIVILEGES;
EXIT;
```
- `'%'` = "from any host". That's fine here because the security group already allows only our server.
- Test it: `mysql -h YOUR-RDS-ENDPOINT -u spotify_app -p spotify` → `EXIT;`

*(Skipping this step? Then use `admin` + master password in step 11. It works, it's just less safe.)*

---

## Step 11: Create the settings file `~/app.env` (5 min)

```bash
cp ~/spotify/deploy/app.env.example ~/app.env
openssl rand -base64 48        # copy the output: this is your JWT_SECRET
nano ~/app.env
```
In nano, fill in every `REPLACE-WITH-…` value:

```
DB_URL=jdbc:mysql://spotify-db.abc123xyz.ap-south-1.rds.amazonaws.com:3306/spotify
DB_USERNAME=spotify_app
DB_PASSWORD=the-app-password-from-step-10
JWT_SECRET=the-openssl-output
S3_BUCKET=spotify-clone-audio-khalid-2026
AWS_REGION=ap-south-1
CLOUDWATCH_LOGS=false
```
- **No quotes, no spaces around `=`**
- Save in nano: `Ctrl+O`, `Enter`, then exit: `Ctrl+X`

Lock the file so only you can read it:
```bash
chmod 600 ~/app.env
```

---

## Step 12: Deploy! (5–8 min the first time)

```bash
bash ~/spotify/deploy/deploy.sh
```
What it does: `git pull` → `docker build` (Maven downloads all dependencies and compiles, which is slow only the first time) → starts the container with `~/app.env` → waits until healthy.

Success ends with something like:
```
{"groups":["liveness","readiness"],"status":"UP","components":{"db":{"status":"UP",...},"storage":{"status":"UP","details":{"bucket":"..."}},...}}
DEPLOYED 78dd439
Swagger UI: http://13.233.x.x:8080/swagger-ui.html
```

If it says **ERROR**, it prints the last 60 log lines. Copy them to Claude. See also **Troubleshooting** at the end.

Useful commands any time:
```bash
docker ps                          # is it running?
docker logs -f spotify-api         # live logs (Ctrl+C stops watching, not the app)
docker logs spotify-api 2>&1 | grep -i error
docker restart spotify-api
curl -s localhost:8080/actuator/health
```

---

## Step 13: Test everything in Swagger (20–30 min)

Open **`http://YOUR-PUBLIC-IP:8080/swagger-ui.html`** on your laptop. It must be **http**, not https. If the browser "upgrades" to https, type the `http://` yourself.

Download 3–5 **royalty-free** songs as `.mp3` (e.g. Pixabay Music, Free Music Archive; under 20 MB each).

**A. Artist uploads a song**
1. `POST /api/v1/auth/register`: `{"email":"artist1@test.com","password":"password123","displayName":"Test Artist","role":"ARTIST","country":"IN"}` → `201`, note `artistId`
2. `POST /api/v1/auth/login` with the same email/password → copy `accessToken`
3. Click **Authorize** (top right, padlock) → paste **only the token** (no "Bearer ") → Authorize → Close
4. `POST /api/v1/songs/upload` → choose a file, `title`, `albumTitle` (e.g. `First Album`), `genre` `pop` → `201`
5. Repeat for 2–4 more songs. Then look in **S3 → your bucket**: `artist/1/album/1/1.mp3` …, and `pending/` is empty

**B. Listener plays, likes, builds a playlist**
1. Register `user1@test.com` with role `USER`, log in, **Authorize** with *its* token (log out of the old one in the Authorize dialog first)
2. `POST /api/v1/songs/upload` → expect **403** (users can't upload) ✔
3. `GET /api/v1/songs/1` → copy `streamUrl` → paste it in a **new browser tab** → the song plays. Drag the progress bar: seeking works
4. `POST /api/v1/songs/1/play` a few times, also for song 2 → `GET /api/v1/songs/trending` → song 1 ranks first
5. `GET /api/v1/search?q=` + part of a title → found. Try a 2-letter query too (LIKE fallback)
6. `GET /api/v1/artists/1/songs`
7. `POST /api/v1/songs/1/like` **twice** → both `204` → `GET /api/v1/users/me/liked-songs` → song 1 appears once ✔ (idempotent)
8. `POST /api/v1/users/me/follow/1` twice → `204`, `204`
9. `POST /api/v1/playlists` `{"name":"My Favorites","isPublic":false}` → note `id`
10. `PUT /api/v1/playlists/{id}/songs` `{"songIds":[1,2]}` → positions 0, 1. Then `{"songIds":[3],"position":0}` → order 3, 1, 2. Then `DELETE …/songs/1` → order 3, 2 with positions 0, 1 ✔
11. `GET /api/v1/users/me/playlists` → song count

**C. Things that should fail**
- Call `GET /api/v1/users/me` with no token (log out in Authorize) → **401**
- `GET /api/v1/songs/9999` → **404** with a `requestId` in the body
- Upload a `.txt` renamed to `.mp3` → **400**
- Wait 15 minutes, reload an old `streamUrl` → S3 **403 AccessDenied / Request has expired** ✔

**D. The /stream comparison (Phase 5 lesson)**
- `GET /api/v1/songs/1/stream` with header `Range` = `bytes=0-99999` → **206**, `content-range: bytes 0-99999/…`
- Paste `http://IP:8080/api/v1/songs/1/stream` into a browser tab → **401**: a plain tab can't send the token. That's why signed URLs win.

---

## Step 14: Become admin and look at metrics (5 min)

```bash
mysql -h YOUR-RDS-ENDPOINT -u admin -p spotify
```
```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'user1@test.com';
EXIT;
```
In Swagger: **log in again** as user1 (the old token still says USER) → Authorize → open in the browser… (Swagger doesn't list actuator endpoints, so use the terminal):
```bash
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"user1@test.com","password":"password123"}' | sed 's/.*"accessToken":"\([^"]*\)".*/\1/')
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/actuator/prometheus | grep -E "^songs_|^auth_logins"
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/actuator/metrics/http.server.requests
```
You'll see `songs_uploaded_total`, `songs_plays_total`, `auth_logins_total{result="success"}`…

---

## Step 15: Check the indexes are used (5 min)

```bash
mysql -h YOUR-RDS-ENDPOINT -u admin -p spotify
```
```sql
SHOW TABLES;                                   -- 10 tables + flyway_schema_history
SELECT version, description, success FROM flyway_schema_history;

EXPLAIN SELECT song_id FROM songs WHERE MATCH(title) AGAINST ('+love*' IN BOOLEAN MODE);
-- type = fulltext, key = ft_songs_title  ✔

EXPLAIN SELECT song_id FROM songs WHERE title LIKE '%lo%';
-- type = ALL  (full table scan: why short queries are the slow path)

EXPLAIN SELECT p.song_id, COUNT(*) FROM plays p WHERE p.played_at >= NOW() - INTERVAL 7 DAY GROUP BY p.song_id;
-- key = idx_plays_time_song  ✔
```
With only a few rows MySQL may decide a scan is cheaper and ignore an index. That's normal: the optimizer picks by cost.

---

## Step 16: Send logs to CloudWatch (5 min)

```bash
nano ~/app.env                 # change to: CLOUDWATCH_LOGS=true
bash ~/spotify/deploy/deploy.sh
```
Console → **CloudWatch → Logs → Log groups → `/spotify/app`** → your log stream.
**Logs Insights** (pick `/spotify/app`), try:
```
fields @timestamp, message, requestId
| filter `log.level` = "ERROR"
| sort @timestamp desc
```
and, with a `requestId` copied from any error response:
```
fields @timestamp, message | filter requestId = "PASTE-ID" | sort @timestamp asc
```
→ every log line of that one request, in order. That's the correlation ID paying off.

*(`docker logs` keeps working too.)*

---

## Step 17: Your deploy routine from now on

```
any laptop:  edit code → git commit → git push
server:      bash ~/spotify/deploy/deploy.sh
```
Each deploy builds an image tagged with the commit id. To **roll back** quickly:
```bash
docker images spotify-api                      # list versions
docker rm -f spotify-api
docker run -d --name spotify-api -p 8080:8080 --restart unless-stopped --env-file ~/app.env spotify-api:OLD_TAG
```
(Old images are cleaned up after each successful deploy, so only recent ones stay around. Phase 10 makes this proper with ECR.)

**Stopping to save money:** EC2 → Stop instance, RDS → Actions → Stop temporarily (RDS restarts itself after 7 days). After starting EC2 again, the container comes back on its own (`--restart unless-stopped`). Check the **new public IP**.

---

## Troubleshooting

Look at the logs first: `docker logs --tail 100 spotify-api`

| Symptom (in the logs) | Cause → fix |
|---|---|
| `JWT_SECRET must be set and at least 32 characters` | `~/app.env` value missing/short. Re-run `openssl rand -base64 48` |
| `S3_BUCKET must be set` | `~/app.env` missing `S3_BUCKET` |
| `Communications link failure` / connect timed out | DB security group (step 2b), wrong endpoint in `DB_URL`, or RDS not Available yet |
| `Access denied for user 'spotify_app'` | wrong `DB_PASSWORD`, or step 10 not run |
| `Unknown database 'spotify'` | `CREATE DATABASE spotify;` as admin (step 9 table) |
| `Schema-validation: missing table` / `wrong column type` | a code ↔ schema mismatch: **send the log to Claude** |
| `Unable to load credentials` / `storage: DOWN` with credentials error | IAM role not attached (EC2 → Actions → Security → **Modify IAM role**), or hop limit 1 (EC2 → Actions → Instance settings → **Modify instance metadata options** → hop limit **2**), then `docker restart spotify-api` |
| `storage: DOWN … 403 Access Denied` | bucket name typo in the IAM policy or in `S3_BUCKET` |
| `storage: DOWN … 301 / wrong region` | `AWS_REGION` ≠ the bucket's region |
| build stops with `Killed` / exit 137 | out of memory: use `t3.small` or bigger |
| Swagger page doesn't load | port 8080 rule (step 2a), using `https://` instead of `http://`, or the IP changed after Stop/Start |
| every call `401` | token expired (1 hour): log in again. In Authorize paste only the token, without `Bearer ` |
| `413` on upload | file over 20 MB |
| `git pull` asks for a password / permission denied | deploy key (step 8) |

---

## Done = tick these in PHASES.md

Phases 1–8 move from 💻 to ✅ once their tests in step 13 pass, then Phase 9 ✅.
