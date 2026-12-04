# Deployment on Ubuntu (24.04 LTS)

Two ways, choose ONE:
* **A. Docker Compose** – MySQL, the application and Nginx in containers (easiest to repeat and to move).
* **B. systemd** – Java 17 and MySQL installed on the server, the application as a service.

Parts C–G apply to both. Replace `epl.example.et` with your domain everywhere. The domain's DNS A record must
point to the server before the HTTPS certificate can be issued.

---

## 0. Server preparation (both ways)

```bash
sudo apt update && sudo apt -y upgrade
sudo timedatectl set-timezone Africa/Addis_Ababa          # server clock, cron times, log times
sudo apt -y install curl rsync unzip ufw
sudo ufw allow OpenSSH && sudo ufw allow 80/tcp && sudo ufw allow 443/tcp && sudo ufw enable
# MySQL (3306) and the application (8080) are NOT opened: only Nginx is reachable from outside.
git clone <your repository> /opt/epl-src     # or copy the project folder to the server
```

Time zone everywhere is **Africa/Addis_Ababa (UTC+3)**: server (`timedatectl`), JVM (`-Duser.timezone`, also set by
the application itself), MySQL (`default-time-zone = '+03:00'` in `deploy/mysql/epl-mysqld.cnf`), JDBC
(`connectionTimeZone=+03:00` in `DB_URL`) and the containers (`TZ`).

---

## A. Docker Compose

```bash
sudo apt -y install docker.io docker-compose-v2
cd /opt/epl-src
cp .env.example .env && chmod 600 .env
nano .env            # replace EVERY password; ADMIN_USERNAME / ADMIN_INITIAL_PASSWORD for the first admin
sed -i 's/DOMAIN/epl.example.et/g' deploy/nginx/epl-docker.conf

# 1. database + application (Flyway creates the tables on the first start, no demo data in prod)
sudo docker compose up -d --build mysql app
sudo docker compose logs -f app            # wait for "Started EplManagementApplication", Ctrl+C

# 2. first HTTPS certificate (Nginx is not running yet, certbot uses port 80 itself)
sudo docker compose run --rm -p 80:80 certbot certonly --standalone -d epl.example.et \
     --email it@example.et --agree-tos --no-eff-email

# 3. Nginx
sudo docker compose up -d nginx
curl -I https://epl.example.et/login        # 200, with Strict-Transport-Security and Content-Security-Policy
```

Certificate renewal (twice a day, renews when < 30 days left), `sudo crontab -e`:
```
0 3,15 * * * cd /opt/epl-src && docker compose run --rm certbot renew --webroot -w /var/www/certbot --quiet && docker compose exec nginx nginx -s reload
```

What the compose file does:
* `mysql` (8.4, volume `mysql-data`, NOT published to the outside). `deploy/docker/mysql-init.sh` creates
  `epl_migrator`, `epl_app`, `epl_backup` on the first start (empty volume).
* `app`: image from the multi-stage `Dockerfile` (Maven build → Java 17 JRE, user `epl` uid 10001, not root),
  profile `prod`, uploads in volume `uploads`, logs in volume `app-logs`, container health check on
  `/actuator/health`, `restart: unless-stopped`.
* `nginx`: ports 80/443, `deploy/nginx/epl-docker.conf`, certificates from `/etc/letsencrypt`.

Useful: `docker compose ps`, `docker compose logs app --since 1h`, `docker compose exec mysql mysql -uroot -p`.

---

## B. systemd (without Docker)

### B1. Java and MySQL
```bash
sudo apt -y install openjdk-17-jre-headless mysql-server
sudo cp /opt/epl-src/deploy/mysql/epl-mysqld.cnf /etc/mysql/mysql.conf.d/epl.cnf
sudo systemctl restart mysql
sudo mysql_secure_installation          # root password, remove anonymous users and the test database
```

### B2. Database and users
```bash
cd /opt/epl-src
sudo mysql -e "SET @app_pw='<app password>', @migrator_pw='<migrator password>', @backup_pw='<backup password>'; SOURCE db/create_database.sql;"
```
Creates the database `epl_management` (utf8mb4) and three users:

| User | Rights | Used by |
|---|---|---|
| `epl_migrator` | everything on `epl_management` + GRANT | Flyway at start-up (`FLYWAY_USER`) |
| `epl_app` | SELECT + INSERT, UPDATE / DELETE only where needed (finance tables insert-only) | the application (`DB_USERNAME`) |
| `epl_backup` | read-only + LOCK TABLES | `epl-backup.sh` |

