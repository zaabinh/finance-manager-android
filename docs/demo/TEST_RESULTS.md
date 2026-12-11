# Bằng chứng kiểm thử bộ demo sinh viên

Ngày kiểm thử: **10/12/2026**. Source nền: develop `4aa003514901d8c71721d55d16f1b395bd33f8e7`, cùng bộ file demo đi kèm. Khi bàn giao reviewer, dùng `git rev-parse HEAD` để ghi SHA đầy đủ của commit chứa bộ demo; SHA nền không thay thế SHA bàn giao.

## Môi trường thực tế

- Windows / Docker Desktop Linux containers, Docker Engine **29.9.2**, Compose **5.6.1**.
- PostgreSQL **17.12**; backend và Web Admin được build từ Dockerfile của repository.
- Stack độc lập `dong-demo-student`: API18092, Admin18093, PostgreSQL15449, Redis internal. Các stack có sẵn được giữ nguyên.
- Flyway chạy V1–V18 trên DB demo mới. AI profile mặc định tắt, FCM/email tắt trong stack core.

## Đã chạy và pass

~~~powershell
python scripts/demo/export_demo_sql.py
python -m unittest discover -s scripts/demo -p 'test_*.py' -v
python scripts/demo/integration_demo.py
~~~

**6 unit tests PASS**: đủ 59 ngày chi tiêu; danh mục/thu nhập; ledger và bảo toàn tài sản khi chuyển ví; số dư theo thời gian không âm; Story/ba trạng thái ngân sách; namespace deterministic; SQL độc lập và không chứa credential; cutoff10/12 bỏ giao dịch tương lai và không thay số tiền lịch sử.

**12 kiểm tra tích hợp PASS**, sử dụng PostgreSQL và HTTP API thật:

1. Nạp SQL độc lập, có transaction + deferred posting constraints.
2. Nạp lại không nhân dữ liệu, giữ nguyên password hash cũ.
3. Verifier đối chiếu baseline/ledger/số dư theo thời gian.
4. Login USER và Dashboard: tài sản9.750.000, khả dụng5.350.000, chi T12=4.850.000.
5. API ngân sách trả đủ SAFE, WARNING, EXCEEDED.
6. Report tháng11/12 khớp SQL theo snapshotAt thực tế, kể cả khi local có giao dịch tương lai.
7. Bootstrap ADMIN local, login và đối chiếu tổng USER qua API với DB.
8. Sửa note bằng thao tác riêng; seed từ chối overwrite và giữ thay đổi.
9. Producer xử lý baseline mà không phát lại thông báo lịch sử.
10. Tạo chi Đi lại10.000 rồi50.000 qua API: Inbox xuất hiện đúng một BUDGET_WARNING rồi một BUDGET_EXCEEDED, target BUDGET_DETAIL.
11. Reset/reseed đúng nhóm USER local.
12. Tài khoản sentinel ngoài nhóm vẫn tồn tại và không bị thay đổi.

Integration dùng namespace integration-* mới, không dùng tài khoản main mặc định. Sau lần chạy cuối, fixture test được dọn; DB kiểm thử có **0 USER/transaction**. Việc tạo main để đăng nhập thực tế cần chạy seed_demo.py và tự nhập password.

Sau khi xác minh DB trống, stack/volume kiểm thử riêng được dọn để lần dựng tiếp theo nhận DB password do bạn chọn. Các stack Docker có trước vẫn giữ nguyên. Làm theo README để dựng local và nhập mật khẩu tài khoản.

Các HTTP checks bổ sung:

| Endpoint | Kết quả |
|---|---|
| API /actuator/health/readiness | 200, UP |
| Web Admin /health | 200 |
| API /swagger-ui/index.html | 200 |
| API /v3/api-docs | 200, có transaction paths |
| Web Admin proxy /api/v1/wallets không auth | 401 |

Compose validate cả core và profile ai thành công. Đã recreate core với cấu hình cuối rồi chạy lại integration. Profile ai chưa được khởi động với provider thật.

## Lỗi phát hiện và đã xử lý

- Windows encoding cp1252 làm lỗi SQL tiếng Việt khi chuyển qua stdin: runner hiện dùng UTF-8 tường minh.
- Khi reset trong lúc producer xử lý event, PostgreSQL có thể trả serialization failure40001. Runner local thử lại toàn bộ transaction đã rollback, tối đa3 lần, chỉ với40001. Lỗi baseline/ownership/validation không được retry bỏ qua. Lần chạy tích hợp cuối PASS sau thay đổi này.
- Các fixture của lần kiểm thử bị ngắt được dọn đúng identity/namespace trong DB mới; không truncate hoặc sửa dữ liệu stack khác.

Với psql chạy trực tiếp trên server, nếu gặp40001 thì transaction đã rollback; chạy lại toàn bộ file sau khi producer hoàn tất. Không chạy tiếp từng đoạn SQL.

## Phạm vi chưa kiểm chứng

- Đã nạp SQL cutoff10/12 và kiểm chứng HTTPS staging trong lượt tiếp theo: xem [STAGING_STATUS.md](STAGING_STATUS.md). Không redeploy image hoặc restart dịch vụ.
- Chưa quay video, chạy UI trên điện thoại/emulator hoặc chứng minh nhận FCM trên thiết bị.
- Chưa gửi/nhận OTP hoặc email tài chính thật.
- Chưa gọi provider AI thật; không seed usage hoặc notification delivery giả.
- Chưa thực hiện các case API CRUD/RBAC/idempotency trong checklist video mới; bảng đó là hướng dẫn cần quay, không phải kết quả của integration seed này.
- Chưa mô phỏng clock29/12. Report trước ngày đó được đối chiếu với cutoff thật; không tuyên bố tổng forecast bằng Report hiện tại.
- Hướng dẫn Ubuntu reviewer chưa chạy trên một VPS Ubuntu mới; kiểm thử Docker/SQL/API được thực hiện local như trên.

Không thay đổi migration, backend business logic, API contract hoặc Android/Web Admin UI trong bộ demo này.
