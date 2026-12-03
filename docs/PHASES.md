# Build Phases: where we are

> **Order:** write the whole application first (Phases 1–8), then set up AWS and deploy it (Phase 9+).
> Nothing runs on the laptop. While coding, each phase is checked only with a **compile** (`mvn compile`). It actually runs for the first time on AWS in Phase 9.
> When a phase is done we tick it here **and** update the README's "Current status".
>
> Legend: ⬜ not started · 🟨 in progress · 💻 code written (not yet run on AWS) · ✅ done and tested on AWS

| Phase | Name | Status |
|---|---|---|
| 1 | Project skeleton: Spring Boot, Swagger, Dockerfile | 💻 |
| 2 | Database: MySQL schema (Flyway) + JPA entities | 💻 |
| 3 | Users & auth: register, login, JWT, roles | 💻 |
| 4 | Song upload (write flow) to S3 | 💻 |
| 5 | Song playback (read flow): signed URLs, range streaming, play analytics | 💻 |
| 6 | Search, trending, artist songs | 💻 |
| 7 | Playlists, likes, follows | 💻 |
| 8 | Observability: health, structured logs, metrics, error handling | 💻 |
| 9 | **AWS**: account, EC2, RDS MySQL, S3, IAM, first deploy | ⬜ |
| 10 | CI/CD: push to GitHub → auto deploy | ⬜ |
| 11 | Scalability: load balancer, auto scaling, CDN, cache, queue, bitrates | ⬜ |

---

## Phase 1: Project skeleton 💻

**Goal:** a Spring Boot project with the folder layout we'll fill in, Swagger UI, a ping endpoint and a Dockerfile.

- [x] Maven project: Spring Boot 4.2, Java 21 (`pom.xml`)
- [x] Package layout: `config`, `domain`, `repository`, `web` (`service`, `storage`, `upload` added in later phases)
- [x] `GET /api/v1/ping` → `{"status":"ok"}`
- [x] Swagger UI at `/swagger-ui.html` (springdoc), with JWT "Authorize" button pre-configured
- [x] Actuator: `/actuator/health`, `/actuator/info`
- [x] **Dockerfile** (multi-stage: Maven + JDK builds the jar, slim JRE runs it) + `.dockerignore`
- [x] `.gitignore`
- [x] Compile check passes

---

## Phase 2: Database 💻

**Goal:** the full schema exists as code and gets created automatically the first time the app connects to MySQL.

