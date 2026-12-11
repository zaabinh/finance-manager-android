# Reviewer tái lập Đồng trên server riêng

Mục tiêu: từ một checkout được chỉ định, reviewer tự build và chạy PostgreSQL + Redis + backend + Web Admin, nạp cùng SQL và kiểm chứng bằng HTTP. AI service có bước riêng khi reviewer có provider credential. Không cần quyền vào Vultr/GHCR/Firebase của nhóm.

## 0. Nhóm bàn giao gì

- Repository và **SHA đầy đủ của commit có bộ demo này**; SHA nền lúc chuẩn bị là `4aa0035`, không thay thế SHA bàn giao.
- SQL `scripts/demo/sql/seed_demo.sql`, `verify_demo.sql`, `expected.json` và tài liệu này.
- Video/README ghi SHA, ngày seed, timezone, phiên bản Docker/Compose và các tích hợp đã bật.
- APK có flavor/endpoint ghi rõ, hoặc source để reviewer build devDebug.
- Credential của reviewer do reviewer tự đặt. Không gửi .env/JWT/private key/FCM service account của nhóm.

**Maintainer phải commit/push bộ demo trước khi giao link clone.** Nếu đang review bản chưa publish, cung cấp archive đầy đủ cùng checksum; không yêu cầu reviewer clone develop rồi tìm các file chưa được đưa lên Git.

## 1. Máy chủ và công cụ

