# Xử lý lỗi demo

| Triệu chứng | Kiểm tra / cách xử lý |
|---|---|
| Docker Compose thiếu DEMO_DB_PASSWORD | Đặt lại process variable trong terminal hiện tại. Mật khẩu của volume cũ không đổi theo biến mới. |
| Cổng 18092/18093/15449 đã dùng | Kiểm tra process/container; không dừng stack khác tùy tiện. Đổi cả compose và helper nếu dùng cổng khác. |
| SQL expected V1–V18 | Chờ Flyway readiness. Nếu schema đã lên V19+, đối chiếu tương thích rồi xuất bản seed mới; không sửa migration/repair checksum. |
| Future transactions trên staging | Bộ student-2026 đến29/12 đã được duyệt nạp sớm: truyền DEMO_ALLOW_FUTURE=DEMO_2026_12_29 cùng các xác nhận staging. Ngoại lệ không áp dụng namespace/cutoff khác. Không đổi clock. |
| Bootstrap không PASS | Xem Compose logs backend/postgres; bootstrap đợi readiness trước khi seed. Volume mới tự tạo DB qua POSTGRES_DB, schema qua Flyway. Chạy lại giữ dữ liệu/mật khẩu; không down -v để chữa lỗi. |
| Extension báo previous baseline modified/missing | Dòng đã seed bị sửa/xóa hoặc chưa có bản10/12. Extension rollback, không sửa lại dòng đó. Đối chiếu backup và app edits trước khi tiếp tục; không thay bằng reset staging. |
| Partial demo / baseline differs | Đã thiếu/thay dữ liệu hoặc đã thao tác app. Seed không sửa lại. Reset đúng local namespace bằng reset_demo.py --confirm; staging dùng namespace mới sau khi review. |
| Identity collision | Username/email thuộc ID khác; đổi namespace và xuất lại SQL, không adopt user thật. |
| Report T12 không bằng forecast | Trước 29/12, Report có snapshot cutoff, ví/ngân sách bao gồm future rows. Xem snapshotAt hoặc dùng Report T11. |
| Login 401 | Đúng username/password và đúng backend chứa dữ liệu chưa? Nếu SQL rerun với password khác, password cũ được giữ. |
| Login 429 | Không retry liên tục; rate-limit login có giới hạn theo IP/user. Đợi window hoặc dùng IP/test account riêng. |
| Admin 403 | Main là USER. Dùng admin_local.sql chỉ trên dedicated local DB hoặc admin staging đã được provision. |
| App dev không thấy dữ liệu | BASE_URL dev là 10.0.2.2:8080; cần tunnel/forward workstation8080 → reviewer server18092. |
| Phone với adb reverse vẫn không gọi local | Endpoint và cleartext policy không tự thay. APK staging dùng HTTPS staging cố định. |
| Inbox chưa có cảnh báo cũ | Baseline không replay lịch sử. Chờ queue hết, rồi tạo khoản chi mới qua ngưỡng hiện tại. |
| Inbox có nhưng tray chưa có | Kiểm tra FCM config, permission, channel, device registration và refresh family còn sống; không coi Inbox là bằng chứng push. |
| Local không nhận OTP / AI503 | Stack core mặc định không có mail/AI credential; thực hiện phần tích hợp thật bằng cấu hình riêng, không sửa mock rồi gọi đó là AI thật. |
| SQL không chạy trong DBeaver | File có lệnh psql để lấy runtime variables. Chạy bằng psql -X -v ON_ERROR_STOP=1 -f; không bỏ guard hay chèn plaintext password vào file. |
| Reset local không xóa admin | Đúng thiết kế: chỉ xóa 13 USER thuộc namespace, giữ admin riêng và account khác. |
| SQL serialization failure 40001 | Producer có thể đang cập nhật notification state. Toàn bộ transaction đã rollback: chạy lại toàn bộ file sau khi producer hoàn tất. Runner local retry tối đa 3 lần chỉ với lỗi này; không bỏ guard hoặc chạy từng đoạn SQL. |
