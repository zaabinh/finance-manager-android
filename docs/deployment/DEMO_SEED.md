# Account bootstrap và demo staging

Lưu mật khẩu thật trong `/srv/dong/.env` của từng VPS, quyền `0600`. Không commit hoặc truyền mật khẩu qua command line. `.env.example` chỉ chứa biến trống.

- `DEMO_USERNAME`, `DEMO_PASSWORD`, `DEMO_NAMESPACE`, `DEMO_AS_OF`: **chỉ staging**. Cutoff phải trước hôm nay theo giờ Việt Nam và nằm trong 2026-12-01…2026-12-31 (dữ liệu tháng 11–12/2026); đủ cả tháng 12 khi seed từ 01/01/2027.
- `ADMIN_USERNAME`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`: staging và production. Production dùng mật khẩu ngẫu nhiên riêng. Tài khoản đã có chỉ được kiểm tra mật khẩu, không tự reset hoặc đổi role.

## Build và kiểm thử

```bash
docker build -t finance-manager-demo-seed:2026.12.12-env1 deploy/demo-seed
docker build -t finance-manager-backend:demo-seed-test backend
DEMO_TEST_BACKEND_IMAGE=finance-manager-backend:demo-seed-test python3 -m unittest discover -s deploy/demo-seed/tests -v
```

PowerShell: đặt `$env:DEMO_TEST_BACKEND_IMAGE='finance-manager-backend:demo-seed-test'` trước unittest. Tests dùng PostgreSQL riêng, Flyway thật, kiểm tra ledger, backup/restore, rollback, guards và giữ mật khẩu hiện có.

## Cài trên VPS

Chuyển image qua `docker save`, `scp`, `docker load`. Copy `manage.py` và `run.sh` cùng thư mục `~/dong-demo-seed/`. Trên VPS cài mới có thể build và chạy trực tiếp từ checkout đúng release (root): `docker build -t finance-manager-demo-seed:2026.12.12-env1 <checkout>/deploy/demo-seed`, rồi `python3 <checkout>/deploy/demo-seed/manage.py ...`; state và backup nằm ở `~/.local/state/dong-demo-seed/` của user chạy lệnh. Host cần Python 3, Docker, Bash và flock; không cần thư viện seed Python trên host.

Helper kiểm tra project/profile/database, đọc `.env` qua mount chỉ đọc và chỉ truyền biến cần thiết vào container UID 10001. File tạm chứa credentials có quyền `0600` và được xóa sau lệnh account. Container chạy một lần, không tự seed khi backend restart.

Trong hai video staging, dùng cùng image/helper này: Backend Video chỉ redeploy và giữ dữ liệu hiện tại; Reproduce Video chạy lệnh `seed` sau Flyway/READY trên DB mới. “Docker tự nạp dataset theo lệnh” không có nghĩa seed tự chạy cùng `compose up`; source chưa có hook đó. Không thêm SQL seed ngoài container để thay thế.

```bash
python3 ~/dong-demo-seed/manage.py admin --environment staging
python3 ~/dong-demo-seed/manage.py demo-credentials --environment staging
# Chỉ trên VPS production riêng:
python3 ~/dong-demo-seed/manage.py admin --environment production
```

Admin bootstrap backup DB và kiểm tra `pg_restore --list` trước khi tạo ADMIN. Không tạo dữ liệu tài chính, không đổi tài khoản khác, không restart backend. Username/email trùng hoặc mật khẩu không khớp sẽ dừng.

`demo-credentials` chỉ kiểm tra tài khoản demo đã có, không sửa ledger. Dùng lệnh này khi thành viên khác đang test `demouser123`.

## Baseline demo mới, chỉ staging

```bash
python3 ~/dong-demo-seed/manage.py seed --environment staging
python3 ~/dong-demo-seed/manage.py verify --environment staging
```

Helper đọc lại `.env` mỗi lần, tạo file dẫn xuất `~/.local/state/dong-demo-seed/seed.env`; backup trong `backups/` cùng vị trí. Không gọi trực tiếp `run.sh` để thay đổi cấu hình. `DEMO_USERNAME` đặt username tài khoản chính; tài khoản phụ dùng cùng `DEMO_PASSWORD`. Rerun giữ nguyên mật khẩu có sẵn.

Nếu baseline đã được chỉnh sửa tương tác hoặc username/email trùng, seed dừng, không reset để ép verify thành công. Không seed đè lên dữ liệu demo đang sử dụng. Demo cũ có thể có cutoff khác baseline container; kiểm tra credentials giữ nguyên cutoff và giao dịch cũ.