Hướng dẫn cho Ubuntu 24.04 LTS amd64, user có quyền Docker, Git, curl, Python 3.11+ và venv. Nếu chưa có Docker Engine/Compose plugin, dùng [hướng dẫn chính thức của Docker](https://docs.docker.com/engine/install/ubuntu/). Không chạy lại bước cài Docker lên máy đã có dịch vụ mà chưa kiểm tra.

~~~bash
sudo apt-get update
sudo apt-get install -y git curl python3 python3-venv
docker version
docker compose version
python3 --version
~~~

Dùng user thuộc nhóm Docker hoặc root; nếu vừa thay nhóm thì đăng nhập SSH lại. Không dùng docker prune, không xóa volume dùng chung.

## 2. Checkout đúng phiên bản

Thay URL nếu repository được chuyển và thay REVIEW_SHA bằng 40 ký tự của bản bàn giao.

~~~bash
git clone https://github.com/zaabinh/finance-manager-android.git "$HOME/dong-review"
cd "$HOME/dong-review"
REVIEW_SHA='<SHA_40_KY_TU_DA_DUOC_BAN_GIAO>'
git checkout --detach "$REVIEW_SHA"
git rev-parse HEAD
git status --short
test -f scripts/demo/sql/seed_demo.sql
~~~

Nếu thư mục đã tồn tại, kiểm tra trước; không clone đè hoặc reset --hard lên phần việc khác.

## 3. Dựng stack độc lập

Tất cả lệnh từ Git root. Nhập DB password vào prompt, không gõ literal vào history/video:

~~~bash
python3 -m venv scripts/demo/.venv
scripts/demo/.venv/bin/python -m pip install -r scripts/demo/requirements.txt
export DEMO_DB_PASSWORD="$(scripts/demo/.venv/bin/python -c 'import getpass; print(getpass.getpass("Local demo PostgreSQL password: "))')"
scripts/demo/.venv/bin/python scripts/demo/bootstrap_demo.py
docker compose --env-file scripts/demo/.env.example -p dong-demo-student -f scripts/demo/compose.yaml ps
curl --fail http://127.0.0.1:18092/actuator/health/readiness
curl --fail http://127.0.0.1:18093/health
~~~

`bootstrap_demo.py` hỏi thêm mật khẩu tài khoản demo (nhập kín), build và đợi readiness tối đa 5 phút rồi tự nạp SQL đã commit, tạo ADMIN và chạy verifier. Chỉ khi tất cả bước thành công mới in PASS. Không cần tạo database/tables thủ công hay chạy seed riêng.

Trên volume mới, PostgreSQL tạo database `dong_demo_student_2026` từ `POSTGRES_DB`; backend chạy Flyway V1–V18 để tạo schema; `seed_demo.sql` tạo bộ dữ liệu đã chốt **01/11–29/12/2026**, kể cả khi ngày chạy sớm hơn 29/12. SQL seed không tự sao chép DDL: Flyway là nguồn schema duy nhất. Backend dev tạo JWT key riêng khi khởi động. Không copy JWT/DB volume staging.

Chạy lại cùng lệnh bootstrap sẽ giữ mật khẩu và dữ liệu đã có nếu baseline còn nguyên. Nếu đã thao tác app, seed dừng thay vì ghi đè; xem bước reset local ở mục 8. Dùng lại đúng DB password của volume cũ; đổi biến môi trường không tự đổi password PostgreSQL.

| Thành phần | Truy cập trên server | Vai trò |
|---|---|---|
| API | 127.0.0.1:18092 | Spring Boot, Swagger |
| Web Admin | 127.0.0.1:18093 | Nginx phục vụ web và proxy /api tới backend:8080 |
| PostgreSQL | 127.0.0.1:15449 | DB dong_demo_student_2026 |
| Redis | Chỉ network Compose | Auth rate limit/session support |
| ai-service | Profile ai, internal8000 | Provider thật, khi tự cấu hình |

Các host port bind loopback. Truy cập từ máy cá nhân qua SSH tunnel ở bước 6, không mở PostgreSQL/Redis ra Internet. Giữ nguyên project name để network và volume nhất quán.

## 4. Tài khoản được tạo tự động

~~~bash
scripts/demo/.venv/bin/python scripts/demo/verify_demo.py
~~~

Bootstrap ở bước3 đã tạo13 USER và1 ADMIN riêng. Main đăng nhập **`demouser123` / `Demo@123`**. Onboarding `demo_student_2026_fresh`, CRUD `demo_student_2026_crud`, ADMIN `demo_student_2026_admin` dùng mật khẩu tài khoản phụ đã nhập ở bootstrap khi tạo mới; chạy lại giữ mật khẩu phụ cũ. Main cũ được đổi tên/mật khẩu tự động, giữ cùng ID và dữ liệu tài chính. Xem ID còn lại trong `scripts/demo/sql/expected.json`. Tất cả dữ liệu này là fixture synthetic; không chứng minh quy trình nhận OTP.

Nếu cần nạp SQL thủ công thay cho bootstrap, đoạn dưới minh họa tạo ADMIN riêng **chỉ trong dedicated local/demo DB này**:

~~~bash
export DEMO_ENV=local
export DEMO_EXPECTED_DATABASE=dong_demo_student_2026
export DEMO_PASSWORD_HASH="$(scripts/demo/.venv/bin/python scripts/demo/hash_password.py)"
docker compose --env-file scripts/demo/.env.example -p dong-demo-student -f scripts/demo/compose.yaml exec -T \
  -e DEMO_ENV -e DEMO_EXPECTED_DATABASE -e DEMO_PASSWORD_HASH \
  postgres psql -X -U dong_demo -d dong_demo_student_2026 -v ON_ERROR_STOP=1 -f - \
  < scripts/demo/sql/admin_local.sql
unset DEMO_PASSWORD_HASH
~~~

Login Web Admin bằng ADMIN ở trên. Cách thủ công cho phép đặt password ADMIN riêng. Không promote main/CRUD, không chạy admin_local.sql trên staging.

SQL là entry point độc lập. Nếu không muốn dùng Python runner để nạp, thay admin_local.sql bằng seed_demo.sql trong lệnh psql trên, với BCrypt cost12 lấy từ hash_password.py. Không đặt plaintext password vào SQL.

## 5. Kiểm chứng thật

~~~bash
scripts/demo/.venv/bin/python -m unittest discover -s scripts/demo -p 'test_*.py' -v
scripts/demo/.venv/bin/python scripts/demo/integration_demo.py
curl --fail http://127.0.0.1:18092/v3/api-docs -o /tmp/dong-openapi.json
~~~

- Unit test kiểm tra ngày, tiền, double-entry, transfer và các risk states.
- Integration dùng namespace integration-* riêng, chạy SQL và login/API thật; không tạo transaction bằng AI. Sau khi hoàn thành, nó dọn fixture test riêng.
- Main baseline: 4 ví, tổng tài sản 9.750.000, khả dụng 5.350.000. Xem [EXPECTED_RESULTS.md](EXPECTED_RESULTS.md).
- Main/fresh/CRUD sẽ thay đổi nếu reviewer thao tác live; verifier baseline sau đó fail là có chủ đích.
- Local nạp đủ đến 29/12 dù hôm nay sớm hơn. Report cắt tại snapshotAt thật nên chưa bằng tổng forecast; Integration đối chiếu đúng cutoff, không giả clock.
- Không gọi health UP là bằng chứng OTP/AI/FCM hoạt động.

## 6. Mở trên máy reviewer và Android emulator

Trên máy cá nhân, giữ terminal SSH này mở; thay user/host bằng server của reviewer:

~~~bash
ssh -N -o ExitOnForwardFailure=yes \
  -L 18092:127.0.0.1:18092 \
  -L 18093:127.0.0.1:18093 \
  -L 8080:127.0.0.1:18092 \
  reviewer@SERVER_IP
~~~

Mở `http://127.0.0.1:18093` (Admin), `http://127.0.0.1:18092/swagger-ui/index.html` (Swagger). Cổng8080 ở workstation dành cho dev Android emulator. Nếu cổng đã bị dùng, dùng workstation khác hoặc xử lý xung đột có chủ đích; không dừng stack khác tự động.

Từ checkout trên máy có Android Studio/SDK36, build flavor dev:

~~~powershell
cd android
./gradlew.bat :app:assembleDevDebug
adb install -r app/build/outputs/apk/dev/debug/app-dev-debug.apk
~~~

Với Linux dùng `./gradlew`. Emulator truy cập host qua `10.0.2.2:8080`, sau đó tunnel đến backend trên server. **BASE_URL dev đang hardcode đúng địa chỉ đó**. APK staging hiện tại hardcode API staging của nhóm; không tự đổi endpoint theo server reviewer. Điện thoại thật không dùng được 10.0.2.2; muốn dùng server riêng trên phone cần endpoint HTTPS phù hợp và build lại cấu hình/network policy. adb reverse đơn thuần không thay BASE_URL/cleartext policy.

## 7. Bật AI service thật nếu cần tái lập phần AI

Reviewer tự có credential provider OpenAI-compatible và model hỗ trợ tác vụ cần kiểm chứng. Chỉ dùng nguồn/quota được reviewer cho phép.

~~~bash
export DEMO_AI_ENABLED=true
export DEMO_AI_INTERNAL_TOKEN="$(scripts/demo/.venv/bin/python -c 'import secrets; print(secrets.token_urlsafe(36))')"
read -r -p 'Provider base URL (including its API prefix): ' DEMO_LLM_BASE_URL
export DEMO_LLM_BASE_URL
read -r -p 'Model ID: ' DEMO_LLM_MODEL
export DEMO_LLM_MODEL
read -r -s -p 'Provider API key: ' DEMO_LLM_API_KEY
printf '\n'
export DEMO_LLM_API_KEY
docker compose --env-file scripts/demo/.env.example -p dong-demo-student -f scripts/demo/compose.yaml --profile ai up -d --build
docker compose --env-file scripts/demo/.env.example -p dong-demo-student -f scripts/demo/compose.yaml exec -T ai-service \
  python -c 'import urllib.request; print(urllib.request.urlopen("http://127.0.0.1:8000/health").read().decode())'
~~~

Cùng internal token được truyền vào backend và ai-service; service8000 không publish host port. Provider đặt openai_compat, không chuyển sang mock để coi là inference thật. Health chỉ kiểm tra service; dùng Android thao tác thực tế, kiểm tra model và kết quả có ý nghĩa. Không có script dựng sẵn giao dịch AI trong bộ demo.

Core không bật AI thì endpoint AI trả503 AI_UNAVAILABLE theo thiết kế. Xem [AI_CONTRACT](../api/AI_CONTRACT.md) và [AI deployment](../deployment/AI_STAGING.md) để đối chiếu cấu hình/provider và timeouts.

OTP/email và FCM là tích hợp độc lập, cần domain/sender/key hoặc Firebase project của reviewer. Dùng [Firebase guide](../deployment/FIREBASE_PUSH.md) và [notification deployment](../deployment/NOTIFICATIONS.md), với secret mount riêng trên server reviewer. Không sao chép key của nhóm. Việc bootstrap account verified không thay cho kiểm thử email thật.

## 8. Restart, lưu bằng chứng và dọn local

~~~bash
git rev-parse HEAD
docker version
docker compose version
docker compose --env-file scripts/demo/.env.example -p dong-demo-student -f scripts/demo/compose.yaml images
docker compose --env-file scripts/demo/.env.example -p dong-demo-student -f scripts/demo/compose.yaml restart backend
curl --fail http://127.0.0.1:18092/actuator/health/readiness
~~~

Chờ readiness và đăng nhập lại vì JWT dev key thay khi restart; dữ liệu PostgreSQL còn trong volume.

Muốn reset đúng nhóm USER demo để quay lại từ đầu:

~~~bash
scripts/demo/.venv/bin/python scripts/demo/reset_demo.py --confirm
scripts/demo/.venv/bin/python scripts/demo/seed_demo.py
~~~

Reset giữ ADMIN riêng và user ngoài nhóm. Muốn dừng stack và giữ volume:

~~~bash
docker compose --env-file scripts/demo/.env.example -p dong-demo-student -f scripts/demo/compose.yaml down
~~~

Không dùng staging deploy script trên reviewer server: nó gắn với /srv/dong và GHCR của nhóm. Nếu reviewer cần public HTTPS thay vì tunnel, tự đặt domain/reverse proxy TLS cho cổng18092/18093; giữ DB/Redis private. Đây là bước tích hợp domain riêng, không phải điều kiện để tái lập core qua SSH.

## Tiêu chí đạt cho video Reproducibility

Reviewer thấy SHA → một lệnh `bootstrap_demo.py` → build từ source → database mới → Flyway → readiness → SQL tự nạp → verifier PASS → login Admin/Android → restart vẫn có data. Chạy integration riêng để kiểm chứng API/live notification. Ghi rõ AI/OTP/FCM đã kiểm chứng bằng credential thật hay đang chưa cấu hình. Nhóm tự thuyết minh bằng giọng thật và tự làm subtitles.
