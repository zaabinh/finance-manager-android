# Hướng dẫn quay video Back-end

Bàn giao hai clip: **Deployment** và **API validation**. Thao tác theo các bước dưới; nhóm tự viết lời nói, thu giọng tự nhiên và làm subtitles. Không cần đọc mật khẩu/token/private key vào video.

## A. Video deployment trên VPS

| Cảnh | Thao tác cần quay | Bằng chứng phải thấy |
|---|---|---|
| 1. Phiên bản | git rev-parse HEAD, các Dockerfile/Compose liên quan | SHA thực sự đang deploy; vai trò backend, DB, Redis, AI, Admin |
| 2. Cấu hình | Cho xem tên biến và đường dẫn mount đã che giá trị | Môi trường, host ports, network, secret mount; không lộ .env |
| 3. Build/pull | Chạy đúng quy trình đã chọn | Exit code thành công, image tag gắn SHA nếu dùng staging CD |
| 4. Khởi động | docker compose ps và health | Container chạy; readiness API và web health UP |
| 5. Database | SELECT version/description/success từ flyway_schema_history | Migration thành công, DB/Redis không public |
| 6. Truy cập | Curl/Swagger, Admin qua HTTPS hoặc tunnel đã mô tả | Request vào backend trên VPS, không nhầm backend localhost |
| 7. Dữ liệu | Server reviewer chạy bootstrap_demo.py tự tạo DB/schema/nạp SQL; staging dùng extension sau backup | Main có 4 ví, totals và 3 trạng thái ngân sách |
| 8. Bền vững | Restart backend rồi login lại | Dữ liệu còn, ứng dụng sẵn sàng |
| 9. Phục hồi | Chỉ ra backup, rollback image, secret mount | Không down -v/truncate staging để chữa lỗi |

**Quay trên server reviewer mới:** làm đầy đủ [REPRODUCIBILITY_SERVER.md](REPRODUCIBILITY_SERVER.md), không chạy /usr/local/sbin/dong-deploy-staging của nhóm.

**Quay trên Vultr staging hiện có:** [VULTR_STAGING_GUIDE.md](../deployment/VULTR_STAGING_GUIDE.md) là runbook chính, [CD_STAGING.md](../deployment/CD_STAGING.md) giải thích CI/SSH. Dùng /srv/dong hiện có. Không copy Compose demo-local sang /srv/dong vì nó dùng dev auth và volume khác.

Deploy script staging nhận `<service> <40-char-sha>` với service `ai-service|backend|web-admin`. SHA phải có image GHCR đã build. Script kiểm tra OCI revision và readiness, không phải đường dẫn Git clone. Quay thao tác đã được người phụ trách server cho phép; bộ tài liệu này không tự deploy.

## A1. Nạp SQL vào staging sau khi đã kiểm thử local

**Trạng thái thực tế:** staging được bổ sung từ bản10/12 lên đủ **29/12/2026** theo quyết định mới của Bình; xem [STAGING_STATUS.md](STAGING_STATUS.md). Dùng `extend_demo.sql` cho bộ đã có, không reset rồi seed lại.

Trước 29/12, phải truyền rõ `DEMO_ALLOW_FUTURE=DEMO_2026_12_29`. Ngoại lệ này chỉ dành cho namespace `student-2026` với cutoff29/12; các bộ staging khác vẫn bị chặn future. Report vẫn cắt tại `snapshotAt` thật, còn Dashboard/ngân sách tính các dòng POSTED tương lai đã nạp.

Trên máy quản trị, lấy `extend_demo.sql`, `verify_demo.sql`, `expected.json` từ **đúng SHA đã kiểm thử**; mỗi SQL độc lập. Copy vào `$HOME/dong-demo` trên VPS. SQL yêu cầu schema V1–V18; nếu staging đã nâng schema thì đối chiếu tương thích trước. Server reviewer mới chỉ cần chạy bootstrap theo [REPRODUCIBILITY_SERVER.md](REPRODUCIBILITY_SERVER.md); các lệnh `/srv/dong` dưới đây chỉ cho staging hiện hữu.

Từ /srv/dong, backup trước khi nạp:

~~~bash
umask 077
mkdir -p "$HOME/dong-demo-backups"
DEMO_BACKUP_DIR="$(mktemp -d "$HOME/dong-demo-backups/dec29-XXXXXXXX")"
docker compose --env-file .env -f compose.yaml exec -T postgres \
  sh -c 'exec pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' \
  > "$DEMO_BACKUP_DIR/before.dump"
