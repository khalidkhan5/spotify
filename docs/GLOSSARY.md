# Glossary: DevOps & Cloud words in plain language

> Written for a Java + database developer who has never done DevOps.
> Each entry: **what it is**, an **analogy**, and **where it shows up in this project**.
> New words get added here as each phase introduces them.

**Jump to:** [Machines & containers](#1-machines--containers) · [Docker](#2-docker) · [Kubernetes words](#3-kubernetes-words-not-used-yet) · [Networking](#4-networking) · [AWS services](#5-aws-services-we-use) · [AWS concepts](#6-aws-concepts) · [Security](#7-security--auth) · [Streaming & storage](#8-streaming--storage) · [Deploy & operations](#9-deploy--operations) · [Scaling](#10-scaling-words-phase-11)

---

## The question you asked: instance vs pod vs container

| Word | What it actually is | Analogy |
|---|---|---|
| **Server** | Any computer whose job is to answer requests | A restaurant kitchen |
| **Virtual Machine (VM)** | A fake computer carved out of a real one by software. Has its own OS | One flat in an apartment building |
| **Instance** | AWS's name for a VM you rent (an "EC2 instance") | The flat you rented |
| **Container** | One app + everything it needs, running isolated, but **sharing the host's OS**. Much lighter than a VM | A shipping container sitting inside the flat |
| **Pod** | **Kubernetes-only** word: a wrapper around 1+ containers that Kubernetes schedules together | A pallet holding one or more containers, moved around by a crane (Kubernetes) |

So the nesting is: **physical machine → instance (VM) → container(s)**. With Kubernetes: **instance (called a "node") → pod → container(s)**.
**In this project:** 1 EC2 instance runs 1 Docker container (our Spring Boot app). No pods, because we don't use Kubernetes.

---

## 1. Machines & containers

- **Host**: the machine a container or VM runs on. For us, the EC2 instance is the host of our app container.
- **OS (Operating System)**: Windows, Linux, etc. Servers almost always run **Linux**.
- **Amazon Linux 2023**: AWS's own Linux flavour. We'll use it on EC2. Its package installer is `dnf` (like an app store on the command line: `sudo dnf install -y git`).
- **`sudo`**: "run this command as administrator" on Linux.
- **JRE / JDK**: JDK = tools to *build* Java (javac, Maven needs it). JRE = just enough to *run* a jar. Our final container only has a JRE (smaller, safer).

## 1b. Git & getting code to the server

- **Git / GitHub**: Git tracks code versions. GitHub hosts the repo online so both your laptop and the server can reach it.
- **Push / pull**: push = send your commits up to GitHub (laptop). Pull = fetch the latest commits down (server).
- **Deploy key**: a read-only SSH key added to *one* GitHub repo so the server can `git pull` without your personal password.
- **`deploy.sh`**: a small script on the server that runs our deploy steps in order (pull → build → restart container).

## 2. Docker

- **Docker**: a tool that packages an app into a container so it runs the same everywhere.
- **Dockerfile**: a text recipe: "start from Java 21, copy my jar, run `java -jar`." Like a `pom.xml`, but for the whole runtime environment.
- **Image**: the built, frozen result of a Dockerfile. Read-only. *Analogy: a Java `.class` file / a class.*
- **Container**: a running copy of an image. You can run many containers from one image. *Analogy: an object created from the class (`new`).*
- **Multi-stage build**: a Dockerfile with two parts: stage 1 has Maven + JDK and builds the jar; stage 2 copies only the jar onto a small JRE image. The final image stays small.
- **Registry**: a place to store images, like Maven Central but for Docker images. **Docker Hub** is public; **ECR** is AWS's private one.
- **Tag**: an image version label, e.g. `spotify-api:1.0`, `:latest`.
- **Port mapping** (`-p 8080:8080`): "traffic hitting the host's port 8080 → send into the container's port 8080." Containers are sealed unless you open a port.
- **Volume**: a folder that lives *outside* the container so data survives when the container is deleted. (We don't need one: our data lives in RDS and S3, so the app container can be thrown away and rebuilt freely. That makes it **stateless**.)
- **`docker ps` / `docker logs` / `docker stop`**: list running containers / show a container's console output / stop it.
- **Base image** (`FROM ...`): the image a Dockerfile starts from, e.g. `eclipse-temurin:21-jre` = Linux + Java 21 runtime, published by the Eclipse Temurin project.
- **Layer**: each Dockerfile step (`COPY`, `RUN`) produces a cached layer. If a step's inputs didn't change, Docker reuses the cached layer instead of re-running it, which is why `pom.xml` is copied before `src/`.
- **Build cache**: the collection of those saved layers on the server.
- **Non-root user**: running the app as a normal user inside the container, so a hacked app can't do admin-level damage.
- **Restart policy** (`--restart unless-stopped`): Docker starts the container again if it crashes or the server reboots.
- **Docker Compose**: one YAML file that starts several containers together. Not needed for now, since we run a single container.
- **Environment variable (env var)**: a key=value setting given to a program from outside (`DB_PASSWORD=...`). The way we pass config and secrets into containers without hard-coding them. Spring reads them automatically.

## 3. Kubernetes words (not used yet)

For when you hear them in interviews. Not part of our build.

- **Kubernetes (K8s)**: software that runs and manages many containers across many machines: restarts crashed ones, spreads load, rolls out new versions.
- **Cluster**: a group of machines managed by Kubernetes.
- **Node**: one machine (often a VM/instance) in the cluster.
- **Pod**: smallest thing Kubernetes runs: 1+ containers sharing network and storage.
- **Deployment**: "keep 3 copies of this pod running."
- **Service** (K8s): a stable address in front of changing pods.
- **EKS**: AWS's managed Kubernetes. We start with plain EC2 + Docker because Kubernetes adds many layers that hide the basics. EKS is an optional stretch goal in Phase 10.

## 4. Networking

- **IP address**: a machine's number on the network. **Public IP** = reachable from the internet. **Private IP** = only reachable inside your network.
- **Port**: a numbered door on a machine. 8080 = our app, 3306 = MySQL, 22 = SSH, 443 = HTTPS.
- **DNS**: the internet's phonebook: turns `example.com` into an IP.
- **HTTP / HTTPS**: the request/response protocol APIs use. HTTPS = encrypted with **TLS** (needs a certificate).
- **SSH**: a secure remote terminal into a Linux server. How you "log into" the EC2 instance.
- **Firewall**: rules for which traffic is allowed in or out. On AWS this is the **security group**.
- **Egress / Ingress**: data going **out** of / coming **into** a network. Cloud providers charge mostly for **egress**.
- **Latency vs bandwidth**: latency = how long one trip takes (ms). Bandwidth = how much data fits per second (Mbps).

## 5. AWS services we use

| Service | Plain meaning | Our use | Phase |
|---|---|---|---|
| **AWS Console** | The AWS website where you click to create and manage everything | All setup | 0 |
| **EC2** (Elastic Compute Cloud) | Rent a virtual machine | Runs our Docker container | 0–1 |
| **EC2 Instance Connect** | "Connect" button in the console that opens a terminal on your server in the browser | How you run commands on the server (no SSH setup on laptop) | 0 |
| **Session Manager** (part of SSM) | Another browser terminal to the server; works even with port 22 closed | Alternative to Instance Connect | 0 |
| **CloudShell** | A terminal in the console with the AWS CLI already installed and logged in | Running AWS commands without installing anything locally | any |
| **RDS** (Relational Database Service) | AWS runs MySQL for you: backups, patches, restarts | Song/user metadata | 2 |
| **SSM Parameter Store** | A safe key-value store for config and secrets | DB password, JWT secret | 2–3 |
| **S3** (Simple Storage Service) | Unlimited file storage via HTTP ("blob/object storage") | Audio files | 4 |
| **IAM** (Identity & Access Management) | Who can do what in your AWS account | Your user, EC2's role | 0, 4 |
| **CloudWatch** | AWS's logs + metrics + alarms | App logs, metrics, alarms | 8 |
| **ECR** (Elastic Container Registry) | Private Docker image storage | CI pushes images here, EC2 pulls them | 9 |
| **ALB, Auto Scaling, CloudFront, ElastiCache, SQS** | Load balancer, auto-added servers, CDN, Redis cache, message queue | Scaling experiments | 10 |

## 6. AWS concepts

- **Region**: a geographic AWS location (`ap-south-1` = Mumbai). Resources live in one region. Pick one and stick to it.
- **Availability Zone (AZ)**: a separate data center inside a region (`ap-south-1a`, `1b`…). Spreading across AZs = surviving a data-center failure.
- **VPC (Virtual Private Cloud)**: your own private network inside AWS. Every account gets a **default VPC**; we'll use it.
- **Subnet**: a slice of the VPC. **Public subnet** = can reach / be reached from the internet. **Private subnet** = can't.
- **Security group**: a firewall attached to an instance or DB: "allow port 8080 from anywhere, allow 3306 only from the API's security group."
- **AMI (Amazon Machine Image)**: the starting disk/OS template for an EC2 instance. Not the same as a Docker image.
- **EBS**: the virtual hard disk attached to an EC2 instance (we use 20 GB).
- **Instance type**: the size of the VM. `t3.small` = 2 vCPU, 2 GB RAM (our choice: the Maven build inside Docker needs the RAM). The "t" family is "burstable": cheap, fine for low traffic.
- **Endpoint**: the address you connect to. RDS gives a hostname like `mydb.xxxx.ap-south-1.rds.amazonaws.com`.
- **Root user**: the email you signed up with. All-powerful. Lock it with MFA and don't use it daily.
- **IAM user**: a login for a person.
- **IAM role**: permissions given to a *machine or service* (e.g. "this EC2 instance may read S3"). No passwords or keys to leak.
- **Policy**: a JSON document listing allowed actions ("s3:GetObject on bucket X").
- **Least privilege**: give only the permissions actually needed.
- **Default credentials chain**: the order in which the AWS SDK looks for credentials: environment variables → config files → … → the EC2 instance's IAM role. On our server it lands on the role, so no keys are ever written down.
- **AWS SDK**: the official library (ours: AWS SDK for Java v2) your code uses to call AWS services. **BOM** = a Maven "bill of materials" that keeps all its modules on matching versions.
- **ARN**: AWS's unique ID format for any resource (`arn:aws:s3:::my-bucket`).
- **Managed service**: AWS operates it for you (RDS) vs **self-hosted**: you install and babysit it (MySQL in Docker on EC2).

## 7. Security & auth

- **JWT (JSON Web Token)**: a signed string the server gives you at login. You send it on every request (`Authorization: Bearer <jwt>`). The server checks the signature, with no DB lookup or session needed. This is what makes it **stateless**.
- **Claims**: the facts inside a JWT: `sub` (subject = user id), `role`, `iss` (issuer = who created it), `exp` (expiry time).
- **Bearer token**: "whoever bears (holds) this token is allowed in." Sent as the header `Authorization: Bearer <token>`.
- **HMAC-SHA256 (HS256)**: the signing method: a hash of the token mixed with our secret key. Without the key nobody can produce a valid signature, so a changed token is rejected.
- **Resource server**: Spring Security's name for "an API that accepts bearer tokens." Enabling it makes Spring check every incoming token for us.
- **401 vs 403**: 401 Unauthorized = "I don't know who you are" (no or bad token). 403 Forbidden = "I know who you are, but you're not allowed" (e.g. a USER trying to upload a song).
- **ProblemDetail**: a standard JSON error shape (`type`, `title`, `status`, `detail`) that Spring returns for errors.
- **Stateless**: the server remembers nothing between requests, so *any* server copy can answer *any* request. Key for scaling.
- **BCrypt**: a slow-on-purpose password hashing algorithm. We store the hash, never the password.
- **Secret**: any value that must not leak (DB password, JWT signing key). Never in Git, never in the Docker image.
- **MFA**: a second login factor (authenticator app code).
- **OIDC**: a way for GitHub Actions to get temporary AWS access without storing keys (Phase 10).
- **CSRF**: an attack where another website makes your browser send a request using your login *cookie*. We turned the protection off because we don't use cookies: tokens travel in a header that other sites can't add.
- **CORS**: browser rule about which websites may call your API. Matters when the Swagger page and API are on different addresses.

## 8. Streaming & storage

- **Blob / object storage**: stores files ("objects") by a **key** (like a path) via HTTP. Cheap, durable, huge. Not a filesystem and not a database. S3 is the classic one.
- **Bucket**: a top-level container in S3 (like a drive). Name must be globally unique.
- **Key**: the object's full path inside the bucket, e.g. `artist/7/album/3/42.ogg`. Folders are just a naming convention.
- **Pre-signed / signed URL**: a normal S3 link plus a cryptographic signature and an expiry time. Anyone holding it can download that one file until it expires. Lets the user download directly from S3, so the bytes never pass through our server.
- **Range request**: the client asks for "bytes 1,000,000–2,000,000" of a file (`Range` header). The server answers `206 Partial Content`. This is how seeking in a song works.
- **206 Partial Content / Content-Range / Accept-Ranges**: the reply to a Range request. `Content-Range: bytes 0-99999/4200000` = "here are bytes 0–99,999 of a 4.2 MB file." `Accept-Ranges: bytes` tells the player it may seek.
- **416 Range Not Satisfiable**: the requested range starts past the end of the file.
- **Proxy (streaming)**: when a server sits in the middle and forwards data from one side to the other. Our `/stream` endpoint proxies S3. It works, but the server pays for every byte.
- **Presigner**: the part of the AWS SDK that builds signed URLs. Pure math with your credentials, no network call.
- **Bitrate (kbps)**: audio data per second. Higher = better quality, bigger file. 128 kbps × 3.5 min ≈ 3.4 MB.
- **Adaptive streaming**: serving different bitrates depending on network speed or plan.
- **Transcoding**: converting audio into another format or bitrate (we'll use **ffmpeg**).
- **Ogg / AAC**: compressed audio formats. Ogg (Vorbis/Opus) is open; AAC is common on phones.
- **Multipart upload (`multipart/form-data`)**: the HTTP request format a web form uses to send a file plus text fields in one request. Swagger shows it as a file picker + text boxes. (S3 also has a different feature called "multipart upload" for splitting huge files into parts. Not used here.)
- **`pending/` (quarantine) folder**: where an upload sits until the DB has recorded it. Leftovers there mean "a failed upload" and get deleted automatically.
- **S3 lifecycle rule**: a bucket setting like "delete objects under `pending/` older than 1 day." S3 runs it for you.
- **Copy + delete = move**: S3 can't rename an object. To "move" it you copy it to the new key and delete the old one.
- **Pre-signed upload URL**: like a signed download URL, but lets the holder PUT one file directly into S3. How big systems avoid routing uploads through their servers.
- **413 Payload Too Large**: the HTTP error for "this request body is bigger than I accept" (our limit is 20 MB).
- **Immutable**: never changes after creation. Audio files are; that makes them perfect for caching.
- **Durability vs availability**: durability = "my data won't be lost" (S3: 99.999999999%). Availability = "I can reach it right now."

## 9. Deploy & operations

- **Deploy**: putting a new version of the app on the server and starting it.
- **Environment**: a full copy of the system for one purpose: **dev**, (staging), **production (prod)**. We run straight on prod (one AWS setup).
- **Spring profile**: Spring's way to switch config per environment (`application-dev.yml`, `application-prod.yml`).
- **Index (B-tree)**: a sorted lookup structure for a column, like a phone book sorted by name. Great for `=`, ranges and "starts with", useless for "contains" (`LIKE '%x%'`).
- **FULLTEXT index**: splits text into words and maps each word to the rows containing it, like the index at the back of a book. Used with `MATCH ... AGAINST`.
- **Composite index**: one index over several columns in order, e.g. `(played_at, song_id)`. Helps queries that filter on the first column.
- **Full table scan**: the DB reads every row because no index fits. Fine for 10 rows, painful for 10 million.
- **`EXPLAIN`**: put it before a SELECT and MySQL shows its plan: which index it will use and roughly how many rows it will read.
- **N+1 query problem**: loading a list with 1 query, then running 1 more query per item to load related data. 100 songs = 101 queries. Fixed with a JOIN FETCH or batch loading.
- **Offset vs cursor pagination**: offset = "skip N rows" (simple, slows down deep, items shift if data changes). Cursor = "rows after this id/value" (stays fast, stable, but no jumping to page 50).
- **Idempotent**: doing an operation twice has the same effect as doing it once (liking twice = one like). Important because clients retry on network errors.
- **Composite primary key**: a primary key made of two columns, e.g. `(user_id, song_id)`. The *pair* must be unique.
- **`ON DUPLICATE KEY UPDATE`**: MySQL's "insert, or if that key already exists, update instead." With a no-op update it becomes "insert if missing."
- **Pessimistic lock (`SELECT … FOR UPDATE`)**: locks the selected rows until your transaction ends. Others who want them wait. "Pessimistic" = assume conflicts will happen and prevent them.
- **Optimistic lock**: the opposite: no lock; each row has a version number, and a save fails if someone else changed the row since you read it. Good when conflicts are rare.
- **Race condition**: a bug where the result depends on which of two simultaneous requests runs first.
- **`ON DELETE CASCADE`**: a foreign-key rule: deleting the parent row (playlist) automatically deletes its children (playlist items).
- **Native query**: raw SQL written for one database (MySQL here), used when JPQL can't express something (like `MATCH ... AGAINST`).
- **Migration (Flyway)**: versioned SQL files that evolve the schema in order, recorded in a table so each runs once.
- **`flyway_schema_history`**: the table where Flyway records which migration files already ran (and a checksum, so it notices if someone edited an old file).
- **`ddl-auto: validate`**: Hibernate compares entities with the real tables at startup and refuses to start on a mismatch. It never changes the schema; Flyway does that.
- **CI/CD**: Continuous Integration (auto build + test on every push) / Continuous Delivery (auto deploy).
- **GitHub Actions**: GitHub's built-in CI/CD runner.
- **Health check**: a URL (`/actuator/health`) that says "I'm alive and my DB is reachable." Load balancers use it to stop sending traffic to sick servers.
- **Observability**: being able to tell what's happening inside from the outside. Three pillars: **logs** (what happened), **metrics** (numbers over time: latency, request count), **traces** (one request's path across services).
- **Correlation ID**: a unique ID stamped on every log line of one request, so you can follow it. Ours travels in the `X-Request-Id` header.
- **MDC (Mapped Diagnostic Context)**: a per-thread "sticky note" in the logging library. Put `requestId` in it once, and every log line on that thread includes it automatically.
- **Structured (JSON) logs**: each log line is a JSON object with named fields (level, message, requestId…) instead of free text, so tools can filter by field. We use the **ECS** (Elastic Common Schema) field layout.
- **Access log**: one line per HTTP request: who called what, the status, how long it took.
- **Liveness vs readiness**: liveness = "the process isn't stuck" (if not, restart it). Readiness = "it can serve traffic right now" (if not, stop sending requests but don't restart).
- **Prometheus format**: a plain-text metrics format (`songs_plays_total 42`) that monitoring systems scrape (read periodically).
- **Counter / Timer**: metric types. A counter only goes up (total plays). A timer records how long things take (request latency: count, sum, max).
- **502 Bad Gateway**: "a system I depend on (S3) failed." Different from 500 ("our own bug").
- **Actuator**: Spring Boot module that adds health/metrics endpoints for free.
- **Micrometer / Prometheus**: Micrometer = Java metrics library. Prometheus = a popular metrics format/server.
- **Smoke test**: a quick "does the basic flow work at all" check after deploying.
- **Uptime / downtime**: time the system is or isn't serving.

## 10. Scaling words (Phase 11)

- **Vertical scaling (scale up)**: a bigger machine. Simple, has a ceiling.
- **Horizontal scaling (scale out)**: more machines. Needs a load balancer and stateless servers.
- **Load balancer (ALB)**: a front door that spreads incoming requests across several servers and skips unhealthy ones.
- **Auto Scaling Group (ASG)**: AWS adds or removes EC2 instances automatically based on load.
- **CDN (CloudFront)**: copies of your files cached in data centers near users, giving faster playback and less load on S3.
- **Cache invalidation**: telling the CDN or cache "this copy is stale, fetch fresh."
- **Cache (Redis / ElastiCache)**: super-fast in-memory store for frequently read data (trending list).
- **Message queue (SQS)**: a to-do list between services. The API drops a "transcode song 42" message; a worker picks it up later. Makes slow work asynchronous.
- **Read replica**: a read-only copy of the DB to spread read traffic.
- **Throughput**: requests handled per second (RPS/QPS).
- **Bottleneck**: the part that maxes out first.
- **Single point of failure (SPOF)**: one component whose failure takes everything down. Our single EC2 instance is one, on purpose for now.
- **ECS / Fargate**: AWS's simpler container orchestrator. Fargate = run containers without managing EC2 instances.
