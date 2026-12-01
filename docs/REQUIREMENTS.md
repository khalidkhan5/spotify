# Requirements & Design: Mini Spotify Clone (backend only)

> **Purpose:** learn **system design** by building a small but *complete* music-streaming backend and running it on **AWS**.
> No UI. Every API is tested through **Swagger UI**. Nothing runs locally: code is pushed to Git, then pulled, built and run on AWS.
>
> New to a term? Every **bold word** is explained in [GLOSSARY.md](GLOSSARY.md).

---

## 1. Requirements & Assumptions

### 1.1 The reference design vs. our version

The design we are copying assumes ~500k users and 30 million songs. We keep **every feature** and shrink the **scale**:

| | Reference design | Our learning version |
|---|---|---|
| Users | ~500,000 | a handful of test users (you + a few fake ones) |
| Songs | ~30 million | **5–10 songs** |
| Regions | multiple | **1 AWS region** (e.g. `ap-south-1`, Mumbai) |
| Servers | 3+ API servers behind a **load balancer** | **1 server** for now. Load balancer comes in the scalability phase |

### 1.2 Functional requirements (what the system must DO)

| # | Feature | Who |
|---|---|---|
| F1 | **Upload a song**: audio file + metadata (title, album, release date) | Artist |
| F2 | **Search** songs and artists, with pagination | Anyone logged in |
| F3 | **Play a song**: get its metadata plus a temporary **signed URL** and stream it (seek forward/back works) | User |
| F4 | **Trending songs**, optionally filtered by genre | User |
| F5 | **All songs by an artist** | User |
| F6 | **Playlists**: create, add songs at a position, remove songs, list my playlists | User |
| F7 | **Like / unlike** a song, list my liked songs | User |
| F8 | **Follow** an artist | User |
| F9 | **Profiles**: register, login, view and update my profile | User / Artist |
| F10 | **Play analytics**: record each play (feeds "trending") | System |
| F11 | **Monitoring**: health checks, error tracking, performance metrics | Ops (you) |

### 1.3 Non-functional requirements (how WELL it must do it)

| Requirement | Target for our version |
|---|---|
| **Availability** | Best effort: a single server is fine. We learn high availability in the scalability phase |
| **Latency** | Metadata APIs respond in under 300 ms. Audio starts within ~1 s |
| **Security** | Passwords hashed (BCrypt). APIs protected by **JWT**. Audio never public: only reachable through short-lived **signed URLs** |
| **Durability** | Audio files in **S3** (built-in 11-nines durability). Database has automated backups (**RDS**) |
| **Cost** | Not a constraint. We still pick the *simplest* service that does the job, because simple is easier to learn |
| **Observability** | `/actuator/health`, logs in **CloudWatch**, basic metrics |

### 1.4 Audio format assumptions

- Formats accepted on upload: **Ogg** (`.ogg`), **AAC** (`.m4a`) and **MP3** (`.mp3`). MP3 is accepted only because it's the easiest file for you to find for testing.
- Size limit: **20 MB** per file.
- Bitrates from the reference design (adaptive streaming):
  - **64 kbps**: mobile data saver
  - **128 kbps**: standard quality (≈ 3 MB per 3.5-minute song)
  - **320 kbps**: premium users
- **Phase 1–8:** we store the file exactly as uploaded (one bitrate).
  **Later phase:** use **ffmpeg** to produce the 64/128/320 versions, and return 320 only to `PREMIUM` users.

---

## 2. Capacity Planning (the math, both scales)

Doing the math even for a tiny system is the habit interviewers look for.

### 2.1 Reference scale (for learning the reasoning)

| Item | Math | Result |
|---|---|---|
| Song storage | 3 MB × 30M songs | ≈ **90 TB** raw. With replicas and re-uploads ×2–3 → **~180–270 TB** |
| Song metadata | ~100 bytes × 30M | ≈ **3 GB**: tiny next to the audio |
| User metadata | ~1 KB × 500k | ≈ **0.5 GB** |
| Daily bandwidth | 500k users × 12 songs × ~3.5 MB | ≈ **21 TB/day of egress** (data leaving the cloud). This is the real cost driver, which is why big systems use a **CDN** |

**Takeaway:** audio is huge and read-heavy. Metadata is small. So audio goes to cheap **blob storage**, metadata goes to a **SQL database**, and the API server never streams bytes itself. It only hands out signed URLs.

### 2.2 Our scale

| Item | Math | Result |
|---|---|---|
| Song storage | 10 songs × ~5 MB | **~50 MB** |
| Later, 3 bitrates each | 50 MB × ~3.5 | **~175 MB** |
| Metadata DB | a few hundred rows | **< 1 MB** |
| Monthly egress | you test ~200 plays × 4 MB | **~0.8 GB** |