- [x] MySQL driver, Spring Data JPA, **Flyway**
- [x] `V1__init.sql`: all 10 tables from [REQUIREMENTS.md §6](REQUIREMENTS.md#6-data-model-mysql-8-on-rds)
- [x] No seed data: artists are created by registering with role ARTIST (Phase 3); albums are created on first upload (Phase 4)
- [x] JPA entities + repositories: `User`, `Artist`, `Album`, `Song` (others are added in the phase that needs them)
- [x] DB connection from **environment variables** (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`); no passwords in code
- [x] `spring.jpa.hibernate.ddl-auto=validate`: Hibernate checks entities match the Flyway schema at startup, but never changes the schema itself
- [ ] *(Phase 9)* Verify on AWS: Flyway creates tables, `/actuator/health` shows `db: UP`

---

## Phase 3: Users & auth 💻

**Goal:** register/login in Swagger, click **Authorize**, and every other call works with the token.

- [x] `POST /api/v1/auth/register`: BCrypt hashing, email stored lowercase, `409` if taken. Role `USER` or `ARTIST` (never `ADMIN`). ARTIST sign-up also creates the artist profile in the same transaction
- [x] `POST /api/v1/auth/login` → `{accessToken, tokenType, expiresInSeconds}`, updates `last_login`. Same `401` for wrong email and wrong password (doesn't reveal which emails exist)
- [x] Spring Security, **stateless** (no session), JWT signed with **HMAC-SHA256**, using Spring's own JWT support (`oauth2-resource-server`). No custom filter needed
- [x] Token claims: `sub` = user id, `role`, `email`, `iss`, `exp`. The `role` claim becomes `ROLE_ARTIST` etc., ready for `@PreAuthorize("hasRole('ARTIST')")` on upload (Phase 4)
- [x] `GET /api/v1/users/me`, `PUT /api/v1/users/me` (display name + country; an ARTIST's artist profile follows along)
- [x] Public paths: auth, ping, Swagger, health. Everything else → `401` without a valid token
- [x] `JWT_SECRET` (≥ 32 chars) and optional `JWT_TTL` (default `1h`) from environment variables. The app refuses to start if the secret is missing or short
- [x] Errors returned as JSON **ProblemDetail** (`{"status":409,"detail":"Email already registered"}`)
- [ ] *(Phase 9)* Test in Swagger: register USER + ARTIST → login → Authorize → `/users/me`; no token → 401; expired/garbage token → 401

**You'll learn:** stateless auth and why it matters for horizontal scaling.

---

## Phase 4: Song upload (write flow) 💻

**Goal:** an artist uploads a real audio file through Swagger, and it lands in S3 + MySQL.

- [x] **AWS SDK for Java v2** S3 client (BOM-managed). No keys in code or config: on EC2 it uses the server's IAM role
- [x] `POST /api/v1/songs/upload` (multipart form: `file`, `title`, `albumTitle`, optional `genre`, `releaseDate`, `featuredArtistIds`)
- [x] `@PreAuthorize("hasRole('ARTIST')")`: USER accounts get `403`
- [x] Validation: extension ogg/m4a/mp3 → else `400`. Size > 20 MB → `413 Payload Too Large` (Spring rejects it before our code runs). The file must actually parse as audio → else `400` (renaming a .txt to .mp3 doesn't work)
- [x] Duration + bitrate read from the file (jaudiotagger)
- [x] Flow: `pending/{uploadId}.{ext}` → ONE transaction (find-or-create album, insert song + featured artists, copy file to `artist/{artistId}/album/{albumId}/{songId}.{ext}`) → commit → delete pending copy → CDN invalidate (no-op)
- [x] Every failure point leaves a safe state (see the comment at the top of `SongUploadService`); a song row never points to a missing file
- [x] `S3_BUCKET` and `AWS_REGION` (default `ap-south-1`) from environment variables
- [ ] *(Phase 9)* S3 lifecycle rule deleting `pending/` after 1 day; upload 5–10 royalty-free songs and look at the keys in the S3 console

**Difference from the reference diagram:** metadata is read *before* storing to `pending/`, so files that aren't real audio never reach S3.

**You'll learn:** blob storage vs DB, object keys, why a two-step upload protects consistency.

---

## Phase 5: Song playback (read flow) 💻

**Goal:** `GET /songs/{id}` returns a link. Paste it in the browser and the song plays, and seeking works.

- [x] `GET /api/v1/songs/{id}` → `{song: {...metadata}, streamUrl, streamUrlExpiresAt}`. `404` for unknown ids
- [x] **Pre-signed URL** via `S3Presigner` (computed in memory, no AWS call). Lifetime `SIGNED_URL_TTL`, default `15m`
- [x] Alternative `GET /api/v1/songs/{id}/stream`: server reads from S3 and forwards bytes. Supports a single `Range` header → `206 Partial Content` + `Content-Range`. Bad start position → `416`. No range → `200` with the whole file
- [x] `POST /api/v1/songs/{id}/play` → `204`, inserts a `plays` row (no extra SELECTs: uses `getReferenceById`)
- [ ] *(Phase 9)* Open `streamUrl` in a browser tab → plays, seeking works. Wait 15 min → `403`
- [ ] *(Phase 9)* Try `/stream` in Swagger with `Range: bytes=0-99999` → `206`, 100,000 bytes. Then think about why you can't paste that URL into a browser tab (no Authorization header)

**You'll learn:** signed URLs, range requests, offloading bandwidth from your server. This is the core idea of the whole design.

---

## Phase 6: Search, trending, artist songs 💻

- [x] `V2__search_indexes.sql`: FULLTEXT indexes on `songs.title` and `artists.name` (a new migration; V1 is never edited)
- [x] `GET /api/v1/search?q=&type=song,artist&limit=20&offset=0`
  - User input cleaned to letters/digits, then `+word*` boolean-mode query (all words required, prefix match while typing)
  - Words < 3 letters are ignored by InnoDB FULLTEXT; if nothing is left, fall back to `LIKE '%q%'`
  - `limit` 1–50, `offset` 0–10,000 (`400` otherwise). Bad `type` → `400`
- [x] `GET /api/v1/songs/trending?genre=&limit=50`: plays in the last 7 days, grouped and counted, with rank + play count
- [x] `GET /api/v1/artists/{id}/songs?limit=50&offset=0`: main + featured songs, newest first. `404` for unknown artist
- [x] Pagination returns `hasMore` (fetch `limit + 1` rows) instead of a costly total count
- [x] No N+1 queries: "ids query" first, then one `JOIN FETCH` query loads songs + album + artists
- [ ] *(Phase 9)* On RDS, run `EXPLAIN` for the search and trending queries and check the indexes are used

**You'll learn:** pagination (offset vs cursor), indexes, when SQL search stops being enough.

---

## Phase 7: Playlists, likes, follows 💻

- [x] `POST /api/v1/playlists` `{name, isPublic}` → `201`
- [x] `GET /api/v1/playlists/{id}`: songs in order. Owner or public only. A stranger asking for a private one gets `404` (doesn't reveal it exists)
- [x] `PUT /api/v1/playlists/{id}/songs` `{songIds, position}`: positions 0, 1, 2… with no gaps. One `UPDATE` shifts later songs, then new ones are inserted. No position = append. Unknown/duplicate ids → `400`. Already in playlist → `409`. Max 1,000 songs
- [x] `DELETE /api/v1/playlists/{id}/songs/{songId}`: removes it and shifts later songs up. `DELETE /api/v1/playlists/{id}` deletes the playlist (items go via `ON DELETE CASCADE`)
- [x] Edits lock the playlist row (`SELECT … FOR UPDATE`) so two simultaneous edits can't corrupt positions
- [x] Only the owner can change a playlist (`403` for others on a public one)
- [x] `GET /api/v1/users/me/playlists`: with song counts (one `GROUP BY` query, not one count per playlist)
- [x] `POST/DELETE /api/v1/songs/{id}/like`, `GET /api/v1/users/me/liked-songs`: **idempotent** via `INSERT … ON DUPLICATE KEY UPDATE`
- [x] `POST/DELETE /api/v1/users/me/follow/{artistId}`: idempotent too
- [x] Shared `SongLoader` ("ids first, then details") used by search, artist songs and liked songs
- [ ] *(Phase 9)* Test: insert at the top / middle / end, remove from the middle, check positions stay 0..n-1. Like twice → still one like. Another user tries to edit → 403/404

**You'll learn:** ordering problems (positions), ownership checks, idempotent APIs (liking twice = still one like).

---

## Phase 8: Observability 💻

- [x] `/actuator/health` (public): `db` + `storage` (S3 HeadBucket) + disk. Plus `/actuator/health/liveness` and `/readiness` probes
- [x] `/actuator/info` (public): app name + version + build time (Maven `build-info`)
- [x] **Correlation ID**: `RequestIdFilter` runs first, reuses a safe `X-Request-Id` or makes a UUID, puts it in every log line (MDC) and in the response header
- [x] **Access log**: one line per request (method, path, status, ms), health checks skipped
- [x] **JSON structured logs** (ECS format) on the console. Docker → CloudWatch can search them by field
- [x] `GlobalExceptionHandler`: every error is ProblemDetail JSON with `requestId`. 403 stays 403, DB constraint → 409, AWS failure → 502, unknown → 500 with generic message (stack trace only in the log)
- [x] Metrics: automatic `http.server.requests` (count + latency per endpoint), JVM, DB pool, plus our own `songs.uploaded`, `songs.plays`, `songs.signed_urls`, `auth.logins{result}`
- [x] `/actuator/metrics` + `/actuator/prometheus` are **ADMIN only**
- [ ] *(Phase 9)* Make yourself admin with SQL (`UPDATE users SET role='ADMIN' WHERE email=...`), log in again, read `/actuator/prometheus`
- [ ] *(Phase 9)* Ship container logs to CloudWatch Logs, find one request by its `requestId`, add a CloudWatch alarm

**You'll learn:** the three pillars (logs, metrics, health checks).

---

## Phase 9: AWS setup + first deploy ⬜

**Goal:** the finished app running at `http://<ec2-public-ip>:8080/swagger-ui.html`, with every feature tested through Swagger.

**The working loop from here on**
```
Laptop: git push ──▶ GitHub ──▶ EC2 (browser terminal): git pull → docker build → docker run
```

**📖 Follow [DEPLOY_AWS.md](DEPLOY_AWS.md) step by step.** You do this part in the AWS Console. The checkboxes match its steps.

**Ready in the repo (written by Claude)**
- [x] GitHub repo + first push (`khalidkhan5/spotify`)
- [x] [deploy/deploy.sh](../deploy/deploy.sh): pull → build → replace container → wait for health
- [x] [deploy/app.env.example](../deploy/app.env.example): template for the server's settings file

**AWS setup (you)**
- [ ] 1. Region `ap-south-1` (+ MFA on root, IAM user)
- [ ] 2. Security groups `spotify-app-sg` (8080, 22 via Instance Connect) and `spotify-db-sg` (3306 only from app-sg)
- [ ] 3. **S3** bucket (private) + lifecycle rule deleting `pending/` after 1 day
- [ ] 4. **IAM role** `spotify-ec2-role`: SSM core + inline S3/logs policy
- [ ] 5. **RDS MySQL 8.4**, private, initial DB name `spotify`
- [ ] 6. **EC2** `spotify-server` t3.small, role attached, **hop limit 2**, user data installs docker/git/mysql client
- [ ] 7. Browser terminal works (`docker ps`)
- [ ] 8. Deploy key + `git clone` to `~/spotify`
- [ ] 9–10. `mysql` connects; app user `spotify_app` created (least privilege)
- [ ] 11. `~/app.env` filled in, `chmod 600` (secrets live only here, never in Git)

**Deploy & test**
- [ ] 12. `bash ~/spotify/deploy/deploy.sh` → health UP
- [ ] 13. Swagger tests: upload, play, search, likes, follows, playlists, failures, `/stream` Range
- [ ] 14. Admin + `/actuator/prometheus`
- [ ] 15. `EXPLAIN` checks on RDS
- [ ] 16. Container logs → **CloudWatch Logs**, find a request by `requestId`
- [ ] Mark Phases 1–9 ✅

*Later improvement (Phase 10): move secrets from `~/app.env` into **SSM Parameter Store**.*

**You'll learn:** VPC, subnets, security groups, IAM roles, managed DB, the real deployment loop.

---

## Phase 10: CI/CD ⬜

- [ ] GitHub Actions: on push to `main` → test → build Docker image → push to **ECR**
- [ ] Deploy step: **SSM Run Command** tells EC2 to pull the new image and restart
- [ ] GitHub ↔ AWS via **OIDC** (no stored AWS keys)
- [ ] Images tagged with the Git commit SHA, so rollback = run the previous tag

---

## Phase 11: Scalability ⬜ (the system-design payoff)

Each item is one experiment: measure before, add it, measure after.

- [ ] Load test with k6/JMeter to find one instance's breaking point
- [ ] 2+ EC2 instances behind an **Application Load Balancer**
- [ ] **Auto Scaling Group** with health checks
- [ ] **CloudFront CDN** in front of S3 (+ the real "invalidate cache" step)
- [ ] **Redis (ElastiCache)** cache for trending + song metadata
- [ ] **SQS** queue + worker: background transcoding to 64/128/320 kbps with **ffmpeg**. Premium → 320
- [ ] RDS **read replica** + **Multi-AZ**
- [ ] (stretch) **ECS Fargate** or **EKS** (Kubernetes)