test -s "$DEMO_BACKUP_DIR/before.dump"
docker compose --env-file .env -f compose.yaml exec -T postgres pg_restore --list \
  < "$DEMO_BACKUP_DIR/before.dump" > /dev/null
sha256sum "$DEMO_BACKUP_DIR/before.dump"
~~~

Mỗi lần chạy tạo thư mục backup mới, không ghi đè bản cũ. Đối chiếu tên DB qua lệnh chỉ đọc:

~~~bash
docker compose --env-file .env -f compose.yaml exec -T postgres \
  sh -c 'exec psql -X -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Atc "SELECT current_database()"'
~~~

Đặt DEMO_EXPECTED_DATABASE bằng **tên staging chính xác vừa xác minh**, không tự suy từ ví dụ. Script đòi tên có staging và từ chối prod. Extension không cần mật khẩu/hash vì không tạo hay sửa tài khoản.

~~~bash
export DEMO_ENV=staging
export DEMO_EXPECTED_DATABASE='<TEN_DB_STAGING_DA_XAC_MINH>'
export DEMO_CONFIRM_STAGING=I_UNDERSTAND_DEMO_DATA
export DEMO_ALLOW_FUTURE=DEMO_2026_12_29
# Với bộ cũ: chạy migration đăng nhập trước khi extension/verifier dùng username mới.
docker compose --env-file .env -f compose.yaml exec -T \
  -e DEMO_ENV -e DEMO_EXPECTED_DATABASE -e DEMO_CONFIRM_STAGING -e DEMO_ALLOW_FUTURE \
  postgres sh -c 'exec psql -X -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -f -' \
  < "$HOME/dong-demo/update_demo_login.sql"
docker compose --env-file .env -f compose.yaml exec -T \
  -e DEMO_ENV -e DEMO_EXPECTED_DATABASE -e DEMO_CONFIRM_STAGING -e DEMO_ALLOW_FUTURE \
  postgres sh -c 'exec psql -X -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -f -' \
  < "$HOME/dong-demo/extend_demo.sql"
docker compose --env-file .env -f compose.yaml exec -T \
  -e DEMO_ENV -e DEMO_EXPECTED_DATABASE -e DEMO_CONFIRM_STAGING -e DEMO_ALLOW_FUTURE \
  postgres sh -c 'exec psql -X -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -f -' \
  < "$HOME/dong-demo/verify_demo.sql"
unset DEMO_ALLOW_FUTURE
~~~

Extension kiểm tra baseline10/12, khóa bảng trong transaction ngắn rồi chỉ thêm transactions/entries thiếu; không đổi mật khẩu, user thật hoặc các dòng thêm qua app. Nếu dòng baseline đã sửa/thiếu, toàn bộ extension rollback. Có baseline event cho phần fixture mới để tránh phát lại cảnh báo lịch sử, không tạo Inbox/delivery giả. Chạy lại extension là no-op. `verify_demo.sql` kiểm tra baseline chính xác nên sẽ fail nếu có thêm dữ liệu app; extension vẫn có kiểm tra subset và ledger riêng. Không reset staging để làm verifier PASS.

Nếu dựng một staging mới chưa có nhóm demo, dùng `seed_demo.sql` sau khi DB/Flyway đã sẵn sàng, với cùng các xác nhận trên và `DEMO_PASSWORD_HASH` BCrypt cost12 nhập kín từ `hash_password.py`; thêm `-e DEMO_PASSWORD_HASH` vào `compose exec`. Seed từ chối nhóm demo tồn tại khác baseline. Không chạy `admin_local.sql` hoặc reset local trên staging.

Đăng nhập phone bằng main sau khi producer đã baseline; chạy các cảnh live sau bước verify. Chỉ bật gửi tới địa chỉ/thiết bị thực sự do nhóm kiểm soát. @example.com không dùng để thử nhận mail.

## B. Video API validation — Postman hoặc Swagger

Mở Swagger tại `<BASE-URL>/swagger-ui/index.html` hoặc cấu hình Postman environment:

| Biến | Local / reviewer tunnel | Staging |
|---|---|---|
| BASE-URL | http://127.0.0.1:18092 | https://api-staging-dongfinance.zaabinh.id.vn |
| username | demo_student_2026_crud | cùng username nếu đã seed namespace mặc định |
| password | Password đã nhập khi seed, kiểu secret | Password runtime của staging |
| access_token | Lấy từ login, giữ private | Lấy đúng môi trường |
| wallet_id/category_id | Đọc từ API của user đang login | Không dùng ID local cho staging |

