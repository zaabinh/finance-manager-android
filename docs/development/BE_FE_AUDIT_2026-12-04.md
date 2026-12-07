# Audit BE ↔ FE — 2026-12-04

Nhánh `feature/ai-backend` sau khi merge các PR #29 (voice), #30 (chatbot), #31 (OCR), #32 (notification) từ `develop`.
Phạm vi: `backend/src` (Spring Boot) và `android/app/src` (Java/XML). Không gồm `web-admin/`, `ai-service/`.

## 1. Knowledge graph (graphify)

- Đầu vào: 444 file code (426 `.java`, 13 `.sql`, 5 `.yml`). Chỉ trích xuất AST, không trích xuất ngữ nghĩa cho docs.
- Kết quả: 5.054 node, 17.477 cạnh, 172 cộng đồng, không có vòng import. Output ở `graphify-out/` (đã thêm vào `.git/info/exclude`).
- God node (bậc cao nhất): `FinanceBook` (191), `Resource` (117), `TransactionType` (113), `ErrorCode` (95), `SessionSnapshot` (78), `Transaction` (77), `AuthenticatedUser` (74), `Budget` (70), `FinanceSupport` (68), `SessionStore` (67).
  - Android xoay quanh `FinanceBook` (sổ trong bộ nhớ) và `SessionSnapshot`/`SessionStore` (cách ly theo phiên). Backend xoay quanh `ErrorCode`, `AuthenticatedUser` (chủ sở hữu) và `FinanceSupport` (khóa ví, kiểm tra số dư).
- Các cộng đồng chính: BE Budget API, BE Auth core / Refresh sessions / Rate limiting / Security config, BE response DTO + controller; FE FinanceBook domain, FE FinanceViewModel, FE DI container (`AppContainer`), FE Retrofit API, FE Voice parser, FE Chatbot + utils, FE Mock store + persistence.
- Mục "surprising connections" chỉ là trùng tên lớp lồng `Builder` giữa BE và FE (nhiễu của AST), không phải phụ thuộc thật.

## 2. Bảng độ ổn định theo tính năng

| Tính năng | BE | Android | Test | Trạng thái |
|---|---|---|---|---|
| Auth (login/refresh/logout/đổi phiên) | Refresh xoay vòng, phát hiện dùng lại token, trả 401 `AUTH_REFRESH_TOKEN_INVALID` | `TokenAuthenticator` gắn theo `generation` của phiên, chỉ xóa phiên khi 401/403 | BE unit + `AuthenticationIT` (chưa chạy, cần Docker); FE unit | Ổn định |
| Ví (wallets) | Mọi SQL có `user_id`, `status=ALL` mặc định | DTO khớp, `WalletType` khớp `CASH/BANK/SAVINGS` | Có | Ổn định |
| Danh mục | Có `user_id`, kiểm tra loại | DTO khớp | Có | Ổn định |
| Giao dịch (gồm TRANSFER, idempotency `clientRequestId`) | Advisory lock + fingerprint, replay trả 200, khóa ví theo thứ tự | Khóa giữ qua xoay màn hình; replay VOIDED quy về `TRANSACTION_REPLAY_VOIDED` phía client | Có | Ổn định |
| Ngân sách / ngân sách tháng | Có `user_id`, kiểm tra danh mục chi | DTO khớp | Có | Ổn định |
| Dashboard | Một snapshot | Chỉ đọc các trường cần | Có | Ổn định |
| Thông báo (inbox, nhắc hằng ngày, tray) | `/notifications`, `/v2/.../notification-settings` | Alarm/tray theo từng tài khoản, hủy khi hết phiên | Có | Ổn định |
| Voice | Không có endpoint (chạy trên máy) | Có, idempotent | Có (parser) | Chạy được, còn lỗi nhỏ (xem M3) |
| Chatbot | Không có endpoint (rule-based trên máy) | Lịch sử lưu theo tài khoản | Có | Đã sửa 3 lỗi; còn vấn đề quyền riêng tư (H1) |
| OCR | Không có endpoint (ML Kit trên máy) | Có | Parser có test | Đã sửa 2 lỗi |
| Phân tích (Analytics) | Không có endpoint | Chỉ có dữ liệu demo ở flavor mock | — | Chưa nối backend (M2) |
| AI backend (`AI_*` ErrorCode) | ErrorCode/handler có, chưa có controller | Chưa có client | — | Đang làm (agent khác) |

