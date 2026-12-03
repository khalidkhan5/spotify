# Mini Spotify Clone: learning system design by building it

A **backend-only** music streaming service (no UI, tested through **Swagger UI**) built with **Java 21 + Spring Boot**, packaged with **Docker**, and run entirely on **AWS**.

The aim is **learning system design hands-on**: every component from a classic "design Spotify" interview answer gets built for real, at a tiny scale (5–10 songs), so you can see *why* each piece exists.

> 📖 **Never seen a DevOps word before? Start with [docs/GLOSSARY.md](docs/GLOSSARY.md).**
> Every **bold term** in these docs is defined there in plain language.

| Doc | What's inside |
|---|---|
| [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md) | Requirements, capacity math, architecture, read/write flows, APIs, DB schema |
| [docs/PHASES.md](docs/PHASES.md) | Step-by-step build plan with checkboxes: **where we are right now** |
| [docs/GLOSSARY.md](docs/GLOSSARY.md) | Dictionary: instance vs pod, image vs container, VPC, IAM… |

---

## Current status

**Phases 1–8 code written (2026-12-01): the whole application is coded. Next: Phase 9, set up AWS and deploy it.**
Plan: write the whole app first (Phases 1–8), then set up AWS and deploy it (Phase 9). Until then, code is only checked with `mvn compile`; it first *runs* on AWS.

*(This section is updated at the end of every phase.)*

---

## What we're building (one paragraph)

**Artists** upload songs. **Users** search, play, like songs, follow artists and build playlists. Song **metadata** (title, artist, duration…) lives in a **MySQL** database. The **audio files** live in **S3** (cloud file storage). When a user presses play, our API doesn't send the music itself: it hands back a temporary **signed URL**, and the music streams **directly from S3** to the user. That one decision is what lets a design like this grow to millions of users, and it's the main lesson of the project.

```
Swagger UI ──▶ Spring Boot API (Docker on EC2) ──▶ MySQL (RDS)   ← metadata
                       │
                       └── signed URL ──▶ S3 bucket ◀── audio streams directly to user
```

---

## Project structure

```
spotify-clone/
├── pom.xml                         Maven: Spring Boot 4.2, Java 21, dependencies
├── Dockerfile                      recipe to build + run the app as a container (explained below)
├── .dockerignore / .gitignore      files kept out of the Docker build / out of Git
├── docs/                           REQUIREMENTS, PHASES, GLOSSARY
└── src/main/
    ├── java/com/spotifyclone/
    │   ├── SpotifyCloneApplication.java   entry point (main method)
    │   ├── config/      OpenApiConfig (Swagger), SecurityConfig (JWT + BCrypt + URL rules),
    │   │                JwtProperties, S3Config + StorageProperties
    │   ├── web/         REST controllers: Ping, Auth, Users, Songs (+ dto/ request/response records)
    │   ├── service/     business logic: AuthService (register/login/token), UserService
    │   ├── upload/      SongUploadService (the write flow), AudioFormat, AudioMetadataExtractor
    │   ├── playback/    PlaybackService (the read flow: signed URL, proxy stream, play analytics)
    │   ├── catalog/     CatalogService (search, trending, artist songs), SearchText (safe FULLTEXT queries),
    │   │                SongLoader (shared "ids first, then details" loader)
    │   ├── library/     PlaylistService (ordered playlists, ownership, row lock), LibraryService (likes, follows)
    │   ├── observability/  RequestIdFilter (correlation id + access log), GlobalExceptionHandler,
    │   │                   StorageHealthIndicator (S3 in /actuator/health)
    │   ├── storage/     StorageService (S3 put/copy/delete/read + signed URLs), CdnInvalidator (no-op until Phase 11)
    │   ├── domain/      JPA entities: User, Artist, Album, Song, Play, Playlist, PlaylistItem, Like, Follow
    │   └── repository/  Spring Data repositories
    └── resources/
        ├── application.yml              config; secrets come from environment variables
        └── db/migration/
            ├── V1__init.sql             Flyway: creates all 10 tables on first start
            └── V2__search_indexes.sql   FULLTEXT indexes for search (Phase 6)
```

