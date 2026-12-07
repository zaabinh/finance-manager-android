# AI-00 — Audit repository & PR (03/12/2026)

Phạm vi: `develop` + PR #29–#32, đối chiếu với [DONG_AI_BACKEND.md](DONG_AI_BACKEND.md).
Chỉ đọc code; **chưa build, chưa chạy test** trong lần audit này.

## 1. HEAD và trạng thái PR

| Ref | SHA / trạng thái |
| --- | --- |
| `origin/develop` | `a9b2bee` (local `develop` trùng) |
| PR #29 `feature/android-voice` | `1adf695`, OPEN, MERGEABLE, ahead 7 / behind 1 |
| PR #30 `feature/android-chatbot` | `0de4740`, OPEN, MERGEABLE, ahead 3 / behind 1 |
| PR #31 `feature/android-ocr` | `1386ce1`, OPEN, MERGEABLE, ahead 4 / behind 1 |
| PR #32 `feature/android-notification` | `eb0b9cd`, OPEN, MERGEABLE, ahead 5 / behind 0 (ngoài critical path AI) |

Kiểm tra lại lần 2 (03/12 chiều) sau các commit fix của Hoàng; kết quả cập nhật ở §4.

Đã tạo local branch theo dõi 4 nhánh trên (không checkout, working tree không đổi).

### Conflict giữa các PR (`git merge-tree`)

| Cặp | Kết quả |
| --- | --- |
| #29 × #30, #29 × #31, #30 × #31, #31 × #32 | sạch |
| #29 voice × #32 notification | **conflict** `TransactionFormActivity.java` |
| #30 chatbot × #32 notification | **conflict** `AndroidManifest.xml` |

#29 và #31 cùng sửa `TransactionFormActivity` nhưng merge tự động được. Đề xuất thứ tự merge: #31 → #29 → #30 → #32 (người làm #32 rebase cuối, vì notification ngoài scope AI).

## 2. Backend `develop` — những gì tái sử dụng được

| Thành phần | Hiện trạng | Dùng cho AI |
| --- | --- | --- |
| Spring Boot 3.5.16 / Java 21 | `spring-boot-starter-web`, security, oauth2-resource-server (JWT), JPA, Redis, actuator, springdoc | AI Gateway đặt trong cùng app, package `ai` |
| Error envelope | `ApiErrorResponse{timestamp,status,errorCode,message,path,fieldErrors}` + `ErrorCode` enum + `GlobalExceptionHandler` | Thêm mã `AI_*`, không tạo envelope mới |
| Rate limit | `RateLimitingService.checkAndRecord(scope, id, limit, duration)` — Lua fixed window, fallback in-memory khi Redis lỗi; ném `AUTH_RATE_LIMITED` | Tái dùng cơ chế; cần tham số hóa ErrorCode (hiện cứng `AUTH_RATE_LIMITED`) |
| Transaction API | `POST /api/v1/transactions` — `transactionType` ∈ `EXPENSE/INCOME/TRANSFER`, `amountMinor` (Long VND), `categoryId`, `walletId`, `destinationWalletId`, `occurredAt` (ISO string), `note`, `payee`, `clientRequestId` (idempotency) | TransactionDraft map 1-1 các trường này; AI **không** gọi endpoint này |
| Dashboard | `GET /api/v1/dashboard?month=YYYY-MM` → assets, monthlyFlow, budget, recent(5), wallets, categories, `timeZone` | Nguồn số liệu cho tool `get_monthly_summary`, `get_balance` |
| Budgets | `/api/v1/budgets`, `/api/v1/monthly-budgets` | Tool `get_budget_status` |
| Wallet/Category | `/api/v1/wallets`, `/api/v1/categories` (owner-scoped) | Resolve hint → ID của chính user |
| Multipart | Chưa cấu hình `spring.servlet.multipart` | Phải đặt giới hạn cho receipt |
| Redis | compose: `maxmemory 128mb`, `noeviction` | Key quota AI có TTL; khi đầy → ghi lỗi → fallback/fail closed |
| Deploy staging | `deploy-staging.yml`: test → build 1 image backend → GHCR `:<sha>` → SSH `deploy.sh` (retag, `compose up backend`, readiness qua Caddy, rollback) | Chỉ hỗ trợ **1 service**; `compose.yaml` staging nằm trên VPS, không có trong repo |

## 3. Sai lệch / rủi ro phát hiện

