# Audit và prompt Postman — dong-finance

Audit source ngày 04/12/2026; chưa gọi localhost hoặc staging để kiểm chứng deployment.

Lưu ý sau cập nhật contract: `CONTRACT.md` đã sửa trạng thái Finance và bổ sung môi trường;
`AI_CONTRACT.md` đã bổ sung các đề xuất làm rõ §2–§3 và danh sách điều kiện frozen §7.
Các phát hiện bên dưới phản ánh lần audit trước cập nhật. Prompt này vẫn giữ AI ở trạng thái DRAFT;
chưa dùng các đề xuất mới chưa duyệt làm assertion cứng.

## Kết quả audit

- `CONTRACT.md` là tài liệu tổng quan, phải đọc cùng `AUTHENTICATION_IMPLEMENTATION.md`, `FINANCE_CRUD_CONTRACT.md` và `../development/user_profile_settings_backend_guide.md` mới có đủ route/payload.
- Phần Availability/current finance của `CONTRACT.md` đã lỗi thời: source có Wallet/Category/Budget/MonthlyBudget/Transaction controllers; contract finance hiện nhận TRANSFER. Có source không đồng nghĩa đã deploy hoặc đã đạt nghiệm thu.
- `AI_CONTRACT.md` vẫn là DRAFT, chưa frozen; không tìm thấy mapping public `/api/v1/ai` trong backend Java hiện tại. Chỉ tạo request theo đề xuất, không khẳng định chúng đang chạy.
- Draft AI dùng `type`, Transaction API dùng `transactionType`; không POST nguyên draft vào transactions. Phải bỏ hints/missingFields/uncertainFields/source/currency và tạo clientRequestId sau bước xác nhận.
- AI còn thiếu quy tắc required fields theo type; schema đầy đủ của OPEN_SCREEN; giới hạn/validation pendingDraft và hints; chính sách receipt UNPAID/UNKNOWN có được tạo draft; UUID conversationId không hợp lệ trả mã nào; 6 MB là decimal hay binary và 25 MP tính chính xác thế nào. Không tự biến các điểm này thành assertion cứng.
- `TransactionDraft` nói mọi trường không chắc chắn để null nhưng lại định nghĩa uncertainFields là trường có giá trị độ tin thấp: cần thống nhất khi frozen.
- Receipt có ngày YYYY-MM-DD, draft cần Instant: chưa chốt giờ khi chỉ có ngày. Không tự gán 00:00 hoặc thời điểm hiện tại.
- Internal API chỉ mô tả body khái quát, không phải schema public hoàn chỉnh; không đưa shared secret hoặc route nội bộ vào flow mobile/public.
- Gradle dev/mock: `http://10.0.2.2:8080/` là host alias của Android Emulator. Postman desktop gọi cùng backend trên máy qua `http://localhost:8080`. Staging: `https://api-staging-dongfinance.zaabinh.id.vn`.
- Source còn có Dashboard, Notifications, Notification Settings v2 và First Setup ngoài phạm vi hai contract được yêu cầu; prompt này không suy diễn payload của chúng.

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
USERNAME, EMAIL, PASSWORD, NEW_PASSWORD, OTP, RESET_OTP,
WALLET_ID, DESTINATION_WALLET_ID, CATEGORY_ID, INCOME_CATEGORY_ID,
MONTHLY_BUDGET_ID, BUDGET_ID, TRANSACTION_ID,
MONTH = 2026-12, CONVERSATION_ID, CLIENT_REQUEST_ID, OCCURRED_AT,
PENDING_DRAFT_JSON = null.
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
login | {"usernameOrEmail":"{{EMAIL}}","password":"{{PASSWORD}}"} | 200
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
GET /me (không nối thêm /me lần nữa): 200 ApiResponse<UserProfile>, lưu data.id vào USER_ID khi thành công.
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

12. Folder 08 - AI (DRAFT - Not Verified)
Toàn bộ endpoint AI dưới đây là đề xuất chưa frozen, chưa có public controller được tìm thấy trong source; không báo đã triển khai. Bearer; success DTO trực tiếp. Tạo request cấu hình sẵn, không gọi thử.
Thêm header tùy chọn X-Request-Id là UUID; không assert server echo response header vì contract chỉ nói echo trong log.