Route Retrofit khớp 1–1 với controller. Tên trường, kiểu và enum của DTO khớp ở tất cả module đã kiểm tra. Mã lỗi BE chưa được ánh xạ riêng trên Android (`*_NAME_CONFLICT`, `CATEGORY_TYPE_IN_USE`, `FINANCE_AMOUNT_OVERFLOW`) rơi về thông báo chung theo HTTP status (409/400/422).

## 3. Phát hiện, xếp theo mức độ

### Cao
- **H1. Lịch sử chatbot (có số dư, giao dịch) lưu dạng văn bản thường và được sao lưu lên cloud.** `chatbot/data/ChatbotRepository.java:48,90` dùng SharedPreferences thường `fintrack_chatbot_prefs`. `allowBackup=true` và các rule chỉ loại trừ file session. Tình huống: Google backup hoặc chuyển máy sẽ mang theo câu trả lời của bot (số dư ví, ngân sách). → **Đã loại trừ khỏi backup** (mục 4). Lưu trữ vẫn chưa mã hóa: thuộc phần chatbot repository nên chỉ báo cáo.
- ✅ (04/12, sửa sau audit: `SessionStore.clear` gọi callback xóa lịch sử chatbot của userId vừa kết thúc phiên, nối trong `AppContainer`; test `SessionStoreTest.clear_reportsTheEndedAccountOnce_andStaleClearsReportNothing`) **H2. Lịch sử chatbot chỉ bị xóa khi người dùng bấm "Đăng xuất thiết bị này".** `settings/ui/SettingSecurityActivity.java:135`. Lịch sử không bị xóa khi vô hiệu hóa tài khoản (`user/viewmodel/UserViewModel.java:105`), khi refresh token bị thu hồi/hết hạn (`TokenAuthenticator` xóa phiên) hay khi phiên "không ghi nhớ" kết thúc. Vì key gắn theo `userId` nên tài khoản khác không đọc được, nhưng dữ liệu tài khoản đã xóa vẫn nằm trên máy. Thuộc logout path nên chỉ báo cáo. Hướng sửa: xóa trong `SessionStore.clear` hoặc `SessionExpiry`.

### Trung bình
- **M1. OCR có thể tự chọn ví đã lưu trữ.** `transaction/ui/TransactionReviewActivity.java` (trước đây dòng 308 và 409, `book.wallets().get(0)`). Danh sách ví lấy với `status=ALL`, sắp theo `sort_order,name`. Nếu ví đầu danh sách đã lưu trữ, khi lưu server trả 409 `WALLET_ARCHIVED`. Gợi ý danh mục cũng không loại danh mục đã lưu trữ (dòng 228). → **Đã sửa.**
- **M2. Analytics không có dữ liệu ở dev/staging/prod.** `core/di/AppContainer.java:129-132` chỉ tạo provider khi `USE_MOCK`. Nút "Xem phân tích" của chatbot và nút Báo cáo ở Home mở ra màn hình "chưa kết nối". Đây là thiếu tính năng, không phải lỗi hồi quy.
- ✅ (04/12: payee = null, bỏ `EXTRA_PAYEE`) **M3. Voice ghi ghi chú vào cả `payee`.** `voice/ui/VoiceTransactionActivity.java:1016-1017` (`note, note`) và `:1106` (`EXTRA_PAYEE, note`). Khi không có ghi chú, ghi chú mặc định "Chi tiêu"/"Thu nhập" cũng thành payee. Thuộc phần voice nên chỉ báo cáo.
- **M4. Chatbot tính "tháng này" theo múi giờ của thiết bị.** Các màn ngân sách dùng múi giờ của tài khoản (`FinanceBook.monthAt`). Tình huống: thiết bị UTC, tài khoản `Asia/Ho_Chi_Minh`, 00:30 ngày 1 → bot báo ngân sách tháng trước. → **Đã sửa.**
- **M5. Logout chờ server trả lời rồi mới xóa phiên local.** `auth/viewmodel/AuthViewModel.java:233-239`. Khi offline, người dùng phải chờ tới timeout OkHttp (30s) mới về được Login. Thuộc logout path nên chỉ báo cáo. **Giữ nguyên, cần người quyết định:** `AuthViewModelTest` khẳng định cố ý chỉ xóa phiên sau khi server trả lời (dòng 311).

