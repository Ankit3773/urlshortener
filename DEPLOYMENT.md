# Deployment runbook — AWS EC2

Single-box deployment: the Spring Boot fat JAR, PostgreSQL, and Redis all run on one
EC2 instance. Nginx terminates TLS and reverse-proxies to the app on `127.0.0.1:8080`.
The app is managed by systemd. TLS certificates come from Let's Encrypt (certbot).

```
Internet ──► Nginx (:80/:443, TLS) ──► Spring Boot (127.0.0.1:8080) ──► Postgres + Redis (localhost)
```

This guide uses Ubuntu 22.04 LTS and the domain `short.example.com` — substitute your own.

---

## 0. Prerequisites

- An EC2 instance (t3.small is plenty), Ubuntu 22.04, with a key pair.
- A DNS **A record** for `short.example.com` pointing at the instance's public IP.
- Security group inbound rules: **22** (SSH, your IP only), **80**, **443**.
  Do *not* open 5432/6379/8080 — Postgres, Redis, and the app stay on localhost.

## 1. Install the runtime dependencies

```bash
sudo apt update
sudo apt install -y openjdk-17-jre-headless postgresql redis-server nginx
# certbot for HTTPS
sudo apt install -y certbot python3-certbot-nginx
java -version    # confirm 17
```

Postgres and Redis start on boot by default; confirm:

```bash
systemctl status postgresql --no-pager
redis-cli ping   # -> PONG
```

## 2. Create the database and DB user

```bash
sudo -u postgres psql <<'SQL'
CREATE USER urlshortener WITH PASSWORD 'strong-db-password-here';
CREATE DATABASE urlshortener OWNER urlshortener;
SQL
```

(Redis needs no setup for our use; it listens on `127.0.0.1:6379` by default. For extra
safety you can set `requirepass` in `/etc/redis/redis.conf` and add `REDIS_PASSWORD` —
but on a locked-down single box, localhost-only is acceptable.)

## 3. Create the service user and directories

```bash
sudo useradd --system --no-create-home --shell /usr/sbin/nologin urlshortener
sudo mkdir -p /opt/urlshortener /etc/urlshortener
```

## 4. Build the JAR and copy it up

On your **laptop** (or a CI runner):

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)   # macOS
mvn clean package                                  # produces target/urlshortener-0.0.1-SNAPSHOT.jar
scp target/urlshortener-0.0.1-SNAPSHOT.jar ubuntu@<EC2_IP>:/tmp/urlshortener.jar
```

On the **server**:

```bash
sudo mv /tmp/urlshortener.jar /opt/urlshortener/urlshortener.jar
sudo chown urlshortener:urlshortener /opt/urlshortener/urlshortener.jar
```

## 5. Configuration / secrets

```bash
sudo cp deploy/urlshortener.env.example /etc/urlshortener/urlshortener.env
sudo nano /etc/urlshortener/urlshortener.env     # fill in real values
# generate a strong JWT secret:  openssl rand -base64 48
sudo chown urlshortener:urlshortener /etc/urlshortener/urlshortener.env
sudo chmod 600 /etc/urlshortener/urlshortener.env
```

Set at least: `APP_BASE_URL=https://short.example.com`, `DB_PASSWORD`, `JWT_SECRET`.
`SPRING_PROFILES_ACTIVE=prod` is already in the template.

## 6. Create the schema (one time)

The `prod` profile runs Hibernate with `ddl-auto: validate`, which will **not** create
tables — it only checks they exist. So create the schema once on first deploy by booting
the app a single time with `update`, then stop it:

```bash
sudo -u urlshortener env $(grep -v '^#' /etc/urlshortener/urlshortener.env | xargs) \
  SPRING_JPA_HIBERNATE_DDL_AUTO=update \
  java -jar /opt/urlshortener/urlshortener.jar
# wait for "Started UrlShortenerApplication", then Ctrl-C
```

Verify the tables exist:

```bash
psql "postgresql://urlshortener:<password>@localhost/urlshortener" -c '\dt'
# expect: users, urls, click_events
```