The tables do not exist yet: Flyway creates them at the first start and then gives `epl_app` its rights
(`db/migration/afterMigrateApplied.sql`). Check later with `sudo mysql epl_management < db/verify_grants.sql`.

### B3. Application user, folders, environment file
```bash
sudo useradd --system --home-dir /opt/epl --shell /usr/sbin/nologin epl
sudo mkdir -p /opt/epl /var/lib/epl/uploads /var/log/epl /etc/epl
sudo chown -R epl:epl /var/lib/epl /var/log/epl
sudo cp /opt/epl-src/.env.example /etc/epl/epl.env
sudo nano /etc/epl/epl.env       # DB_PASSWORD, FLYWAY_USER=epl_migrator, FLYWAY_PASSWORD, ADMIN_*, EPL_UPLOAD_DIR=/var/lib/epl/uploads, LOG_DIR=/var/log/epl
sudo chown root:epl /etc/epl/epl.env && sudo chmod 640 /etc/epl/epl.env
```

### B4. Build and install the jar
```bash
cd /opt/epl-src
./mvnw -B clean verify                     # on a machine with Docker; or "-DskipTests package" on the server
sudo cp target/epl-management.jar /opt/epl/epl-management.jar
sudo cp -r deploy docs /opt/epl/ && sudo chown -R root:root /opt/epl && sudo chmod 755 /opt/epl/deploy/backup/*.sh
sudo cp deploy/systemd/epl.service /etc/systemd/system/epl.service
sudo systemctl daemon-reload && sudo systemctl enable --now epl
journalctl -u epl -f                        # wait for "Started EplManagementApplication"
curl -s http://127.0.0.1:8080/actuator/health     # {"groups":[...],"status":"UP"}
```
The service restarts the application automatically after a crash (`Restart=on-failure`), runs as `epl` and can
only write `/var/lib/epl` and `/var/log/epl`.

---

## C. Nginx and HTTPS (systemd way; Docker: see A)

```bash
sudo apt -y install nginx certbot
sudo mkdir -p /var/www/certbot
# 1. HTTP only, for the certificate check
sudo cp /opt/epl-src/deploy/nginx/epl-bootstrap-http.conf /etc/nginx/sites-available/epl.conf
sudo sed -i 's/DOMAIN/epl.example.et/g' /etc/nginx/sites-available/epl.conf
sudo ln -sf /etc/nginx/sites-available/epl.conf /etc/nginx/sites-enabled/epl.conf && sudo rm -f /etc/nginx/sites-enabled/default
sudo nginx -t && sudo systemctl reload nginx
sudo certbot certonly --webroot -w /var/www/certbot -d epl.example.et --email it@example.et --agree-tos --no-eff-email \
     --deploy-hook "systemctl reload nginx"
# 2. the real configuration
sudo cp /opt/epl-src/deploy/nginx/epl.conf /etc/nginx/sites-available/epl.conf
sudo sed -i 's/DOMAIN/epl.example.et/g' /etc/nginx/sites-available/epl.conf
sudo nginx -t && sudo systemctl reload nginx
```
`deploy/nginx/epl.conf`: HTTP → HTTPS redirect (except the certbot check), TLS 1.2/1.3, WebSocket upgrade for `/ws`
(live auctions), `client_max_body_size 8m` (uploads), gzip, 7-day cache headers for `/css /js /images /fonts`,
only `/actuator/health` reachable. Renewal runs automatically (`certbot.timer`), the deploy hook reloads Nginx.

The application trusts the `X-Forwarded-*` headers of Nginx (`server.forward-headers-strategy=native`), so the
audit log shows the real client IP and redirects use https.

---

## D. First login and going live

1. Open `https://epl.example.et/login`, log in as `ADMIN_USERNAME` with `ADMIN_INITIAL_PASSWORD`.
   The system asks for a new password at once (at least 8 characters with letters and numbers).
2. **Remove `ADMIN_INITIAL_PASSWORD`** from `.env` / `/etc/epl/epl.env` (the admin exists now; it is never created twice).
3. Admin → System Settings: league name, logo, season dates, contact. Admin → Clubs, Stadiums, Users (directors,
   government users). Directors then create their managers and register their players.
4. Run the acceptance test: `docs/UAT_CHECKLIST.md`.
5. Install the backups (part E) and test a restore once by hand.

