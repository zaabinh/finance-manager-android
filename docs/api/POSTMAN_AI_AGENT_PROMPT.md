# Đồng bộ Postman — dong-finance

Cập nhật 13/12/2026 theo controllers/DTO hiện tại; kết quả đồng bộ cloud ở POSTMAN_MCP_RESULT.md.
AI v1 đã chốt và có public gateway/runtime. Các ghi chú AI chưa triển khai/DRAFT của bản 04/12 đã được thay thế.
Nguồn: CONTRACT.md, AI_CONTRACT.md, FINANCE_CRUD_CONTRACT.md, NOTIFICATIONS.md và controller/DTO hiện tại.
Cấu hình collection không đồng nghĩa đã kiểm chứng provider, email hoặc deployment thật.

## Prompt để copy vào Postman AI Agent

Copy toàn bộ khối dưới đây. Prompt tự chứa, không yêu cầu Agent đọc file local.

```text
Hãy trực tiếp tạo/cập nhật API requests trong collection tên chính xác `dong-finance` của workspace Postman hiện tại theo đặc tả dưới đây. Chỉ tạo cấu hình, examples và scripts; không gửi request hoặc chạy collection trong quá trình tạo.

1. Quy tắc cập nhật
- Tìm collection dong-finance và tái sử dụng. Nếu chưa có, tạo đúng tên này. Nếu có nhiều collection trùng tên, báo các lựa chọn để tôi chọn, không sửa ngẫu nhiên.
- Tạo folder theo module. Upsert theo folder + tên request ổn định; giữ request không liên quan, không tạo bản sao mỗi lần chạy.
- Nếu công cụ không hỗ trợ thao tác nào, báo rõ phần chưa làm được; không tuyên bố hoàn thành giả.
- Các response examples bên dưới là dữ liệu minh họa theo contract, không phải kết quả đã gọi server.

2. Environments và auth
Tạo/tái sử dụng 2 environments:
  dong-finance-localhost: BASE-URL = http://localhost:8080
  dong-finance-api-staging: BASE-URL = https://api-staging-dongfinance.zaabinh.id.vn
BASE-URL phải là environment variable, không có slash cuối, không chứa /api/v1. Mọi URL request phải dùng {{BASE-URL}}. Không dùng 10.0.2.2 cho Postman desktop. Nếu dùng web client gọi localhost, ghi chú cần agent có thể truy cập mạng máy local.
Không đặt BASE-URL ở collection/global để tránh shadow cấu hình môi trường. Không ghi đè giá trị người dùng đã tùy chỉnh mà không thông báo.

Mỗi environment có các biến riêng; không copy token/ID từ môi trường này sang môi trường khác:
ACCESS_TOKEN, REFRESH_TOKEN, USER_ID,
USERNAME, USERNAME_OR_EMAIL, EMAIL, PASSWORD, NEW_PASSWORD, OTP, RESET_OTP,
WALLET_ID, DESTINATION_WALLET_ID, CATEGORY_ID, INCOME_CATEGORY_ID,
MONTHLY_BUDGET_ID, BUDGET_ID, TRANSACTION_ID,
MONTH = 2026-12, CONVERSATION_ID, CLIENT_REQUEST_ID, OCCURRED_AT,
PENDING_DRAFT_JSON = null.
Bổ sung riêng từng environment: NOTIFICATION_ID, NOTIFICATION_SNAPSHOT_AT, ADMIN_NOTIFICATION_ID,
NOTIFICATION_RECIPIENT_USER_ID, ADMIN_USERNAME_OR_EMAIL, ADMIN_PASSWORD, ADMIN_ACCESS_TOKEN, ADMIN_REFRESH_TOKEN,
ADMIN_USER_ID, ADMIN_IDEMPOTENCY_KEY, LAST_ADMIN_NOTIFICATION_JSON, LAST_CREATE_EXPENSE_JSON.
Nếu cập nhật transport push của nhánh này, thêm riêng PUSH_INSTALLATION_ID, PUSH_BINDING_ID, FCM_DEVICE_TOKEN
ban đầu trống; FCM_DEVICE_TOKEN là secret. Không thay token/binding do APK đang dùng để thử thủ công.
Các biến mới để trống; password/token đánh dấu secret. Chỉ thêm biến thiếu, không ghi đè giá trị hiện có.
Collection Bearer ACCESS_TOKEN là phiên USER; request Admin override ADMIN_ACCESS_TOKEN.
Admin Login/Refresh/Logout chỉ ghi/xóa ADMIN_* token, không ghi đè ACCESS_TOKEN/REFRESH_TOKEN/USER_ID.
Credential, OTP, token và ID ban đầu để trống; USERNAME/EMAIL cũng để trống để tôi điền tài khoản test. Đánh dấu biến nhạy cảm nếu hỗ trợ. Không nhúng secret thật vào examples/scripts hoặc console.

Collection auth = Bearer {{ACCESS_TOKEN}}; business requests inherit auth.
Public auth requests và Health override No Auth. Change Password vẫn inherit Bearer.
JSON requests: Content-Type application/json, Accept application/json.
Receipt: multipart form-data, KHÔNG tự đặt Content-Type (Postman tạo boundary).
Không thêm X-Internal-Token vào collection public này.

3. Folder 00 - Health
No Auth, GET, 200 khi healthy, native Actuator body {"status":"UP"}, không có ApiResponse envelope:
  {{BASE-URL}}/actuator/health
  {{BASE-URL}}/actuator/health/liveness
  {{BASE-URL}}/actuator/health/readiness
Readiness có thể 503 nếu dependency không sẵn sàng; không coi 503 là healthy success.

4. Folder 01 - Authentication
Tất cả là POST {{BASE-URL}}/api/v1/auth/<suffix>.
Tạo request theo bảng suffix | JSON body | expected HTTP:
register | {"username":"{{USERNAME}}","email":"{{EMAIL}}","password":"{{PASSWORD}}"} | 201 body rỗng
verify-email | {"email":"{{EMAIL}}","otp":"{{OTP}}"} | 204
resend-verification | {"email":"{{EMAIL}}"} | 202 body rỗng
login | {"usernameOrEmail":"{{USERNAME_OR_EMAIL}}","password":"{{PASSWORD}}","rememberMe":true} | 200
refresh | {"refreshToken":"{{REFRESH_TOKEN}}"} | 200
logout | {"refreshToken":"{{REFRESH_TOKEN}}"} | 204
forgot-password | {"email":"{{EMAIL}}"} | 202 body rỗng
reset-password | {"email":"{{EMAIL}}","otp":"{{RESET_OTP}}","newPassword":"{{NEW_PASSWORD}}"} | 204
change-password | {"currentPassword":"{{PASSWORD}}","newPassword":"{{NEW_PASSWORD}}"} | 200, Bearer bắt buộc

Không thêm confirmPassword hoặc /resend-otp. OTP là chuỗi 4 chữ số, người dùng lấy từ email và điền thủ công; không tự đoán OTP.
Password 8–64 ký tự và <=72 UTF-8 bytes, có ASCII hoa/thường/số/ký tự đặc biệt không whitespace; không trim password.
Login 200 envelope:
{"success":true,"message":"Login successful","data":{"onboardingCompleted":false,"token":{"accessToken":"<jwt>","refreshToken":"<opaque>","tokenType":"Bearer","expiresIn":900}},"code":200}
Refresh/Change Password: token nằm trực tiếp trong data, không phải data.token.
Post-response scripts chỉ khi expected HTTP và token fields hợp lệ mới lưu ACCESS_TOKEN/REFRESH_TOKEN vào environment đang chọn. Login đọc data.token; Refresh/Change Password đọc data. Validate token trước khi set, không ghi undefined. Refresh phải lưu cả refresh token mới vì có rotation.
Logout/Reset Password 204: xóa ACCESS_TOKEN/REFRESH_TOKEN local. Change Password không tự sửa biến PASSWORD; ghi chú cập nhật credential thủ công sau khi đổi thành công.
Không thêm automatic refresh/retry có thể lặp vô hạn hoặc gửi lại mutation.

5. Folder 02 - User and Settings
Bearer; URL prefix {{BASE-URL}}/api/v1/users/me.
GET /me (không nối thêm /me lần nữa): 200 ApiResponse<UserProfile>, lưu data.id vào USER_ID khi thành công; nếu NOTIFICATION_RECIPIENT_USER_ID trống thì điền cùng ID.
PATCH /me: {"displayName":"Người dùng test","timeZone":"Asia/Ho_Chi_Minh"}, 200 envelope.
GET /me/settings: 200 envelope, data gồm profile, preferences, notificationSettings.
GET /me/preferences: 200 envelope.
PATCH /me/preferences: {"timeZone":"Asia/Ho_Chi_Minh"}, 200 envelope.
GET /me/notification-settings: 200 envelope.
PATCH /me/notification-settings: 200 envelope; body:
{"notificationsEnabled":true,"dailyReminderEnabled":true,"dailyReminderTime":"20:00:00","budgetAlertEnabled":true,"budgetAlertThresholdPercent":80,"budgetExceedAlertEnabled":true,"otherNotificationsEnabled":true}
DELETE /me: {"currentPassword":"{{PASSWORD}}"}, 204. Đặt trong folder con Manual - Account Deactivation, mô tả rõ vô hiệu hóa tài khoản.
PATCH là partial update. Profile chỉ sửa displayName/timeZone; email/currency read-only. displayName 1–100 ký tự; threshold 1–100. Không gửi userId/owner.

6. Quy ước Finance (folders 03–07)
Source hiện có controller nhưng chưa kiểm chứng deployment; descriptions không được khẳng định đã chạy.
Bearer; success trả DTO trực tiếp, không bọc data/success. DELETE 204 body rỗng. POST tạo mới 201 + Location. PUT là full replacement các field được phép sửa.
VND nguyên: MAX_MONEY=999999999999; opening 0..MAX, amount/limit 1..MAX. JSON money là number, không phải string/fractional. Timestamp UTC Z; ID UUID. Không gửi owner/userId, currencyCode, balanceMinor, archivedAt hoặc field read-only vào mutation.
Malformed/unknown/read-only fields: 400 BAD_REQUEST; business validation: 422; missing/other-owner resource: 404 NOT_FOUND; unauthenticated: 401; state conflict: 409.

7. Folder 03 - Wallets
Base {{BASE-URL}}/api/v1/wallets:
GET ?status=ALL -> 200 array; status ACTIVE|ARCHIVED|ALL, default ALL.
POST -> 201, body:
{"name":"Ví test Postman","walletType":"CASH","openingBalanceMinor":10000000,"includeInAssets":true,"sortOrder":0}
GET /{{WALLET_ID}} -> 200
PUT /{{WALLET_ID}} -> 200, dùng đủ các field body POST ở trên.
PATCH /{{WALLET_ID}}/status -> 200, {"active":false}; thêm request Reactivate {"active":true}.
DELETE /{{WALLET_ID}} -> 204, archive idempotent, không xóa lịch sử.
walletType CASH|BANK|SAVINGS. Không có E_WALLET/provider/note.
POST thành công lưu response.walletId vào WALLET_ID. Thêm POST Create Destination Wallet body tương tự, name khác, opening 0, lưu destinationWalletId từ response.walletId vào DESTINATION_WALLET_ID.
Duplicate active name -> 409 WALLET_NAME_CONFLICT; sửa archived -> 409 WALLET_ARCHIVED.

8. Folder 04 - Categories
Base {{BASE-URL}}/api/v1/categories:
GET ?status=ALL -> 200 array; thêm query categoryType=EXPENSE ở trạng thái disabled, tùy chọn EXPENSE|INCOME.
POST -> 201:
{"name":"Chi test Postman","categoryType":"EXPENSE","iconKey":"coffee","colorHex":"#F59E0B","sortOrder":0}
GET /{{CATEGORY_ID}} -> 200
PUT /{{CATEGORY_ID}} -> 200, body đủ các field POST.
PATCH /{{CATEGORY_ID}}/status -> 200 {"active":false}; thêm Reactivate {"active":true}.
DELETE /{{CATEGORY_ID}} -> 204 archive.
POST lưu categoryId vào CATEGORY_ID. Thêm Create Income Category với name khác, categoryType INCOME, iconKey briefcase; lưu INCOME_CATEGORY_ID.
iconKey nullable hoặc coffee,car,ticket,shopping_bag,receipt,heart,briefcase,gift,school,more_horiz,image_placeholder. colorHex nullable hoặc #RRGGBB.
Duplicate -> 409 CATEGORY_NAME_CONFLICT; đổi type đã có tham chiếu -> 409 CATEGORY_TYPE_IN_USE; sửa archived -> 409 CATEGORY_ARCHIVED.

9. Folder 05 - Monthly Budgets
Base {{BASE-URL}}/api/v1/monthly-budgets:
GET ?month={{MONTH}}&status=ACTIVE -> 200 array (month optional).
POST -> 201 + Location:
{"month":"{{MONTH}}","categories":[{"categoryId":"{{CATEGORY_ID}}","limitMinor":1000000}]}
GET /{{MONTHLY_BUDGET_ID}} -> 200
DELETE /{{MONTHLY_BUDGET_ID}} -> 204 nếu khác tháng hiện tại theo timezone user; tháng hiện tại -> 409 BUDGET_MONTH_CURRENT.
POST lưu monthlyBudgetId vào MONTHLY_BUDGET_ID. Nếu categories có đúng budget của CATEGORY_ID, lưu budgetId đó vào BUDGET_ID.
Không có PUT/PATCH monthly budget hoặc field tổng trong body. categories không rỗng, không lặp, chỉ EXPENSE.
Duplicate active month -> 409 BUDGET_PERIOD_CONFLICT. Tổng totalLimitMinor dẫn xuất từ child budgets.

10. Folder 06 - Category Budgets
Base {{BASE-URL}}/api/v1/budgets:
GET ?month={{MONTH}}&status=ACTIVE -> 200 array; categoryId optional disabled.
POST -> 201:
{"categoryId":"{{CATEGORY_ID}}","month":"{{MONTH}}","limitMinor":1000000}
GET /{{BUDGET_ID}} -> 200
PUT /{{BUDGET_ID}} -> 200, cùng shape 3 field trên.
DELETE /{{BUDGET_ID}} -> 204 archive.
POST thành công lưu budgetId vào BUDGET_ID.
MONTH đúng YYYY-MM. Phải có monthly parent active: thiếu -> 409 BUDGET_MONTH_MISSING. Monthly POST đã tạo child cho CATEGORY_ID, nên gọi tiếp Category Budget POST cùng category/month sẽ conflict: mô tả cần category EXPENSE thứ hai chưa có budget để tạo mới, hoặc dùng GET/PUT child đã tạo.
Không có restore endpoint. response.status=SAFE|WARNING|EXCEEDED, khác lifecycle query status. remainingMinor có thể âm.
Tăng tổng tháng khi stillToSpendMinor > availableMinor -> 409 BUDGET_EXCEEDS_AVAILABLE_BALANCE và error có shortfallMinor. availableMinor chỉ cộng ví active includeInAssets=true, loại SAVINGS.

11. Folder 07 - Transactions
Base {{BASE-URL}}/api/v1/transactions:
GET ?page=0&size=50&sort=occurredAt,desc -> 200 {"items":[],"page":0,"totalPages":0}.
Các query optional tạo disabled: dateFrom/dateTo YYYY-MM-DD inclusive, walletId, categoryId, type EXPENSE|INCOME|TRANSFER, q <=200 ký tự.
size 1..200. Sort allowlist occurredAt,asc|desc hoặc amountMinor,asc|desc.
POST Create Expense -> 201 (200 chỉ khi replay):
{"transactionType":"EXPENSE","amountMinor":45000,"categoryId":"{{CATEGORY_ID}}","walletId":"{{WALLET_ID}}","occurredAt":"{{OCCURRED_AT}}","note":"Cà phê","payee":"Quán Đồng","clientRequestId":"{{CLIENT_REQUEST_ID}}"}
POST Create Income: cùng shape, transactionType INCOME, categoryId {{INCOME_CATEGORY_ID}}, amountMinor 2000000.
POST Create Transfer:
{"transactionType":"TRANSFER","amountMinor":100000,"walletId":"{{WALLET_ID}}","destinationWalletId":"{{DESTINATION_WALLET_ID}}","categoryId":null,"occurredAt":"{{OCCURRED_AT}}","note":"Chuyển ví test","payee":"","clientRequestId":"{{CLIENT_REQUEST_ID}}"}
GET /{{TRANSACTION_ID}} -> 200 kể cả VOIDED.
PUT /{{TRANSACTION_ID}} -> 200; full business fields như Create Expense, bỏ clientRequestId. Ghi rõ mẫu này chỉ dùng cho transaction EXPENSE tương ứng.
DELETE /{{TRANSACTION_ID}} -> 204 void idempotent.
POST thành công lưu transactionId vào TRANSACTION_ID.
Chỉ ở request Create mới: pre-request tạo UUID mới cho CLIENT_REQUEST_ID và UTC ISO timestamp cho OCCURRED_AT, lưu environment trước khi gửi. Không đặt script này ở collection để tránh đổi key ở request replay. Thêm Replay Last Create Expense giữ nguyên cả payload gốc và key (lưu snapshot khi chuẩn bị Create Expense; replay dùng snapshot, không tái dựng từ biến đã thay đổi). Replay cùng payload/key -> 200; đổi payload cùng key -> 409 TRANSACTION_REQUEST_CONFLICT.
EXPENSE/INCOME bắt buộc category đúng loại và destinationWalletId absent/null; TRANSFER bắt buộc 2 ví khác nhau, categoryId null. note <=2000, payee <=160.
Không mutation nào được làm âm ví -> 409 WALLET_INSUFFICIENT_FUNDS. Không tự retry mutation.

12. Folder 08 - AI
AI v1 đã chốt, ba endpoint public đã triển khai. Bỏ nhãn DRAFT/Not Implemented và metadata cũ;
không gắn nhãn đã kiểm chứng live nếu chưa gửi request. Bearer USER, success DTO trực tiếp.
Header X-Request-Id tùy chọn, không assert response echo. Không gửi context/userId/timeZone/referenceTime.

A. POST {{BASE-URL}}/api/v1/ai/voice/extract
JSON {"transcript":"hôm qua uống cà phê 45 nghìn bằng tiền mặt","alternatives":[]}
transcript 1..500 code points sau trim, alternatives <=3, chuỗi không blank <=500.
200 {"draft":<TransactionDraft|null>,"warnings":[],"model":"provider/model-id","promptVersion":"voice-v2"}.
Voice Non Transaction dùng {"transcript":"thời tiết hôm nay thế nào?","alternatives":[]}:
expected 200, draft=null, warnings chứa NOT_A_TRANSACTION. Fixture này dùng được với mock hiện tại.

B. POST {{BASE-URL}}/api/v1/ai/receipts/extract
Multipart duy nhất image kiểu File; chọn local JPEG/PNG/WebP. Không đặt Content-Type multipart bằng tay.
Giới hạn image <=6291456 byte và width*height<=25000000; tổng multipart <=7340032 byte.
200 {"receipt":{documentType,paymentStatus,merchant,subtotalMinor,discountMinor,taxMinor,totalMinor,
paidMinor,currency,transactionDate,paymentMethod,evidence},"draft":<TransactionDraft|null>,"warnings":[],
"model":"provider/model-id","promptVersion":"receipt-v2"}.
documentType=RECEIPT|INVOICE|TRANSFER_SLIP|OTHER|UNREADABLE, paymentStatus=PAID|UNPAID|UNKNOWN.
INVOICE/UNPAID không tạo draft. UNKNOWN có thể tạo draft để review. Draft amountMinor=totalMinor.
Không tự suy TRANSFER_SLIP thành chuyển giữa hai ví của user. Thêm manual fixture Receipt Unpaid.

C. POST {{BASE-URL}}/api/v1/ai/chat/messages
JSON {"message":"Tháng này tôi chi bao nhiêu?","conversationId":null,"pendingDraft":null}.
message 1..1000 code points sau trim. UUID conversationId optional; sai định dạng ->400 VALIDATION_ERROR.
200 {"conversationId":"11111111-1111-4111-8111-111111111111","answer":"Minh họa","facts":[],
"action":null,"draft":null,"model":"provider/model-id","promptVersion":"chat-v2"}.
action chỉ null hoặc REVIEW_DRAFT; OPEN_SCREEN chưa phát. REVIEW_DRAFT phải có draft, action=null thì draft=null.
Core stateless, không lưu history. Lưu CONVERSATION_ID khi response hợp lệ; PENDING_DRAFT_JSON là JSON nháp
hoặc chuỗi null. Không assert tiền/answer cố định từ model. facts chỉ mô tả các tool đã dùng.
Thêm Chat Propose Transaction với message="Hôm qua ăn trưa 45k", Chat Wallet Balance, Chat Budget Status,
Chat Refuse Prompt Disclosure (action=null, draft=null, facts=[]).
Chat Follow-up - Review Guidance giữ conversationId từ lượt trước, gửi message="Đổi số tiền thành 50000 đồng"
và pendingDraft={{PENDING_DRAFT_JSON}}. Core hiện bỏ qua pendingDraft; kỳ vọng hướng dẫn Xem & sửa,
không kỳ vọng sửa số tiền qua chat. Không assert câu hướng dẫn nguyên văn.

TransactionDraft có type,amountMinor,currency,note,payee,occurredAt,walletId,destinationWalletId,categoryId,
hints={wallet,destinationWallet,category,date},missingFields,uncertainFields,source.
amountMinor là integer VND 1..999999999999 hoặc null. Mọi draft public có occurredAt do Core ghép ngày
được nói hoặc hôm nay với giờ/phút hiện tại theo timezone user; không để ví/danh mục mặc định ngầm.
Ví/danh mục chưa resolve ->null và missingFields. source=VOICE|RECEIPT|CHAT. Arrays không lặp phần tử.
Prompt hiện tại voice-v2/receipt-v2/chat-v2; model mock/... chỉ là fixture. Provider thật cần runtime
LLM_PROVIDER=openai_compat cùng key/base URL/model hợp lệ; không đặt các secret đó vào Postman.
Không chain AI->transactions. Chỉ sau khi user review mới map type->transactionType và tạo clientRequestId.

13. Không tạo lại folder 09 - Negative and Manual Cases
Folder 09 đã được người dùng yêu cầu xóa ngày 13/12/2026. Không tạo lại negative/manual requests riêng.
Các tình huống sau chỉ là tham chiếu để kiểm thử thủ công khi cần, không thêm vào collection:
- Finance UUID sai định dạng -> 400 BAD_REQUEST; money âm/zero sai quy tắc -> 422; foreign/missing resource UUID -> 404 NOT_FOUND; insufficient funds -> 409 WALLET_INSUFFICIENT_FUNDS.
- AI transcript rỗng/quá 500, alternatives >3, message rỗng/quá 1000, receipt thiếu image -> 400 VALIDATION_ERROR.
- Receipt >6MB hoặc >25MP -> 413 AI_IMAGE_TOO_LARGE; sai magic bytes/header không đọc được kích thước -> 415 AI_IMAGE_UNSUPPORTED. File cases để Manual, người dùng tự chọn fixture thật; không giả file đã upload.
- Missing Bearer -> 401. Không gán errorCode AI riêng cho auth nếu chưa được contract quy định.
- 429 AI_RATE_LIMITED phải có Retry-After; 503 AI_UNAVAILABLE; 504 AI_TIMEOUT; 502 AI_BAD_OUTPUT: tạo response examples và mô tả điều kiện cần fixture/fault injection. Không spam request để ép quota hoặc giả vờ deterministic request có thể gây provider lỗi.
AI quota đã triển khai: voice 30/10 phút; receipt 10/10 phút,50/ngày; chat 30/10 phút,200/ngày; bulkhead provider 8 toàn hệ thống. Không tạo load loop. Quota kiểm tra trước validation; negative cases vẫn tiêu lượt.
Assert hành vi hiện tại: không OPEN_SCREEN, follow-up edit tắt, UNPAID không draft, ranh giới byte/pixel chính xác. Provider errors chỉ test khi có fixture tương ứng.

14. Scripts, examples và bàn giao
- Mỗi request có mô tả mục đích, auth, prerequisite, expected HTTP, response convention, trạng thái contract.
- Happy path assert đúng status. Không dùng pm.response.code in [200,400,401,404,500] để cho mọi response pass. Transaction Create mới assert 201; Replay assert 200.
- List Wallets/Categories/Monthly Budgets/Category Budgets/Transactions/Admin Notifications tự lưu ID đúng DTO, giữ lựa chọn hiện tại nếu còn hợp lệ, xóa ID nếu không còn mục phù hợp. Ví nguồn/đích phải khác nhau. List danh mục tách EXPENSE và INCOME.
- Kiểm tra BASE-URL ở collection và các biến cần dùng ở từng request; không thêm biến môi trường chứa credential/ID nhập cứng vào URL hoặc body. Login chỉ lưu token hợp lệ; response lỗi giữ token cũ. USER và ADMIN không ghi đè phiên nhau.
- 204 không parse JSON và kiểm tra body rỗng. 201/202 auth body rỗng cũng không parse JSON.
- Auth/User 200 assert success=true và data tồn tại; Finance/AI assert DTO trực tiếp, không buộc data envelope. Health native payload.
- AI assert cấu trúc ổn định, không assert draft có ID/amount/date cụ thể từ model hoặc văn bản answer cố định.
- Error example chung: {"timestamp":"2026-12-04T00:00:00Z","status":400,"errorCode":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","path":"/api/v1/ai/voice/extract","fieldErrors":[{"field":"transcript","message":"Không được rỗng"}]}.
- Giữ exception shortfallMinor trên budget error. Không bọc lỗi trong ApiResponse.
- Không lưu token/password/OTP thật vào saved examples; không console.log secret, transcript hay ảnh.
- Không đưa POST /internal/v1/voice/extract, /internal/v1/receipts/extract, /internal/v1/chat/turn hoặc FastAPI GET /health vào collection public. Chúng cần host và secret riêng, chưa nằm trong yêu cầu này.
- Giữ Dashboard/First Setup ngoài phạm vi nếu chưa có đặc tả; Notifications/V2/Admin theo mục 15–17 dưới đây.
- Ghi collection description: ngày rà soát, AI v1 đã triển khai/chốt, notification đã tích hợp, folder 09 đã xóa; nêu giới hạn runtime/provider/email, không giả kết quả live.
- Kết thúc bằng danh sách folders/requests đã tạo, environments, biến cần điền/chọn file, phần chưa thực hiện được và các TODO contract.

15. Folder 10 - Notifications
Bearer ACCESS_TOKEN USER, inbox trả DTO trực tiếp:
GET /api/v1/notifications?page=0&size=20&readStatus=ALL ->200 {items,page,totalPages,unreadCount,snapshotAt}.
readStatus=ALL|READ|UNREAD, size 1..100. Lưu NOTIFICATION_SNAPSHOT_AT; lưu notificationId item đầu vào
NOTIFICATION_ID hoặc xóa biến nếu inbox trống. Không ghi đè cutoff từ count/detail.
GET /api/v1/notifications/unread-count ->200 {unreadCount,snapshotAt}.
GET /api/v1/notifications/{{NOTIFICATION_ID}} ->200 item.
PATCH /api/v1/notifications/{{NOTIFICATION_ID}}/read với {"read":true} ->200 item; không hỗ trợ false.
POST /api/v1/notifications/read-all với {"through":"{{NOTIFICATION_SNAPSHOT_AT}}"} ->200
{affectedCount,unreadCount,snapshotAt}; phải lấy cutoff từ List trước, UTC Z không ở tương lai.
DELETE /api/v1/notifications/{{NOTIFICATION_ID}} ->204 soft delete.
Item {notificationId,type,title,body,createdAt,readAt,amountMinor,target}; type gồm DAILY_REMINDER,
BUDGET_WARNING,BUDGET_EXCEEDED,SYSTEM. SYSTEM hiện target=null.
GET /api/v2/users/me/notification-settings ->200 ApiResponse data có các field V1 +emailFinanceEnabled.
PATCH cùng URL partial với các preference V1, không gửi emailFinanceEnabled nếu chỉ đổi preference.
Thêm riêng Enable Finance Email {"emailFinanceEnabled":true} và Disable {"emailFinanceEnabled":false}.
Enable chỉ dùng khi test account đã verify và đồng ý; chưa verify ->409 NOTIFICATION_EMAIL_UNVERIFIED.
Giữ Settings V1 trong folder 02, ghi rõ Legacy và trỏ tới V2, không xóa request cũ.

16. Folder 11 - Admin Notifications
Admin Login POST /api/v1/auth/login No Auth với
{"usernameOrEmail":"{{ADMIN_USERNAME_OR_EMAIL}}","password":"{{ADMIN_PASSWORD}}","rememberMe":true}.
200 data.token -> ADMIN_ACCESS_TOKEN/ADMIN_REFRESH_TOKEN. Admin Refresh No Auth POST /api/v1/auth/refresh
với {"refreshToken":"{{ADMIN_REFRESH_TOKEN}}"}: 200 data là token pair, thay cả hai ADMIN_*.
Admin Logout cùng refresh token POST /api/v1/auth/logout ->204, chỉ xóa hai ADMIN_*.
Verify Admin Profile GET /api/v1/users/me dùng ADMIN_ACCESS_TOKEN, assert data.role=ADMIN/status=ACTIVE;
không ghi đè USER_ID, lưu ADMIN_USER_ID khi role/status hợp lệ. Mọi route dưới đây dùng Bearer ADMIN_ACCESS_TOKEN.
GET /api/v1/admin/notifications?page=0&size=10&keyword=&targetType=ANY&period=ALL ->200 envelope
{items,page,size,totalElements,totalPages}; targetType ANY|ALL|SPECIFIC, period ALL|TODAY|7D|30D|3M.
GET /api/v1/admin/notifications/{{ADMIN_NOTIFICATION_ID}} ->200 envelope.
Send To One User POST /api/v1/admin/notifications với
{"title":"Thông báo test Postman","body":"Thông báo minh họa để kiểm tra Android.",
"targetType":"SPECIFIC","recipientIds":["{{NOTIFICATION_RECIPIENT_USER_ID}}"]} ->201 envelope.
Title 1..300, body 1..500. SPECIFIC 1..1000 UUID, chỉ USER ACTIVE hợp lệ.
Hai request gửi thông báo bắt buộc có Idempotency-Key: {{ADMIN_IDEMPOTENCY_KEY}} (UUID).
Pre-request giữ key khi retry cùng title/body/targetType/recipientIds; đổi UUID khi nội dung/người nhận thay đổi.
Lưu snapshot chuẩn hóa vào LAST_ADMIN_NOTIFICATION_JSON. Muốn chủ động gửi thông báo mới có nội dung giống hệt, xóa ADMIN_IDEMPOTENCY_KEY trước khi Send. Không tự retry mutation.
Send To All Users (Manual Broadcast) cùng URL/body nhưng targetType=ALL, recipientIds=[].
Không chạy cả folder/collection trên dữ liệu thật. ADMIN không thuộc người nhận.
Response data {id,senderId,title,body,targetType,recipientCount,sentAt,status:"SENT"}; lưu id vào
ADMIN_NOTIFICATION_ID, không gán vào NOTIFICATION_ID vì hai loại ID khác nhau.
DELETE /api/v1/admin/notifications/{{ADMIN_NOTIFICATION_ID}} ->204, chỉ xóa lịch sử Admin, không thu hồi inbox.
SYSTEM không tạo email; FCM background push cần APK/backend đã cấu hình riêng theo FIREBASE_PUSH.md.
SENT của Admin chỉ nói đã ghi inbox, không phải FCM acceptance/display. Có idempotency; không tự retry Send.
Recipient query hiện chưa áp notificationsEnabled/otherNotificationsEnabled; ghi rõ hạn chế này.

17. Negative cases và test thủ công
Không thêm lại các request negative đã xóa ở folder 09. Tham chiếu kiểm thử thủ công: inbox Missing Bearer ->401; read=false ->400 BAD_REQUEST; non-UTC through ->400 BAD_REQUEST;
USER gọi GET /api/v1/admin/notifications ->403; AI conversation UUID sai ->400 VALIDATION_ERROR;
AI Missing Bearer ->401. Không tự gửi request khi tạo cấu hình.
Flow: USER Login -> Get My Profile -> điền NOTIFICATION_RECIPIENT_USER_ID=data.id -> Admin Login ->
Verify Admin Profile -> Send To One User -> List Notifications bằng USER. Android mở/quay lại Home để sync.
Email tài chính phụ thuộc flags/consent/sender/action routes; không tạo public test-mail endpoint giả.

18. Device registration (source mới, chỉ thêm thủ công khi cần kiểm thử transport)
Bearer ACCESS_TOKEN USER. PUT /api/v1/notifications/devices/{{PUSH_INSTALLATION_ID}} với
{"token":"{{FCM_DEVICE_TOKEN}}","refreshToken":"{{REFRESH_TOKEN}}","bindingId":"{{PUSH_BINDING_ID}}"}
->204 empty; installation/binding là UUID, không tự đổi mỗi lần replay. USER phải ACTIVE/verified,
refresh token thuộc chính USER và session còn sống. Token/refreshToken 1..4096 ký tự.
DELETE cùng URL?bindingId={{PUSH_BINDING_ID}} ->204 empty; không xóa binding của APK thật ngoài ý muốn.
Missing Bearer ->401; invalid refresh ->401 AUTH_REFRESH_TOKEN_INVALID; replaced binding/device cap ->409 BAD_REQUEST.
Không gọi FCM trực tiếp, không đưa Google service-account private key hoặc OAuth token vào collection.
Các request này không tự cấp FCM token và không chứng minh Android nhận push; dùng FIREBASE_PUSH.md để test thiết bị.
Đây là prompt cập nhật theo source, không phải bằng chứng collection online đã được bổ sung device endpoints.
```