Our numbers are tiny, so one small server and the smallest DB are plenty. The point of doing the math is the *habit*: the same table tells you, at the big scale, that you need a CDN and blob storage.

---

## 3. High-Level Architecture

### 3.1 Target (from the reference design)

```
Mobile App ──HTTP──▶ Load Balancer ──▶ API Server 1 / 2 / 3 ──metadata──▶ SQL Database
                                              │
                                              └──signed URLs──▶ Blob Storage (audio)
```

### 3.2 What we build now (Phases 1–8)

```
            Swagger UI (your browser)
                    │  HTTP
                    ▼
     ┌──────────── AWS EC2 instance (t3.small) ───────────┐
     │   Docker container: Spring Boot API (Java 21)      │
     └─────────────┬───────────────────────────┬──────────┘
                   │ SQL (JDBC)                │ AWS SDK (S3 API)
                   ▼                           ▼
        AWS RDS MySQL 8                 AWS S3 bucket (private)
        (metadata)                      (audio files)
                                               ▲
     Browser streams audio DIRECTLY from S3 ───┘  using a signed URL
```

### 3.3 How code gets to the server (no local setup)

```
Laptop: write code ──git push──▶ GitHub repo
                                     │ git pull
                                     ▼
EC2:  docker build (Maven runs INSIDE the build) ──▶ docker run ──▶ app live on :8080
```

- Nothing is installed or run on the laptop except Git and an editor.
- **Maven runs inside Docker on EC2**, so the server needs only Git + Docker.
- You reach the server from the browser: **EC2 Instance Connect** or **Session Manager** gives a terminal in the AWS console, and **CloudShell** gives an AWS-command terminal in the console. No AWS CLI on the laptop.
- Phase 9 automates this loop with **GitHub Actions** (push → auto deploy).

---

## 4. System Workflows

### 4.1 Song playback (read flow)

```mermaid
sequenceDiagram
    actor U as User
    participant C as Client (Swagger)
    participant API as API Server
    participant DB as MySQL (RDS)
    participant S3 as S3
    U->>C: hits play
    C->>API: GET /songs/{id}  (Authorization: Bearer JWT)
    API->>API: validate JWT
    alt JWT valid
        API->>DB: query song metadata
        DB-->>API: song details
        API->>API: generate signed URL (valid ~15 min)
        API-->>C: metadata + signed URL
        par audio streaming
            C->>S3: GET signedUrl (Range: bytes=0-...)
            S3-->>C: audio chunks (206 Partial Content)
        end
        C->>API: POST /songs/{id}/play  (analytics)
    else JWT invalid
        API-->>C: 401 Unauthorized
    end
```

Why a signed URL? The audio bytes go **directly from S3 to the listener**. Our small server never carries them. That is the single most important scaling idea in this design.

### 4.2 Song upload (write flow)

```mermaid
sequenceDiagram
    actor A as Artist
    participant C as Client (Swagger)
    participant API as API Server
    participant S3 as S3
    participant DB as MySQL (RDS)
    A->>C: start upload
    C->>API: POST /songs/upload (multipart: file + metadata)
    API->>API: validate format & size
    alt invalid file
        API-->>C: 400 unsupported/not audio, 413 too large
    else valid file
        API->>S3: store at pending/{uploadId}
        API->>API: extract duration, bitrate
        API->>DB: insert song + artist mapping (one transaction)
        API->>S3: move to artist/{artistId}/album/{albumId}/{songId}.ogg
        API->>API: invalidate cache for artist/album (no-op until CDN phase)
        API-->>C: 201 Created (song available)
    end
```

Why upload to `pending/` first? If anything fails halfway (DB down, bad metadata), the file is left in a "quarantine" folder that a cleanup job can delete. Half-finished songs never show up in search.

---

## 5. API Design

All endpoints are under `/api/v1`. Every endpoint except register/login needs `Authorization: Bearer <JWT>`.

### Auth & profile
| Method | Path | Purpose |
|---|---|---|
| POST | `/auth/register` | create account (`role`: USER or ARTIST) |
| POST | `/auth/login` | returns JWT |
| GET | `/users/me` | my profile |
| PUT | `/users/me` | update profile (country, etc.) |

### Search & discovery
| Method | Path | Purpose |
|---|---|---|
| GET | `/search?q={query}&type=song,artist&limit=20&offset=0` | search with pagination |
| GET | `/songs/trending?genre={genre}&limit=50` | most played in the last 7 days |
| GET | `/artists/{id}/songs?limit=50` | songs by artist |

