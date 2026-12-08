# Kết quả cập nhật Postman MCP — 07/12/2026

- [Collection dong-finance](https://go.postman.co/collection/56346166-cbfab0c6-f238-49f0-b846-fdfaa90b04cf): **106 requests, 110 examples, 12 folder chính**.
- [Workspace](https://go.postman.co/workspace/a70a68a5-81f7-4e1a-8e17-e5134d6205ab).
- [Localhost environment](https://go.postman.co/environment/56346166-91066aec-5d1e-4406-b87c-851df973c272).
- [Staging environment](https://go.postman.co/environment/56346166-6d918ba1-5c88-4352-83ef-4f037f261023).

Nguồn đối chiếu: develop `965032cd293d6e431f08a8cb6ce336efda439eff`, controllers/DTOs,
AI_CONTRACT.md và NOTIFICATIONS.md. Không thay đổi code nghiệp vụ backend/Android/Web Admin.

## Đã bổ sung

- Folder 10 — Notifications: 6 inbox requests, 4 Settings V2 requests, gồm bật/tắt consent email riêng.
- Folder 11 — Admin Notifications: 9 requests, gồm Admin Login/Refresh/Logout riêng, kiểm tra role,
  list/detail, gửi một USER, gửi toàn bộ thủ công và xóa lịch sử.
- 4 negative notification/RBAC requests; 7 AI requests bổ sung: tạo draft chat, số dư, ngân sách,
  từ chối lộ prompt, UUID sai, thiếu bearer và receipt chưa thanh toán (manual file).
- Cập nhật 16 request AI hiện có, bỏ DRAFT và sửa examples sang voice-v2/receipt-v2/chat-v2.
  Follow-up hiện hướng dẫn chỉnh trong màn hình review, không sửa pendingDraft qua chat; không OPEN_SCREEN.
- Giữ Settings V1 và ghi rõ Legacy. Các request ngoài phạm vi giữ nguyên.

Mỗi environment thêm 8 biến còn thiếu, không ghi đè giá trị hiện có:
NOTIFICATION_ID, NOTIFICATION_SNAPSHOT_AT, ADMIN_NOTIFICATION_ID, NOTIFICATION_RECIPIENT_USER_ID,
ADMIN_USERNAME_OR_EMAIL, ADMIN_PASSWORD, ADMIN_ACCESS_TOKEN, ADMIN_REFRESH_TOKEN.
Password/token Admin đánh dấu secret và để trống. BASE-URL vẫn tách theo localhost/staging.

## Cách thử

1. Chọn environment, đăng nhập USER bằng folder 01, Get My Profile ở folder 02.
2. Điền NOTIFICATION_RECIPIENT_USER_ID bằng data.id của USER ACTIVE đó.
3. Điền credential Admin, chạy folder 11: Admin Login → Verify Admin Profile → Send To One User.
4. Folder 10 List Notifications vẫn dùng ACCESS_TOKEN USER; List lưu notificationId và snapshotAt.
5. Android staging mở/quay lại Home hoặc màn hình Thông báo để đồng bộ.

Không gửi request nghiệp vụ, thông báo/email thật hoặc chạy collection trong lần cập nhật.
Đã kiểm tra cú pháp 121 script, chạy 126 assertion với examples trong harness cục bộ và 4 đối chứng response sai.
Đã đọc lại collection/environments: 58 request ngoài phạm vi và các giá trị environment cũ được giữ nguyên.
Chưa chạy Postman collection runner; examples không phải response live.
Receipt phải chọn file test local. model=mock/... chỉ là fixture; provider thật cần cấu hình server.
SYSTEM hiện chưa gửi email/push nền, chưa idempotency và chưa lọc notification preferences;
email tài chính cần flags, consent, sender và action origin/routes hợp lệ.