A. POST {{BASE-URL}}/api/v1/ai/voice/extract
Content-Type application/json:
{"transcript":"hôm qua uống cà phê 45 nghìn bằng tiền mặt","alternatives":["hôm qua uống cà phê bốn mươi lăm nghìn bằng tiền mặt"]}
transcript 1–500 ký tự sau trim; alternatives optional <=3 phần tử, mỗi phần tử <=500.
200: {"draft":<TransactionDraft hoặc null>,"warnings":[],"model":"provider/model-id","promptVersion":"voice-v1"}
Thêm request Non Transaction: {"transcript":"Xin chào","alternatives":[]}; theo draft contract 200, draft null, warnings chứa NOT_A_TRANSACTION.

B. POST {{BASE-URL}}/api/v1/ai/receipts/extract
form-data duy nhất key image, type File; để người dùng chọn ảnh local, không giả đường dẫn hoặc gửi base64. File JPEG/PNG/WebP kiểm tra magic bytes, <=6 MB, <=25 MP. Không tự đặt multipart Content-Type.
200 DTO:
{"receipt":{"documentType":"RECEIPT","paymentStatus":"PAID","merchant":"Bách Hóa Xanh","subtotalMinor":210000,"discountMinor":10000,"taxMinor":null,"totalMinor":200000,"paidMinor":200000,"currency":"VND","transactionDate":"2026-12-01","paymentMethod":"CASH","evidence":{"totalMinor":"TỔNG CỘNG 200.000"}},"draft":<TransactionDraft hoặc null>,"warnings":[],"model":"provider/model-id","promptVersion":"receipt-v1"}
documentType RECEIPT|INVOICE|TRANSFER_SLIP|OTHER|UNREADABLE.
paymentStatus PAID|UNPAID|UNKNOWN, không mặc định PAID.
paymentMethod CASH|CARD|TRANSFER|EWALLET|UNKNOWN.
evidence optional, mỗi chuỗi <=120 ký tự.
draft chỉ có khi documentType RECEIPT/TRANSFER_SLIP và totalMinor hợp lệ; điều kiện này không cam kết mọi trường hợp đều có draft.
Warnings có thể NOT_A_RECEIPT,UNREADABLE,UNPAID_DOCUMENT,UNSUPPORTED_CURRENCY,AMOUNT_INCONSISTENT,MULTIPLE_TOTALS.
Không suy diễn chính sách draft cho UNPAID/UNKNOWN hoặc giờ UTC từ receipt chỉ có ngày.

C. POST {{BASE-URL}}/api/v1/ai/chat/messages
JSON {"message":"Tháng này tôi chi bao nhiêu?","conversationId":null,"pendingDraft":null}
message 1–1000 ký tự; conversationId UUID optional. Server stateless, không lưu history.
200 example:
{"conversationId":"338c58d4-f834-4b5e-8b8d-cd24f706e407","answer":"Câu trả lời minh họa","facts":[{"tool":"get_monthly_summary","month":"2026-12"}],"action":null,"draft":null,"model":"provider/model-id","promptVersion":"chat-v1"}
Lưu conversationId khi response hợp lệ. Thêm Follow-up request:
{"message":"Đổi số tiền thành 50000 đồng","conversationId":"{{CONVERSATION_ID}}","pendingDraft":{{PENDING_DRAFT_JSON}}}
Nếu response.draft là object, lưu JSON.stringify(draft) vào PENDING_DRAFT_JSON; nếu không có draft thì đặt lại null để không giữ draft cũ. Không chèn draft trong dấu ngoặc kép.
action null|REVIEW_DRAFT|OPEN_SCREEN; REVIEW_DRAFT yêu cầu draft khác null. OPEN_SCREEN chưa có schema đích điều hướng: ghi TODO, không bịa screenId/route.
facts chỉ mô tả tool đã gọi, không assert số liệu tài chính hoặc câu trả lời cố định. Hỏi ngoài phạm vi/dữ liệu người khác -> 200 với câu từ chối.

