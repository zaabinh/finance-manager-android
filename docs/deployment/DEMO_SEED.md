# Seed dữ liệu demo bằng container trên staging

Chạy một lần rồi thoát; không cần cài Python trên VPS. Container không nằm trong luồng deploy backend và không tự seed khi restart/deploy ứng dụng.

## 1. Điều kiện

- VPS staging có Docker, Bash, OpenSSL, `flock` và tài khoản được phép chạy Docker.
- Stack hiện có mang project `dong-staging`, container `dong-staging-postgres-1` / `dong-staging-backend-1`, network `dong-staging_default`.
- Backend đang chạy profile **staging**, database có tên chứa `staging` và không chứa `prod`, Flyway đủ V1–V18.
- Không dùng VPS production. Không đổi tên project/database production để vượt guard.

`run.sh` đối chiếu project, profile, network và database trước khi chạy. Container kiểm tra lại database thật và schema. Đây là chốt chặn thao tác nhầm, không phải ranh giới bảo mật chống người đã có quyền Docker/DB admin.

## 2. Build và kiểm thử local

Tại Git root:

```bash
docker build -t finance-manager-demo-seed:2026.12.12 deploy/demo-seed
docker build -t finance-manager-backend:demo-seed-test backend
DEMO_TEST_BACKEND_IMAGE=finance-manager-backend:demo-seed-test \
  python3 -m unittest discover -s deploy/demo-seed/tests -v
```

Windows PowerShell:

```powershell
docker build -t finance-manager-demo-seed:2026.12.12 deploy/demo-seed
docker build -t finance-manager-backend:demo-seed-test backend
$env:DEMO_TEST_BACKEND_IMAGE='finance-manager-backend:demo-seed-test'
python -m unittest discover -s deploy/demo-seed/tests -v
```

Tests tạo network và PostgreSQL/Redis/backend biệt lập, không publish port; dùng Flyway thật trong backend, không giả bảng migration. Kiểm tra seed, rerun giữ mật khẩu, số dư/ledger, collision, dữ liệu đã sửa, rollback nguyên tử, chặn production/future/schema lạ, và backup/restore vào DB test riêng. Containers/network test được dọn sau khi chạy.

## 3. Chuyển image đã kiểm thử lên staging

Không cần public image hoặc cung cấp GHCR token. Ví dụ từ PowerShell:

```powershell
$seedArchive = Join-Path $env:TEMP 'dong-demo-seed-2026.12.12.tar'
docker save --output $seedArchive finance-manager-demo-seed:2026.12.12
scp $seedArchive dong-staging:~/dong-demo-seed-2026.12.12.tar
ssh dong-staging 'mkdir -p ~/dong-demo-seed; chmod 700 ~/dong-demo-seed; docker load -i ~/dong-demo-seed-2026.12.12.tar'
scp deploy/demo-seed/run.sh dong-staging:~/dong-demo-seed/run.sh
ssh dong-staging 'chmod 700 ~/dong-demo-seed/run.sh'
```

Lưu image ID ở local và staging bằng `docker image inspect --format '{{.Id}}' finance-manager-demo-seed:2026.12.12` để xác nhận image đã test chính là image được chuyển lên. Archive chỉ chứa công cụ và dữ liệu giả, không chứa credentials. Trước khi dùng tag cho release tiếp theo, tăng version; không âm thầm thay image đã triển khai dưới cùng tag.

## 4. Seed bằng một lệnh

Trên **VPS staging**, tài khoản `deploy`:

```bash
bash ~/dong-demo-seed/run.sh
```

Lần đầu, helper:

1. Kiểm tra đúng stack staging đang chạy; không dừng/recreate ứng dụng.
2. Tạo file riêng `~/.local/state/dong-demo-seed/seed.env`, quyền `0600`, thư mục `0700`. Đọc DB credentials từ metadata của container đã có, tạo mật khẩu demo ngẫu nhiên mới; không in secrets ra terminal.
3. Cố định cutoff thành ngày hôm qua theo giờ Việt Nam, tối đa 31/12/2026, để không có transaction tương lai và lần chạy lại dùng đúng baseline.
4. Dump database vào `backups/` riêng, kiểm tra mục lục bằng PostgreSQL 17 `pg_restore`, sau đó mới cho phép seed.
5. Ghi toàn bộ fixture trong một transaction và verify baseline/ledger; lỗi thì rollback. Container chạy UID 10001, root filesystem chỉ đọc, không publish port và không mount Docker socket.

Kết quả JSON in namespace, cutoff, username chính và số dư dự kiến, **không in mật khẩu**. Người vận hành đọc `DEMO_PASSWORD` trong file riêng bằng editor kín rồi gửi credentials reviewer qua kênh riêng:

```bash
nano ~/.local/state/dong-demo-seed/seed.env
```

Không sao chép toàn bộ file này cho reviewer: nó còn chứa DB password. Reviewer chỉ cần username/password demo và APK staging. Không upload file này lên Git, chat, Postman public environment hoặc CI artifact.

