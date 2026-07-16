# URL Shortener REST API

[![CI](https://github.com/Ankit3773/urlshortener/actions/workflows/ci.yml/badge.svg)](https://github.com/Ankit3773/urlshortener/actions/workflows/ci.yml)
![Java 17](https://img.shields.io/badge/Java-17-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.5-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-source%20of%20truth-blue)
![Redis](https://img.shields.io/badge/Redis-cache%20%7C%20rate%20limit%20%7C%20analytics-red)

A production-style URL shortener built with Spring Boot and PostgreSQL, using **Redis**
in three focused, classic roles: a read-through **cache**, a **rate limiter**, and a
write-behind **click counter**. JWT-secured, deployable to a single EC2 box behind Nginx.

> Built as a depth-over-breadth learning project: every design choice is deliberate and
> defensible.

![URL Shortener — demo frontend with live Postgres/Redis health pills](docs/screenshot.png)

> The frontend is a single static file (vanilla HTML/CSS/JS, no framework, no build step)
> served by Spring Boot itself. The API is the product; this page is a thin viewer for it.
> The header pills poll `/actuator/health` live — stop Redis and the dot goes red while
> redirects keep working from Postgres.

---

## What it does

- Register / log in (JWT, stateless).
- Authenticated users create short codes for long URLs (`POST /api/urls`).
- Anyone follows a short link (`GET /{shortCode}` → `302` to the original).
- Owners see per-URL analytics (total clicks + recent clicks) and can delete links.
- Per-user creation rate limiting, and click counting that survives a Redis outage.

## Tech stack

| Concern              | Choice                                                        |
|----------------------|--------------------------------------------------------------|
| Language / runtime   | Java 17                                                       |
| Framework            | Spring Boot 3.3.5 (Web, Data JPA, Security, Validation, Actuator) |
| Source of truth      | PostgreSQL                                                    |
| Cache / counters     | Redis (Spring Data Redis / Lettuce)                          |
| Auth                 | JWT (jjwt 0.12.6, HS256) + BCrypt                            |
| Build                | Maven                                                         |
| Deploy               | AWS EC2 + Nginx + systemd + Let's Encrypt (see [DEPLOYMENT.md](DEPLOYMENT.md)) |

## The three Redis roles

1. **Cache-aside for redirects** — `shortCode → originalUrl` is cached (`@Cacheable`,
   1h TTL). On a delete, the entry is evicted (`@CacheEvict`). If Redis is down, reads
   fall back to Postgres instead of failing (a `CacheErrorHandler` swallows cache errors).
2. **Rate limiting URL creation** — a fixed-window counter per user (`INCR` + `EXPIRE`,
   default 10/hour). Over the limit → `429` with a `Retry-After` header. Fails **open**
   if Redis is unavailable (availability > strict limiting).
3. **Write-behind click counter** — each redirect does an async `INCR clicks:<code>`
   (a delta) plus an audit row insert. A scheduled job folds the deltas into
   `urls.click_count` in Postgres (`GETDEL` + a single `UPDATE`). Stats read
   `Postgres count + live Redis delta`, so the number is always current and a Redis
   crash loses at most one flush interval of clicks — never the historical total.

## Architecture

```
                 ┌────────────────────────── Spring Boot app ──────────────────────────┐
 client ──HTTP──►│  SecurityFilterChain (JWT)  →  Controllers  →  Services             │
                 │                                                  │      │      │     │
                 │                              cache-aside ────────┘      │      │     │
                 │                              rate limit  ───────────────┘      │     │
                 │                              click delta ──────────────────────┘     │
                 └──────────────┬───────────────────────────────────┬─────────────────┘
                                │ source of truth                    │ cache / counters
                          ┌─────▼─────┐                        ┌─────▼─────┐
                          │ PostgreSQL│◄───── @Scheduled ──────│   Redis   │
                          │           │   write-behind flush   │           │
                          └───────────┘                        └───────────┘
```

Data model (3 entities, intentionally unidirectional `@ManyToOne` only — no mapped
collections, so we never load all of a user's URLs or a URL's clicks into memory):

```
User 1───* Url 1───* ClickEvent
```

## API

| Method & path                    | Auth        | Description                                  |
|----------------------------------|-------------|----------------------------------------------|
| `POST /api/auth/register`        | public      | Create an account. `201`.                    |
| `POST /api/auth/login`           | public      | Get a JWT: `{ "token": "..." }`.             |
| `GET  /api/me`                   | Bearer      | Echo the authenticated username.             |
| `POST /api/urls`                 | Bearer      | Create a short URL. `201` → `UrlResponse`.   |
| `GET  /{shortCode}`              | public      | `302` redirect to the original URL.          |
| `GET  /api/urls/{shortCode}/stats` | Bearer (owner) | Total + recent clicks.                  |
| `DELETE /api/urls/{shortCode}`   | Bearer (owner) | Delete a link (+ evict cache). `204`.    |
| `GET  /actuator/health`          | public      | Liveness/readiness (Postgres + Redis).       |

Errors use RFC 7807 `application/problem+json` (e.g. `409` duplicate user, `401` bad
credentials, `403` not owner, `404` unknown code, `429` rate limited, `400` validation).

## Run locally

Prerequisites: **JDK 17**, **PostgreSQL**, **Redis** running locally.

```bash
# 1. Create the database (one time)
createdb urlshortener

# 2. Make sure Redis is up
redis-cli ping        # -> PONG

# 3. Run (defaults connect to localhost PG + Redis; see application.yml)
export JAVA_HOME=$(/usr/libexec/java_home -v 17)   # macOS: pin Java 17 for Maven
mvn spring-boot:run
```

Quick smoke test:

```bash
# register + login
curl -s -X POST localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' -d '{"username":"alice","password":"password123"}'
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' -d '{"username":"alice","password":"password123"}' \
  | sed 's/.*"token":"\([^"]*\)".*/\1/')

# create a short URL
curl -s -X POST localhost:8080/api/urls \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"originalUrl":"https://spring.io/projects/spring-boot"}'

# follow it (note the 302 + Location), then read stats
curl -i localhost:8080/<shortCode>
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/api/urls/<shortCode>/stats
```

## Configuration

All knobs are environment variables with local-friendly defaults (see
[`application.yml`](src/main/resources/application.yml)):

| Variable             | Default                 | Meaning                                |
|----------------------|-------------------------|----------------------------------------|
| `DB_USERNAME` / `DB_PASSWORD` | `ankitkumar` / *(empty)* | Postgres credentials          |
| `REDIS_HOST` / `REDIS_PORT`   | `localhost` / `6379`     | Redis location                |
| `REDIS_TIMEOUT`      | `500ms`                 | Redis command timeout — low so a Redis outage fails over to Postgres in <1s instead of stalling on Lettuce's 60s default |
| `APP_BASE_URL`       | `http://localhost:8080` | Origin used to build short URLs        |
| `URL_CACHE_TTL`      | `1h`                    | Redirect cache TTL                     |
| `RATE_LIMIT_MAX` / `RATE_LIMIT_WINDOW` | `10` / `1h`   | Creation quota per user      |
| `ANALYTICS_FLUSH_MS` | `10000`                 | Write-behind flush interval            |
| `JWT_SECRET`         | dev key (override!)     | HS256 key, ≥ 32 bytes                   |
| `JWT_EXPIRATION_MS`  | `86400000` (24h)        | Token lifetime                         |

The `prod` profile ([`application-prod.yml`](src/main/resources/application-prod.yml))
switches `ddl-auto` to `validate`, silences SQL logging, and **requires** `DB_PASSWORD`
and `JWT_SECRET` (no fallbacks).

## Tests

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn test
```

- `RepositoryIntegrationTest` — JPA slice against **real Postgres** (`Replace.NONE`),
  proving the entity mappings (reserved `users` table, FKs, timestamps).
- `UrlShortenerFlowTest` — boots the whole app on a random port and drives it over HTTP:
  auth + protected access, create → redirect (302) → stats, and owner-only delete that
  **cascades to click events** and evicts the cache.

> Both suites talk to a **real local Postgres and Redis** by design — we test against the
> infrastructure we ship on, not in-memory fakes.

## Deployment

See [`DEPLOYMENT.md`](DEPLOYMENT.md) for the full EC2 runbook (Nginx reverse proxy,
systemd service, Let's Encrypt HTTPS). Artifacts live in [`deploy/`](deploy/).