## The Dockerfile, in plain words

Our [Dockerfile](Dockerfile) has two **stages**:

1. **Build stage** (`FROM maven:3.9-eclipse-temurin-21 AS build`): a temporary image with Maven + JDK. It copies `pom.xml`, downloads dependencies, copies `src/`, and runs `mvn package` → `spotify-clone.jar`.
   - `pom.xml` is copied *before* the source on purpose. Docker caches each step as a **layer**. When only Java code changes, the slow "download dependencies" layer is reused.
2. **Run stage** (`FROM eclipse-temurin:21-jre`): a fresh, small image with only the Java runtime. Only the jar is copied in, so Maven, the JDK and the source code stay out of the final image.
   - It runs as a normal `app` user, not root (safer).
   - `-XX:MaxRAMPercentage=75` lets Java use up to 75% of the container's memory.

Result: the server needs **only Docker**. No Java or Maven installed on it.

## Config: environment variables

[application.yml](src/main/resources/application.yml) contains no passwords. Values like `${DB_URL}` are filled from **environment variables** when the container starts:

| Variable | Example | Needed from |
|---|---|---|
| `DB_URL` | `jdbc:mysql://<rds-endpoint>:3306/spotify` | Phase 2 |
| `DB_USERNAME` | `admin` | Phase 2 |
| `DB_PASSWORD` | *(secret)* | Phase 2 |
| `JWT_SECRET` | *(secret, ≥ 32 random characters)* | Phase 3 |
| `JWT_TTL` | `1h` (optional, default 1 hour) | Phase 3 |
| `S3_BUCKET` | `spotify-clone-audio-<something-unique>` | Phase 4 |
| `AWS_REGION` | `ap-south-1` (optional, this is the default) | Phase 4 |
| `SIGNED_URL_TTL` | `15m` (optional, how long playback links work) | Phase 5 |

Notice there are **no AWS access keys** in this list. On EC2 the AWS SDK gets temporary credentials from the server's **IAM role** automatically.

## How the database schema is managed

- **Flyway** owns the schema. On startup it runs any `db/migration/V*.sql` file it hasn't run yet, in order, and records it in a `flyway_schema_history` table.
- **Never edit an old migration.** A change = a new file (`V2__add_fulltext_index.sql`).
- **Hibernate only validates** (`ddl-auto: validate`). If an entity doesn't match the tables, the app refuses to start, so mistakes show up immediately.

## How login works (JWT)

```
1. POST /api/v1/auth/login {email, password}
2. Server checks the BCrypt hash → builds a token:  header.claims.signature
      claims = { sub: 42, role: "ARTIST", email: ..., iss: "spotify-clone", exp: <1 hour> }
      signature = HMAC-SHA256(header.claims, JWT_SECRET)
3. Client sends it on every call:  Authorization: Bearer <token>
4. Server re-computes the signature with JWT_SECRET. Match + not expired → request allowed.
   No database lookup, no session in memory.
```

- **Why this matters for system design:** the server *remembers nothing* between requests (**stateless**). With 3 servers behind a load balancer, any of them can verify any token, as long as they share the same `JWT_SECRET`.
- **Trade-off:** a token can't be "logged out" before it expires (there's no session to delete). That's why the lifetime is short (1 hour). Real systems add refresh tokens or a block-list.
- A JWT is **signed, not encrypted**: anyone can read the claims (paste one into jwt.io). Never put secrets in it.

**Testing it in Swagger (Phase 9):** `POST /auth/register` → `POST /auth/login` → copy `accessToken` → click **Authorize** (top right) → paste → now `GET /users/me` works.

## How upload works (write flow)

```
POST /api/v1/songs/upload   (ARTIST token, multipart form: file + title + albumTitle ...)
 1. checks      role = ARTIST (else 403) · .ogg/.m4a/.mp3 (else 400) · ≤ 20 MB (else 413)
 2. read file   duration + bitrate. Not real audio → 400
 3. S3          pending/{random-id}.mp3                         ← "quarantine" folder
 4. MySQL       BEGIN
                  album: reuse by title, or create
                  INSERT song  → MySQL gives song id 42
                  S3 copy → artist/7/album/3/42.mp3             ← final home
                COMMIT
 5. cleanup     delete pending copy · invalidate CDN (no-op for now)
```

