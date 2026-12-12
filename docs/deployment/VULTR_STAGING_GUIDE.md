# Deploy Finance Manager staging trên Vultr — hướng dẫn từ đầu

**Dữ liệu reviewer/demo (cập nhật 12/12/2026):** dùng [Demo seed container](DEMO_SEED.md) sau khi backend chạy Flyway và readiness UP. VPS cần Python 3 để chạy helper `manage.py`; thư viện seed nằm trong container. Credentials lấy từ `/srv/dong/.env`; job độc lập, không chạy tự động cùng backend deploy. Không dùng các Python seed/reset cũ và không seed production.

Đối chiếu source và tài liệu ngày **06/12/2026**. Đây là hướng dẫn thực hiện; chưa SSH, sửa cấu hình hoặc deploy lên server trong lần biên soạn này.

**Server đã chạy backend/AI:** dùng mục **19** để bổ sung Web Admin và cập nhật báo cáo tài chính; giữ nguyên `.env`, JWT, volume và tên Compose project đang chạy. Hoàn tất bootstrap Web Admin trước khi merge bản tích hợp vào `develop`, vì push `develop` sẽ kích hoạt CD.

Đọc và làm theo thứ tự trong file này. Các tài liệu deployment cũ được giữ làm nguồn tham khảo; bảng cuối file giải thích những khác biệt đã được giải quyết.

## 1. Cấu hình đích và phạm vi

| Mục | Giá trị sử dụng |
| --- | --- |
| Server đã ghi trong tài liệu dự án | `139.180.156.175` |
| Hệ điều hành dự kiến | Ubuntu 24.04 LTS, amd64 |
| Repository / nhánh | `zaabinh/finance-manager-android` / `develop` |
| API staging | `https://api-staging-dongfinance.zaabinh.id.vn` |
| Web Admin staging (địa chỉ đề xuất) | `https://admin-staging-dongfinance.zaabinh.id.vn` |
| Source đã clone bằng user `deploy` | `~/finance-manager-android` = `/home/deploy/finance-manager-android` |
| Stack Finance | `/srv/dong`, Compose project `dong-staging` cho cài mới |
| File môi trường / Compose | `/srv/dong/.env`, `/srv/dong/compose.yaml` |
| Backend image local / registry | `finance-manager-backend:<SHA>` / `ghcr.io/zaabinh/finance-manager-backend:<SHA>` |
| AI image local / registry | `finance-manager-ai-service:<SHA>` / `ghcr.io/zaabinh/finance-manager-ai-service:<SHA>` |
| Admin image local / registry | `finance-manager-web-admin:<SHA>` / `ghcr.io/zaabinh/finance-manager-web-admin:<SHA>` |
| PostgreSQL / Redis | Container và volume riêng của Finance, không publish port |
| User CI → VPS | `deploy`, chỉ sudo được script deploy đã cài |
| Quản trị cài đặt | Vultr Console `root` hoặc tài khoản quản trị riêng có sudo |
| Ứng dụng đang chia sẻ host | URL Shortener, domain `urlshortener.zaabinh.id.vn`, loopback `127.0.0.1:8080` theo tài liệu cũ |

Kiểm tra lại IP/OS trong Vultr trước khi thao tác. IP và tên user là dữ liệu từ repo, chưa được xác minh live hôm nay. Không cần cung cấp private key, DB password, Resend key hoặc LLM key vào chat.

Nếu đã clone repo trong `~`, **giữ nguyên checkout đó, không clone lại hoặc chuyển repo vào `/srv/dong`**.
Hướng dẫn dưới đây giả định bạn clone khi đăng nhập `deploy`, nên source là `/home/deploy/finance-manager-android`.
Chạy `whoami` và `realpath ~/finance-manager-android` trong đúng phiên đã clone để xác nhận.
Nếu clone bằng user khác, thay `source_user`/`source_dir` ở bước 8 bằng user và đường dẫn tuyệt đối thực tế;
`~` của root là `/root`, khác `~` của deploy. Cấu hình runtime và secrets vẫn ở `/srv/dong`.

Luồng được chọn để khớp **workflow/script đang có**, đồng thời giữ Nginx của server dùng chung:

```mermaid
flowchart LR
  A[Android / Postman] --> CF[Cloudflare HTTPS]
  CF --> N[Nginx host :443]
  N -->|Finance| C[Caddy nội bộ 127.0.0.1:18080]
  C --> B[backend:8080]
  B --> P[(PostgreSQL)]
  B --> R[(Redis)]
  B --> AI[ai-service:8000]
  N -->|Admin| W[Web Admin 127.0.0.1:18081]
  W -->|same-origin /api| B
  N -->|Shortener giữ nguyên| S[127.0.0.1:8080]
```

Nginx là dịch vụ duy nhất giữ port public 80/443. Caddy chạy HTTP **nội bộ**, không xin certificate, không chiếm 80/443 của host. Caddy có mặt vì `deploy/staging/deploy.sh` kiểm tra readiness bằng `exec caddy wget http://backend:8080/...`. Mô hình kết hợp này là cấu hình đề xuất của hướng dẫn, chưa phải mô tả trạng thái live.

Hướng dẫn này dựng **backend + ai-service + Web Admin**. AI dùng mock provider để kiểm tra kết nối trước,
sau đó cấu hình provider thật ở bước 13; notification producers vẫn tắt. Workflow build ba image cùng SHA,
deploy AI, backend rồi Web Admin. Báo cáo tài chính nằm trong backend/Android, không có service riêng.
Android/Postman chỉ gọi backend; AI không có public domain/port riêng. Web Admin proxy `/api` cùng origin
về backend nên không cần bật CORS hay thay đổi cơ chế refresh token JSON của Android.

## 2. Chuẩn bị và bảo toàn server đang có

Chuẩn bị sẵn: quyền Vultr Console, DNS Cloudflare, GitHub repo/Actions/GHCR, tài khoản Resend và sender đã xác minh. Trên Windows cần OpenSSH; build APK cần Android SDK/JDK của dự án.

**Không reinstall VPS để “làm lại hướng dẫn”.** Reinstall xóa dữ liệu/cấu hình của ứng dụng khác. Nếu muốn cài lại OS thật, phải có backup/restore được kiểm chứng và một quyết định bảo trì riêng.

**Vultr Console — root**, kiểm tra trước:

```bash
whoami
cat /etc/os-release
uname -m
free -h
df -h
ss -lntp
systemctl status nginx --no-pager
docker ps --format 'table {{.Names}}\t{{.Ports}}\t{{.Status}}'
docker compose ls
```

Nếu Docker/Nginx chưa cài thì các lệnh tương ứng có thể báo không tìm thấy. Nếu đã có, ghi nhận project/port/volume đang dùng trước khi thay đổi.

- Nếu đã có `/srv/dong`: backup `.env`, Compose, Caddyfile, JWT và DB bằng cấu hình hiện tại trước; không ghi đè bằng mẫu cài mới bên dưới.
- Nếu **chỉ clone source** ở `/home/deploy/finance-manager-android` và chưa chạy stack Finance: tiếp tục bước 5, không cần di chuyển gì.
- Nếu Finance **đã chạy bằng Compose** ở `/home/deploy/finance-manager-android`: giữ nguyên project name và volume hiện có. Dừng ở đây để lập bước chuyển dữ liệu/cutover; đổi sang `dong-staging` sẽ tạo volume khác và trông như mất dữ liệu. Không cho hai stack cùng giữ port 18080.
- Nếu Nginx đã có site Finance: sửa đúng site đó, không thêm hai `server_name` trùng nhau. Giữ site Shortener.
- Nếu `sudo` báo `/etc/sudo.conf` hoặc `/usr/bin/sudo` sai owner: dùng Console để phục hồi hệ thống trước, không chữa bằng `chown -R` trên `/`, `/etc`, `/usr`, `/var`.

Các bước bootstrap 4–9 dưới đây dành cho **stack Finance mới**, không phải lệnh reset stack có dữ liệu. Không dùng `docker compose down -v`, `docker volume prune`, `docker system prune --volumes`.

## 3. SSH: phân biệt key quản trị và key CI

**Windows PowerShell**, tại nơi giữ key quản trị `vultr-actions`:

```powershell
ssh -o IdentitiesOnly=yes -i .\vultr-actions deploy@139.180.156.175
```

Nếu deploy chưa tồn tại, tạo bằng **Console root**:

```bash
adduser deploy
install -d -o deploy -g deploy -m 700 /home/deploy/.ssh
nano /home/deploy/.ssh/authorized_keys
chown deploy:deploy /home/deploy/.ssh/authorized_keys
chmod 600 /home/deploy/.ssh/authorized_keys
```

Dán public key quản trị vào `authorized_keys`, không dán private key. Trong hướng dẫn này `deploy` không được thêm vào group `docker` hoặc được sudo quản trị chung; các bước cài đặt chạy qua Console root/tài khoản admin riêng.

Nếu host key thay đổi sau lần cài lại trước đó, lấy fingerprint qua **Console**:

```bash
ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub
```

Chỉ khi đã xác minh đúng server, **Windows** mới xóa entry cũ rồi SSH lại:

```powershell
ssh-keygen -R 139.180.156.175
ssh -o IdentitiesOnly=yes -i .\vultr-actions deploy@139.180.156.175
```

Đối chiếu fingerprint trước khi chấp nhận key mới. Không dùng fingerprint lịch sử trong `CD_STAGING.md` như giá trị mặc định còn đúng; không tắt strict host checking.

Tạo key **CI riêng**, trên Windows, ngoài thư mục repo; nếu file đã có thì dùng lại, không ghi đè:

```powershell
ssh-keygen -t ed25519 -f "$env:USERPROFILE\.ssh\fm_staging_ci" -C "github-actions-finance-staging"
Get-Content "$env:USERPROFILE\.ssh\fm_staging_ci.pub"
```

Với workflow hiện tại, key CI cần passphrase rỗng vì không cấu hình SSH agent/unlock trong Actions. Private key này chỉ lưu ở máy quản trị và GitHub environment secret. Dán public key CI vào **VPS** `authorized_keys` với prefix `restrict `, ví dụ dạng:

```text
restrict ssh-ed25519 <PUBLIC_KEY_CI_VUA_TAO> github-actions-finance-staging
```

`restrict` tắt forwarding/PTY nhưng vẫn cho phép chạy command. Không sao chép public key mẫu lịch sử của người khác. Nếu key quản trị cũ của `deploy` có sudo/Docker, bước 11 yêu cầu loại quyền rộng hoặc chuyển quản trị sang tài khoản riêng trước khi bật CD.

## 4. Cài Docker, Nginx và firewall

**VPS — root**, Ubuntu 24.04 amd64 mới, chưa có Docker từ nguồn khác:

```bash
apt update
apt install -y ca-certificates curl git nginx openssl util-linux acl
install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
chmod a+r /etc/apt/keyrings/docker.asc
cat > /etc/apt/sources.list.d/docker.sources <<'EOF'
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: noble
Components: stable
Architectures: amd64
Signed-By: /etc/apt/keyrings/docker.asc
EOF
apt update
apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
systemctl enable --now docker
docker version
docker compose version
```