Không có collection export JSON mới được tạo trong đợt này; có thể dùng Swagger hoặc collection dong-finance hiện có. Đổi environment trước khi gửi. Không export current values chứa secrets hoặc bật console in token lên màn hình.

Login: `POST /api/v1/auth/login` với `usernameOrEmail`, `password`, `rememberMe=true`; token lấy tại `response.token.accessToken`. Swagger dùng Authorize/Bearer. API auth response và finance response không cùng một envelope; không tự đoán đều có data.

| Case | Request | Kỳ vọng / điều cần chứng minh |
|---|---|---|
| Health | GET /actuator/health/readiness | 200, UP |
| Thiếu auth | GET /api/v1/wallets không Bearer | 401 |
| USER hợp lệ | GET /api/v1/wallets, /categories | 200, chỉ dữ liệu user hiện tại |
| Dashboard | GET /api/v1/dashboard?month=2026-12 | 200, assets và flow đúng phạm vi |
| Báo cáo | GET /api/v1/analytics?month=2026-11 | Thu7.500.000, chi4.900.000; kiểm tra categories/weeks/budgets |
| Query sai | GET /api/v1/analytics?month=abc | 400 |
| Amount sai | POST transaction amountMinor=0, các field khác hợp lệ | 422, validation error; ledger không đổi |
| Thiếu tiền | POST EXPENSE lớn hơn balance ví CRUD | 409 WALLET_INSUFFICIENT_FUNDS |
| Role sai | USER gọi GET /api/v1/admin/dashboard | 403 |
| Khác owner | User khác GET một transaction của main | 404, không lộ bản ghi |
| Tạo hợp lệ | POST INCOME trên CRUD với UUID clientRequestId mới | 201; một transaction, một entry |
| Replay | Gửi lại chính payload/key vừa tạo | 200, cùng transactionId, không cộng tiền lần hai |
| Key conflict | Đổi amount, giữ clientRequestId | 409 TRANSACTION_REQUEST_CONFLICT |
| Update | PUT transaction vừa tạo với field hợp lệ | 200, delta/số dư cập nhật đúng |
| Void | DELETE transaction vừa tạo, rồi DELETE lần nữa | 204, đảo ảnh hưởng đúng một lần |
| Admin | ADMIN gọi dashboard/users | 200, thống kê không được thay bằng số cứng |

Ví dụ tạo trên **CRUD** sau khi đã lấy wallet/category INCOME thuộc đúng user:

~~~json
{
  "transactionType": "INCOME",
  "amountMinor": 50000,
  "categoryId": "<ID_DANH_MUC_LUONG_CUA_CRUD>",
  "walletId": "<ID_VI_NGAN_HANG_CUA_CRUD>",
  "occurredAt": "<ISO_8601_TIMESTAMP_THOI_DIEM_TEST_CO_TIMEZONE>",
  "note": "API validation demo",
  "payee": "Cong viec lam them",
  "clientRequestId": "<UUID_MOI_VA_GIU_NGUYEN_KHI_REPLAY>"
}
~~~

Chụp số dư trước/sau và transactionId; cùng một request replay phải giữ ID. Không bấm lại Generate UUID khi kiểm thử replay. Không dùng một biến request ID cho nhiều thao tác độc lập.

SQL-seeded transactions có client_request_id/fingerprint NULL như dữ liệu legacy hợp lệ; **test POST idempotency bằng giao dịch mới qua API**, không gán key/fingerprint giả vào các dòng seed.

Sau CRUD/void, verifier baseline có thể fail vì đã có thêm dòng hoặc trạng thái VOIDED. Đây là audit history thật, không phải lý do xóa rows trên staging. Nếu cần quay lại, dùng account/namespace khác hoặc reset local có chủ đích.

## C. Dữ liệu nào cần kiểm tra sau deployment

- API đúng SHA, migrations đủ, readiness UP.
- Main: 165 transactions, 4 ví, 6 EXPENSE categories + 3 INCOME categories.
- Admin: nhóm synthetic thêm 13 USER; trên staging tổng là dữ liệu thật đang có + nhóm mới, không nhất thiết bằng13.
- Notification: baseline không spam lịch sử. Chi mới gần ngưỡng Đi lại để kiểm tra Inbox rồi tray thật.
- AI: request thật mới tăng usage, không seed counters. Bạn demo phần AI trên điện thoại.
- Email/FCM: ghi bằng chứng riêng, đừng coi accepted/SENT là thiết bị đã nhận.

Tài liệu này là checklist kiểm chứng, không phải lời thoại. Mỗi người tự thuyết minh và tự làm subtitles theo rubric.
