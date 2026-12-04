# Kiến trúc AI Service — chi tiết (đề xuất, 03/12/2026)

Nguồn: [DONG_AI_BACKEND.md](DONG_AI_BACKEND.md), contract [AI_CONTRACT.md](../api/AI_CONTRACT.md), audit [AI-00_AUDIT.md](AI-00_AUDIT.md).
Chưa có code; mọi tên package/thư mục dưới đây là đề xuất để AI-01/AI-02 bám theo.

## 1. Tổng quan

```mermaid
flowchart LR
    A[Android] -->|HTTPS + JWT| C[Caddy]
    C --> B[Spring Boot Core + AI Gateway]
    B -->|internal net, X-Internal-Token| F[ai-service FastAPI]
    F -->|HTTPS| P[LLM / VLM provider]
    B --> PG[(PostgreSQL)]
    B --> R[(Redis: quota)]
```

Nguyên tắc ranh giới:

| Việc | Core (Spring Boot) | ai-service (FastAPI) |
| --- | --- | --- |
| Xác thực JWT, user identity | ✔ | ✘ (không bao giờ nhận userId) |
| Quota, bulkhead, circuit breaker | ✔ | timeout provider |
| Đọc DB tài chính, thực thi tool | ✔ | ✘ |
| Validate ảnh (magic bytes, size, pixels) | ✔ | kiểm tra lại decode được |
| Prompt, gọi provider, parse structured output | ✘ | ✔ |
| Normalize tiền/ngày, kiểm tra nhất quán số tiền | kiểm tra lại cuối | ✔ |
| Resolve tên ví/danh mục → ID của user | ✔ | ✘ |
| Ghi giao dịch | ✘ (chỉ Transaction API khi user xác nhận) | ✘ |

## 2. Spring Boot — AI Gateway

Package `com.fintrack.api.ai` (giữ phong cách controller → service hiện có):

```
controller/AiController.java          3 endpoint public
dto/request/ai/*, dto/response/ai/*   TransactionDraft, ReceiptResult, ChatRequest/Response
service/ai/AiGatewayService.java      quota → bulkhead → gọi client → resolve → validate
service/ai/AiServiceClient.java       RestClient, timeout connect 2s / read 35s, header X-Internal-Token
service/ai/DraftResolver.java         hints → walletId/categoryId của user (exact/normalized name, không fuzzy chọn bừa)
service/ai/DraftValidator.java        amount > 0 & ≤ max, type hợp lệ, TRANSFER ⇒ category null, missing/uncertain
service/ai/ChatToolExecutor.java      allowlist 4 tool, gắn userId từ JWT, ≤ 3 vòng
service/ai/ReceiptImageValidator.java magic bytes, ImageIO đọc header lấy width×height, ≤ 25 MP
```

- **Quota**: tái dùng `RateLimitingService.checkAndRecord`, thêm overload nhận `ErrorCode` để trả `AI_RATE_LIMITED`. Scope: `ai-voice|ai-receipt|ai-chat`, key theo `userId`.
  Khi Redis lỗi: **fallback** in-memory per-instance (chốt 04/12) — chấp nhận cho staging 1 instance; bộ nhớ fallback đầy → `AI_UNAVAILABLE`.
- **Bulkhead**: `Semaphore(8)` toàn cục, `tryAcquire(2s)` thất bại → `AI_UNAVAILABLE`. Không thêm Resilience4j (tránh dependency mới); circuit breaker đơn giản: 5 lỗi liên tiếp → mở 30s.
- **Timeout**: tổng ≤ 40s cho receipt, ≤ 20s voice/chat turn. Android AI client đặt `callTimeout 45s`.
- **Multipart**: `spring.servlet.multipart.max-file-size=6MB`, `max-request-size=7MB`. Ảnh chuyển tiếp dạng stream sang ai-service, không ghi đĩa; nếu Tomcat spool ra file tạm thì `MultipartFile` tự dọn cuối request.
- **Log**: chỉ `requestId, userId-hash, endpoint, latencyMs, outcome, model, promptVersion, tokens`. Không log transcript, message, ảnh, output model.
- **Feature flag**: `app.ai.enabled` (+ từng tính năng). Tắt → 503 `AI_UNAVAILABLE`, Core Finance không bị ảnh hưởng.

### Luồng voice/receipt
1. JWT → user. 2. Quota. 3. Validate input. 4. Dựng `context` (tên ví/danh mục active, timezone, `referenceTime=now`). 5. Gọi ai-service. 6. `DraftResolver` → ID. 7. `DraftValidator` → missing/uncertain. 8. Trả draft.

### Luồng chat (Core điều khiển tool loop)
```mermaid
sequenceDiagram
    Android->>Core: message (+pendingDraft)
    Core->>AI: chat/turn(message, context)
    AI-->>Core: toolCalls[get_monthly_summary(2026-12)]
    Core->>Core: allowlist + args schema + userId từ JWT
    Core->>AI: chat/turn(..., toolResults)
    AI-->>Core: answer | draft
    Core-->>Android: answer / REVIEW_DRAFT
```
Model không bao giờ thấy ID nội bộ hay dữ liệu user khác; tool không có tham số `userId`. Câu trả lời số liệu: ai-service format số từ `toolResults`, prompt cấm số không có trong tool result; Core kiểm tra hậu kỳ mọi số tiền trong `answer` phải xuất hiện trong tool results (nếu không → trả câu template từ tool result).

