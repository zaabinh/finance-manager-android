# Bộ dữ liệu demo sinh viên Đồng — 29/12/2026

Ngày chốt: **29/12/2026**, timezone **Asia/Ho_Chi_Minh**, tiền **VND**. Source nền: develop `4aa0035`, schema Flyway **V1–V18**.

- Main: `demouser123`, tên Nguyễn Minh, **165 giao dịch**, chi mỗi ngày 01/11–29/12 (59 ngày).
- Đăng nhập demo chính: **`demouser123` / `Demo@123`** trên staging và local. Đây là thông tin demo cố định theo yêu cầu; chỉ áp dụng main của namespace `student-2026`. ID/email và dữ liệu tài chính giữ nguyên. Các tài khoản phụ/Admin vẫn dùng mật khẩu riêng đã đặt.
- Thu mỗi tháng: lương làm thêm 3.000.000, gia đình hỗ trợ 4.000.000 thuộc Thu nhập khác, thưởng 500.000.
- Chi: tháng 11 **4.900.000**, tháng 12 đến 29/12 **4.850.000**.
- Ví: Tiền mặt/CASH, Ngân hàng/BANK, Tiết kiệm/SAVINGS, Khẩn cấp/SAVINGS.
- Sáu danh mục chi đúng yêu cầu; ba danh mục thu đều có giao dịch.
- Main + fresh/onboarding + CRUD + 10 sinh viên phụ = **13 USER**. Có 11 ACTIVE, 1 LOCKED, 1 DISABLED. Thống kê Admin đọc dữ liệu thật từ các bảng này.
- Không seed AI usage, không có tiện ích/ảnh mẫu hay script tự tạo giao dịch voice/OCR/chat. Bạn thao tác AI trên điện thoại.
- SQL bootstrap tài khoản synthetic verified và onboarding; điều này không chứng minh OTP/email hoạt động.

## Tài liệu cần mở

| Nhu cầu | File |
|---|---|
| Dữ liệu thực tế đã nạp staging đến 29/12 | [STAGING_STATUS.md](STAGING_STATUS.md) |
| Reviewer dựng lại trên server của họ | [REPRODUCIBILITY_SERVER.md](REPRODUCIBILITY_SERVER.md) |
| Quay deployment + API validation | [BACKEND_VIDEO_GUIDE.md](BACKEND_VIDEO_GUIDE.md) |
| Checklist cả 6 video | [VIDEO_CHECKLIST.md](VIDEO_CHECKLIST.md) |
| Kịch bản Android và bước cảnh báo live | [SCENARIO.md](SCENARIO.md) |
| Số liệu cần thấy | [EXPECTED_RESULTS.md](EXPECTED_RESULTS.md) |
| Bằng chứng kiểm thử và giới hạn | [TEST_RESULTS.md](TEST_RESULTS.md) |
| Lỗi thường gặp | [TROUBLESHOOTING.md](TROUBLESHOOTING.md) |

## Chạy local trên PowerShell

Cần Docker Desktop Linux containers, Compose plugin, Python 3.11+; từ Git root:

~~~powershell
python -m venv scripts/demo/.venv
scripts/demo/.venv/Scripts/python.exe -m pip install -r scripts/demo/requirements.txt
$env:DEMO_DB_PASSWORD = Read-Host 'Password PostgreSQL cho demo local' -MaskInput
scripts/demo/.venv/Scripts/python.exe scripts/demo/bootstrap_demo.py
curl.exe --fail http://127.0.0.1:18092/actuator/health/readiness
~~~

`-MaskInput` cần PowerShell 7. Với Windows PowerShell 5.1, dùng biến process được đặt từ terminal riêng hoặc cách nhập SecureString:

~~~powershell
$taskSecure = Read-Host 'Password PostgreSQL demo' -AsSecureString
$taskCredential = [pscredential]::new('demo', $taskSecure)
$env:DEMO_DB_PASSWORD = $taskCredential.GetNetworkCredential().Password
~~~

`bootstrap_demo.py` hỏi mật khẩu tài khoản phụ bằng getpass, rồi tự build → PostgreSQL tạo DB mới → Flyway tạo schema → nạp SQL đến29/12 → tạo ADMIN → verify. Main dùng `Demo@123`; USER phụ và ADMIN mới dùng mật khẩu vừa nhập. Mật khẩu riêng không nằm trong SQL/Git/manifest. Giữ DB password để dùng lại volume; thay biến môi trường không đổi mật khẩu DB đã tồn tại. Nếu backend chưa sẵn sàng hoặc baseline đã bị sửa, bootstrap báo lỗi và không reset dữ liệu.

Stack mới riêng `dong-demo-student`: API **18092**, Web Admin **18093**, PostgreSQL **15449**, tất cả bind loopback. Không sử dụng volume/cổng của bộ demo cũ hay staging.

## SQL để mang sang staging