### Thấp
- **L1. Câu trả lời giao dịch của chatbot dùng `\n` trong khi nội dung bot được render bằng `Html.fromHtml`**, nên cả câu dính thành một dòng. Ghi chú của người dùng cũng được chèn vào HTML mà không escape. → **Đã sửa.**
- **L2. OCR chạy hai lần khi xoay màn hình lúc đang đọc ảnh.** `transaction/viewmodel/TransactionReceiptViewModel.java:37`: guard chỉ bỏ qua khi đã SUCCESS. → **Đã sửa.**
- **L3. Sót lại sau merge:** chatbot (`chatbot/ui/ChatbotActivity.java:251-252`) và voice (`:1101-1102`) gửi cả `EXTRA_AMOUNT` lẫn `EXTRA_PREFILL_AMOUNT_MINOR`, nên form đặt số tiền hai lần. Vô hại nhưng thừa. Có 97 string không được dùng, trong đó có `chatbot_welcome_message` (lời chào đang hard-code trong `ChatbotRepository.java:197-206`), `chatbot_action_*`, `ocr_review_title`, `receipt_camera_permission_*`, `voice_*_label`. Không tìm thấy dấu xung đột merge hay class trùng. Manifest đủ activity, receiver và shortcut.
- **L4. Ngày prefill từ thông báo** (`TransactionFormActivity.java:122-137`) và ngày hiển thị trong OCR (`FinanceUi.date(date)` không truyền múi giờ) dùng múi giờ thiết bị thay vì của tài khoản.
- **L5. Backend:** không thấy query nào thiếu kiểm tra chủ sở hữu (mọi SQL nghiệp vụ đều lọc `user_id`; `refresh_sessions` tra theo hash token). Chưa có controller AI cho các mã `AI_*` mới.

## 4. Đã sửa

| File | Thay đổi |
|---|---|
| `android/.../chatbot/domain/FinancialChatbotEngine.java` | Câu trả lời giao dịch dùng `<br/>`, escape ghi chú của người dùng (L1); tháng hiện tại lấy theo `book.monthAt(now)` (M4) |
| `android/.../transaction/ui/TransactionReviewActivity.java` | Thêm `firstActiveWallet()` để chỉ chọn ví chưa lưu trữ; gợi ý danh mục bỏ qua danh mục đã lưu trữ (M1) |
| `android/.../transaction/viewmodel/TransactionReceiptViewModel.java` | Không đọc lại OCR khi đang LOADING (L2) |
| `android/app/src/main/res/xml/backup_rules.xml`, `data_extraction_rules.xml` | Loại trừ `fintrack_chatbot_prefs.xml` khỏi cloud backup và device transfer (H1, phần backup) |
| `android/.../test/.../FinancialChatbotEngineTest.java` | Thêm 3 test: câu hỏi chi tiêu có số tháng vẫn đi vào báo cáo; HTML dùng `<br/>`; escape ghi chú |

Hai test HTML **đã fail trước khi sửa** và pass sau khi sửa. Test định tuyến báo cáo pass ngay từ đầu (không có lỗi ở đó, giữ lại làm hồi quy). Fix M1/L2 nằm trong Activity/ViewModel dùng ML Kit nên không có unit test; chỉ đã build, chưa kiểm tra trên thiết bị.

## 5. Kết quả chạy test (thật)

- Backend `./mvnw -q test`:
  - Lần 1: 172 test, **1 fail** — `GlobalExceptionHandlerTest.oversizedUploadReturnsAiImageTooLarge` (agent khác đang sửa `GlobalExceptionHandler` dở dang).
  - Lần 2: **exit 0, 0 fail**.
  - 9 test `*IT` (Testcontainers: Postgres/Redis) không chạy ở phase `test`. Docker daemon không chạy (`dockerDesktopLinuxEngine` không tồn tại), nên `verify` cũng sẽ lỗi.
- Android `./gradlew testMockDebugUnitTest testDevDebugUnitTest assembleDevDebug assembleMockDebug`:
  - Trước khi sửa: 336/336 pass mỗi variant, build OK.
  - Sau khi sửa: 340/340 pass mỗi variant, build OK. Lần chạy này gồm cả thay đổi dở dang của agent khác ở voice/chatbot repository/logout.
- Chưa chạy instrumented test (`androidTest`, 14 file), cần emulator.

## 6. Việc còn lại cho người

1. M5: quyết định có đổi thứ tự logout (xóa local trước) hay không — hiện có test khẳng định hành vi cũ. H2 đã xử lý.
2. H1: chuyển lịch sử chatbot sang storage mã hóa (như `EncryptedSessionStorage`) hoặc chỉ lưu tin nhắn của người dùng.
3. ~~M3~~ đã xử lý.
4. M2: nối Analytics với backend (hoặc ẩn nút ở flavor thật).
5. L3: dọn 97 string thừa và bỏ `EXTRA_AMOUNT` trùng.
6. Chạy `./mvnw verify` khi có Docker, và chạy `connectedDevDebugAndroidTest` trên emulator.
