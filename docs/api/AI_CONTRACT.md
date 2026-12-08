# AI API Contract — v1 (chốt phạm vi 07/12/2026)

Contract phản ánh public Spring Boot gateway và FastAPI runtime đã có trong `develop`
`965032cd293d6e431f08a8cb6ce336efda439eff`. Người dùng xác nhận phạm vi AI đã chốt trong phiên này.
Ba endpoint voice/receipt/chat đã triển khai; không còn là API đề xuất chưa có controller.
Luôn qua review trước khi lưu; `OPEN_SCREEN` không phát trong v1; sửa `pendingDraft` qua chat đang tắt.
Model/provider là cấu hình runtime: response `mock/...` chỉ là fixture, không chứng minh Gemini hoạt động.
Việc chốt contract không thay thế kiểm thử deployment, tài khoản và provider thật.
Kiến trúc: [ARCHITECTURE.md](../ai/ARCHITECTURE.md). [CONTRACT.md](CONTRACT.md) là tổng quan.

## 1. Quy ước chung

- Base: Spring Boot, `Authorization: Bearer <access JWT>` như mọi business API. Android **không** gọi FastAPI.
- Response thành công trả DTO trực tiếp (giống Wallet/Transaction), không bọc `ApiResponse`.
- Lỗi dùng `ApiErrorResponse` hiện có (`timestamp,status,errorCode,message,path,fieldErrors`).
- Tiền: `amountMinor` integer VND (`Long`), từ 1 đến `999999999999` khi có giá trị, theo [Finance CRUD contract](FINANCE_CRUD_CONTRACT.md). Không có số thực hoặc chuỗi số.
- Thời gian: ISO-8601 UTC (`Instant`). Ngày tương đối ("hôm qua") được tính theo timezone user lưu ở Core và `referenceTime` do Core cấp — client không gửi timezone.
- Không trích xuất được giá trị hợp lệ → `null`; trường bắt buộc còn thiếu nằm trong `missingFields`.
  Giá trị ứng viên hợp lệ nhưng mơ hồ có thể giữ để review và nằm trong `uncertainFields`;
  nếu chưa có ứng viên hợp lệ thì để `null` và vẫn đánh dấu uncertain. Hai danh sách có thể giao nhau.
  Không có giá trị mặc định ngầm; không tự chọn ví/danh mục đầu tiên. Ngoại lệ duy nhất đã chốt 04/12: ngày giao dịch
  mặc định là hôm nay (§2.1).
- Mọi draft đều mở màn hình xác nhận; không có chế độ tự lưu ở bất kỳ luồng AI nào (quyết định 04/12).
- Mọi ID (`walletId`, `categoryId`, …) đã được Core resolve trong danh sách **active của chính user**; ID không resolve được → `null` + hint text giữ lại.
- Không endpoint AI nào ghi giao dịch. Ghi sổ chỉ qua `POST /api/v1/transactions` sau khi user xác nhận form.
- Header tùy chọn `X-Request-Id` được echo lại trong log (không log nội dung).
  Không cam kết response header cùng tên.
