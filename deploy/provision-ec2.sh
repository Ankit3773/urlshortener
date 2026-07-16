#!/usr/bin/env bash
# Provision the URL Shortener on a fresh Ubuntu EC2 box.
# Assumes the fat JAR has already been copied to /tmp/urlshortener.jar.
# Safe to re-run.
set -euo pipefail

PUBLIC_IP="${1:-13.61.18.126}"
APP_DIR=/opt/urlshortener
ENV_DIR=/etc/urlshortener
ENV_FILE="$ENV_DIR/urlshortener.env"

echo "==> 1/9 swap (t3.micro has 1 GB RAM; 2 GB swap prevents OOM)"
if ! sudo swapon --show | grep -q /swapfile; then
  sudo fallocate -l 2G /swapfile
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile
  sudo swapon /swapfile
  grep -q '/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab >/dev/null
fi

echo "==> 2/9 packages (JRE, PostgreSQL, Redis, Nginx)"
export DEBIAN_FRONTEND=noninteractive
sudo apt-get update -y
# Our JAR is Java 17 bytecode; install 17 if available, else 21 (runs it fine).
sudo apt-get install -y openjdk-17-jre-headless \
  || sudo apt-get install -y openjdk-21-jre-headless \
  || sudo apt-get install -y default-jre-headless
sudo apt-get install -y postgresql redis-server nginx
java -version

echo "==> 3/9 service user + directories"
sudo useradd --system --no-create-home --shell /usr/sbin/nologin urlshortener 2>/dev/null || true
sudo mkdir -p "$APP_DIR" "$ENV_DIR"

echo "==> 4/9 place the JAR"
sudo mv /tmp/urlshortener.jar "$APP_DIR/urlshortener.jar"
sudo chown urlshortener:urlshortener "$APP_DIR/urlshortener.jar"

echo "==> 5/9 PostgreSQL role + database"
DB_PASS="$(openssl rand -hex 16)"
sudo -u postgres psql -v ON_ERROR_STOP=1 <<SQL
DO \$\$ BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='urlshortener') THEN
    CREATE ROLE urlshortener LOGIN PASSWORD '${DB_PASS}';
  ELSE
    ALTER ROLE urlshortener PASSWORD '${DB_PASS}';
  END IF;
END \$\$;
SQL
sudo -u postgres psql -tAc "SELECT 1 FROM pg_database WHERE datname='urlshortener'" | grep -q 1 \
  || sudo -u postgres createdb -O urlshortener urlshortener

echo "==> 6/9 environment file (secrets generated on the box, 0600)"
JWT_SECRET="$(openssl rand -base64 48)"
sudo tee "$ENV_FILE" >/dev/null <<ENV
SPRING_PROFILES_ACTIVE=prod
APP_BASE_URL=http://${PUBLIC_IP}
DB_USERNAME=urlshortener
DB_PASSWORD=${DB_PASS}
JWT_SECRET=${JWT_SECRET}
REDIS_HOST=localhost
REDIS_PORT=6379
ENV
sudo chown urlshortener:urlshortener "$ENV_FILE"
sudo chmod 600 "$ENV_FILE"

echo "==> 7/9 one-time schema bootstrap (ddl-auto=update), then frozen on validate"
set -a; source "$ENV_FILE"; set +a
sudo -u urlshortener env \
  SPRING_PROFILES_ACTIVE="$SPRING_PROFILES_ACTIVE" APP_BASE_URL="$APP_BASE_URL" \
  DB_USERNAME="$DB_USERNAME" DB_PASSWORD="$DB_PASSWORD" JWT_SECRET="$JWT_SECRET" \
  REDIS_HOST="$REDIS_HOST" REDIS_PORT="$REDIS_PORT" \
  java -jar "$APP_DIR/urlshortener.jar" --spring.jpa.hibernate.ddl-auto=update \
  > /tmp/bootstrap.log 2>&1 &
BOOT_PID=$!
echo "   bootstrap pid $BOOT_PID, waiting for tables..."
for i in $(seq 1 60); do
  if sudo -u postgres psql -d urlshortener -tAc "select to_regclass('public.urls')" 2>/dev/null | grep -q urls; then
    echo "   schema created."; break
  fi
  if ! kill -0 "$BOOT_PID" 2>/dev/null; then echo "   bootstrap exited early:"; tail -n 20 /tmp/bootstrap.log; exit 1; fi
  sleep 2
done
kill "$BOOT_PID" 2>/dev/null || true
wait "$BOOT_PID" 2>/dev/null || true

echo "==> 8/9 systemd service (prod profile = ddl-auto:validate)"
sudo tee /etc/systemd/system/urlshortener.service >/dev/null <<'UNIT'
[Unit]
Description=URL Shortener (Spring Boot)
After=network.target postgresql.service redis-server.service
Wants=postgresql.service redis-server.service

[Service]
Type=simple
User=urlshortener
Group=urlshortener
EnvironmentFile=/etc/urlshortener/urlshortener.env
ExecStart=/usr/bin/java -Xmx512m -jar /opt/urlshortener/urlshortener.jar
SuccessExitStatus=143
Restart=on-failure
RestartSec=5
NoNewPrivileges=true
ProtectSystem=full
ProtectHome=true
PrivateTmp=true

[Install]
WantedBy=multi-user.target
UNIT
sudo systemctl daemon-reload
sudo systemctl enable --now urlshortener

echo "==> 9/9 Nginx reverse proxy (:80 -> 127.0.0.1:8080)"
sudo tee /etc/nginx/sites-available/urlshortener >/dev/null <<'NGINX'
server {
    listen 80 default_server;
    listen [::]:80 default_server;
    server_name _;
    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host              $host;
        proxy_set_header X-Real-IP         $remote_addr;
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_http_version 1.1;
        proxy_read_timeout 30s;
    }
}
NGINX
sudo ln -sf /etc/nginx/sites-available/urlshortener /etc/nginx/sites-enabled/urlshortener
sudo rm -f /etc/nginx/sites-enabled/default
sudo nginx -t
sudo systemctl reload nginx

echo "==> waiting for app health..."
for i in $(seq 1 60); do
  code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8080/actuator/health || true)
  echo "   health attempt $i: $code"
  [ "$code" = "200" ] && break
  sleep 3
done
echo "==> local health via nginx:"
curl -s http://127.0.0.1/actuator/health || true
echo
echo "DONE. App should be reachable at http://${PUBLIC_IP}/"