Namespace mặc định `reviewer-2026`, username chính `demo_reviewer_2026_main`. Dữ liệu gồm 13 tài khoản USER tổng hợp (có tài khoản fresh/CRUD, LOCKED/DISABLED để kiểm thử), danh mục, ví, ngân sách và ledger tháng 11/12/2026. Không tạo ADMIN, session, FCM token, AI usage hoặc fake delivery. Thông báo của các tài khoản mới mặc định tắt để không phát notification/email khi seed; không thay cờ thông báo toàn server.

## 5. Chạy lại và bộ reviewer mới

Kiểm tra mà không ghi:

```bash
bash ~/dong-demo-seed/run.sh verify
```

Chạy seed lại với file env cũ sẽ giữ nguyên dữ liệu và password nếu baseline còn đúng. Nó **từ chối** ghi đè nếu reviewer đã sửa profile, ví hoặc giao dịch; không dùng công cụ này để reset tài khoản đã tương tác.

Để tạo bộ mới, dùng state directory và namespace khác; tên namespace chỉ chứa chữ thường, số, dấu gạch ngang, tối đa 28 ký tự:

```bash
DEMO_SEED_STATE_DIR="$HOME/.local/state/dong-demo-reviewer-b" \
DEMO_NAMESPACE=reviewer-b \
bash ~/dong-demo-seed/run.sh
```

File env được tạo một lần. Đổi biến ngoài shell không đổi namespace/cutoff của file đã có. Không sửa cutoff của baseline đã seed để nâng cấp dữ liệu; dùng bộ mới. Dataset này dành cho kịch bản cuối năm 2026, không tự chuyển lịch sử sang các tháng/năm khác. Các bộ demo cũ như `demouser123` không bị sửa hoặc tiếp quản.

## 6. Backup và lỗi thường gặp

- Backup nằm trong `~/.local/state/dong-demo-seed/backups/`, chứa **toàn bộ dữ liệu staging**, không chỉ tài khoản demo. Giữ quyền riêng tư, mã hóa khi chuyển ra ngoài và áp dụng retention phù hợp.
- Backup có thể thành công rồi seed bị từ chối vì baseline đã sửa. Không restore cả database staging để làm verifier PASS; điều đó sẽ ảnh hưởng người dùng khác.
- Container seed không cung cấp lệnh xóa/reset. Muốn dọn tài khoản cũ phải review riêng phạm vi dữ liệu và backup.
- Credentials DB đổi: cập nhật file env riêng cho đúng credentials, không xóa file một cách máy móc vì sẽ tạo mật khẩu demo mới nhưng không đổi mật khẩu tài khoản đã tồn tại.
- Phiên bản schema khác V18: cập nhật và kiểm thử công cụ trên DB local trước; không sửa migration history để vượt guard.
- Không chạy job song song với deploy/migration/reset staging. `flock` khóa job cùng state directory, advisory lock khóa namespace trong transaction.

## 7. Source và scripts cũ

Source được duy trì tại `deploy/demo-seed/`: `dataset.py` là generator duy nhất của luồng container; `seed.py` là entrypoint trong image, `run.sh` là helper trên VPS. Python chỉ cần ở môi trường build/test, không cần trên host staging để seed.

Các entrypoint Python demo rời và bản sao generator cũ đã được thay thế. SQL snapshots trong package `Others/Database` là artifact bàn giao lịch sử, không phải source cho image và không tự được cập nhật khi chạy container. Các công cụ Python audit/deployment không liên quan vẫn được giữ nếu còn được gọi.

Không có credentials trong Docker build context, image hoặc source Git. [Docker run](https://docs.docker.com/reference/cli/docker/container/run/) và [PostgreSQL official image](https://hub.docker.com/_/postgres) là tài liệu tham khảo về runtime/client.

## 8. Kết quả triển khai ngày 12/12/2026

- Local: 9 bài integration test PASS, gồm restore backup sang DB biệt lập; backend image kiểm thử dùng Flyway thật V1–V18.
- Image `finance-manager-demo-seed:2026.12.12` có cùng ID ở local và staging: `sha256:e124f9d3f2864f7d9a93875c9c4b62c6e1df7da3a158b2fd06064120fd27f2bc`.
- Helper đã cài tại `/home/deploy/dong-demo-seed/run.sh`, chạy seed và rerun/verify đều PASS. State/cutoff được giữ trong `/home/deploy/.local/state/dong-demo-seed/seed.env`, quyền 0600; cutoff **11/12/2026**.
- Tạo 13 tài khoản USER và 163 giao dịch. Tài khoản `demo_reviewer_2026_main` có 119 giao dịch, tổng tài sản 11.221.000 VND, khả dụng 6.821.000 VND. Không có transaction tương lai trong bộ reviewer.
- Đăng nhập và GET profile/ví/lịch sử/dashboard qua HTTPS staging đều trả 200; logout trả 204. Không lưu token hoặc mật khẩu vào báo cáo.
- Đã so sánh hash dữ liệu 9 bảng thuộc 18 user có trước khi seed: giữ nguyên. Các container đang chạy giữ nguyên ID và thời điểm khởi động, không restart backend hoặc app khác.
- Không sửa cờ notification toàn server, không seed production. Hai backup trước seed được lưu riêng trong state directory, quyền 0600.
- Source mới/CI được chuẩn bị ở workspace; chưa commit/push hoặc publish GHCR trong lần triển khai này. Staging nhận image bằng `docker save/load`.