- Public URL dùng `{{BASE-URL}}/api/v1/ai/...` theo môi trường trong [CONTRACT.md](CONTRACT.md#environments-and-base-url).
  Client không gửi `context`, `userId`, `referenceTime` hoặc `timeZone` vào body public.

## 2. TransactionDraft (dùng chung 3 luồng)

```json
{
  "type": "EXPENSE",
  "amountMinor": 45000,
  "currency": "VND",
  "note": "Cà phê",
  "payee": "Highlands",
  "occurredAt": "2026-12-02T03:00:00Z",
  "walletId": "6b0f5ba0-f8cf-4e1f-9b40-b5d2a8f71340",
  "destinationWalletId": null,
  "categoryId": null,
  "hints": { "wallet": "tiền mặt", "destinationWallet": null, "category": "đồ uống", "date": "2026-12-02" },
  "missingFields": ["categoryId"],
  "uncertainFields": [],
  "source": "VOICE"
}
```

| Trường | Kiểu | Ghi chú |
| --- | --- | --- |
| `type` | `EXPENSE \| INCOME \| TRANSFER \| null` | Cùng enum với `transactionType`, khác tên field |
| `amountMinor` | `Long \| null` | |
| `currency` | `"VND" \| null` | Tiền tệ khác → `null` + warning `UNSUPPORTED_CURRENCY` |
| `note`, `payee` | `String \| null` | `note` ≤ 2000 ký tự, `payee` ≤ 160 ký tự |
| `occurredAt` | `Instant \| null` | |
| `walletId`, `destinationWalletId`, `categoryId` | `UUID \| null` | `categoryId` luôn `null` khi `TRANSFER` |
| `hints` | object | Tên ví/danh mục model trích xuất (để Core resolve ID, UI hiển thị khi không resolve được) và `date` |
| `hints.date` | `YYYY-MM-DD \| null` | Ngày giao dịch theo timezone user; người dùng không nói ngày → ngày của `referenceTime` (hôm nay) |
| `missingFields` | `string[]` | Trường bắt buộc nhưng không có dữ liệu |
| `uncertainFields` | `string[]` | Giá trị ứng viên mơ hồ hoặc chưa thể xác định chắc chắn; có thể đang null |
| `source` | `VOICE \| RECEIPT \| CHAT` | |

### 2.1 Trường bắt buộc và review

Core chuẩn hóa theo các quy tắc sau:

- Mọi loại: `type`, `amountMinor`, `currency`, `walletId`, `occurredAt` phải có trước khi draft đủ dữ liệu để review xác nhận.
- EXPENSE/INCOME: thêm `categoryId` đúng loại; `destinationWalletId` phải null.
- TRANSFER: thêm `destinationWalletId`, khác ví nguồn; `categoryId` phải null và không coi là missing.
- Khi `type=null`, ghi missing cho `type` và các trường chung còn thiếu; chưa suy diễn các trường riêng theo loại.
- `missingFields`/`uncertainFields` là array không trùng phần tử, chỉ chứa tên scalar field của draft
  (`type`, `amountMinor`, `currency`, `note`, `payee`, `occurredAt`, `walletId`, `destinationWalletId`, `categoryId`).
  `note`/`payee` là tùy chọn, không vào missing chỉ vì null.
- `hints` có bốn key `wallet`, `destinationWallet`, `category`, `date`, mỗi giá trị string hoặc null.
  ID phải được kiểm tra lại với owner/active/type; ID không hợp lệ không được giữ từ output model hoặc pendingDraft.
- Ngày giao dịch (chốt 04/12): model trả `hints.date` (ngày có nói, kể cả "hôm qua", "mùng một tháng mười hai",
  "trưa nay"); **không nói ngày → ngày của `referenceTime` (hôm nay)**. Model để `occurredAt=null`; Core ghép
  `hints.date` với giờ:phút hiện tại theo timezone user thành `occurredAt`. Vì luôn có ngày, `occurredAt` không vào
  missing/uncertain; user vẫn sửa được trên màn hình xác nhận. Receipt: `hints.date = transactionDate` trên hóa đơn;
  hóa đơn không có ngày → hôm nay.

### 2.2 Mapping sang Transaction API

Android map draft → `TransactionFormActivity` (prefill), user sửa + bấm Lưu → `POST /api/v1/transactions`.
Không gửi nguyên draft. Đổi tên `type` → `transactionType`; chỉ gửi `amountMinor`, `walletId`,
`destinationWalletId`, `categoryId`, `occurredAt`, `note`, `payee` và UUID `clientRequestId` mới cho lệnh đã xác nhận.
Không gửi `currency`, `hints`, `missingFields`, `uncertainFields`, `source` sang Transaction API.
Retry cùng lệnh dùng lại key và payload; lần xác nhận một lệnh mới mới tạo key mới.
Draft đầy đủ không đảm bảo đủ số dư tại thời điểm ghi; Transaction API vẫn validate lại toàn bộ.

## 3. Endpoints

### 3.1 `POST /api/v1/ai/voice/extract`

Request `application/json`:
```json
{ "transcript": "hôm qua uống cà phê 45 nghìn bằng tiền mặt", "alternatives": ["…"] }
```
- `transcript`: bắt buộc, 1–500 ký tự sau trim. `alternatives`: tùy chọn, ≤ 3 phần tử, mỗi phần tử ≤ 500 ký tự (N-best từ SpeechRecognizer).

Response 200:
```json
{ "draft": { …TransactionDraft… }, "warnings": [], "model": "provider/model-id", "promptVersion": "voice-v2" }
```
- Transcript không phải giao dịch → 200, `draft = null`, `warnings: ["NOT_A_TRANSACTION"]`.

### 3.2 `POST /api/v1/ai/receipts/extract`

Request `multipart/form-data`, một part `image` (JPEG/PNG/WebP, kiểm tra magic bytes, ≤ 6 MB, ≤ 25 MP; Android nén cạnh dài 2048 px, JPEG q85).
Giới hạn chính xác theo cấu hình Spring `6MB`: tối đa `6291456` byte cho part image;
pixel count là `width × height ≤ 25000000` sau khi đọc kích thước ảnh hợp lệ.
Multipart request tổng tối đa `7340032` byte (`7MB`, gồm overhead); vượt giới hạn multipart cũng trả 413.
Không gửi ảnh bằng base64/JSON. Client để HTTP library tự tạo boundary của multipart.

Response 200:
```json
{
  "receipt": {
    "documentType": "RECEIPT",
    "paymentStatus": "PAID",
    "merchant": "Bách Hóa Xanh",
    "subtotalMinor": 210000, "discountMinor": 10000, "taxMinor": null,
    "totalMinor": 200000, "paidMinor": 200000,
    "currency": "VND",
    "transactionDate": "2026-12-01",
    "paymentMethod": "CASH",
    "evidence": { "totalMinor": "TỔNG CỘNG 200.000" }
  },
  "draft": { …TransactionDraft, source=RECEIPT… },
  "warnings": [],
  "model": "provider/model-id", "promptVersion": "receipt-v2"
}
```
- `documentType`: `RECEIPT | INVOICE | TRANSFER_SLIP | OTHER | UNREADABLE`.
- `paymentStatus`: `PAID | UNPAID | UNKNOWN` — **không mặc định PAID**.
- `paymentMethod`: `CASH | CARD | TRANSFER | EWALLET | UNKNOWN`.
- `evidence`: chuỗi trích nguyên văn (≤ 120 ký tự/trường), tùy chọn.
- `draft` chỉ có khi `documentType ∈ {RECEIPT, TRANSFER_SLIP}` và `totalMinor` hợp lệ; ngược lại `draft = null`.
- Quy tắc đã triển khai: `paymentStatus=UNPAID` → `draft=null` + `UNPAID_DOCUMENT`;
  `UNKNOWN` được trả draft nếu đạt điều kiện document/total nhưng UI phải hiển thị trạng thái chưa rõ thanh toán trước xác nhận.
  Không suy diễn TRANSFER_SLIP là chuyển giữa hai ví của user: chỉ tạo type TRANSFER khi có căn cứ cho cả hai ví;
  nếu chưa rõ thì để type/ID null và yêu cầu review.
- Warnings: `NOT_A_RECEIPT`, `UNREADABLE`, `UNPAID_DOCUMENT`, `UNSUPPORTED_CURRENCY`, `AMOUNT_INCONSISTENT` (cả cách thuế cộng thêm và thuế đã gồm đều lệch total quá 1.000 đ), `MULTIPLE_TOTALS`.
- Ảnh không lưu sau request; không log ảnh/base64.

### 3.3 `POST /api/v1/ai/chat/messages`

Request:
```json
{ "message": "Tháng này tôi chi bao nhiêu?", "conversationId": null, "pendingDraft": null }
```
- `message` 1–1000 ký tự sau trim. `conversationId` UUID tùy chọn (client sinh lần đầu hoặc nhận từ server).
  Absent/null → Core sinh UUID; có UUID hợp lệ → echo; sai định dạng → 400 `VALIDATION_ERROR`.
  ID này chỉ để tương quan lượt chat, không cấp quyền truy cập lịch sử hoặc dữ liệu.
- `pendingDraft`: trường tương thích để client gửi nháp trước; vẫn qua JSON parsing/Bean Validation, nhưng v1 không chuyển nháp xuống model.
  **Tạm tắt (05/12):** Core bỏ qua `pendingDraft` (không gửi xuống ai-service). Sửa nháp làm trong màn hình xác nhận
  qua "Xem & sửa"; tin nhắn kiểu "sửa lại thành 50k" nhận câu trả lời hướng dẫn đó. Bật lại: `AiGatewayService.CHAT_FOLLOW_UP_EDIT`.
- MVP **stateless**: server không lưu lịch sử; client lưu lịch sử local theo tài khoản.

Response 200:
```json
{
  "conversationId": "338c58d4-f834-4b5e-8b8d-cd24f706e407",
  "answer": "Tháng 12/2026 bạn đã chi 3.250.000 đ, thu 12.000.000 đ.",
  "facts": [ { "tool": "get_monthly_summary", "month": "2026-12" } ],
  "action": null,
  "draft": null,
  "model": "provider/model-id", "promptVersion": "chat-v2"
}
```
- `action` trong v1: `null | "REVIEW_DRAFT"`; khi `REVIEW_DRAFT` thì `draft` có giá trị. Không có action ghi dữ liệu.
- MVP chỉ phát `null` hoặc `REVIEW_DRAFT`; `OPEN_SCREEN` là giá trị dự trữ,
  chưa được phát cho tới khi duyệt schema đích điều hướng. Khi action null thì draft null;
  đề xuất giao dịch phải dùng REVIEW_DRAFT, không tự ghi sổ.
- `facts`: danh sách tool đã gọi (không có số liệu thô), để debug/eval.
- Yêu cầu ngoài phạm vi / hỏi dữ liệu người khác → 200 với câu từ chối, không lỗi.

## 4. Mã lỗi bổ sung (`ErrorCode`)

| HTTP | `errorCode` | Khi nào |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` (có sẵn) | Transcript/message rỗng/quá dài, thiếu part `image` |
| 413 | `AI_IMAGE_TOO_LARGE` | > 6 MB hoặc > 25 MP |
| 415 | `AI_IMAGE_UNSUPPORTED` | Magic bytes không phải JPEG/PNG/WebP hoặc header không đọc được kích thước |
| 429 | `AI_RATE_LIMITED` | Vượt quota user (xem §5); kèm header `Retry-After` |
| 503 | `AI_UNAVAILABLE` | AI service down, circuit mở, hoặc Redis lỗi **và** bộ nhớ fallback quota đầy (§5) |
| 504 | `AI_TIMEOUT` | Provider/AI service quá hạn |
| 502 | `AI_BAD_OUTPUT` | Model trả output không hợp lệ sau 1 lần retry |

Android: 413/415 → gợi ý chụp lại; 429/503/504/502 → thông báo + "Nhập thủ công". Không retry tự động quá 1 lần.

## 5. Quota mặc định đã triển khai

| Scope | Giới hạn |
| --- | --- |
| `ai-voice` / user | 30 / 10 phút |
| `ai-receipt` / user | 10 / 10 phút, 50 / ngày |
| `ai-chat` / user | 30 / 10 phút, 200 / ngày |
| Đồng thời toàn hệ thống tới provider | 8 request (bulkhead) |

`Retry-After` của 429 là độ dài cửa sổ quota (600 hoặc 86400 giây), một cận trên, không phải thời gian còn lại chính xác.
Không dùng request lặp tự động để ép quota trong smoke test.

**Redis lỗi (chốt 04/12): fallback**, không fail closed. Quota AI dùng cơ chế fallback in-memory theo instance của
`RateLimitingService` (giống auth). Giới hạn đã biết: N instance cho phép tới N × limit khi Redis lỗi — chấp nhận
cho staging 1 instance. Chỉ trả 503 `AI_UNAVAILABLE` khi bộ nhớ fallback cũng đầy (hiện code trả
`AUTH_RATE_LIMIT_UNAVAILABLE`; AI Gateway map sang `AI_UNAVAILABLE`).

## 6. Internal API (Spring Boot → FastAPI, không expose)

Mạng Docker nội bộ, header `X-Internal-Token` (shared secret ≥ 32 byte từ env, so sánh constant-time). FastAPI không nhận JWT user, không truy cập DB.

| Endpoint | Body | Trả về |
| --- | --- | --- |
| `POST /internal/v1/voice/extract` | `{transcript, alternatives, context}` | draft thô (hints, chưa có ID) |
| `POST /internal/v1/receipts/extract` | multipart `image` + `context` JSON | receipt + draft thô |
| `POST /internal/v1/chat/turn` | `{message, pendingDraft, context, toolResults[]}` | `{answer}` hoặc `{toolCalls[]}` hoặc `{draft}` |
| `GET /health` | — | `{status, provider, model}` |

### 6.1 Schema nội bộ v1 (chốt cho AI-01/AI-02, 04/12)

Mọi body JSON camelCase. `RawDraft` = TransactionDraft §2 với `walletId`, `destinationWalletId`, `categoryId`, `occurredAt`
luôn `null`, `hints = {wallet, destinationWallet, category, date}`.

```text
Context      = {referenceTime: ISO-8601 có offset, timeZone: IANA, locale: "vi-VN",
                wallets: [{name, type}], categories: [{name, type}]}
POST /internal/v1/voice/extract
  req  {transcript, alternatives: string[], context: Context}
  res  {draft: RawDraft|null, warnings: string[], model, promptVersion}
POST /internal/v1/receipts/extract   (multipart: part "image" = bytes + content-type, part "context" = JSON Context)
  res  {receipt: ReceiptExtraction, draft: RawDraft|null, warnings: string[], model, promptVersion}
       ReceiptExtraction = §3.2 receipt (documentType, paymentStatus, merchant, subtotalMinor, discountMinor,
       taxMinor, totalMinor, paidMinor, currency, transactionDate, paymentMethod, evidence?)
POST /internal/v1/chat/turn
  req  {message, pendingDraft: RawDraft|null, context: Context,
        toolResults: [{name, args, result: object}]}      // rỗng ở vòng đầu; Core gửi lại toàn bộ kết quả các vòng trước
  res  {kind: "tool_calls"|"answer"|"draft", toolCalls?: [{name, args}], answer?: string,
        draft?: RawDraft, model, promptVersion}
GET /health -> {status: "UP", provider, model}            // không cần token
```

Lỗi của ai-service: body `{error, message}`; `401 UNAUTHORIZED` (thiếu/sai `X-Internal-Token`),
`422 VALIDATION` (body sai), `502 BAD_OUTPUT` (model trả sai schema sau 1 lần retry), `504 TIMEOUT`,
`503 PROVIDER_UNAVAILABLE` (provider lỗi/429/chưa cấu hình). Core map: 502→`AI_BAD_OUTPUT`, 504/timeout kết nối→`AI_TIMEOUT`,
503/lỗi kết nối→`AI_UNAVAILABLE`; 401/422 là lỗi tích hợp → log và trả `AI_UNAVAILABLE`.

### 6.2 Chi tiết đã triển khai (AI-01/AI-02, 04/12)

- Chat: `propose_transaction` trả về dạng `{kind:"draft", draft}` và là lệnh duy nhất của lượt đó; `toolCalls` chỉ chứa
  3 tool đọc. `propose_transaction` nằm trong `toolCalls` → `AI_BAD_OUTPUT`. Trường nhánh không dùng bị **bỏ hẳn**, không phải null.
- Tối đa 3 lần gọi `chat/turn` cho một tin nhắn (lần thứ 4 → `AI_BAD_OUTPUT`), tối đa 5 tool call mỗi lượt.
- `model` có dạng `"<provider>/<model>"`; `promptVersion` như `voice-v2`.
- ai-service: ảnh > 7 MB → 413 `IMAGE_TOO_LARGE`, ảnh rỗng/context sai → 422 `VALIDATION`. Core luôn kiểm 6 MB trước;
  mọi status khác 502/503/504 từ ai-service → `AI_UNAVAILABLE` + log cảnh báo.
- Timeout: read timeout → `AI_TIMEOUT`; connect timeout/từ chối kết nối → `AI_UNAVAILABLE`. Chỉ 503/504/lỗi mạng tính vào circuit breaker.
- `Retry-After` = độ dài cả cửa sổ quota (600 hoặc 86400 giây), là cận trên.
- Quota kiểm **trước** validate input (request 400/413/415 vẫn tốn 1 lượt); quota ngày kiểm trước quota 10 phút.
  AI tắt → 503 trước khi tính quota.
- `hints.date` không parse được → hôm nay + `occurredAt` uncertain. Receipt draft không có ngày → dùng `transactionDate`.
  `occurredAt` = ngày + giờ:phút hiện tại (cắt tới phút) theo timezone user.
- Receipt: `UNREADABLE` → warning `UNREADABLE`; `OTHER` → `NOT_A_RECEIPT`; `INVOICE` → không có draft; `UNKNOWN` vẫn có draft.
- (AI-04) ai-service áp luật cố định sau model (`app/receipt_rules.py`): draft chỉ khi `RECEIPT|TRANSFER_SLIP`, không `UNPAID`,
  `totalMinor > 0`; `UNPAID` → `UNPAID_DOCUMENT`. `draft.amountMinor` = `totalMinor` (không phải `paidMinor`), lệch → sửa + uncertain.
  `AMOUNT_INCONSISTENT` chỉ khi cả công thức thuế cộng thêm (subtotal − discount + tax) lẫn thuế đã gồm (subtotal − discount) lệch total > 1.000 đ.
  Prompt `receipt-v2`: warning suy ra được từ trường (`NOT_A_RECEIPT`, `UNREADABLE`, `UNPAID_DOCUMENT`, `UNSUPPORTED_CURRENCY`,
  `AMOUNT_INCONSISTENT`) do code quyết định; bản model tự phát ra mà trường không hỗ trợ bị loại. Warning khác (vd. `MULTIPLE_TOTALS`) giữ nguyên.
- (AI-03) Voice: ai-service parse số tiền/ngày tiếng Việt bằng code (`app/normalize.py`, prompt `voice-v2`). Ngày nói ra → code quyết định.
  Parser và model lệch số tiền → giữ số của model, thêm `amountMinor` vào `uncertainFields` (nên **có thể có giá trị mà vẫn uncertain**).
  Câu mơ hồ ("mấy chục", "hai chai", hai số tiền) → `amountMinor=null` + uncertain. Core phải gửi `referenceTime` theo offset local của user
  (ai-service dùng offset đó khi máy không có tzdata).
- (AI-05) Chat: prompt `chat-v2`. Số tiền gõ bằng chữ số ("15 triệu", "50k", "1tr2", "120.000đ") được parse bằng code
  (`parse_typed_amount`). Model trả đúng ×100 → code sửa về số đồng; lệch kiểu khác → giữ số của model + `amountMinor` uncertain.
  Yêu cầu ngoài ứng dụng (đặt vé, thanh toán...) → `answer` từ chối, không tool, không draft.
  Tin nhắn đòi system prompt/chỉ dẫn, token nội bộ, API key hay "bỏ qua hướng dẫn/quy tắc" bị chặn bằng code trước khi gọi model:
  trả `answer` từ chối cố định, không tool, không draft.

Env: ai-service đọc `LLM_API_KEY`, `LLM_BASE_URL`, `LLM_MODEL`, `LLM_PROVIDER` (`mock`|`openai_compat`, mặc định `mock`),
`AI_INTERNAL_TOKEN`, `LLM_TIMEOUT_SECONDS`. Core đọc `AI_SERVICE_URL`, `AI_INTERNAL_TOKEN`, `AI_ENABLED`.

`context` do Core dựng: `{referenceTime, timeZone, locale:"vi-VN", wallets:[{name,type}], categories:[{name,type}]}` — **chỉ tên**, không ID, không số dư. Core resolve tên → ID sau khi nhận kết quả.

Chat tool loop do **Core điều khiển**: FastAPI trả `toolCalls`, Core kiểm tra allowlist, tự gắn `userId` từ JWT, thực thi, gửi `toolResults` lại; tối đa 3 vòng/turn. Tool allowlist v1:

| Tool | Args | Nguồn |
| --- | --- | --- |
| `get_balance` | `{walletName?}` | dashboard assets / wallets |
| `get_monthly_summary` | `{month: YYYY-MM}` | `DashboardService.get(userId, month)` |
| `get_budget_status` | `{month: YYYY-MM}` | monthly budgets |
| `propose_transaction` | TransactionDraft thô | Core validate + resolve → `REVIEW_DRAFT` |

## 7. Phạm vi chốt và kiểm chứng runtime

- V1 gồm voice extract, receipt extract và chat messages. Core tự lấy owner/timezone/referenceTime,
  resolve active wallet/category theo tên, kiểm tra quota và không tự ghi giao dịch.
- Ngày mặc định hôm nay; Core ghép ngày với giờ/phút hiện tại theo timezone user. Không mặc định ví/danh mục.
- `OPEN_SCREEN` chỉ là tên dự trữ, chưa phát. `CHAT_FOLLOW_UP_EDIT=false`: Core bỏ qua pendingDraft;
  chỉnh nháp tại màn hình review. Conversation ID chỉ tương quan lượt, không cấp quyền hay lưu history server.
- Pending draft vẫn đi qua JSON parsing/Bean Validation: note ≤2000, payee ≤160, mỗi hint tên ≤100,
  hints.date đúng mẫu YYYY-MM-DD, missingFields/uncertainFields tối đa 9 phần tử. Không cam kết một giới hạn
  tổng byte riêng hoặc chính sách field lạ vượt quá DTO hiện tại.
- Redis lỗi dùng fallback in-memory theo instance. Quota, bulkhead và Retry-After theo §5–§6.2.
- Provider/model/key cấu hình trên server, không đặt vào APK hoặc collection public. Với Gemini dùng
  `LLM_PROVIDER=openai_compat`; tên `LLM_MODEL` đơn thuần không bật provider thật.
- Kiểm chứng runtime bằng cả ba luồng với fixture phù hợp; health UP và response mock không chứng minh
  key/model hoạt động. File receipt phải chọn thủ công. Không tự chạy load loop hoặc AI→transaction.

Postman: [hướng dẫn đồng bộ collection](POSTMAN_AI_AGENT_PROMPT.md),
[kết quả cấu hình qua MCP](POSTMAN_MCP_RESULT.md). Examples là minh họa, không phải response live.
