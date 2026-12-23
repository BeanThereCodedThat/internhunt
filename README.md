# InternHunt

An internship and job aggregator that collects listings from several sources, removes duplicates, tracks applications and scores how well your skills match each role.

**Live demo:** https://internhunt.duckdns.org

![List view](docs/list.png)
![Deadlines view](docs/deadlines.png)

## Features

- **Aggregation:** scheduled scrapers, with duplicate postings merged across sources
- **Skill matching:** keyword-based scoring from a skill catalog with aliases, with no external AI API
- **Deadlines:** listings grouped by how soon they close, with reminders
- **Application tracker** and saved-search alerts
- **Accounts:** JWT login, BCrypt password hashing, ownership checks, rate limiting
- **Resume text encrypted at rest** (AES-256-GCM)
- **Admin mode:** scam-report review, user list, job moderation

## Stack

Java 21, Spring Boot 3.3, PostgreSQL 18, Flyway, React 18, Vite, Nginx, Caddy, Docker Compose, AWS EC2

## Architecture

```mermaid
flowchart LR
    U[Browser] -->|HTTPS| C[Caddy]
    C --> N[Nginx + React]
    N -->|/api| B[Spring Boot]
    B --> P[(PostgreSQL)]
    B --> S[Job sources]
```

Everything runs on a single EC2 instance with Docker Compose. Only Caddy is open to the internet for web traffic, and it manages the TLS certificate. The database is backed up nightly.

## Sources

Unstop, Internshala, Hacker News, company career pages, engineering blog feeds, RemoteOK, Arbeitnow and We Work Remotely. Reddit needs API credentials.

LinkedIn, Naukri, Indeed and Wellfound scrapers exist, but these sites often block automated requests.

## Run with Docker

Create a `.env` file next to `docker-compose.yml`:

```
DB_PASSWORD=choose-a-password
JWT_SECRET=a-long-random-string-of-at-least-32-characters
RESUME_ENCRYPTION_KEY=output-of-openssl-rand-base64-32
```

Then:

```bash
docker compose up -d --build
```

Open http://localhost. The first account registered becomes the admin.

For a public server, also set `SITE_DOMAIN`, `FRONTEND_URL` and `CORS_ORIGINS` in `.env`.

## Local development

With PostgreSQL running and a database named `internhunt`, set `DB_URL` and `DB_PASSWORD`, then:

```bash
mvn spring-boot:run
cd internhunt-frontend && npm install && npm run dev
```

## Tests

```bash
mvn clean test
```

The `*IT` integration tests are not part of this command.

## Limitations

- Email and SMS are logged to the console unless a provider is configured.
- Rate limiting is held in memory, so it works for one backend instance only.
- There is no tool to rotate the resume encryption key.