### Moving an EXISTING database (built with the old schema.sql + migration_v2…v9)
Nothing to convert: on the first start Flyway sees tables without a history table and records a **baseline at
version 9** (`spring.flyway.baseline-on-migrate=true`); V1–V9 are NOT run again. Afterwards only new files
(V10, V11 …) run. The demo users of the old database are still there: deactivate them (Admin → Users) or start
with an empty database.

---

## E. Backups

```bash
sudo cp /opt/epl/deploy/backup/epl-backup.env.example /etc/epl/backup.env && sudo chmod 600 /etc/epl/backup.env
sudo nano /etc/epl/backup.env            # SECOND_LOCATION (other disk or other server), ALERT_EMAIL
sudo tee /etc/epl/backup.my.cnf >/dev/null <<'CNF'
[client]
user=epl_backup
password=<backup password>
CNF
sudo tee /etc/epl/root.my.cnf >/dev/null <<'CNF'
[client]
user=root
password=<root password>
CNF
sudo chmod 600 /etc/epl/*.my.cnf
sudo cp /opt/epl/deploy/backup/epl-cron /etc/cron.d/epl
sudo cp /opt/epl/deploy/backup/epl-logrotate /etc/logrotate.d/epl
sudo /opt/epl/deploy/backup/epl-backup.sh && sudo /opt/epl/deploy/backup/epl-restore-test.sh     # test now
```
Docker way: in `backup.env` use the `docker exec` lines for `MYSQL_DUMP_CMD` / `MYSQL_ROOT_CMD` and
`UPLOAD_DIR=/var/lib/docker/volumes/epl_uploads/_data`.

| What | When | Kept |
|---|---|---|
| `epl-backup.sh`: `mysqldump --single-transaction` (gzip) + uploads (tar.gz) + SHA-256 checksums | daily 02:30 | 14 daily + 8 weekly (Sunday), mirrored to `SECOND_LOCATION` |
| `epl-restore-test.sh`: loads the newest backup into a temporary database, compares tables and Flyway version with the live one | 1st of every month 04:00 | – |
| `epl-healthcheck.sh`: `/actuator/health` must say UP; e-mail on failure; restarts the service after 3 failures | every 5 minutes | – |

Logs: `/var/log/epl/backup.log` (logrotate: monthly, 12), syslog tag `epl-health`
(`journalctl -t epl-health`), application `/var/log/epl/epl.log` (rolled by the application: daily, 30 days, max 1 GB).

**Point-in-time:** MySQL keeps binary logs for 7 days (`binlog_expire_logs_seconds`), so changes after the last
nightly dump can be replayed with `mysqlbinlog` if needed.

## F. Restore

```bash
ls -lt /var/backups/epl/daily | head
sudo CONFIG=/etc/epl/backup.env /opt/epl/deploy/backup/epl-restore.sh \
     /var/backups/epl/daily/epl-db-2026-12-03_0230.sql.gz /var/backups/epl/daily/epl-uploads-2026-12-03_0230.tar.gz
```
The script checks the checksums, asks for `YES`, stops the service, replaces the database and the uploads (the old
upload folder is kept as `uploads.before-restore-<time>`) and starts the service again. Docker: stop the app first
(`docker compose stop app`), restore, `docker compose start app`. Afterwards: log in, check the latest audit log
rows, `/actuator/health`.

## G. Updating to a new version

```bash
sudo /opt/epl/deploy/backup/epl-backup.sh                 # always a fresh backup first
cd /opt/epl-src && git pull
# Docker
sudo docker compose up -d --build app
# systemd
./mvnw -B -DskipTests package && sudo cp target/epl-management.jar /opt/epl/ && sudo systemctl restart epl
```
New database changes come as new Flyway files (`V10__…sql`); they run automatically at start-up with the
migration user. Never change a file that was already applied (Flyway stops the start with a checksum error).

## H. Where things are

| | Docker | systemd |
|---|---|---|
| Application log | `docker compose logs app`, volume `app-logs` | `/var/log/epl/epl.log`, `journalctl -u epl` |
| Uploads | volume `epl_uploads` | `/var/lib/epl/uploads` |
| Database | volume `epl_mysql-data` | `/var/lib/mysql` |
| Settings / secrets | `/opt/epl-src/.env` | `/etc/epl/epl.env`, `/etc/epl/backup.env` |
| Nginx | `deploy/nginx/epl-docker.conf` | `/etc/nginx/sites-available/epl.conf` |
| Backups | `/var/backups/epl` + `SECOND_LOCATION` | same |