- **Why the `pending/` folder?** Uploading to S3 and writing to MySQL can't happen in one transaction: they're two separate systems. So we order the steps so that any crash leaves only *harmless leftovers* (an unused file), never a song in the catalog whose file is missing. An S3 **lifecycle rule** (Phase 9) deletes anything in `pending/` older than a day.
- **Why the S3 copy is inside the DB transaction:** the final key needs the song id, which only exists after the INSERT. If the copy fails, the transaction rolls back and the song disappears too.
- **S3 has no "rename" or "move".** A move is *copy to the new key + delete the old key*.
- **Trade-off (upload):** the file passes through our server (browser → API → S3). Fine for 20 MB files from a few artists. At large scale, artists would upload **directly to S3** with a pre-signed *upload* URL, and the server would only record the result.

## How playback works (read flow): the core idea

Two ways to play a song are built side by side so you can compare them:

```
A) SIGNED URL  (GET /songs/{id})                    B) PROXY STREAM  (GET /songs/{id}/stream)

 client ──JWT──▶ API ──SELECT──▶ MySQL               client ──JWT──▶ API ──SELECT──▶ MySQL
 client ◀── metadata + streamUrl ──┘                                  API ──GET──▶ S3
 client ──────── GET streamUrl ─────────▶ S3          client ◀── bytes ── API ◀── bytes ── S3
 client ◀──────── audio bytes ──────────── S3
```

| | A) Signed URL | B) Proxy stream |
|---|---|---|
| Who carries the audio bytes? | **S3** | **our server** (in and out again) |
| Server work per play | 1 small query + a signature computed in memory | holds a thread + a connection for the whole song |
| Server bandwidth for 1,000 users × 4 MB | ≈ 0 | ≈ 4 GB in + 4 GB out |
| Works in a plain browser tab / `<audio>` tag? | **yes**: the permission is *inside the URL* | no: needs an `Authorization` header |
| Can add a CDN later? | yes, CloudFront signed URLs work the same way | the server stays in the path |

**That table is the main lesson of this project:** keep the API server on small, fast metadata requests, and let storage built for big files serve the big files.

**How a signed URL works:** the URL contains the bucket, the key, an expiry time and a **signature** computed with our AWS credentials, something like `https://<bucket>.s3.ap-south-1.amazonaws.com/artist/7/album/3/42.mp3?X-Amz-Expires=900&X-Amz-Signature=...`. S3 re-checks the signature. Change any character (another song, a later expiry) and S3 answers `403`. The bucket itself stays private.

**Seeking = Range requests.** When you drag the progress bar, the player asks for `Range: bytes=2000000-` and gets `206 Partial Content` with just that part. S3 supports this for signed URLs automatically. Our `/stream` endpoint passes the `Range` header on to S3 to do the same.

**Play analytics:** the client calls `POST /songs/{id}/play` when playback starts. Each call adds one row to `plays`, which "trending" counts in Phase 6.

## How search, trending and lists work (Phase 6)

**Search: FULLTEXT index vs LIKE**

