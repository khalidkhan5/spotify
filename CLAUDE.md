# Mini Spotify Clone: learning project

Backend-only Spotify clone to learn system design + DevOps hands-on. Java 21 / Spring Boot 4.2 / Maven / Docker / AWS (EC2, RDS **MySQL**, S3, later ECR). Testing via Swagger UI only.

- **Order: code first, AWS last.** Write the whole app (Phases 1–8), then set up AWS and deploy (Phase 9). The user chose this.
- **No local runs or installs**: no Docker Desktop, no AWS CLI, no local DB, never start the app locally. Only `mvn compile` on the laptop to check code builds. On the server (Phase 9): git pull + docker build (Maven runs inside the build) + docker run. AWS commands go via the console or CloudShell.
- **Budget is not a constraint**: don't add free-tier caveats or cost warnings. Still prefer the simplest service.
- The user knows Java + databases well but is **new to DevOps**: explain every DevOps term simply and add new terms to `docs/GLOSSARY.md`.
- Progress lives in `docs/PHASES.md` (status table: 💻 = code written, ✅ = tested on AWS). At the end of each phase: tick it there, update README "Current status" + "Learning log".
- Design source of truth: `docs/REQUIREMENTS.md`.
- Schema: Flyway owns it (`src/main/resources/db/migration`), never edit an applied V-file. Hibernate `ddl-auto: validate`, so enum columns need `@JdbcTypeCode(SqlTypes.VARCHAR)` (MySQL would otherwise expect ENUM types).