| # | Vấn đề | Ảnh hưởng | Đề xuất |
| --- | --- | --- | --- |
| B1 | `docs/api/CONTRACT.md` còn ghi Wallet/Category/Budget/Transaction "planned" và "Transfers are deferred", nhưng code đã có và hỗ trợ `TRANSFER` | Tài liệu lỗi thời, dễ làm agent hiểu sai | ✅ 04/12: đã cập nhật Availability + link AI_CONTRACT (draft) |
| B2 | `RateLimitingService` ném cứng `AUTH_RATE_LIMITED` | Quota AI trả mã lỗi auth | ✅ 04/12: overload `checkAndRecord(..., ErrorCode)` + 6 mã `AI_*`; `MaxUploadSizeExceededException` → 413 `AI_IMAGE_TOO_LARGE` |
| B3 | Không có giới hạn multipart | Upload ảnh không giới hạn | ✅ 04/12: `max-file-size: 6MB`, `max-request-size: 7MB`; magic bytes/pixel làm cùng endpoint receipt |
| B4 | CD chỉ build/deploy backend | Không deploy được `ai-service` | INF-02 mở rộng workflow + `deploy.sh` (2 image, cùng SHA) |
| B5 | Redis `noeviction` 128 MB dùng chung | Chat state lớn có thể làm Redis từ chối ghi → ảnh hưởng auth rate limit | MVP không lưu chat state trong Redis (xem kiến trúc §5) |
| B6 | Android OkHttp `readTimeout 30s` toàn cục | Receipt VLM có thể > 30s | Client AI riêng: read/call timeout 45s; server timeout provider 30s |

## 4. PR Android — việc cần sửa trước tích hợp AI

### PR #29 Voice — fix `1adf695` (một phần)
- ✅ Auto-save **mặc định tắt** (`getBoolean(KEY_AUTOSAVE_ENABLED, false)`), countdown không chạy khi thiếu danh mục hoặc checkbox tắt; predictor không còn fallback danh mục.
- ✅ 04/12 đã gỡ hẳn checkbox/timer/pref, chỉ lưu qua nút Xác nhận. (Trước đó: ⚠️ **Auto-save vẫn tồn tại dạng opt-in**: bật checkbox → `CountDownTimer(5000)` → `saveTransactionDirectly()` ghi giao dịch không cần bấm. Plan yêu cầu "không auto-save" → đề xuất **gỡ hẳn** checkbox/timer, chỉ giữ nút Xác nhận. Pref lưu theo thiết bị, không theo tài khoản.)
- ✅ 04/12 bỏ tự chọn ví (nguồn + ví nhận); để `null`, lưu báo `voice_wallet_required`. (Trước đó: ❌ **Vẫn tự chọn ví active đầu tiên** (`VoiceTransactionActivity` ~dòng 507–511, cả ví nhận khi chuyển khoản ~dòng 517) khi transcript không nhắc ví. Kết hợp auto-save bật → giao dịch có thể ghi vào ví user không chọn. Cần để `null` + yêu cầu chọn.)
- Nút `btnConfirmTransaction` gọi `saveTransactionDirectly()` — chấp nhận được vì là xác nhận tường minh trên màn hình review.
- `TransactionPrefill.resolve()` mặc định type `EXPENSE` khi null — chấp nhận cho form; draft AI giữ `type=null` + missing.
- Parser rule-based (`VoiceTransactionParser.parse/parseBest`) giữ làm **baseline V0** và fallback offline.

### PR #30 Chatbot — fix `0de4740` (đạt)
- ✅ Lịch sử theo tài khoản: key `chat_messages_<accountId>` (sanitize), `ChatbotActivity` lấy `sessionStore().current().userId`; có test trong `ChatbotRepositoryTest`.
- ✅ Thêm interface `AssistantBackend` (`LocalRuleBasedBackend` mặc định) → điểm cắm cho backend AI (MOB-03).
- ✅ 04/12 đăng xuất (Cài đặt → Bảo mật) xóa lịch sử chat của tài khoản đó (`ChatbotRepository.deleteHistory`); hết hạn phiên/vô hiệu hóa tài khoản chưa xóa. (Trước đó: ℹ️ Logout chưa xóa lịch sử của tài khoản cũ khỏi máy. Không lộ chéo tài khoản (key khác nhau) nhưng dữ liệu còn trên thiết bị — đề xuất xóa khi logout (P1).)
- `FinancialChatbotEngine` rule-based giữ làm baseline C0; action phải mở form, không ghi trực tiếp.

### PR #31 Receipt/OCR — fix `1386ce1` (đạt cho phạm vi UI)
- ✅ Review đánh dấu trường không chắc (amount/store/category) bằng nền cảnh báo + danh sách `uncertainFields`; prefill thủ công, batch và dọn file tạm (`OcrTempFiles`).
- ✅ Parser nhận diện thêm "tạm tính" khi tìm dòng tổng.
- ℹ️ Vẫn chưa có khái niệm `paymentStatus`/`documentType` ở client → sẽ đến từ API (`ReceiptExtractionResult`). Giữ UI/camera, thay nguồn extraction bằng API; regex = baseline R0.

### PR #32 Notification
Không động tới. Chỉ ghi nhận 2 conflict ở §1.

## 5. Quyết định cần người chốt (hôm nay)
1. Bình: duyệt [AI API contract](../api/AI_CONTRACT.md) (đặc biệt mã lỗi, giới hạn ảnh, quota mặc định).
2. Bình: provider/model + ngân sách + chính sách data retention (blocker live eval).
3. Hoàng: xác nhận mapping draft → `TransactionFormActivity`/`TransactionReviewActivity`; #29 còn bỏ tự chọn ví đầu tiên và quyết định gỡ hẳn auto-save opt-in.
4. Nhân: có quyền sửa `compose.yaml` staging trên VPS để thêm `ai-service` (mạng nội bộ, không publish port).