TransactionDraft example (dùng cho response examples, không dùng nguyên làm Transaction POST):
{"type":"EXPENSE","amountMinor":45000,"currency":"VND","note":"Cà phê","payee":"Highlands","occurredAt":"2026-12-02T03:00:00Z","walletId":null,"destinationWalletId":null,"categoryId":null,"hints":{"wallet":"tiền mặt","destinationWallet":null,"category":"đồ uống"},"missingFields":["walletId","categoryId"],"uncertainFields":["occurredAt"],"source":"VOICE"}
type EXPENSE|INCOME|TRANSFER|null; amountMinor integer 1..999999999999 hoặc null; currency VND|null; IDs UUID|null; source VOICE|RECEIPT|CHAT. Wallet/category ID do Core resolve từ active resources của user. Client không gửi timezone/referenceTime/userId/context cho AI public APIs.
AI không ghi giao dịch. Không tự động chain AI draft -> POST transactions. User phải review; mapping type -> transactionType, chỉ giữ field Transaction cho phép và tạo clientRequestId mới sau xác nhận.

13. Folder 09 - Negative and Manual Cases
Tạo negative requests riêng, không đổi happy-path requests. Mỗi case ghi expected status/errorCode theo contract:
- Finance UUID sai định dạng -> 400 BAD_REQUEST; money âm/zero sai quy tắc -> 422; foreign/missing resource UUID -> 404 NOT_FOUND; insufficient funds -> 409 WALLET_INSUFFICIENT_FUNDS.
- AI transcript rỗng/quá 500, alternatives >3, message rỗng/quá 1000, receipt thiếu image -> 400 VALIDATION_ERROR.
- Receipt >6MB hoặc >25MP -> 413 AI_IMAGE_TOO_LARGE; sai magic bytes/ảnh hỏng -> 415 AI_IMAGE_UNSUPPORTED. File cases để Manual, người dùng tự chọn fixture thật; không giả file đã upload.
- Missing Bearer -> 401. Không gán errorCode AI riêng cho auth nếu chưa được contract quy định.
- 429 AI_RATE_LIMITED phải có Retry-After; 503 AI_UNAVAILABLE; 504 AI_TIMEOUT; 502 AI_BAD_OUTPUT: tạo response examples và mô tả điều kiện cần fixture/fault injection. Không spam request để ép quota hoặc giả vờ deterministic request có thể gây provider lỗi.
AI quota đề xuất: voice 30/10 phút; receipt 10/10 phút,50/ngày; chat 30/10 phút,200/ngày; bulkhead provider 8 toàn hệ thống. Đây là DRAFT, không tạo load loop.
Không assert các điểm AI chưa chốt (required fields từng type, OPEN_SCREEN schema, pendingDraft constraints, receipt unpaid policy, MB boundary).

14. Scripts, examples và bàn giao
- Mỗi request có mô tả mục đích, auth, prerequisite, expected HTTP, response convention, trạng thái contract.
- Happy path assert đúng status. Không dùng pm.response.code in [200,400,401,404,500] để cho mọi response pass. Transaction Create mới assert 201; Replay assert 200.
- 204 không parse JSON và kiểm tra body rỗng. 201/202 auth body rỗng cũng không parse JSON.
- Auth/User 200 assert success=true và data tồn tại; Finance/AI assert DTO trực tiếp, không buộc data envelope. Health native payload.
- AI assert cấu trúc ổn định, không assert draft có ID/amount/date cụ thể từ model hoặc văn bản answer cố định.
- Error example chung: {"timestamp":"2026-12-04T00:00:00Z","status":400,"errorCode":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","path":"/api/v1/ai/voice/extract","fieldErrors":[{"field":"transcript","message":"Không được rỗng"}]}.
- Giữ exception shortfallMinor trên budget error. Không bọc lỗi trong ApiResponse.
- Không lưu token/password/OTP thật vào saved examples; không console.log secret, transcript hay ảnh.
- Không đưa POST /internal/v1/voice/extract, /internal/v1/receipts/extract, /internal/v1/chat/turn hoặc FastAPI GET /health vào collection public. Chúng cần host và secret riêng, chưa nằm trong yêu cầu này.
- Không suy diễn thêm Dashboard/Notifications/v2/First Setup khi chưa có contract payload trong prompt.
- Ghi collection description: CONTRACT overview có trạng thái finance cũ; Finance CRUD contract là nguồn route/shape ưu tiên. AI vẫn DRAFT. Chưa kiểm chứng URL live.
- Kết thúc bằng danh sách folders/requests đã tạo, environments, biến cần điền/chọn file, phần chưa thực hiện được và các TODO contract.
```