## 3. ai-service (FastAPI)

```
ai-service/
  app/main.py              FastAPI app, /health, router internal/v1
  app/config.py            pydantic-settings: PROVIDER, MODEL_*, API key, INTERNAL_TOKEN, timeouts
  app/security.py          dependency so sánh X-Internal-Token (hmac.compare_digest)
  app/schemas.py           Pydantic models = contract nội bộ
  app/providers/base.py    Protocol: generate_json(prompt, schema, images?) -> dict, usage
  app/providers/mock.py    deterministic, mặc định trong CI
  app/providers/openai_compat.py  client chuẩn OpenAI Chat Completions qua httpx; env LLM_API_KEY, LLM_BASE_URL, LLM_MODEL
                           (Gemini: LLM_BASE_URL=https://generativelanguage.googleapis.com/v1beta/openai/)
  app/pipelines/voice.py   prompt + parse + normalize
  app/pipelines/receipt.py prompt VLM + kiểm tra nhất quán tổng tiền
  app/pipelines/chat.py    tool-calling turn
  app/normalize.py         tiền VND đọc bằng chữ ("một triệu rưỡi", "bốn lăm nghìn", "một củ", "ba lít"), ngày tương đối theo timeZone/referenceTime
  app/prompts/*.md         versioned (đang dùng): voice-v2, receipt-v1, chat-v2
  tests/                   pytest: schema, normalize, pipelines với mock provider
  eval/                    runner + scorer (xem DATASET_STRATEGY.md)
  Dockerfile, pyproject.toml
```

- Python 3.12, FastAPI + Pydantic v2 + httpx (timeout). SDK provider chỉ nếu cần cho vision/tool calling.
- **Structured output**: dùng JSON schema mode của provider; luôn validate bằng Pydantic. Sai schema → 1 retry với thông báo lỗi; vẫn sai → `AI_BAD_OUTPUT`.
- **Không tin model cho số học**: model trả chuỗi số tiền + evidence; `normalize.py` chuyển sang integer; mâu thuẫn subtotal/discount/tax/total → warning, không tự sửa.
- **Ngày** (chốt 04/12): model trả biểu thức (`"hôm qua"`, `"mùng một tháng mười hai"`) hoặc ISO date; code tính `hints.date` theo `referenceTime` + `timeZone`. Không nói ngày → hôm nay. Core ghép giờ hiện tại thành `occurredAt`.
- **Prompt injection** (receipt/chat): nội dung ảnh/transcript đặt trong delimiter, system prompt nói rõ là dữ liệu; output bị giới hạn schema nên chỉ dẫn trong ảnh không mở thêm quyền — quyền thực sự ở Core allowlist.
- Không lưu state, không ghi đĩa ảnh (đọc bytes trong RAM, giới hạn 7 MB).

## 4. Triển khai

**Local** (`docker-compose.yml`): thêm service `ai-service`, **không** map port ra host, `expose: 8000`; backend có `AI_SERVICE_URL=http://ai-service:8000`, `AI_INTERNAL_TOKEN`. CI dùng `AI_PROVIDER=mock`.

**Staging** (INF-02):
- Workflow build 2 image `ghcr.io/zaabinh/finance-manager-backend:<sha>` và `…-ai-service:<sha>` từ cùng commit.
- `deploy.sh` thêm `AI_TAG`, readiness ai-service qua `compose exec backend` (không qua Caddy), rollback cả hai về SHA trước.
- `compose.yaml` VPS: ai-service chỉ ở network nội bộ; Caddy không route tới nó. Secrets (provider key, internal token) chỉ ở `.env` VPS.

## 5. Quyết định thiết kế & lý do

| Quyết định | Lý do |
| --- | --- |
| Chat MVP stateless, lịch sử ở client theo account | Tránh state trong Redis `noeviction` 128 MB dùng chung với auth; giảm rủi ro rò rỉ cross-user |
| Core điều khiển tool loop thay vì capability token | Không cần ai-service gọi ngược Core; một điểm kiểm quyền duy nhất |
| Gửi tên ví/danh mục, không gửi ID | Model không thể bịa/đổi ID; resolve có kiểm soát ở Core |
| Không thêm broker/vector DB/Resilience4j | Ngoài scope sprint; Semaphore + counter đủ cho 1 instance |
| Giữ parser rule-based Android | Baseline V0/R0/C0 + fallback khi AI down |
| Provider: Google Gemini API (Google AI Studio), chốt 04/12 | Một provider có structured output, function calling và vision cho cả 3 luồng. Gói Google AI Pro (app Gemini) **không** bao gồm quota API: key AI Studio dùng free tier (giới hạn rate; dữ liệu có thể được dùng cải thiện sản phẩm) hoặc tier trả phí khi bật billing. Chỉ dùng dữ liệu giả cho tới khi bật billing |
| Luôn qua màn hình xác nhận, không auto-save (chốt 04/12) | AI chỉ tạo draft; ghi sổ chỉ qua Transaction API khi user bấm xác nhận |

## 6. Ngoài phạm vi (P1/P2)
Lưu hội thoại server-side, multi-turn > 1 lượt, provider thứ hai/fallback tự động, STT backend, RAG, fine-tune, self-host VLM.