| Query | How MySQL finds it | Speed as the table grows |
|---|---|---|
| `title LIKE 'love%'` | normal B-tree index, but only for text that *starts with* "love" | fast |
| `title LIKE '%love%'` | must read **every row** (index can't help with a leading `%`) | gets slower with every song |
| `MATCH(title) AGAINST('+love*')` | **FULLTEXT index**: a word → rows lookup table, like a book's index | fast |

We use FULLTEXT, and fall back to `LIKE '%q%'` only for queries shorter than 3 letters (MySQL's FULLTEXT skips short words). User input is stripped to letters and digits first, because FULLTEXT treats `+ - * " ( )` as operators.
*At big scale, search moves to a dedicated engine (Elasticsearch/OpenSearch): typo tolerance, ranking, search across many fields.*

**Pagination: `limit` + `offset` + `hasMore`**
- `?limit=20&offset=40` = "skip 40, give me the next 20" (page 3).
- No total count: counting all matches is an extra query that gets slow. Instead we ask for 21 rows. If the 21st exists, `hasMore: true`.
- **Offset's weakness:** `OFFSET 10000` still makes the DB walk past 10,000 rows, and if new rows arrive between page loads, items shift between pages. The fix at scale is **cursor pagination** ("give me 20 after song id 812"). Our offset is capped at 10,000.

**Avoiding N+1 queries:** a song list needs each song's album and artists. Loading them one by one = 1 query for the list + N queries per song. Instead: query 1 gets the ordered page of **ids**, query 2 loads all those songs with album + artists in one `JOIN FETCH`.

**Trending:** `COUNT(*)` of `plays` in the last 7 days, grouped by song, top N. The `(played_at, song_id)` index lets MySQL read only recent plays. Fine for our size. With millions of plays a day you'd **pre-compute** it every few minutes into a small table or a **cache** (Phase 11), instead of counting on every request.

## How playlists, likes and follows work (Phase 7)

**Keeping a playlist in order.** Each song has a `position`: 0, 1, 2, … with no gaps.

```
Playlist:  0:A  1:B  2:C        PUT /playlists/7/songs {songIds:[X,Y], position:1}

1. lock the playlist row          SELECT … FROM playlists WHERE id=7 FOR UPDATE
2. make a gap of 2 at position 1  UPDATE playlist_items SET position = position + 2
                                  WHERE playlist_id=7 AND position >= 1    → 0:A  3:B  4:C
3. insert the new songs           X at 1, Y at 2                           → 0:A 1:X 2:Y 3:B 4:C
```
Removing a song does the reverse: delete it, then `position - 1` for everything after it.

- **Why the lock?** Without it, two people editing the same shared playlist at the same moment could both read "size = 3" and both insert at position 3: duplicate positions, broken order. `FOR UPDATE` makes the second request wait until the first commits. Other playlists aren't blocked. This is called a **pessimistic lock**.
- **Why one UPDATE for the shift?** Loading and saving each later item one by one would be N queries. One `UPDATE … WHERE position >= p` moves them all.
- At huge scale (playlists with 10,000+ songs edited constantly), systems switch to **gap positions** (10, 20, 30… insert = 15) or fractional ranks to avoid touching many rows.

**Who may see or change a playlist:** the owner can do anything. Others can view it only if it's public, and never change it (`403`). A stranger asking for a *private* playlist gets `404`, not `403`: a `403` would confirm that the playlist exists.

**Idempotent likes and follows.** `POST /songs/42/like` sent twice still means one like, with no error:
```sql
INSERT INTO likes (user_id, song_id) VALUES (5, 42)
ON DUPLICATE KEY UPDATE user_id = user_id   -- already there? do nothing
```
The **composite primary key** `(user_id, song_id)` makes duplicates impossible, and the SQL turns "already liked" into a no-op. That matters because mobile apps **retry** when the network is flaky. They often can't tell whether the first attempt reached the server.

## How we see what the app is doing (Phase 8)

Once the app runs on a server you can't put breakpoints in it. You learn what's happening from three things, the **three pillars of observability**:

| Pillar | Answers | Where |
|---|---|---|
| **Health checks** | "Is it alive? Can it reach MySQL and S3?" | `GET /actuator/health` (public). Load balancers call it to decide where to send traffic |
| **Logs** | "What happened to *this* request?" | container output → CloudWatch Logs (Phase 9) |
| **Metrics** | "How many, how fast, how often failing, over time?" | `/actuator/metrics`, `/actuator/prometheus` (ADMIN only) |

**Correlation ID.** Every request gets an id (`X-Request-Id`), returned in the response header and in every error body, and stamped on **every log line** written while handling it:
```json
{"@timestamp":"…","log.level":"INFO","message":"Uploaded song 42 'Hello' for artist 7","requestId":"6f1c2b…"}
{"@timestamp":"…","log.level":"INFO","log.logger":"access","message":"POST /api/v1/songs/upload -> 201 (840 ms)","requestId":"6f1c2b…"}
```
A user says "upload failed" and gives you the `requestId` from the error → search the logs for it → you see the whole story. Across several services this same idea becomes **distributed tracing**.

**JSON logs** (one JSON object per line) instead of plain text, so CloudWatch can filter by field: `{ $.requestId = "6f1c2b…" }` or `{ $.log.level = "ERROR" }`. Plain text would need fragile text searches.

**Errors always look the same** (ProblemDetail + `requestId`). Client mistakes (4xx) get a clear message. Our bugs (5xx) get a generic message, and the stack trace goes **only to the log**: stack traces can reveal internals to attackers.

**Metrics we get:**
- free from Spring: `http_server_requests_seconds` (per endpoint: count, total time, max, status), JVM memory/GC/threads, DB connection pool usage
- our own: `songs_uploaded_total`, `songs_plays_total`, `songs_signed_urls_total`, `auth_logins_total{result="success|failure"}` (a jump in failures = someone guessing passwords)

**Becoming admin** (needed for metrics): there's deliberately no API for it. In MySQL: `UPDATE users SET role = 'ADMIN' WHERE email = 'you@example.com';` then **log in again**, because the role lives inside the token and an old token still says USER.

---

## How we work: no local setup, everything on AWS

Nothing gets installed or run on the laptop: no Docker Desktop, no AWS CLI, no local database. The laptop is only for **writing code** and **pushing it to Git**.

```
Laptop (D:\spotify-clone)        GitHub                  AWS EC2 server
  edit code  ── git push ──▶   repo   ── git pull ──▶  docker build + docker run
                                                            │
                                    you test in browser ◀───┘ http://<server-ip>:8080/swagger-ui.html
```

- **On the server** you type commands in a terminal **inside the AWS Console** (EC2 → **Connect**). Nothing to install.
- **Maven runs inside the Docker build on the server**, so the server only needs **Git + Docker**.
- For AWS commands, **CloudShell** (a terminal in the console) already has the AWS CLI.
- Later (Phase 9), **GitHub Actions** automates it: `git push` → new version live.

---

## Tech stack: what we use and why

### Application

| Tech | What it is | Why we chose it |
|---|---|---|
| **Java 21** | Programming language (LTS = long-term support version) | You already know it well, so all new learning goes to system design and DevOps, not syntax |
| **Spring Boot 4.2** | Java framework that gives you a web server, DB access and security with little setup | Industry standard for Java backends. Ships with **Actuator** (health checks + metrics for free) |
| **Maven** | Build tool: downloads libraries, compiles, packages a `.jar` | Familiar. On the laptop only for `mvn compile` checks; the real build runs inside Docker on the server |
| **Swagger UI (springdoc-openapi)** | An auto-generated web page listing every API with a "Try it out" button | Replaces a frontend: we test uploads, playback and playlists straight from the browser |
| **MySQL 8** | Relational (SQL) database | Metadata is relational (users ↔ playlists ↔ songs ↔ artists). Fully managed by AWS RDS |
| **Flyway** | Runs versioned SQL files to build and change the schema | Schema changes live in Git and run automatically on startup, with no manual SQL on prod |
| **Spring Security + JWT** | Login and token-based authorization | **Stateless** auth: any server copy can verify a token, which we need when we add more servers |
| **AWS SDK for Java v2** | Java library to talk to AWS services | Uploads files to S3 and generates **signed URLs**. Uses the server's **IAM role**, so no keys in code |

### Packaging & delivery

| Tech | What it is | Why we chose it |
|---|---|---|
| **Git + GitHub** | Version control + online repo | The bridge between laptop and server. Every change is tracked and can be rolled back |
| **Docker** | Packs the app + Java runtime into an **image**; running it gives a **container** | The server doesn't need Java or Maven installed, just Docker. Deploying = "build image, replace container". The same image runs on any server, which is what makes adding servers easy later |
| **GitHub Actions** *(Phase 9)* | Runs scripts automatically on every push | Automatic test → build → deploy |

### AWS (cloud)

| AWS product | What it is (plain words) | Why we use it |
|---|---|---|
| **EC2** | A rented virtual computer (an **instance**) | Runs our Docker container. `t3.small` (2 GB RAM) so the Maven build fits |
| **EC2 Instance Connect / Session Manager** | A terminal to the server, opened from the browser | Run commands on the server with nothing installed locally |
| **RDS (MySQL)** | A database that AWS installs, backs up and patches for you | Learn the "managed service" trade-off. No DBA work |
| **S3** | Cloud file storage, accessed by key over HTTP | Audio is big and read-heavy, so it belongs in blob storage, not a database |
| **IAM** | Users, roles and permissions in AWS | Give EC2 an **IAM role** to access S3, so no secret keys on the server |
| **SSM Parameter Store** | Safe storage for secrets/config | DB password + JWT secret kept out of code, Git and images |
| **CloudWatch** | Logs, metrics and alarms | Read app logs and see graphs in the console without logging into the server |
| **ECR** *(Phase 9)* | Private storage for our Docker images | CI builds the image once; servers just pull it |
| **ALB, Auto Scaling, CloudFront, ElastiCache, SQS** *(Phase 10)* | Load balancer, auto-added servers, CDN, cache, queue | The scalability experiments |

**Why plain EC2 + Docker and not Kubernetes (EKS) right away?** Kubernetes adds a big layer (**pods**, **nodes**, YAML manifests) on top of the basics. Learning EC2 + Docker first makes Kubernetes easy to understand later. It's a stretch goal in Phase 10.

**Why not a load balancer yet?** With one server there's nothing to balance. We add one in Phase 10 and watch what changes.

---

## How to run (filled in as phases complete)

- **Check the code compiles (laptop):** `mvn compile`
- **First-time AWS setup:** follow **[docs/DEPLOY_AWS.md](docs/DEPLOY_AWS.md)** step by step (console clicks + server commands)
- **Every deploy (EC2 browser terminal):**
  ```bash
  bash ~/spotify/deploy/deploy.sh     # git pull → docker build → replace container → wait for health
  ```
  Settings and secrets come from `~/app.env` on the server (template: [deploy/app.env.example](deploy/app.env.example)). That file is **never** in Git.
- **Use:** `http://<ec2-public-ip>:8080/swagger-ui.html` · health: `/actuator/health` · ping: `/api/v1/ping`

---

## Learning log

*One entry per finished phase: what we built, what you learned, what surprised you.*

| Phase | Date | Key lesson |
|---|---|---|
| Planning | 2026-12-01 | Audio goes to blob storage and streams via signed URLs. The API server only handles small metadata |
| 1 (code) | 2026-12-01 | Multi-stage Dockerfile: build tools stay out of the final image. Layer caching makes rebuilds fast |
| 2 (code) | 2026-12-01 | Flyway owns the schema, Hibernate only validates it. Config/secrets come from env vars, never from Git |
| 3 (code) | 2026-12-01 | JWT = signed, self-contained ID card: the server checks the signature instead of a session, so any server copy can serve any request |
| 4 (code) | 2026-12-01 | Two systems (S3 + MySQL) can't share a transaction, so order the steps so every failure leaves only harmless leftovers |
| 5 (code) | 2026-12-01 | Signed URLs let storage serve the big bytes directly; the API only handles small metadata. Seeking = HTTP Range requests |
| 6 (code) | 2026-12-01 | Index choice decides speed: FULLTEXT for word search, composite index for "recent plays". Fetch ids first, then details in one query (no N+1) |
| 7 (code) | 2026-12-01 | Idempotent writes survive retries. A row lock keeps ordered data consistent under concurrent edits. 404 vs 403 can leak information |
| 8 (code) | 2026-12-01 | Health, logs, metrics. A correlation id ties all log lines of one request together. Stack traces go to logs, never to clients |