> In a larger project this step would be a Flyway/Liquibase migration instead of a
> one-off `update`. For this project's scope, a one-time bootstrap + frozen `validate`
> schema is the deliberate, simpler choice.

## 7. Install and start the systemd service

```bash
sudo cp deploy/urlshortener.service /etc/systemd/system/urlshortener.service
sudo systemctl daemon-reload
sudo systemctl enable --now urlshortener
sudo systemctl status urlshortener --no-pager
sudo journalctl -u urlshortener -f          # tail logs; look for "Started ... in N seconds"
```

Smoke test locally on the box (still plain HTTP, app port):

```bash
curl -s localhost:8080/actuator/health      # {"status":"UP"}
```

## 8. Nginx reverse proxy

```bash
sudo cp deploy/nginx-urlshortener.conf /etc/nginx/sites-available/urlshortener
# edit server_name to your domain
sudo ln -s /etc/nginx/sites-available/urlshortener /etc/nginx/sites-enabled/
sudo rm -f /etc/nginx/sites-enabled/default      # optional: drop the welcome page
sudo nginx -t && sudo systemctl reload nginx
curl -s http://short.example.com/actuator/health # now via Nginx on port 80
```

## 9. HTTPS with Let's Encrypt

```bash
sudo certbot --nginx -d short.example.com
# choose "redirect HTTP -> HTTPS" when prompted
```

Certbot edits the Nginx config in place (adds the `:443 ssl` block and an HTTP→HTTPS
redirect) and installs a renewal timer. Verify renewal works:

```bash
sudo certbot renew --dry-run
curl -s https://short.example.com/actuator/health
```

## 10. Final end-to-end check

```bash
curl -s -X POST https://short.example.com/api/auth/register \
  -H 'Content-Type: application/json' -d '{"username":"alice","password":"password123"}'
TOKEN=$(curl -s -X POST https://short.example.com/api/auth/login \
  -H 'Content-Type: application/json' -d '{"username":"alice","password":"password123"}' \
  | sed 's/.*"token":"\([^"]*\)".*/\1/')
curl -s -X POST https://short.example.com/api/urls \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"originalUrl":"https://spring.io"}'
# follow the returned short URL — expect a 302 to https://spring.io
```

---

## Updating to a new version

```bash
scp target/urlshortener-0.0.1-SNAPSHOT.jar ubuntu@<EC2_IP>:/tmp/urlshortener.jar
sudo mv /tmp/urlshortener.jar /opt/urlshortener/urlshortener.jar
sudo chown urlshortener:urlshortener /opt/urlshortener/urlshortener.jar
sudo systemctl restart urlshortener
sudo journalctl -u urlshortener -n 50 --no-pager
```

(If a release changes the schema, run the migration/`update` step **before** restarting,
because `validate` will refuse to start against a mismatched schema — by design.)

## Operations cheat sheet

| Task                     | Command                                              |
|--------------------------|------------------------------------------------------|
| App status               | `sudo systemctl status urlshortener`                 |
| Tail app logs            | `sudo journalctl -u urlshortener -f`                 |
| Restart app              | `sudo systemctl restart urlshortener`                |
| Health                   | `curl -s https://short.example.com/actuator/health`  |
| Inspect Redis keys       | `redis-cli keys '*'` (dev only — use `SCAN` at scale) |
| Postgres shell           | `psql postgresql://urlshortener@localhost/urlshortener` |
| Renew TLS (manual)       | `sudo certbot renew`                                 |

## Failure modes (and what the app does)

- **Redis down** → redirects still work (cache falls back to Postgres, in <1s thanks to
  the low `REDIS_TIMEOUT`), rate limiting fails open, click counting is skipped — no
  `500`s, no lost historical counts. Health reports `DOWN` so you know, and recovers
  automatically within a second or two of Redis coming back.
- **Postgres down** → the app cannot serve real data; health reports `DOWN`. Fix the DB.
- **App crash** → systemd restarts it (`Restart=on-failure`, 5s backoff).
- **Bad/missing `JWT_SECRET` or `DB_PASSWORD` in prod** → the app refuses to start (no
  silent fallback). Check `journalctl`.
