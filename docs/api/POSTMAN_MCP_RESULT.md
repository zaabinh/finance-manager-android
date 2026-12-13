# Kết quả rà soát Postman MCP — 13/12/2026

- [Collection dong-finance](https://go.postman.co/collection/56346166-cbfab0c6-f238-49f0-b846-fdfaa90b04cf): **81 requests, 81 examples, 11 folder chính**.
- [Workspace](https://go.postman.co/workspace/a70a68a5-81f7-4e1a-8e17-e5134d6205ab).
- [Staging environment](https://go.postman.co/environment/56346166-6d918ba1-5c88-4352-83ef-4f037f261023): `dong-finance-api-staging`.
- [Localhost environment](https://go.postman.co/environment/56346166-91066aec-5d1e-4406-b87c-851df973c272): `dong-finance-localhost`.

## Thay đổi

Đã xóa folder **09 - Negative and Manual Cases**, gồm 25 requests và 29 examples, theo yêu cầu.
Các folder 00–08, 10 và 11 giữ nguyên ID; không đổi số thứ tự các folder còn lại.

Khôi phục và chuẩn hóa scripts của Admin Login/Refresh/Logout, tách riêng
`ADMIN_ACCESS_TOKEN`/`ADMIN_REFRESH_TOKEN` khỏi phiên USER. Token chỉ được lưu khi HTTP,
envelope và token pair đúng cấu trúc. Response lỗi không ghi đè token hiện có.
Login thành công xóa các ID cũ của đúng phiên; Refresh giữ nguyên ID.
Verify Admin Profile lưu `ADMIN_USER_ID`, không sửa `USER_ID`.

Mọi URL tiếp tục dùng `{{BASE-URL}}`. USER Login dùng `USERNAME_OR_EMAIL`;
Register và OTP giữ `USERNAME`/`EMAIL` riêng.
Collection kiểm tra environment và BASE-URL; request kiểm tra các biến cần dùng trước khi gửi.
Các request List ví, danh mục, ngân sách, giao dịch và lịch sử Admin tự lưu ID cho request tiếp theo,
giữ ID đang chọn nếu còn hợp lệ. Get My Profile tự điền người nhận test khi biến đó đang trống.
List Notifications tự lưu `NOTIFICATION_ID` và `NOTIFICATION_SNAPSHOT_AT`.

Hai request gửi thông báo Admin có header bắt buộc `Idempotency-Key` và script tạo UUID:
giữ key khi retry cùng nội dung, đổi key khi nội dung/người nhận thay đổi.
Để chủ động gửi một thông báo mới có nội dung giống hệt, xóa `ADMIN_IDEMPOTENCY_KEY` trước khi Send.
SYSTEM hỗ trợ FCM qua outbox khi server, preferences và thiết bị hợp lệ; SENT không chứng minh điện thoại hiển thị.

Request Chat Refuse Prompt Disclosure đã dùng đúng nội dung thử từ chối tiết lộ prompt.
AI vẫn chỉ tạo đề xuất; không tự tạo giao dịch. Receipt cần chọn file local.

## Environments

Bổ sung các biến thiếu trên staging, localhost và environment cũ `dong-finance-api`:
`USERNAME_OR_EMAIL`, `ADMIN_USER_ID`, `ADMIN_IDEMPOTENCY_KEY`, `LAST_ADMIN_NOTIFICATION_JSON`.
Khôi phục `NOTIFICATION_ID` bị thiếu ở staging. Token, password, OTP và snapshot được đánh dấu secret.
Giữ nguyên các giá trị cũ; không sao chép token/ID giữa các môi trường.
Credential mới để trống để nhập trên Postman, không đưa mật khẩu riêng vào tài liệu hoặc Git.

MCP chỉ sửa được giá trị shared trên cloud. Giá trị local trong Postman có thể tiếp tục override;
nếu vẫn thấy dữ liệu nhập cứng cũ, mở lại request/environment sau khi sync và kiểm tra local value.

## Cách dùng

1. Chọn `dong-finance-api-staging` hoặc `dong-finance-localhost`.
2. Điền `USERNAME_OR_EMAIL` và `PASSWORD`, chạy Login → Get My Profile.
3. Chạy các List cần dùng để lấy ID trước khi gọi Detail/Update. Kiểm tra ID và nội dung trước mutation.
4. Với Admin: điền `ADMIN_USERNAME_OR_EMAIL` và `ADMIN_PASSWORD`, chạy Admin Login → Verify Admin Profile.
5. Muốn gửi thử một người: chạy Get My Profile bằng USER nhận thử, kiểm tra
   `NOTIFICATION_RECIPIENT_USER_ID`, rồi chạy Send To One User bằng ADMIN.
6. USER chạy List Notifications → Detail/Mark Read. Kiểm thử FCM trên điện thoại theo
   [FIREBASE_PUSH.md](../deployment/FIREBASE_PUSH.md).

Không chạy toàn collection trên staging: có đổi mật khẩu, vô hiệu tài khoản, CRUD và broadcast.
Không tự đăng ký/xóa binding FCM đang dùng trên điện thoại.

## Kiểm chứng

Đối chiếu controllers/DTO hiện tại và staging. Harness cục bộ kiểm tra cú pháp **163 scripts**,
**222 response assertions**, prerequisite/body của cả 81 requests, ID được giữ nguyên,
cùng các đối chứng token lỗi và key chống trùng. Fixtures token minh họa được chuẩn hóa thành JWT giả
đúng cấu trúc cho kiểm thử, không kiểm tra chữ ký JWT bằng harness.

Live staging: Login demo 200; Profile, Wallets, Categories, Monthly Budgets, Category Budgets,
Transactions, Notifications đều 200; USER truy cập lịch sử Admin trả 403.
Phiên demo dùng để kiểm tra đã logout 204.
Đã đọc lại collection trên cloud: đủ 81 requests/81 examples/11 folder, đúng script và auth;
ID của 81 requests còn lại giữ nguyên. Ba environment đọc lại đều có đủ 35 biến, đúng giá trị đã ghi.
Harness chạy lại với collection đọc từ cloud cũng qua toàn bộ kiểm tra.
Không chạy mutation nghiệp vụ, gửi thông báo/email hoặc collection runner.
Chưa kiểm thử Admin Login thành công bằng credential Admin thật và chưa kiểm thử hiển thị FCM trên điện thoại.

Bản sao lưu trước cập nhật và kết quả harness lưu tại
`.demo-state/postman-audit-20261213/` trên máy, đã được Git bỏ qua.

## Collection demo 15 phút (13/12/2026)

[dong-finance — Demo 15 phút](https://go.postman.co/collection/56346166-3d50ed80-73e8-4cd7-9824-b26e4e4b5124):
6 folder, 19 request, dùng environment staging hiện có, không đổi collection chính. Bản import tay:
`Others/Postman/Dong-Demo-15p.postman_collection.json`.

Không thêm endpoint backend: tổng số dư lấy từ `GET /api/v1/dashboard` (`assets.totalMinor`),
ngân sách cho mọi danh mục chi mặc định tạo bằng một `POST /api/v1/monthly-budgets`.
Request 2.1 (1 click) tạo 2 ví demo nếu chưa có và ngân sách tháng hiện tại; chạy lại chỉ đọc lại.

Thứ tự: đăng ký/OTP/đăng nhập/bật thông báo → dữ liệu mẫu, số dư → chatbot vượt số dư (409) và
hỏi system prompt → chi vượt ngân sách Ăn uống, chờ ~60 giây, kiểm tra `BUDGET_EXCEEDED` → OCR
hóa đơn hợp lệ/không phải hóa đơn (chọn file) → lỗi 401/409/422 tùy chọn.

Kiểm chứng: cú pháp 38 script; đọc lại cấu trúc trên cloud; staging trả 401 khi thiếu token.
Chưa chạy luồng có ghi dữ liệu (cần tài khoản mới và OTP email).