Nếu Docker đã được cài và đang chạy Shortener: kiểm tra version/nguồn package, không gỡ hoặc thay package trong lúc app đang hoạt động. Không cài thêm Caddy service trên host. Docker group cấp quyền tương đương root, nên giữ CI user ngoài group này. [Docker Ubuntu](https://docs.docker.com/engine/install/ubuntu/)

Trong **Vultr Firewall Group gắn với instance**, cấu hình inbound:

| Port | Nguồn |
| --- | --- |
| TCP 22 | Nguồn quản trị được phép; thêm nguồn CI nếu bật GitHub-hosted deployment |
| TCP 80/443 | Public để Cloudflare truy cập origin; có thể giới hạn Cloudflare ranges khi đã quản lý cập nhật ranges |
| 18080 / 8080 / 5432 / 5433 / 6379 / 8000 | Không mở public cho Finance |

Runner GitHub-hosted có IP thay đổi; whitelist chỉ IP laptop sẽ làm CD timeout. Phải có chính sách SSH cho runner trước bước 12, hoặc dùng runner/tunnel riêng đã cấu hình. Không tắt firewall để chữa lỗi.

Nếu UFW đang dùng, giữ rule SSH hợp lệ trước khi reload; cho phép profile `Nginx Full`. Không bật/reset UFW hàng loạt trên server đang dùng. Docker publish port có thể đi vòng qua UFW, nên Compose vẫn phải bind loopback/không publish DB. [Docker firewall](https://docs.docker.com/engine/network/packet-filtering-firewalls/), [Vultr Firewall](https://docs.vultr.com/products/network/firewall-groups/provisioning)

## 5. Chọn đúng source và bản triển khai

**GitHub**: chọn commit `develop` đã review và có Backend CI đạt. Ghi full SHA 40 ký tự. Với migration mới, chạy integration suite trên DB test biệt lập trước; không trỏ test vào staging. Không mặc định các file local chưa push đã nằm trên server.

**VPS — user đã clone repo (`deploy`)**, dùng checkout hiện có trong home:

```bash
whoami
cd ~/finance-manager-android
pwd
git status --short
git remote -v
git fetch origin
git rev-parse origin/develop
release_sha=THAY_BANG_SHA_DEVELOP_DA_PASS_CI_40_KY_TU
[[ "$release_sha" =~ ^[0-9a-f]{40}$ ]] || { echo 'SHA không hợp lệ'; exit 1; }
git show --no-patch --format=fuller "$release_sha"
```

SHA từ `origin/develop` chỉ được chọn khi đúng commit đó đã qua CI. Nếu chọn commit khác đã kiểm chứng, dùng full SHA tương ứng.
Không cần checkout/reset nhánh đang làm việc: bước 8 xuất đúng commit bằng `git archive`, không đưa sửa đổi chưa commit hoặc file untracked vào image.
Repo private cần credential đọc source hoặc deploy key read-only riêng của user đã clone trên GitHub.
Không chạy `sudo git` hoặc đổi owner checkout để chữa lỗi quyền. Key **VPS → GitHub** khác key **Actions → VPS**; cả hai đều không thay được GHCR token.

Source hiện đã có `AiController`, gateway và FastAPI runtime; các trạng thái “chưa có code AI” ở tài liệu cũ không còn phản ánh checkout hiện tại. Chọn release chứa cả code AI và cập nhật deploy hai service; Backend CI và AI CI phải đạt. Chỉ commit bạn chọn mới quyết định server có code gì.

## 6. Tạo thư mục, JWT và biến môi trường

**VPS — root**, chỉ cho `/srv/dong` mới:

```bash
install -d -o root -g root -m 755 /srv/dong
install -d -o root -g root -m 700 /srv/dong/releases /srv/dong/backups
install -d -o root -g 10001 -m 750 /srv/dong/secrets
install -d -o root -g 10001 -m 750 /srv/dong/firebase-secrets
cd /srv/dong
```

Sinh JWT một lần, không ghi đè cặp đang dùng:

```bash
if test -e /srv/dong/secrets/jwt-private.pem || test -e /srv/dong/secrets/jwt-public.pem; then
  echo 'Đã có JWT key: giữ nguyên, kiểm tra cặp key trước khi tiếp tục'
else
  umask 077
  sudo openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out /srv/dong/secrets/jwt-private.pem &&
  sudo openssl pkey -in /srv/dong/secrets/jwt-private.pem -pubout -out /srv/dong/secrets/jwt-public.pem &&
  sudo chown root:10001 /srv/dong/secrets/jwt-private.pem /srv/dong/secrets/jwt-public.pem &&
  sudo chmod 640 /srv/dong/secrets/jwt-private.pem /srv/dong/secrets/jwt-public.pem
fi
```

Nếu đã có một file key nhưng thiếu file còn lại, phục hồi đúng cặp từ backup trước khi tiếp tục; không sinh nửa cặp mới. Backend Dockerfile chạy UID/GID `10001:10001`; bind mount thư mục read-only vào `/run/finance-jwt`. JWT RSA không phải SSH key hoặc Cloudflare TLS key.

Sinh password DB và internal token riêng (hai chuỗi khác nhau), rồi điền vào editor; không dùng lại secret của Shortener:

```bash
openssl rand -hex 32
openssl rand -hex 32
touch /srv/dong/.env
chmod 600 /srv/dong/.env
nano /srv/dong/.env
```

Nội dung `.env` cho cài mới:

```dotenv
BACKEND_TAG=DIEN_FULL_SHA_40_KY_TU_O_BUOC_5
POSTGRES_DB=finance_manager_staging
POSTGRES_USER=finance_staging
POSTGRES_PASSWORD=DIEN_CHUOI_HEX_VUA_SINH
AUTH_JWT_ISSUER=fintrack-staging-api
RESEND_API_KEY=DIEN_RESEND_KEY_THAT
MAIL_FROM="FinTrack <EMAIL_GUI_THUOC_DOMAIN_DA_XAC_MINH>"
CORS_ALLOWED_ORIGINS=
AI_ENABLED=true
AI_INTERNAL_TOKEN=DIEN_CHUOI_HEX_THU_HAI_TOI_THIEU_32_BYTE
AI_SERVICE_TAG=DIEN_CUNG_FULL_SHA_40_KY_TU_O_BUOC_5
WEB_ADMIN_TAG=DIEN_CUNG_FULL_SHA_40_KY_TU_O_BUOC_5
LLM_PROVIDER=mock
LLM_API_KEY=
LLM_BASE_URL=
LLM_MODEL=
LLM_TIMEOUT_SECONDS=15
NOTIFICATION_PRODUCERS_ENABLED=false
NOTIFICATION_EMAIL_ENABLED=false
NOTIFICATION_ACTION_ORIGIN=
NOTIFICATION_PUSH_ENABLED=false
NOTIFICATION_FCM_PROJECT_ID=
NOTIFICATION_PUSH_DELAY_MS=5000
GOOGLE_APPLICATION_CREDENTIALS=/run/finance-firebase/service-account.json
```

Phải thay ba SHA, DB password, internal token, Resend key và sender trước khi chạy. Token nội bộ phải là secret ngẫu nhiên thật, tối thiểu 32 byte;
Compose truyền cùng `AI_INTERNAL_TOKEN` cho backend và AI. Các dòng `BACKEND_TAG`, `AI_SERVICE_TAG`, `WEB_ADMIN_TAG` mỗi dòng phải có **đúng một lần**,
không có `export`, quote/space hoặc comment cùng dòng, vì deploy script đọc trực tiếp. Lần đầu ba tag cùng SHA đã kiểm chứng.

Staging yêu cầu JWT pair cố định và cấu hình email auth thật. Tắt notification email không tắt yêu cầu OTP. Resend sender phải thuộc domain đã verify; health UP chưa chứng minh gửi mail được. Android native không cần CORS; Web Admin dùng proxy cùng origin nên cũng để trống. Giữ `AUTH_REFRESH_COOKIE=false` vì cả Android và Web Admin đang nhận refresh token trong JSON.

## 7. Tạo Compose thống nhất

**VPS — root**: tạo `/srv/dong/compose.yaml` với nội dung sau. Không merge Compose development vào đây. File mẫu đầy đủ: [`deploy/staging/compose.yaml`](../../deploy/staging/compose.yaml); copy cả file vào `/srv/dong/compose.yaml` để các đường dẫn tương đối trỏ đúng thư mục runtime.

```yaml
name: dong-staging

services:
  postgres:
    image: postgres:17-alpine
    restart: unless-stopped
    environment:
      POSTGRES_DB: ${POSTGRES_DB:?Set POSTGRES_DB}
      POSTGRES_USER: ${POSTGRES_USER:?Set POSTGRES_USER}
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD:?Set POSTGRES_PASSWORD}
    ports:
      - "127.0.0.1:15432:5432"
    volumes:
      - postgres_data:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U \"$$POSTGRES_USER\" -d \"$$POSTGRES_DB\""]
      interval: 5s
      timeout: 5s
      retries: 20

  redis:
    image: redis:7.4-alpine
    restart: unless-stopped
    command: ["redis-server", "--appendonly", "yes", "--maxmemory", "128mb", "--maxmemory-policy", "noeviction"]
    volumes:
      - redis_data:/data
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 20

  backend:
    image: finance-manager-backend:${BACKEND_TAG:?Set BACKEND_TAG}
    restart: unless-stopped
    environment:
      SPRING_PROFILES_ACTIVE: staging
      SERVER_PORT: "8080"
      DB_HOST: postgres
      DB_PORT: "5432"
      DB_NAME: ${POSTGRES_DB:?Set POSTGRES_DB}
      DB_USERNAME: ${POSTGRES_USER:?Set POSTGRES_USER}
      DB_PASSWORD: ${POSTGRES_PASSWORD:?Set POSTGRES_PASSWORD}
      REDIS_HOST: redis
      REDIS_PORT: "6379"
      AUTH_RATE_LIMIT_KEY_PREFIX: "fintrack:staging:auth:rate-limit:"
      AUTH_JWT_ISSUER: ${AUTH_JWT_ISSUER:?Set AUTH_JWT_ISSUER}
      AUTH_JWT_PRIVATE_KEY: file:/run/finance-jwt/jwt-private.pem
      AUTH_JWT_PUBLIC_KEY: file:/run/finance-jwt/jwt-public.pem
      AUTH_REFRESH_COOKIE: "false"
      RESEND_API_KEY: ${RESEND_API_KEY:?Set RESEND_API_KEY}
      MAIL_FROM: ${MAIL_FROM:?Set MAIL_FROM}
      MAIL_LOGO_URL: ${MAIL_LOGO_URL:-https://api-staging-dongfinance.zaabinh.id.vn/email/logo.png}
      CORS_ALLOWED_ORIGINS: ${CORS_ALLOWED_ORIGINS:-https://admin-staging-dongfinance.zaabinh.id.vn}
      NOTIFICATION_PRODUCERS_ENABLED: ${NOTIFICATION_PRODUCERS_ENABLED:-false}
      NOTIFICATION_EMAIL_ENABLED: ${NOTIFICATION_EMAIL_ENABLED:-false}
      NOTIFICATION_ACTION_ORIGIN: ${NOTIFICATION_ACTION_ORIGIN:-}
      NOTIFICATION_PUSH_ENABLED: ${NOTIFICATION_PUSH_ENABLED:-false}
      NOTIFICATION_FCM_PROJECT_ID: ${NOTIFICATION_FCM_PROJECT_ID:-}
      NOTIFICATION_PUSH_DELAY_MS: ${NOTIFICATION_PUSH_DELAY_MS:-5000}
      APP_NOTIFICATIONS_POLL_DELAY_MS: ${APP_NOTIFICATIONS_POLL_DELAY_MS:-60000}
      GOOGLE_APPLICATION_CREDENTIALS: /run/finance-firebase/service-account.json
      AI_ENABLED: ${AI_ENABLED:-true}
      AI_SERVICE_URL: http://ai-service:8000
      AI_INTERNAL_TOKEN: ${AI_INTERNAL_TOKEN:?Set shared AI_INTERNAL_TOKEN}
    volumes:
      - type: bind
        source: ./secrets
        target: /run/finance-jwt
        read_only: true
        bind:
          create_host_path: false
      - type: bind
        source: ./firebase-secrets
        target: /run/finance-firebase
        read_only: true
        bind:
          create_host_path: false
    depends_on:
      postgres:
        condition: service_healthy
      redis:
        condition: service_healthy

  ai-service:
    image: finance-manager-ai-service:${AI_SERVICE_TAG:?Set AI_SERVICE_TAG}
    restart: unless-stopped
    environment:
      LLM_PROVIDER: ${LLM_PROVIDER:-mock}
      LLM_API_KEY: ${LLM_API_KEY:-}
      LLM_BASE_URL: ${LLM_BASE_URL:-}
      LLM_MODEL: ${LLM_MODEL:-}
      LLM_TIMEOUT_SECONDS: ${LLM_TIMEOUT_SECONDS:-15}
      AI_INTERNAL_TOKEN: ${AI_INTERNAL_TOKEN:?Set shared AI_INTERNAL_TOKEN}
    expose:
      - "8000"

  web-admin:
    image: finance-manager-web-admin:${WEB_ADMIN_TAG:?Set WEB_ADMIN_TAG}
    restart: unless-stopped
    ports:
      - "127.0.0.1:18081:80"
    healthcheck:
      test: ["CMD-SHELL", "wget -q -T 3 -O- http://127.0.0.1/health || exit 1"]
      interval: 10s
      timeout: 5s
      retries: 6

  caddy:
    image: caddy:2-alpine
    restart: unless-stopped
    ports:
      - "127.0.0.1:18080:80"
    volumes:
      - type: bind
        source: ./Caddyfile
        target: /etc/caddy/Caddyfile
        read_only: true
        bind:
          create_host_path: false

volumes:
  postgres_data:
  redis_data:
```

Tạo `/srv/dong/Caddyfile`:

```caddyfile
:80 {
    reverse_proxy backend:8080
}
```

Đặt quyền và kiểm tra cú pháp, không in expanded Compose vì có secrets:

```bash
chown root:root /srv/dong/.env /srv/dong/compose.yaml /srv/dong/Caddyfile
chmod 600 /srv/dong/.env /srv/dong/compose.yaml
chmod 644 /srv/dong/Caddyfile
cd /srv/dong
docker compose --env-file .env -f compose.yaml config --quiet
```

Không có host port backend/DB/Redis/AI. Network Compose này cho phép AI gọi provider qua Internet; không đánh dấu toàn network `internal: true` vì sẽ chặn egress. Backend không phụ thuộc startup của AI. Project `dong-staging` là cho cài mới; không thay tên project có dữ liệu.

## 8. Build và chạy baseline đầu tiên

Script CD yêu cầu image trước đó của service đã có local; vì vậy không dùng script để bootstrap lần đầu.
Ở bước này build **cả hai image** một lần trên VPS từ source đã qua CI. Sau đó CD sẽ build trên GitHub và pull từ GHCR.

**VPS — root**:

```bash
source_user=deploy
source_dir=/home/deploy/finance-manager-android
release_sha=$(sed -n 's/^BACKEND_TAG=//p' /srv/dong/.env)
[[ "$release_sha" =~ ^[0-9a-f]{40}$ ]] || { echo 'BACKEND_TAG không hợp lệ'; exit 1; }
release_dir="/srv/dong/releases/source-$release_sha"
install -d -o root -g root -m 700 "$release_dir"
set -o pipefail
runuser -u "$source_user" -- git -C "$source_dir" archive --format=tar "$release_sha" \
  | tar -xf - -C "$release_dir"
```

Nếu lệnh xuất commit lỗi, dừng bước này để kiểm tra SHA/quyền đọc repo; không tiếp tục build từ thư mục thiếu file.
Snapshot ở `releases/source-<SHA>` chỉ chứa file đã commit và thuộc root, tách khỏi checkout user có thể tiếp tục chỉnh sửa.
Git chạy bằng đúng user sở hữu repo nên không cần thêm `safe.directory` toàn cục.

Tiếp tục trong **cùng phiên root**, build từ snapshot đã xuất:

```bash
cd "$release_dir"
docker build --label "org.opencontainers.image.revision=$release_sha" \
  -t "finance-manager-backend:$release_sha" backend
docker build --label "org.opencontainers.image.revision=$release_sha" \
  -t "finance-manager-ai-service:$release_sha" ai-service
docker build --label "org.opencontainers.image.revision=$release_sha" \
  -t "finance-manager-web-admin:$release_sha" web-admin
cd /srv/dong
grep -E '^(BACKEND_TAG|AI_SERVICE_TAG|WEB_ADMIN_TAG)=' .env
docker image inspect "finance-manager-backend:$release_sha" --format '{{.Id}}'
docker image inspect "finance-manager-ai-service:$release_sha" --format '{{.Id}}'
docker image inspect "finance-manager-web-admin:$release_sha" --format '{{.Id}}'
docker compose --env-file .env -f compose.yaml pull postgres redis caddy
docker compose --env-file .env -f compose.yaml up -d --no-build --pull never postgres redis ai-service caddy
```

Đợi AI healthy trước khi bật backend, vẫn ở `/srv/dong`:

```bash
docker compose --env-file .env -f compose.yaml exec -T caddy \
  wget -q -T 5 -O- http://ai-service:8000/health
```

Nếu service đang startup thì đợi rồi chạy lại; chỉ tiếp tục khi trả `status=UP`, provider `mock`.

```bash
docker compose --env-file .env -f compose.yaml up -d --no-deps --no-build --pull never backend
docker compose --env-file .env -f compose.yaml up -d --no-deps --no-build --pull never web-admin
docker compose --env-file .env -f compose.yaml ps
docker compose --env-file .env -f compose.yaml logs --tail=100 backend ai-service
```

`BACKEND_TAG`, `AI_SERVICE_TAG` và `WEB_ADMIN_TAG` trong `.env` phải bằng `$release_sha` đã chọn ở bước 5, không tự lấy HEAD của checkout nếu khác release đã duyệt.
Build lần lượt, kiểm tra RAM/disk; nếu VPS không đủ tài nguyên, build/publish ba image trên CI trước rồi pull/retag đúng SHA, không build đồng thời với Shortener. Không đổi image tag sang `latest` để bỏ qua truy vết commit.

Chờ startup và kiểm tra hai lớp:

```bash
cd /srv/dong
docker compose --env-file .env -f compose.yaml exec -T caddy \
  wget -q -T 5 -O- http://backend:8080/actuator/health/readiness
curl --fail --retry 20 --retry-delay 3 --retry-connrefused --max-time 10 \
  http://127.0.0.1:18080/actuator/health/readiness
```

Cả hai phải trả `{"status":"UP"}`. Nếu `wget` đầu tiên chưa UP do startup, kiểm tra logs rồi chạy lại; container “running” không đồng nghĩa ứng dụng sẵn sàng. Lệnh kiểm tra đầu tiên cũng xác nhận image Caddy có công cụ mà deploy script cần.

Kiểm tra Flyway bằng **DB runtime**, không chạy test fixture vào đây:

```bash
docker compose --env-file .env -f compose.yaml exec -T postgres sh -c \
  'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT version, description, success FROM fintrack.flyway_schema_history ORDER BY installed_rank;"'
docker compose --env-file .env -f compose.yaml restart backend
```

Chờ readiness UP lại. Migrations hiện có tới **V12** ở checkout được đối chiếu; release khác có thể có version mới hơn. Chỉ so với migration files của đúng release, không giới hạn nghiệm thu ở V1–V3 như tài liệu cũ. Restart không thêm lần chạy trùng migration. V10 có thể từ chối DB cũ có budget chưa reconcile: backup và xử lý dữ liệu/migration có kiểm soát; không xóa DB, sửa migration đã áp dụng hoặc `repair` để che lỗi.

## 9. DNS, origin certificate và Nginx

**Cloudflare → DNS**: tạo/sửa A record `api-staging-dongfinance` → `139.180.156.175`, Proxied, TTL Auto. Kiểm tra AAAA/record cũ không trỏ sang origin khác. Giữ record Shortener.

**Cloudflare → SSL/TLS → Origin Server → Create Certificate**: tạo PEM cho hostname `api-staging-dongfinance.zaabinh.id.vn` hoặc tái sử dụng certificate còn hạn đã bao phủ hostname. Không thay certificate của Shortener nếu không cần.

**VPS — root**:

```bash
install -d -o root -g root -m 700 /etc/nginx/ssl
nano /etc/nginx/ssl/finance-staging.pem
nano /etc/nginx/ssl/finance-staging.key
chmod 600 /etc/nginx/ssl/finance-staging.key
```

File `.pem` chứa Origin Certificate; `.key` chứa private key TLS tương ứng, đầy đủ BEGIN/END. Cloudflare Origin CA chỉ được Cloudflare tin cậy; giữ record Proxied khi kiểm tra public. Không dùng `curl -k`, không chuyển DNS-only rồi mong trình duyệt tin Origin CA. [Origin CA](https://developers.cloudflare.com/ssl/origin-configuration/origin-ca/)

Kiểm tra site đã có trước khi tạo: `nginx -T` và `ls -l /etc/nginx/sites-enabled`. Nếu hostname chưa khai báo, tạo `/etc/nginx/sites-available/finance-staging`:

```nginx
server {
    listen 80;
    server_name api-staging-dongfinance.zaabinh.id.vn;
    return 301 https://$host$request_uri;
}
server {
    listen 443 ssl;
    server_name api-staging-dongfinance.zaabinh.id.vn;
    ssl_certificate /etc/nginx/ssl/finance-staging.pem;
    ssl_certificate_key /etc/nginx/ssl/finance-staging.key;
    ssl_protocols TLSv1.2 TLSv1.3;
    client_max_body_size 8m;
    location / {
        proxy_pass http://127.0.0.1:18080;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_connect_timeout 5s;
        proxy_read_timeout 120s;
    }
}
```

Nginx mặc định có giới hạn upload thấp; `8m` cho phép multipart receipt đi tới Spring (Spring vẫn giới hạn ảnh 6MB, tổng request 7MB). Timeout Nginx không thay thế timeout provider/backend.

```bash
ln -s /etc/nginx/sites-available/finance-staging /etc/nginx/sites-enabled/finance-staging
nginx -t
```

Chỉ khi `nginx -t` đạt: `systemctl enable --now nginx` rồi `systemctl reload nginx`. Nếu symlink/site đã có, sửa site hiện hữu và bỏ qua `ln -s`; không thêm hostname trùng. Không xóa site/default hoặc reload khi syntax chưa đạt.

Cloudflare chọn **Full (strict)** cho hostname; nếu đổi setting cả zone phải bảo đảm website khác cũng có origin TLS hợp lệ. Bypass cache cho API, auth và health; không dùng Cache Everything. [Full strict](https://developers.cloudflare.com/ssl/origin-configuration/ssl-modes/full-strict/)

**Windows PowerShell**:

```powershell
curl.exe --fail https://api-staging-dongfinance.zaabinh.id.vn/actuator/health/readiness
curl.exe --fail https://urlshortener.zaabinh.id.vn/app/health
```

Finance phải UP. Kiểm tra Shortener nếu dịch vụ này đang được vận hành trước đó; không yêu cầu triển khai lại Shortener trong lần dựng Finance.

## 10. Xác nhận Auth và Android trước CD

Trong Postman chọn environment `dong-finance-api-staging`; `BASE-URL=https://api-staging-dongfinance.zaabinh.id.vn`, không slash cuối, không `/api/v1`.

Chỉ dùng tài khoản test, thực hiện riêng từng request:

1. Register → 201 body rỗng.
2. Nhận OTP email thực → Verify Email 204. Không lấy OTP bằng cách log secret trên server.
3. Login → 200; token nằm trong `data.token`; gọi `GET /api/v1/users/me` bằng Bearer → 200.
4. Refresh → token mới nằm trong `data`; kiểm tra session và Logout 204.
5. Request ví không Bearer → 401. Khi đã login, kiểm tra Wallet/Category bằng tài khoản test.

Không chạy toàn bộ collection 76 requests một lần: có các request đổi password/vô hiệu hóa user/void transaction và negative/manual cases. Xem folder và prerequisites trước khi Send. Health UP không thay thế nghiệm thu email, ownership hay số dư.

**Windows**, trong repo đã có staging flavor:

```powershell
cd android
.\gradlew.bat :app:assembleStagingDebug
```

Cài APK ở `android/app/build/outputs/apk/staging/debug/` và thử login/OTP/refresh trên thiết bị. `staging` là product flavor, không thêm build type staging như ví dụ cũ. Không build APK trên VPS để deploy API; không thêm cleartext exception cho HTTPS staging.

## 11. Cài script và giới hạn quyền CI

Sau khi baseline healthy, **VPS — root**:

```bash
release_sha=$(sed -n 's/^BACKEND_TAG=//p' /srv/dong/.env)
release_dir="/srv/dong/releases/source-$release_sha"
install -o root -g root -m 755 "$release_dir/deploy/staging/deploy.sh" /usr/local/sbin/dong-deploy-staging
bash -n /usr/local/sbin/dong-deploy-staging
namei -l /usr/local/sbin/dong-deploy-staging /srv/dong/.env /srv/dong/compose.yaml /srv/dong/Caddyfile /srv/dong/secrets
getfacl /srv/dong /srv/dong/.env /srv/dong/compose.yaml /srv/dong/Caddyfile /srv/dong/secrets
id deploy
sudo -l -U deploy
```

`deploy` không được sửa script, parent directories hoặc bất kỳ Compose/env/secret/config input nào qua owner/group/ACL. `/srv/dong/releases` root:root mode700. Không `chown -R` volume hoặc filesystem. Nếu deploy đã thuộc sudo/docker từ hướng dẫn cũ, bảo đảm Console/admin khác hoạt động rồi loại đúng membership/rule rộng; kiểm tra cả `/etc/sudoers.d` và ACL, đăng xuất phiên cũ để mất group đã cache.

Khi Console root/admin riêng đã hoạt động, bỏ membership rộng nếu có:

```bash
if id -nG deploy | tr ' ' '\n' | grep -qx docker; then gpasswd -d deploy docker; fi
if id -nG deploy | tr ' ' '\n' | grep -qx sudo; then gpasswd -d deploy sudo; fi
```

Hai lệnh này không xóa các sudoers/ACL riêng đã cấp: tiếp tục kiểm tra và sửa đúng rule bằng `visudo` trước khi coi CI account đã giới hạn quyền. Người quản trị dùng tài khoản riêng hoặc Console từ đây.

Sau khi quyền rộng đã được xử lý, thêm rule **chỉ script**:

```bash
printf '%s\n' 'deploy ALL=(root) NOPASSWD: /usr/local/sbin/dong-deploy-staging' > /etc/sudoers.d/dong-deploy
chmod 440 /etc/sudoers.d/dong-deploy
visudo -cf /etc/sudoers.d/dong-deploy
sudo -l -U deploy
```

Không giữ rule cũ cho `/srv/dong/deploy.sh` hoặc `NOPASSWD: ALL`. Script nhận `backend <SHA>` hoặc `ai-service <SHA>`;
SHA phải 40 ký tự lowercase. Lệnh cũ chỉ có `<SHA>` vẫn deploy backend. Mỗi khi script repo thay đổi,
admin review và cài lại; workflow không tự cập nhật script/Compose đặc quyền.
Khi cài lại script từ commit mới, xuất lại snapshot của đúng SHA đã duyệt như bước 8 rồi cài từ snapshot đó;
không liên kết script đặc quyền trực tiếp vào checkout dưới home của `deploy`.

GHCR package private: **root trên VPS** đăng nhập một lần bằng PAT **classic** có `read:packages`, tài khoản có quyền đọc package (SSO nếu cần):

```bash
docker login ghcr.io -u zaabinh
```

Nhập token ở password prompt, không ghi token vào command/history. Registry credentials phải của root vì deploy script chạy root. Package public thì không cần login; không tự đổi visibility chỉ để chữa pull denied. CI dùng `GITHUB_TOKEN` với `packages: write`, không dùng PAT pull của VPS. [GHCR](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry)

## 12. GitHub Actions: bật CD sau bootstrap

**GitHub repo → Settings → Environments → staging**: chỉ cho deployment branch `develop`; thêm reviewer nếu quy trình nhóm yêu cầu. Tạo đúng bốn environment secrets mà workflow đang đọc:

| Secret | Nội dung |
| --- | --- |
| `SSH_HOST` | `139.180.156.175` |
| `SSH_USER` | `deploy` |
| `SSH_PRIVATE_KEY` | Toàn bộ private key `fm_staging_ci`, gồm BEGIN/END và xuống dòng thật |
| `SSH_KNOWN_HOSTS` | `139.180.156.175 ssh-ed25519 AAAA...` lấy từ host key đã xác minh |

Lấy nội dung host public key trên Console: `cat /etc/ssh/ssh_host_ed25519_key.pub`, thêm IP ở đầu dòng để nhập secret. `ssh-keyscan` chỉ thu thập key, không chứng minh server đáng tin. Không dùng tên `DEPLOY_*` của tài liệu shared-server cũ cho workflow hiện tại. Không dán Resend/DB/JWT secrets vào Actions; chúng ở runtime trên server.

Workflow `.github/workflows/deploy-staging.yml` hiện làm:

1. Push `develop` chạm backend/ai-service/web-admin/deploy/workflow → deployment regression checks, Maven tests, pytest với mock và dataset check; Web Admin chạy `npm ci`, lint và build với Node 24.
2. Build/push ba image `ghcr.io/zaabinh/finance-manager-backend:<full github.sha>`,
   `ghcr.io/zaabinh/finance-manager-ai-service:<full github.sha>` và
   `ghcr.io/zaabinh/finance-manager-web-admin:<full github.sha>`, tất cả có OCI revision label cùng SHA.
3. Job environment `staging` chờ ba image; SSH deploy `ai-service <sha>`, `backend <sha>` rồi `web-admin <sha>`, kiểm tra health từng service. Dùng `sudo -n` và kiểm tra secret trống trước SSH.
4. Kiểm tra public readiness qua Cloudflare.

Không cần thêm job deploy thứ hai vào `backend-ci.yml`. Android-only hoặc docs-only push không trigger CD. Manual dispatch chỉ deploy khi chọn `develop`; workflow phải có trên default branch để UI discover. Không tự merge vào default branch để bật UI; dùng quy trình review repo.

Sau khi các image jobs có package, cấp quyền đọc **cả ba GHCR packages** ở bước 11. Lần chạy đầu nếu chưa kịp cấp quyền pull thì deploy có thể fail trước khi đổi tag; cấp quyền rồi rerun job phù hợp. Không sửa image SHA/label để ép script chấp nhận.

**VPS — root**, sau một deployment run thật:

```bash
tail -n 60 /srv/dong/releases/deploy.log
grep -E '^(BACKEND_TAG|AI_SERVICE_TAG|WEB_ADMIN_TAG)=' /srv/dong/.env
cd /srv/dong
docker compose --env-file .env -f compose.yaml ps
docker compose --env-file .env -f compose.yaml exec -T caddy wget -q -T 5 -O- http://ai-service:8000/health
curl --fail http://127.0.0.1:18081/health
curl --fail http://127.0.0.1:18080/actuator/health/readiness
curl --fail https://api-staging-dongfinance.zaabinh.id.vn/actuator/health/readiness
```

Ghi run URL, SHA của ba tag và readiness. Workflow xanh nhưng deploy bị skip không phải deploy thành công.
Mỗi lệnh script chỉ recreate service được chọn, không sửa Nginx/Caddy/Redis/Postgres. Nó khóa trong stack Finance,
không khóa chung với repo Shortener: lên lịch bảo trì/backup và các lần build trên VPS không trùng nhau.

Rollback là **theo service**, không phải transaction bao trùm cả cặp: nếu AI mới healthy nhưng backend mới lỗi,
backend cố rollback về bản trước và AI mới vẫn chạy. `/internal/v1` của AI mới phải tương thích backend trước đó;
nếu không thì quản trị rollback AI sau khi kiểm tra log/schema. Không hứa rollback cả cặp tự động.

## 13. Nghiệm thu AI và chuyển từ mock sang provider thật

Sau bước 8, ai-service đã được dựng và `AI_ENABLED=true`; không cần deploy thêm một stack AI riêng.
Sau bước 12, các lần deploy tiếp theo tự cập nhật cả hai image qua GHCR.

**VPS — root**:

```bash
cd /srv/dong
docker compose --env-file .env -f compose.yaml ps
docker compose --env-file .env -f compose.yaml exec -T caddy \
  wget -q -T 5 -O- http://ai-service:8000/health
```

Kỳ vọng `status=UP`, provider `mock` ở lần đầu. Đây là kiểm tra runtime, chưa chứng minh extraction bằng model thật.

Test riêng Voice/Receipt/Chat từ Postman bằng Bearer của test user; không JWT phải 401. Receipt chọn ảnh test đã ẩn thông tin.
Draft chỉ mở form review, không tự tạo transaction. Để kiểm tra Core không bị phụ thuộc startup AI,
dừng AI trong cửa sổ nghiệm thu rồi bật lại ngay sau kiểm tra:

```bash
docker compose --env-file .env -f compose.yaml stop ai-service
```

Kiểm tra auth/wallet còn chạy, AI trả 503, sau đó:

```bash
docker compose --env-file .env -f compose.yaml up -d --no-deps --no-build --pull never ai-service
```

Để dùng model thật, chỉnh `/srv/dong/.env` bằng editor:

```dotenv
LLM_PROVIDER=openai_compat
LLM_BASE_URL=DIEN_OPENAI_COMPAT_BASE_URL_CUA_PROVIDER
LLM_MODEL=DIEN_MODEL_DA_DUOC_CHON
LLM_API_KEY=DIEN_KEY_STAGING_THAT
LLM_TIMEOUT_SECONDS=15
```

Các placeholder phải được thay bằng cấu hình thật của provider đã được nhóm chọn và duyệt điều khoản/quota.
Không mặc định Gemini/model/key cũ còn đúng. Key chỉ nằm trên server; không có key thì giữ mock và ghi rõ chưa nghiệm thu model thật.
Recreate riêng AI để nhận env mới:

```bash
docker compose --env-file .env -f compose.yaml up -d --no-deps --no-build --pull never ai-service
```

Health UP với provider thật chưa đủ: gửi một voice request test, một ảnh test và một chat request để kiểm tra key/model/provider hoạt động.
`LLM_TIMEOUT_SECONDS=15` thấp hơn backend voice/chat read timeout 20s; khi đổi timeout phải đối chiếu cả hai lớp.
Thay shared `AI_INTERNAL_TOKEN` thì recreate cả AI và backend trong cửa sổ bảo trì.

Nếu chỉ AI gặp lỗi, đặt `AI_ENABLED=false` và recreate backend để giữ Core phục vụ. Rollback image AI riêng:

```bash
sudo /usr/local/sbin/dong-deploy-staging ai-service SHA_AI_CU_40_KY_TU
```

Không public `/internal/v1/*` hoặc port 8000; không thêm provider key vào APK/Postman public environment.

## 14. Notification rollout

Giữ `NOTIFICATION_PRODUCERS_ENABLED=false`, `NOTIFICATION_EMAIL_ENABLED=false`, `NOTIFICATION_PUSH_ENABLED=false` trong lần dựng Core. Migration V11, V15 admin và V16 push vẫn chạy; cờ không bỏ qua migration/OTP auth. Thư mục `/srv/dong/firebase-secrets` ở bước 6 phải tồn tại ngay cả khi chưa có credential; để trống thư mục khi push đang tắt. Không tạo file JSON giả. Khi nâng cấp bản Compose cũ, chạy lại `install -d -o root -g 10001 -m 750 /srv/dong/firebase-secrets` trước khi recreate backend.

Để nhận thông báo Android khi app chạy nền, làm theo [Firebase/FCM staging từ đầu](FIREBASE_PUSH.md): tạo project Spark miễn phí, cài APK staging có cấu hình Firebase, đăng ký thiết bị và mount service-account read-only. Chỉ bật cờ backend sau khi hoàn thành các bước đó; APK cũ không nhận push chỉ bằng việc đổi `.env`. Dữ liệu tài chính và nội dung inbox vẫn ở Vultr; FCM chuyển metadata định tuyến và Android hiện nội dung chung.

Chỉ bật producers bằng tài khoản test sau khi inbox/settings/ownership hoạt động. Chỉ bật email khi có sender hợp lệ, consent và HTTPS origin thật phục vụ các route authenticated `/app/transactions/new`, `/app/budgets/{id}`, `/app/settings/notifications`; đặt `NOTIFICATION_ACTION_ORIGIN` đúng origin đó. Không điền domain chưa có web routes chỉ vì API đã lên.

Sau đổi env, recreate backend. Tắt producers không xóa finance events đã commit; tắt email chỉ pause delivery, outbox vẫn lưu để retry. Theo dõi DEAD/retry, backup và retention dữ liệu outbox. Chi tiết triển khai nền: [NOTIFICATIONS.md](NOTIFICATIONS.md).

## 15. Backup, cập nhật và rollback

**VPS — root**, backup ngoài lúc deploy; không đưa dump vào Git:

```bash
cd /srv/dong
umask 077
backup_file="/srv/dong/backups/finance-$(date -u +%Y%m%dT%H%M%SZ).dump"
if docker compose --env-file .env -f compose.yaml exec -T postgres sh -c \
  'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$backup_file"; then
  test -s "$backup_file"
  docker compose --env-file .env -f compose.yaml exec -T postgres pg_restore --list < "$backup_file" > /dev/null
else
  echo 'Backup FAILED: không dùng file này làm bản phục hồi'
fi
```

Dump đọc được chưa đủ: restore thử vào PostgreSQL test biệt lập, không vào DB live. Sao lưu thêm `.env`, JWT/TLS keys và Compose bằng nơi lưu bí mật được bảo vệ, copy backup ra ngoài VPS, đặt lịch/retention. Volume và Vultr snapshot là lớp bổ sung, không thay thế backup/restore test.

Cập nhật thông thường: PR → CI → merge `develop` → CD → kiểm tra public + Android. Trước migration mới phải có backup và tương thích app cũ. Giữ image backend/AI trước đó local, không prune image rollback đang cần.

Rollback backend **sau khi xác nhận schema tương thích**, chạy qua admin hoặc deploy được phép:

```bash
sudo /usr/local/sbin/dong-deploy-staging SHA_CU_DA_XAC_MINH_40_KY_TU
```

Lệnh một SHA trên vẫn tương thích để rollback backend; có thể ghi rõ `backend <SHA>`.
Script cần pull được image cũ từ GHCR và label đúng. Khi lỗi sau đổi tag, script tự cố rollback service đó về image local trước đó;
luôn đọc log xem rollback có đạt hay không. Lỗi public readiness sau khi nội bộ UP **không tự rollback**.
Image rollback không undo Flyway, không phục hồi dữ liệu, không phải zero downtime.

## 16. Tra lỗi theo lớp

| Lỗi | Cách kiểm tra |
| --- | --- |
| SSH denied / key libcrypto | Đúng user/key, authorized_keys mode600; secret chứa private key đầy đủ, xuống dòng thật, không phải `.pub` hoặc path |
| Host key changed | Xác minh fingerprint qua Console rồi cập nhật máy cá nhân và `SSH_KNOWN_HOSTS` |
| SSH timeout Actions | Vultr/UFW có cho runner vào 22 không; không chỉ whitelist IP laptop |
| Port in use | `ss -lntp`; Nginx giữ public80/443, Finance loopback18080, không tranh Shortener8080 |
| Backend không start | Logs profile staging, PostgreSQL/Flyway, Redis, Resend env, quyền JWT GID10001 |
| Readiness DOWN | Kiểm tra PostgreSQL/Redis health; thử wget trong caddy và curl loopback trước public |
| Nginx502 / Cloudflare521–526 | Upstream18080, nginx syntax/service, DNS, firewall, certificate/key/SAN, Full strict |
| Public lỗi nhưng loopback UP | Kiểm tra proxy/TLS/WAF/cache; không vội đổi backend image |
| Upload413 | Phân biệt Nginx HTML413 với JSON Spring; Nginx8m, Spring6MB/7MB, validation pixels |
| OTP không tới | Sender/domain verify, key/quota/Resend logs; readiness không kiểm chứng delivery |
| GHCR denied / image missing | Root docker login, PAT classic read:packages/access/SSO, image job đã publish đúng SHA |
| Script từ chối BACKEND_TAG | Đúng một dòng canonical, image local cũ còn tồn tại, SHA40 lowercase và revision label đúng |
| AI503 | Flag/token/service DNS/startup/circuit; Core phải còn healthy |
| Shortener bị ảnh hưởng | Kiểm tra CPU/RAM/disk/OOM; không đổi site/volume/port hoặc build hai app cùng lúc |

Proxy headers trong mẫu không tự làm auth rate limiter tin được IP gốc. Source hiện lấy servlet remote address; không bật tin mọi `X-Forwarded-For` để chữa quota. Nếu cần giới hạn theo IP thật sau Cloudflare/Nginx/Caddy, cấu hình trusted proxy có kiểm thử riêng; quota theo user của AI là cơ chế khác.

## 17. Ghi nhận hoàn thành

Chỉ đánh dấu sau khi làm thật:

- [ ] Xác minh server/OS/port và backup app đang có; không mất dữ liệu Shortener.
- [ ] Đúng release SHA đã qua CI; ghi image ID và migration version.
- [ ] `.env`/JWT/Compose/script root-owned, deploy không có Docker/sudo rộng.
- [ ] PostgreSQL/Redis healthy; Finance readiness UP qua Caddy, loopback và HTTPS public.
- [ ] Restart giữ dữ liệu, Flyway không chạy trùng; DB/Redis/AI không public port.
- [ ] Resend OTP/verify/login/refresh đạt bằng tài khoản test.
- [ ] APK stagingDebug gọi API thật trên thiết bị.
- [ ] GitHub environment và host key xác minh; CD job thực sự deploy, đúng SHA và log.
- [ ] AI runtime UP; ghi cả backend SHA, AI SHA, mock/provider/model; Core vẫn chạy khi AI dừng.
- [ ] Notifications giữ tắt hoặc có nghiệm thu consent/routes/email riêng.
- [ ] Backup đã copy off-server và thử restore; rollback đã đánh giá tương thích schema.

Mẫu ghi release: ngày giờ, người thực hiện, GitHub run URL, backend SHA/image ID, AI SHA/provider nếu có, Flyway version, backup location, kết quả origin/public/Auth/Android, issue còn lại. Không đưa secrets vào biên bản.

## 18. Nguồn và những khác biệt đã thống nhất

| Tài liệu/source đã đọc | Quyết định trong hướng dẫn này |
| --- | --- |
| [STAGING.md](STAGING.md) | Giữ nguyên tắc staging riêng; thay mẫu thiếu Redis/JWT/email và ví dụ Android build type cũ |
| [CD_STAGING.md](CD_STAGING.md), [workflow](../../.github/workflows/deploy-staging.yml), [script](../../deploy/staging/deploy.sh) | Ưu tiên cơ chế CD đang có: /srv/dong, BACKEND_TAG, GHCR, SSH_* và caddy readiness; bổ sung bootstrap baseline |
| [VULTR_SHARED_SERVER_DEPLOYMENT.md](VULTR_SHARED_SERVER_DEPLOYMENT.md) | Lấy IP/Ubuntu/domain và bảo toàn Nginx/Shortener; không áp dụng script build-source/DEPLOY_* khác với workflow hiện tại |
| [AI_STAGING.md](AI_STAGING.md) | Đã bổ sung workflow hai image và script theo service; lần đầu bootstrap cả hai, các lần sau CD AI trước/backend sau |
| [NOTIFICATIONS.md](NOTIFICATIONS.md) | Cờ rollout tắt ban đầu; auth mail vẫn bắt buộc |
| [application.yml](../../backend/src/main/resources/application.yml), [staging profile](../../backend/src/main/resources/application-staging.yml), [Dockerfile](../../backend/Dockerfile) | DB/Redis/JWT/mail/AI env, UID/GID10001, readiness và multipart |
| [AI Dockerfile](../../ai-service/Dockerfile), [AI config](../../ai-service/app/config.py), [Gradle](../../android/app/build.gradle.kts) | Port AI nội bộ, mock/provider env, stagingDebug đúng flavor |

Tài liệu chính thức để đối chiếu: [Docker Ubuntu](https://docs.docker.com/engine/install/ubuntu/), [Docker firewall](https://docs.docker.com/engine/network/packet-filtering-firewalls/), [Vultr Firewall](https://docs.vultr.com/products/network/firewall-groups/provisioning), [Cloudflare Origin CA](https://developers.cloudflare.com/ssl/origin-configuration/origin-ca/), [Full strict](https://developers.cloudflare.com/ssl/origin-configuration/ssl-modes/full-strict/), [GHCR](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry), [GitHub environments](https://docs.github.com/en/actions/concepts/workflows-and-actions/deployment-environments), [GitHub deploy keys](https://docs.github.com/en/authentication/connecting-to-github-with-ssh/managing-deploy-keys), [OpenSSH keyscan](https://man.openbsd.org/ssh-keyscan.1).

## 19. Nâng cấp server đang chạy: Admin + báo cáo tài chính

Bản tích hợp chứa PR [#34 Web Admin](https://github.com/zaabinh/finance-manager-android/pull/34),
[#37 Financial Report/Story](https://github.com/zaabinh/finance-manager-android/pull/37), các thay đổi
`develop` và Android AI qua backend. Nhánh chuẩn bị là `integration/staging-admin-reports`.
Các lệnh dưới đây chỉ chạy sau khi commit tích hợp đã được publish để VPS fetch được.
Chuẩn bị Web Admin và script mới **trước khi merge vào `develop`**; các push vào nhánh tích hợp không deploy.

### 19.1. Backup và kiểm tra trước khi bật CD mới

Dùng phiên **root** trên VPS. Không đổi tên Compose project hiện hữu và không chạy `down -v`.
Giữ nguyên tag backend/AI đang chạy; lưu lại cấu hình trong thư mục chỉ root đọc được:

```bash
cd /srv/dong
umask 077
upgrade_dir="/srv/dong/backups/admin-upgrade-$(date -u +%Y%m%dT%H%M%SZ)"
install -d -m 700 "$upgrade_dir"
cp -p .env compose.yaml Caddyfile "$upgrade_dir/"
cp -p /usr/local/sbin/dong-deploy-staging "$upgrade_dir/deploy-script.before"
docker compose --env-file .env -f compose.yaml exec -T postgres sh -c \
  'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$upgrade_dir/database.dump"
test -s "$upgrade_dir/database.dump"
docker compose --env-file .env -f compose.yaml exec -T postgres \
  pg_restore --list < "$upgrade_dir/database.dump" > /dev/null
docker compose --env-file .env -f compose.yaml exec -T postgres sh -c \
  'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT version, description, success FROM fintrack.flyway_schema_history ORDER BY installed_rank;"'
```

Dừng nếu backup hoặc kiểm tra dump lỗi. Copy backup ra nơi bảo vệ ngoài VPS và thử restore theo mục 15.
Admin thêm V13 `default_categories` và V14 `admin_notifications`; báo cáo không thêm migration.
Flyway chạy khi backend mới khởi động; không chạy SQL migration bằng tay. Không dùng `flyway repair`
để bỏ qua checksum hoặc tự sửa các migration đã áp dụng. Rollback image không rollback schema.

### 19.2. Bootstrap image Web Admin và cập nhật script

Chọn **full SHA đã kiểm tra của nhánh tích hợp**, không lấy SHA cũ đang có trong `BACKEND_TAG`:

```bash
source_user=deploy
source_dir=/home/deploy/finance-manager-android
release_sha=DIEN_FULL_SHA_40_KY_TU_CUA_BAN_TICH_HOP
[[ "$release_sha" =~ ^[0-9a-f]{40}$ ]] || { echo 'Invalid release SHA'; exit 1; }
runuser -u "$source_user" -- git -C "$source_dir" fetch origin
runuser -u "$source_user" -- git -C "$source_dir" cat-file -e "$release_sha^{commit}"
release_dir="/srv/dong/releases/source-$release_sha"
install -d -o root -g root -m 700 "$release_dir"
set -o pipefail
runuser -u "$source_user" -- git -C "$source_dir" archive "$release_sha" | tar -xf - -C "$release_dir"
docker build --label "org.opencontainers.image.revision=$release_sha" \
  -t "finance-manager-web-admin:$release_sha" "$release_dir/web-admin"
install -o root -g root -m 755 "$release_dir/deploy/staging/deploy.sh" /usr/local/sbin/dong-deploy-staging
bash -n /usr/local/sbin/dong-deploy-staging
```

Nếu source clone trong `~` của user khác, đổi `source_user` và `source_dir` theo mục 1/8.
Chỉ tiếp tục khi từng lệnh thành công. Giữ image bootstrap này làm baseline rollback cho web.
Không đưa source, `.env` hay private key vào thư mục web public.

Trong `/srv/dong/.env`, thêm **đúng một dòng** `WEB_ADMIN_TAG=<full SHA vừa build>` bằng `nano`;
không thay `BACKEND_TAG`, `AI_SERVICE_TAG` hoặc các secrets cũ. Trong `compose.yaml`, thêm service
`web-admin` giống mục 7, dưới `services`, giữ nguyên volume, project name và cấu hình DB hiện hữu.
Nếu đã mở DBeaver, giữ binding DB chỉ ở loopback như `127.0.0.1:15432:5432`.

```bash
cd /srv/dong
docker compose --env-file .env -f compose.yaml config --quiet
docker compose --env-file .env -f compose.yaml up -d --no-deps --no-build --pull never web-admin
curl --fail http://127.0.0.1:18081/health
docker compose --env-file .env -f compose.yaml exec -T caddy wget -q -T 5 -O- http://web-admin/health
sudo -l -U deploy
```

Web health chỉ xác nhận static server, chưa chứng minh Admin API hoạt động; backend cũ chưa có Admin API.
Kiểm tra rule `deploy ALL=(root) NOPASSWD: /usr/local/sbin/dong-deploy-staging` bằng `visudo -c`.
Script mới chỉ cho `backend`, `ai-service`, `web-admin` và full SHA; không cấp `NOPASSWD: ALL`.

### 19.3. Domain Admin, TLS và host Nginx

Địa chỉ đề xuất là `admin-staging-dongfinance.zaabinh.id.vn`. Tạo record A trỏ `139.180.156.175`,
Proxied. Tạo Origin Certificate bao phủ **đúng hostname Admin** theo mục 9; không dùng certificate
API trừ khi SAN của nó đã bao phủ cả Admin. Lưu PEM/key tương ứng vào
`/etc/nginx/ssl/finance-admin-staging.pem` và `.key`, private key root-only mode 600.

Tạo `/etc/nginx/sites-available/finance-admin-staging`:

```nginx
server {
    listen 80;
    server_name admin-staging-dongfinance.zaabinh.id.vn;
    return 301 https://$host$request_uri;
}
server {
    listen 443 ssl;
    server_name admin-staging-dongfinance.zaabinh.id.vn;
    ssl_certificate /etc/nginx/ssl/finance-admin-staging.pem;
    ssl_certificate_key /etc/nginx/ssl/finance-admin-staging.key;
    ssl_protocols TLSv1.2 TLSv1.3;
    client_max_body_size 8m;
    location / {
        proxy_pass http://127.0.0.1:18081;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_connect_timeout 5s;
        proxy_read_timeout 120s;
    }
}
```

Chỉ tạo symlink nếu site chưa được enable; kiểm tra `nginx -t` rồi mới reload:

```bash
ln -s /etc/nginx/sites-available/finance-admin-staging /etc/nginx/sites-enabled/finance-admin-staging
nginx -t && systemctl reload nginx
curl --fail https://admin-staging-dongfinance.zaabinh.id.vn/health
```

Giữ Cloudflare Full (strict). Bypass cache cho `/api/*`, `/health`, HTML và các route đăng nhập;
không cache response có token hoặc dữ liệu quản trị. Container web proxy `/api/` về backend
trước SPA fallback, không đưa JWT, DB password, Resend/LLM keys vào build web hoặc biến `VITE_*`.

### 19.4. Chạy bản tích hợp và tạo quyền admin đầu tiên

Sau bootstrap mới merge release vào `develop`. Workflow build ba image cùng SHA, rồi deploy
AI → backend → Web Admin. GHCR token trên VPS phải đọc được package Web Admin mới.
Kiểm tra Flyway đã qua V14, backend readiness và web health. Chưa cấp quyền admin khi backend
chưa qua migration. Nếu CD fail sau một service, đọc log và đánh giá trạng thái từng tag;
không giả định cả bộ đã rollback.

Không có tài khoản admin mặc định. Để tạo ADMIN mới, cấu hình `ADMIN_USERNAME`, `ADMIN_EMAIL`, `ADMIN_PASSWORD` trong `/srv/dong/.env` rồi chạy `python3 ~/dong-demo-seed/manage.py admin --environment staging` theo [hướng dẫn bootstrap](DEMO_SEED.md). Helper backup trước khi tạo; tài khoản đã có chỉ được kiểm tra mật khẩu, không tự reset hoặc đổi role. Production dùng lệnh tương ứng `--environment production` trên VPS riêng và mật khẩu ngẫu nhiên riêng.

Nếu cần cấp role thủ công cho tài khoản đã tồn tại, dùng tài khoản quản trị đã đăng ký bằng luồng thông thường,
xác minh email thật, trạng thái `ACTIVE`. Trên root VPS mở psql:

```bash
cd /srv/dong
docker compose --env-file .env -f compose.yaml exec postgres sh -c \
  'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1'
```

Trong psql, nhập đúng email tài khoản được chọn; kiểm tra kết quả SELECT trước khi UPDATE:

```sql
\prompt 'Email tai khoan quan tri da xac minh: ' admin_email
SELECT id, email, role, status, email_verified
FROM fintrack.users WHERE email = :'admin_email';
UPDATE fintrack.users SET role = 'ADMIN'
WHERE email = :'admin_email' AND email_verified = true AND status = 'ACTIVE'
RETURNING id, email, role, status;
\q
```

SELECT phải trả đúng tài khoản; UPDATE phải trả đúng một dòng. Không tắt xác minh email,
không đặt mật khẩu bằng SQL. Đăng xuất/đăng nhập lại Web Admin sau khi cấp role.

Nghiệm thu trước khi coi deployment hoàn tất:

- `/health` Admin và readiness API trả UP; `/login`, `/dashboard`, tải lại route sâu không 404.
- `/api/v1/admin/dashboard`: chưa login → 401, tài khoản USER → 403, ADMIN → 200.
- Đăng nhập, refresh và đăng xuất Admin hoạt động; tài khoản thường không vào trang quản trị.
- Tạo/xem thông báo SYSTEM bằng tài khoản test, kiểm tra Android hiển thị đúng sau V14.
- Android staging mở báo cáo tháng, đổi tháng và story; số liệu khớp giao dịch test, chuyển ví không thành thu/chi.
- Voice/receipt/chat vẫn gọi AI backend, chỉ lưu sau review; draft thiếu ví không tự được gán ví.
- Kiểm tra lại OTP/Resend, API, Shortener và ba tag sau release.

`/health` web là health static; không thay các kiểm tra phân quyền và dữ liệu nêu trên.