### Content access
| Method | Path | Purpose |
|---|---|---|
| GET | `/songs/{id}` | metadata + signed streaming URL |
| GET | `/songs/{id}/stream` | *alternative*: server streams bytes itself, supports `Range`. Built to **compare** with signed URLs |
| POST | `/songs/{id}/play` | record a play (analytics) |
| POST | `/songs/upload` | artist uploads a song (multipart) |

### User actions
| Method | Path | Body / purpose |
|---|---|---|
| POST | `/playlists` | `{"name": "My Favorites", "is_public": false}` |
| PUT | `/playlists/{id}/songs` | `{"song_ids": [123, 456], "position": 5}` |
| DELETE | `/playlists/{id}/songs/{songId}` | remove song |
| POST | `/songs/{id}/like` | like (toggle) |
| DELETE | `/songs/{id}/like` | unlike |

### User management
| Method | Path | Purpose |
|---|---|---|
| GET | `/users/me/playlists` | my playlists |
| GET | `/users/me/liked-songs?limit=50&offset=0` | my liked songs |
| POST | `/users/me/follow/{artistId}` | follow artist |
| DELETE | `/users/me/follow/{artistId}` | unfollow |

### Ops
| Method | Path | Purpose |
|---|---|---|
| GET | `/actuator/health` | is the app and DB alive? (public) |
| GET | `/actuator/metrics`, `/actuator/prometheus` | performance numbers |
| GET | `/swagger-ui.html` | the UI you'll test everything from |

---

## 6. Data Model (MySQL 8 on RDS)

Based on the reference schema, plus three things it was missing: `albums` (the storage path needs one), `likes`/`follows` (features F7/F8), and `plays` (F10, trending).

```
users          (user_id PK, email UNIQUE, password_hash, role, subscription_type,
                country, created_at, last_login)
artists        (artist_id PK, user_id FK→users UNIQUE, name, country, created_at)
albums         (album_id PK, artist_id FK, title, release_date, created_at)
songs          (song_id PK, title, album_id FK, primary_artist_id FK, genre,
                duration_sec, bitrate_kbps, format, file_key, release_date, created_at)
artist_songs   (song_id FK, artist_id FK, PK(song_id, artist_id))      -- features / collabs
playlists      (playlist_id PK, owner_id FK→users, name, is_public, created_at)
playlist_items (playlist_id FK, song_id FK, position, added_at, PK(playlist_id, song_id))
likes          (user_id FK, song_id FK, created_at, PK(user_id, song_id))
follows        (user_id FK, artist_id FK, created_at, PK(user_id, artist_id))
plays          (play_id PK, user_id FK, song_id FK, played_at)          -- analytics
```

Design notes:
- All `*_id` PKs are `BIGINT AUTO_INCREMENT`. Tables use `utf8mb4` (stores Hindi/emoji song titles); the default `utf8mb4_0900_ai_ci` collation makes `email` uniqueness case-insensitive.
- `songs.file_key` stores the S3 **key** (path), never a full URL. URLs are generated on demand, so they can expire and the bucket can change.
- `artist_songs` handles "one song, many artists" (features). `songs.primary_artist_id` is a shortcut for the main artist.
- Trending = `SELECT song_id, count(*) FROM plays WHERE played_at > NOW() - INTERVAL 7 DAY GROUP BY song_id ORDER BY 2 DESC`. Fine at our size. At big scale this becomes a pre-computed table or a **cache**.
- Search = MySQL `FULLTEXT` index on title/name (`MATCH ... AGAINST`), with `LIKE` as a fallback for very short queries. At big scale this moves to Elasticsearch/OpenSearch.
- Schema changes are versioned **Flyway** migration files (`V1__init.sql`, …).

---

## 7. Blob Storage Layout

Audio files are **immutable**: once uploaded they rarely change. Folder (key) structure:

```
pending/{uploadId}                                   ← temporary, cleaned up after 1 day
artist/{artistId}/album/{albumId}/{songId}.ogg      ← final home
artist/{artistId}/album/{albumId}/{songId}_64.ogg   ← later: bitrate variants
artist/{artistId}/album/{albumId}/{songId}_320.ogg
```

The bucket is **private**. Nobody can read a file without a signed URL from our API.

---

## 8. Out of scope (for now)

- Any UI (Swagger only)
- Multiple regions, CDN, load balancer, auto scaling, cache, message queues (all in the **scalability phase**)
- Payments for premium (we just flip `subscription_type` in the DB)
- Recommendations / ML