[seed_demo.sql](../../scripts/demo/sql/seed_demo.sql) là file **độc lập**: không cần Python hoặc file SQL phụ để nạp, chỉ cần psql 17 và biến môi trường. Python chỉ dùng để xuất lại hoặc tạo BCrypt hash.

Sáu entry point trong `scripts/demo/sql`:

- `seed_demo.sql`: tạo bộ dữ liệu, hoặc verify/no-op nếu đã giống hệt.
- `verify_demo.sql`: kiểm tra baseline và invariants, không login hoặc ghi dữ liệu tài chính.
- `reset_demo_local.sql`: xóa đúng nhóm USER synthetic trên dedicated local DB, cần xác nhận riêng; từ chối staging.
- `admin_local.sql`: tạo ADMIN riêng cho reviewer trên dedicated local DB. Không promote USER trong bộ seed, không chạy trên staging.
- `extend_demo.sql`: bổ sung bản 10/12 lên 29/12, chỉ INSERT giao dịch/entries thiếu. Giữ mật khẩu và dòng thêm qua app; từ chối nếu các dòng baseline trước đó bị sửa hoặc thiếu. Có baseline event để không phát lại thông báo lịch sử; không seed Inbox/delivery giả. Chạy lại là no-op.
- `update_demo_login.sql`: đổi đúng main từ tên cũ `demo_student_2026_main` sang `demouser123`, đặt `Demo@123` và thu hồi refresh session cũ theo cơ chế đổi mật khẩu của backend. Không tạo tài khoản thiếu, không đổi dữ liệu tài chính hay tài khoản phụ; từ chối identity collision. Bootstrap/seed runner local chạy bước này tự động; trên staging chạy riêng với các xác nhận môi trường trước khi verify/extension.

`expected.json` chứa identity và totals synthetic, không chứa password/token/hash. ID dùng UUIDv5 theo namespace. Seed chạy lại không đổi mật khẩu; riêng bước `update_demo_login.sql` chủ động giữ main theo credential demo cố định. Các SQL không ghi đè dữ liệu tài chính đã sửa; mismatch/partial dataset làm transaction rollback. Sau khi bạn thao tác app, baseline verifier có thể fail đúng thiết kế. Dùng reset local hoặc namespace mới; không sửa SQL để bỏ kiểm tra.

Xuất lại: `python scripts/demo/export_demo_sql.py`. Namespace khác: `--namespace student-rehearsal-2`; thao tác này xuất một bộ ID/username khác vào thư mục SQL.

`--output` chỉ chấp nhận `scripts/demo/sql`, các thư mục con của `.demo-state` hoặc thư mục tạm của hệ điều hành. Đường dẫn có `..`, symbolic link/junction hoặc artifact symlink bị từ chối. File được ghi qua temporary file rồi atomic replace để không ghi đè dữ liệu ngoài thư mục xuất qua hard-link. Các SQL này là artifact sinh tự động; sửa Python generator rồi xuất lại, không sửa trực tiếp SQL.

Để xuất riêng bản đến một ngày sớm hơn: `python scripts/demo/export_demo_sql.py --as-of 2026-12-10 --output .demo-state/preview-2026-12-10`. Cách này bỏ giao dịch sau ngày chốt, giữ nguyên số tiền/ID lịch sử; không ghi đè SQL mặc định29/12. `extend_demo.sql` chỉ chạy với bản xuất đủ 29/12. Không xuất đè artifact của lần vận hành trước.

**Local và staging đã được chốt nạp đủ đến 29/12/2026.** Staging mặc định vẫn từ chối giao dịch tương lai; chỉ bộ `student-2026` chốt 29/12 được phép khi truyền rõ `DEMO_ALLOW_FUTURE=DEMO_2026_12_29` cùng các xác nhận staging. Trước ngày đó, Dashboard/ví/ngân sách có thể tính các dòng tương lai, nhưng Report có snapshot cutoff hiện tại. Đây không phải cùng một snapshot thời gian. Không đổi clock server hoặc sửa logic app để làm số liệu trông khớp.

Cách nạp staging, backup và kiểm tra: xem mục staging trong [BACKEND_VIDEO_GUIDE.md](BACKEND_VIDEO_GUIDE.md).

## Kiểm thử

~~~powershell
scripts/demo/.venv/Scripts/python.exe -m unittest discover -s scripts/demo -p 'test_*.py' -v
scripts/demo/.venv/Scripts/python.exe scripts/demo/integration_demo.py
~~~

Integration cần stack trên đang chạy. Nó dùng namespace `integration-*` mới, thực thi SQL và API thật, kiểm tra nạp lặp/giữ password, sửa dữ liệu rồi chứng minh seed từ chối overwrite, reset/reseed và giữ account ngoài nhóm. Trong tháng 12/2026, nó còn tạo hai khoản chi qua API để kiểm chứng cảnh báo live trong Inbox; ngoài tháng đó case live được ghi rõ là skipped. Nó dọn đúng fixture tự tạo; không reset namespace demo chính.
