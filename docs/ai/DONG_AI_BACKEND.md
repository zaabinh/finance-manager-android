# ĐỒNG FINANCE — AI BACKEND SPRINT

**Thời gian:** 03/12/2026 (Thứ Năm) – 06/12/2026 (Chủ nhật), GMT+7  
**Deadline:** 22:00 Chủ nhật, 06/12/2026 (mốc đề xuất để nhóm nghiệm thu)  
**Repository:** [zaabinh/finance-manager-android](https://github.com/zaabinh/finance-manager-android)  
**Phạm vi:** AI Backend, Android integration tối thiểu, AI evaluation, staging deployment.  
**Nhân sự:** Bình (Backend/AI), Hoàng (Android), Nhân (Deployment).  
**Trạng thái:** Kế hoạch thực hiện, chưa phải báo cáo kết quả thực nghiệm.

## 1. Mục tiêu và phạm vi chốt

Đến Chủ nhật, hoàn thành một AI Backend MVP có thể demo trên staging cho ba chức năng: Voice Transaction Extraction, Intelligent Receipt Recognition và Financial Chatbot. Mỗi chức năng có API contract, xử lý lỗi, kiểm soát quyền truy cập, bộ test và kết quả evaluation thực tế. Không đánh đổi tính đúng đắn của giao dịch để chạy kịp deadline.

| Mức độ | Phạm vi |
| --- | --- |
| P0 — bắt buộc | AI Service + Spring Boot Gateway; voice transcript → draft; receipt image → draft; chatbot truy vấn tài chính và tạo draft; Android review; rate limit/quota; test; staging demo |
| P1 — nếu P0 đã ổn | So sánh thêm provider, fallback parser tích hợp, mở rộng multi-turn, tối ưu latency và image compression, production deployment readiness |
| P2 — sau sprint | Fine-tuning, STT backend riêng, RAG/vector DB, multi-agent, self-host VLM, AI financial suggestion nâng cao, production rollout nếu chưa đủ điều kiện |

**Không train/fine-tune trong sprint này.** Dùng pretrained LLM/VLM qua API, zero-shot/few-shot prompting, structured output, tool calling và deterministic validation. Chỉ nghiên cứu fine-tuning sau khi benchmark chứng minh lỗi còn tồn tại có thể giải quyết bằng training và có dữ liệu đủ chất lượng.

### Căn cứ repository

Dựa trên lần kiểm tra repository và PR ngày 03/12: `develop` đã có Spring Boot, PostgreSQL, Redis rate limiting, Docker Compose, CI backend/Android và staging CD (GHCR → SSH → Caddy). AI service chưa có trong cây `develop` ở lần audit trước. Các PR Android #29–#31 đã có giao diện và parser/engine cục bộ; #32 là notification. Cần kiểm tra lại HEAD và trạng thái merge lúc bắt đầu, không giả định các PR đã merge.

- [PR #29 — Voice](https://github.com/zaabinh/finance-manager-android/pull/29): SpeechRecognizer, parser, transaction prefill; cần tắt auto-save, không mặc định danh mục khi thiếu thông tin.
- [PR #30 — Chatbot](https://github.com/zaabinh/finance-manager-android/pull/30): chat UI, rule-based engine; cần tách lịch sử theo tài khoản.
- [PR #31 — Receipt](https://github.com/zaabinh/finance-manager-android/pull/31): CameraX, Gallery, ML Kit, review; giữ UI, chuyển extraction chính sang VLM.
- [PR #32 — Notification](https://github.com/zaabinh/finance-manager-android/pull/32): không thuộc AI critical path; không sửa ngoài phạm vi AI nếu không có dependency trực tiếp.

## 2. Kiến trúc và API contract

```mermaid
flowchart LR
    A[Android] -->|HTTPS + JWT| B[Spring Boot Core / AI Gateway]
    B -->|Internal HTTP + service auth| C[FastAPI AI Service]
    C --> D[Cloud LLM / VLM]
    B --> E[(PostgreSQL)]
    B --> F[(Redis)]
    C -->|Allowlisted read-only tools| B
    B -->|Draft or answer| A
    A -->|Explicit confirmation| G[Existing Transaction API]
    G --> E
```

- Spring Boot chịu trách nhiệm xác thực, phân quyền, quota, business validation và ghi dữ liệu. FastAPI chỉ orchestration/inference, không truy cập trực tiếp finance DB, không public port.
- Receipt: Android nén JPEG và gửi multipart qua HTTPS; Spring Boot validate định dạng thực, dung lượng, số pixel và chuyển ảnh đến AI Service. Không lưu ảnh lâu dài, không R2, không log ảnh/base64; dọn file tạm cả khi lỗi. Kiểm tra chính sách data retention của provider trước khi gửi dữ liệu thật.
- Voice: dùng transcript từ Android SpeechRecognizer; không upload audio trong MVP.
- Chatbot: chỉ dùng tool read-only được allowlist, nhận context do Core cấp hoặc token capability giới hạn theo user/tool/expiry; không tin userId do model/client tự khai; giới hạn số tool call. Không tự tạo giao dịch.
- Redis: ưu tiên AI rate limit/quota theo user; conversation state chỉ khi cần, namespace theo account/conversation và TTL; không cache số dư làm nguồn sự thật. Khi Redis unavailable, AI endpoint có thể fail closed có thông báo rõ, không ảnh hưởng Core Finance. Kiểm tra giới hạn bộ nhớ/`noeviction` hiện tại.
- Giữ monorepo và đề xuất thư mục `ai-service/`, dùng FastAPI + Pydantic, HTTP client có timeout, Dockerfile, tests. Không thêm broker, vector DB hoặc Kubernetes.

### Contract cần freeze trong ngày 03/12

| Public API (Spring Boot) | Request | Response |
| --- | --- | --- |
| `POST /api/v1/ai/voice/extract` | Transcript tiếng Việt | TransactionDraft + missing/uncertain fields |
| `POST /api/v1/ai/receipts/extract` | `multipart/form-data`, part `image` | ReceiptExtractionResult + TransactionDraft nếu phù hợp |
| `POST /api/v1/ai/chat/messages` | Message, conversationId tùy chọn | Answer, conversationId, draft/action tùy chọn |

Endpoint và tên trường là đề xuất; đối chiếu `docs/api/CONTRACT.md`, DTO và API transaction hiện hành trước khi chốt. Nội bộ FastAPI có endpoint tương ứng; không expose cho Android. Dùng error envelope và error mapping sẵn có, bổ sung mã lỗi AI nếu cần.

**TransactionDraft:** type, amountMinor (integer VND theo contract hiện tại), currency, note, occurredAt, walletId, destinationWalletId, categoryId, missingFields, uncertainFields. Field chưa biết là `null`; gợi ý và dữ liệu trích xuất phân biệt rõ. Date tương đối dựa trên timezone và thời gian tham chiếu do Core truyền. Các ID phải resolve/validate theo danh mục và ví của chính user; không tự chọn ID đầu tiên. Draft không phải transaction đã ghi sổ.

**ReceiptExtractionResult:** documentType, paymentStatus, merchant, subtotal/discount/tax/totalAmount/paidAmount, currency, transactionDate, paymentMethod, evidence nếu có; không mặc định đã thanh toán. Hóa đơn chưa thanh toán, tài liệu không phù hợp, tiền tệ không hỗ trợ hoặc số tiền mâu thuẫn phải cảnh báo/abstain. Không ép mọi tài liệu thành expense.

**Chat response:** text, conversationId, optional action/draft. Financial figures lấy từ Core tool, không lấy từ trí nhớ model; tối thiểu balance, monthly income/expense, budget status. Hỗ trợ một lượt hỏi bổ sung/chỉnh draft nếu đủ thời gian; nếu không, dùng review form và thông báo giới hạn rõ.

## 3. Phân công AI agent và con người

AI agent ở đây là Codex/Antigravity hoặc coding agent được giao quyền trong repo; khác với LLM/VLM phục vụ người dùng app. AI agent có thể viết code và chạy test trong môi trường được cấp quyền, nhưng không tự xác nhận kết quả thực tế, cấp secret, approve PR hoặc deploy production.

| Hạng mục | AI agent làm | Người làm / chịu trách nhiệm |
| --- | --- | --- |
| Audit và contract | Đọc source/PR, rà API, đề xuất DTO và lỗi, ghi contract | Bình chốt contract, scope, security boundary; Hoàng xác nhận Android mapping; Nhân xác nhận deployment |
| Model selection | Đọc tài liệu chính thức, so sánh 1–2 provider, tạo adapter, benchmark runner | Bình chọn provider/key/budget, kiểm tra điều khoản dữ liệu, cấp key bằng env ngoài Git |
| Dataset | Sinh ca voice/chat đa dạng, fixture ledger giả, template label; tạo bộ chấm | Bình kiểm tra ground truth, Hoàng thu ảnh hóa đơn đã ẩn dữ liệu nhạy cảm và transcript thật; người giữ hold-out, không cho agent tối ưu bằng hold-out |
| AI service + Core | Implement API, prompts, provider, tool validation, quotas, unit/contract tests | Bình review diff, quyết định chính sách fallback, kiểm tra bảo mật, merge khi đạt |
| Android | Implement Retrofit/multipart, review/loading/error, session guards, sửa parser UI | Hoàng review UX, ghi âm/chụp hóa đơn và chạy emulator/thiết bị thật, xác nhận không auto-save |
| Deployment | Viết Dockerfile, Compose, CI, env example, smoke test và hướng dẫn rollback | Nhân cấu hình VPS, secrets, network, GHCR, chạy staging có quyền; Bình review security |
| Evaluation | Chạy test mock và live khi được cấp key/quota; tính metrics, tạo bảng kết quả thật | Bình duyệt dataset, kiểm tra trường hợp sai, chọn model; Hoàng kiểm tra E2E; Nhân kiểm tra runtime |
| Release | Tổng hợp log test, PR checklist, báo cáo lỗi chưa xử lý | Bình/Hoàng/Nhân sign-off; người có quyền merge/deploy quyết định release |

**Quy tắc giao việc:** Agent phải kiểm tra repo trước, trình bày thay đổi theo task ID, chạy test liên quan, báo rõ test chưa chạy. Không tạo script đọc file hoặc artefact trung gian thừa; chỉ giữ evaluation runner/fixtures thật sự tái sử dụng. Không commit secret, ảnh cá nhân, raw transcript thật hoặc log provider nhạy cảm. Không tự merge/deploy production. Có thể chạy nhiều agent trên branch riêng, nhưng tránh hai agent chỉnh cùng DTO/gateway hoặc `TransactionFormActivity`.

## 4. Sprint backlog và dependency

| ID | Task | AI agent phụ trách | Người owner / reviewer | Dependency | Ưu tiên | Done khi |
| --- | --- | --- | --- | --- | --- | --- |
| AI-00 | Audit + freeze API/schema | Agent Backend | Bình, Hoàng | — | P0 | Contract và lỗi thống nhất, PR conflicts được nhận diện |
| AI-01 | Provider + FastAPI skeleton | Agent Backend | Bình | AI-00 | P0 | Health, structured output, mock provider, timeout, env |
| AI-02 | Spring Boot gateway + security/quota | Agent Backend | Bình | AI-00 | P0 | JWT, ownership, quota, internal auth, error mapping |
| AI-03 | Voice extraction | Agent Backend | Bình | AI-01/02 | P0 | Transcript → draft, null/missing/ambiguity, không ghi DB |
| AI-04 | Receipt VLM extraction | Agent Backend | Bình | AI-01/02 | P0 | Multipart, validation, document class, amount/status, cleanup |
| AI-05 | Chatbot + read-only tools | Agent Backend | Bình | AI-01/02 | P0 | 3 tool queries + draft, cross-user denied, tool loop bounded |
| MOB-01 | AI Repository + voice UI | Agent Android | Hoàng | AI-00; mock contract | P0 | Staging flavor gọi API, review, auto-save off |
| MOB-02 | Receipt upload + review UI | Agent Android | Hoàng | AI-00; mock contract | P0 | Nén ảnh, multipart, uncertain fields, retry/manual |
| MOB-03 | Chat UI + account isolation | Agent Android | Hoàng | AI-00; mock contract | P0 | History theo account, loading/error, action draft |
| EVAL-01 | Dataset + baseline + runner | Agent Evaluation | Bình, Hoàng | AI-00 | P0 | Label verified, dev/hold-out tách, baseline khả thi |
| EVAL-02 | Live-model benchmark + regression | Agent Evaluation | Bình | AI-03/04/05, EVAL-01, key/quota | P0 | Báo cáo metrics thực, lỗi theo nhóm, quyết định model |
| INF-01 | Local compose + CI | Agent DevOps | Nhân | AI-00/01 | P0 | Services chạy local, mocked CI, health/private network |
| INF-02 | Staging multi-service deployment | Agent DevOps | Nhân, Bình | INF-01, AI-02 | P0 | GHCR SHA images, staging smoke test, rollback runbook |
| QA-01 | E2E + security + release gates | Các agent | Cả nhóm | Các P0 trên | P0 | Staging demo 3 luồng; test bắt buộc pass; blocker được ghi |

**Critical path:** AI-00 → AI-01/02 → AI-03/04/05 → tích hợp Android → EVAL-02 + staging → QA-01. Dataset, Android mock integration và infra skeleton bắt đầu song song từ ngày đầu. Bình không nên tự viết toàn bộ code tuần này; ưu tiên review, contract và xử lý blocker. Nhân có thể làm infra song song với Web Admin nhưng cần ưu tiên mốc staging AI.

## 5. Timeline đến Chủ nhật (GMT+7)

Các mốc giờ dưới đây là đề xuất quản lý sprint, không phải dự báo thời lượng chính xác. Nếu bắt đầu muộn hơn, cắt P1/P2 trước.

### Thứ Năm 03/12 — Contract, nền tảng và dataset

**Đến 19:00:** Bình chốt contract, provider/API budget, giới hạn ảnh và security boundary. Agent Backend audit `develop` + PR #29–31, dựng FastAPI/provider mock và contract; Hoàng kiểm tra mapping, chuẩn bị branch tích hợp, xác định auto-save/history fixes; Nhân audit Compose và CD.

**Đến 23:00:** Agent Backend hoàn thiện skeleton, gateway draft + quota tests; agent Android tạo mock integration theo contract; agent DevOps thêm Dockerfile/compose local; agent Evaluation tạo fixtures voice/chat, template label receipt. Con người duyệt mẫu, thu thập ảnh, chốt dev/hold-out và review PR nhỏ.

**Milestone:** Contract freeze, FastAPI mock health/API chạy local; cả Android và infra có thể làm song song. Nếu chưa có API key hợp lệ, vẫn làm mock nhưng đánh dấu blocker live evaluation.

### Thứ Sáu 04/12 — Voice và Receipt chạy end-to-end

**Đến 12:00:** Agent Backend hoàn thiện voice extraction, gateway security, provider schema; Bình chạy dev benchmark voice và chọn prompt. Hoàng tích hợp transcript API, review draft và tắt auto-save.

**Đến 18:00:** Agent Backend triển khai receipt VLM, upload/validation, cleanup, unknown/payment status; agent Android nén ảnh JPEG (khởi điểm 2048px cạnh dài, quality 85; điều chỉnh theo hóa đơn dài), upload/review, manual fallback. Hoàng chụp và thử các loại hóa đơn thật đã ẩn dữ liệu.

**Đến 23:00:** Agent Evaluation đo baseline voice và receipt trên dev set; Nhân chạy Compose local, CI mock, chuẩn bị staging images/network. Bình và Hoàng chạy smoke test 2 tính năng, sửa blocker, merge tuần tự khi được người duyệt.

**Milestone:** Voice và receipt hoạt động với provider thật trên local hoặc môi trường test được cấp quyền; nếu chưa có live provider, không được tuyên bố hoàn thành AI.

### Thứ Bảy 05/12 — Chatbot, staging, freeze

**Đến 12:00:** Agent Backend triển khai chatbot với read-only tools và draft, test quyền truy cập/cross-user/prompt injection; Hoàng tích hợp chat UI, history theo account. Bình kiểm tra số liệu tool khớp fixture PostgreSQL.

**Đến 18:00:** Nhân deploy staging qua CI/GHCR hoặc quy trình manual được review nếu CD chưa mở rộng kịp; chạy health/smoke. Hoàng chạy 3 luồng trên staging Android, agent sửa lỗi. Bình đo dev chatbot và chốt model/prompt.

**Đến 22:00:** Freeze code/prompt/model dùng cho evaluation; khóa manifest hold-out. Bắt đầu hold-out evaluation và security regression; ghi lại commit SHA, prompt version, provider model ID. Không tune tiếp trên hold-out.

**Milestone:** Staging demo 3 tính năng, có release candidate và bộ test sẵn sàng. Nếu chậm, chatbot giới hạn intent cơ bản và một lượt hội thoại; không bỏ authorization/confirmation.

### Chủ nhật 06/12 — Evaluation, nghiệm thu và bàn giao

**08:00–12:00:** Chạy hold-out evaluation, test malformed JSON/timeout/quota/ảnh lỗi/đổi tài khoản. Bình review lỗi từng trường, Hoàng chạy emulator/thiết bị thật, Nhân kiểm tra container readiness, secrets, log và rollback.

**13:00–17:00:** Sửa blocker có phạm vi nhỏ, chạy lại regression. Nếu thay đổi model/prompt dựa trên hold-out, đánh dấu kết quả cũ là exploratory và dùng tập test mới chưa xem nếu có; nếu không có, báo cáo chưa đủ independent validation. Không chỉnh số liệu để đạt target.

**17:00–20:00:** Cả nhóm chạy demo staging với 3 luồng; test Core Finance không bị gián đoạn khi AI unavailable; chốt report, API docs, runbook và danh sách known issues. Không phát triển P1/P2 mới.

**20:00–22:00:** Final sign-off và bàn giao RC. Production chỉ deploy nếu môi trường, backup/rollback, quyền, security và release gate đều đạt; nếu chưa đạt, giữ staging RC và ghi blocker. Tính năng không đạt gate phải disable/feature flag hoặc ghi rõ chưa hoàn thành, không mở cho người dùng thật.

## 6. AI evaluation — không training nhưng phải có thực nghiệm

### 6.1 Dataset tối thiểu khả thi trong 4 ngày

| Tập | Tổng mục tiêu | Dev / Hold-out | Ground truth |
| --- | ---: | --- | --- |
| Voice transcript | 60 | 40 / 20 | type, amount, date, wallet/category hints, missing/ambiguity |
| Receipt image | 24 | 14 / 10 | document type, amount, merchant, payment status, date, missing/uncertain |
| Chatbot scenario | 30 | 20 / 10 | intent, expected tool/args, facts đúng, action/draft, denied requests |

Đây là cỡ mẫu smoke benchmark, không đủ để khẳng định độ chính xác tổng quát trong production. Nếu đủ thời gian, mở rộng receipt hold-out trước. Người kiểm tra ground truth; AI sinh dữ liệu chỉ hỗ trợ, không dùng model tự chấm chính nó làm chuẩn duy nhất. Hold-out tách theo nhóm hóa đơn/merchant hoặc biến thể cùng ảnh và theo paraphrase family để tránh leakage. Mỗi nhóm có ca bình thường và edge case; dùng account/ledger giả, không dùng dữ liệu tài chính thật chưa được phép.

- Voice: expense/income/transfer, `k`/nghìn/triệu, câu sửa số tiền, slang mơ hồ, thiếu amount/wallet, ngày tương đối, phủ định; test transcript extraction riêng khỏi STT. Hoàng thử thêm 5–10 utterance ghi âm thực tế trên thiết bị, không tính vào transcript benchmark nếu không cùng giao thức.
- Receipt: nhà hàng, siêu thị, điện tử, chuyển khoản, viết tay, ảnh mờ/dài, hóa đơn chưa thanh toán, nhiều giá trị tiền, ảnh không phải hóa đơn. Ảnh thực có quyền sử dụng, xóa thông tin nhạy cảm mà không làm mất ground truth cần đo. Không commit ảnh chứa thông tin cá nhân vào repo công khai; lưu evaluation corpus ngoài Git nếu cần.
- Chat: balance, monthly income/expense, budget, create draft, follow-up, unsupported request, prompt injection, user khác; có fixture ledger xác định kết quả. Security test bổ sung riêng không giới hạn bởi 10 hold-out scenario.

### 6.2 Experimental design

| ID | Pipeline | Phạm vi |
| --- | --- | --- |
| V0 | Rule-based parser hiện có | Baseline voice trên cùng transcript |
| V1 | LLM structured output + validation | Voice candidate |
| R0 | ML Kit + Regex | Baseline receipt nếu chạy được harness Android; nếu không, ghi chưa đo |
| R1 | ML Kit text + LLM | Optional nếu đã xuất được OCR text và còn quota |
| R2 | VLM trực tiếp + validation | Receipt candidate chính; đo raw output và final validated output riêng |
| C0 | Rule-based chatbot hiện có | Baseline trên các intent tương đương, nếu tái sử dụng được |
| C1 | LLM + read-only tools + validation | Chatbot candidate chính |

Chọn một provider/model chính trên dev set; model thứ hai chỉ là P1 khi đủ key/quota. Kiểm tra tài liệu chính thức về structured output, tool calling, vision, chi phí và data retention; không mặc định free tier phù hợp dữ liệu thật. So sánh trên cùng mẫu và cùng ground truth, ghi cấu hình model/prompt, timeout, ảnh nén, timestamp, token/usage nếu provider cung cấp. Đo cả latency end-to-end và provider nếu có; p95 trên mẫu nhỏ chỉ mang tính mô tả. Không ghi kết quả benchmark giả. Nếu baseline không chạy được trước deadline, ghi rõ `NOT_RUN` và lý do, không thay bằng con số ước lượng.

### 6.3 Metrics và release targets sơ bộ

| Metric | Mục tiêu sprint (hold-out) |
| --- | --- |
| Voice amount/type exact match | ≥ 95% trên ca có ground truth rõ, báo n/N và số ca abstain |
| Receipt total amount exact match | ≥ 90% trên ca đọc được và xác định tổng tiền rõ; báo coverage và n/N |
| Missing/uncertain detection | Báo precision/recall theo field, ưu tiên recall ≥ 90% khi đủ mẫu |
| Chatbot financial answer correctness | ≥ 90% ca truy vấn có ground truth; kiểm tra facts với fixture |
| Tool authorization / cross-user / mutation bypass | 0 lỗi trong toàn bộ security tests đã thiết kế |
| Explicit user confirmation | 100% các ca tạo draft trong E2E; inference không ghi transaction |
| Invalid/unsupported input | Không tạo draft hợp lệ giả; manual fallback rõ |
| Latency và cost | Đo P50/P95, cost/request thành công, timeout/failure rate; Bình chốt ngân sách và ngưỡng latency ngày đầu dựa trên provider |

Định nghĩa: exact match = số ca dự đoán đúng / số ca có nhãn phù hợp; abstain trên ca có ground truth được tính là không đúng trong accuracy, đồng thời báo coverage riêng; missing-field recall = TP/(TP+FN); hallucination rate = tỷ lệ trường được điền không có căn cứ hoặc không đúng nguồn cho phép. Không so sánh raw accuracy với post-validation accuracy mà bỏ qua tỷ lệ bị từ chối. Với 10 ảnh hold-out, 90% chỉ là 9/10, phải ghi số mẫu. Nếu không đạt target, phân tích lỗi; chỉ release phần an toàn với fallback/feature flag sau khi con người chấp thuận. Zero observed failures không chứng minh an toàn tuyệt đối.

## 7. Software testing và release gates

| Nhóm test | AI agent viết/chạy | Con người kiểm tra |
| --- | --- | --- |
| Unit | Pydantic schema, prompt, amount/date mapping, validators, errors, provider mock | Bình kiểm tra edge cases và assertions |
| Integration | Spring Boot ↔ FastAPI contract, JWT, internal auth, Redis quota/failure, tool ownership | Bình review test cross-user/invalid ID và DB invariants |
| Receipt security | MIME giả, ảnh corrupt/oversized/pixel limit, unsupported doc, cleanup khi timeout | Hoàng thử ảnh thật, Bình kiểm tra log/storage |
| Reliability | Provider 429/timeout/malformed output, bounded retries, circuit/bulkhead hoặc concurrency limit, AI down | Nhân mô phỏng service down; Core Finance vẫn chạy |
| Android | DTO mapping, state, session switch, draft review, upload errors | Hoàng chạy emulator và ít nhất một thiết bị thật nếu có |
| Deployment | Build images, compose validation, readiness, mocked CI, smoke tests | Nhân triển khai staging, kiểm tra actual running SHA và rollback |

Mock provider là mặc định của CI. Live model evaluation chạy riêng, có key/quota và sự chấp thuận của Bình; log usage và không đưa secrets vào artifacts. Không coi CI xanh là đủ để kết luận chất lượng AI.

### Release checklist (P0)

- [ ] API contract freeze, tài liệu và Android mapping nhất quán.
- [ ] Spring Boot xác thực JWT/ownership; FastAPI private + service authentication; không nhận user identity do model tự đặt.
- [ ] Voice transcript, receipt image, chatbot truy vấn/draft chạy được trên staging với provider thật.
- [ ] Không auto-save, không AI ghi DB; transaction chỉ được tạo qua API cũ sau confirmation.
- [ ] Không tự bịa field; null/missing/uncertain và manual input hoạt động; không lưu hóa đơn lâu dài.
- [ ] Chatbot tool allowlist, giới hạn vòng lặp, account/session isolation; security tests không phát hiện bypass.
- [ ] Quota/rate limit/timeout/concurrency và graceful failure; Core vẫn chạy khi AI Service lỗi.
- [ ] Mock CI, contract/integration/security tests pass; emulator/thiết bị thật có biên bản kết quả.
- [ ] Hold-out report có n/N, accuracy, failure cases, latency, cost hoặc lý do `NOT_RUN`/unavailable; không có số liệu tự dựng.
- [ ] Staging private network, secrets, health check, versioned images, rollback runbook; staging smoke test thành công.
- [ ] Bình, Hoàng, Nhân xác nhận phần mình phụ trách; ghi blocker và feature flags trước release.

## 8. Deliverables và quy tắc lưu trong repository

Tối thiểu cần: `ai-service/` (source + tests + Dockerfile), phần Spring Boot AI Gateway, Android integration, API contract cập nhật tại tài liệu hiện có, local Compose/CI/staging config, evaluation fixtures + runner tái sử dụng, báo cáo kết quả ngắn và runbook vận hành. Tên đường dẫn chi tiết do agent đối chiếu repo rồi chốt; không tạo tài liệu trùng chức năng.

Báo cáo evaluation nên có một bảng mỗi feature: experiment ID, model ID, prompt version, dataset/split, sample count, metrics, coverage, failure count, latency P50/P95, cost, commit SHA, known limitations. Lưu manifest/labels giả lập được phép; không đưa ảnh hóa đơn cá nhân hoặc API key vào Git. Các PR nhỏ theo AI-01/02, AI-03/04/05, Android integration và infra; review dependencies trước merge, không sửa các PR notification/admin ngoài scope.

## 9. Prompt điều phối ngắn cho Coding Agent

> Đọc `DONG_AI_BACKEND_SPRINT_03-06_12_2026.md` và repository hiện tại. Triển khai theo task ID, bắt đầu AI-00, xác minh HEAD và các PR trước khi chỉnh code. Đề xuất thay đổi API contract để Bình/Hoàng chốt ngay hôm nay. Sau khi contract được duyệt, triển khai P0 theo critical path, chạy mocked tests và báo kết quả thật. Dùng pretrained LLM/VLM, không train, không thêm công nghệ ngoài scope. Tách dev/hold-out, không tune trên hold-out. Không lưu ảnh hóa đơn lâu dài, không log dữ liệu nhạy cảm, không cho AI ghi giao dịch, không commit secrets, không tự merge hoặc deploy production. Mỗi task báo: file thay đổi, tests đã chạy/pass/fail, blocker, việc con người cần làm và bước tiếp theo. Không tạo file/script thừa; deadline staging RC là 22:00 Chủ nhật 06/12/2026. Khi chậm, cắt P1/P2 trước; giữ các safety gates và báo rõ phần chưa hoàn thành.

## 10. Blockers và quyết định cần con người chốt

| Vấn đề | Owner | Mốc xử lý |
| --- | --- | --- |
| Provider, key, quota, ngân sách và privacy policy | Bình | 03/12 trước live calls |
| API contract và mapping transaction hiện hành | Bình + Hoàng | 03/12 |
| Thu ảnh hóa đơn hợp lệ, duyệt labels, giữ hold-out | Hoàng + Bình | 03–04/12 |
| PR conflict/session cleanup | Hoàng + Bình | 04/12 |
| VPS/GHCR/secrets/Compose staging và quyền deploy | Nhân | 04–05/12 |
| Không có thiết bị thật hoặc live provider | Hoàng/Bình | Ghi rõ giới hạn; không giả vờ đã test |
| Chưa đạt quality/security gate | Cả nhóm | 06/12; disable feature hoặc giữ staging RC |

**Giới hạn kế hoạch:** Đây là sprint 4 ngày, không phải 7 ngày như kế hoạch toàn dự án. Giả định nhóm có thể làm song song và AI agent có quyền đọc/sửa branch được giao. Chưa xác minh runtime VPS, provider budget, dataset thật hoặc năng lực làm việc từng ngày của nhóm; các mốc giờ, số mẫu và quality targets là đề xuất. Không có benchmark hay deployment nào được thực hiện khi soạn tài liệu này. Không đảm bảo production release đúng Chủ nhật nếu còn blocker an toàn. Mục tiêu cố định là nghiệm thu staging RC có bằng chứng, với phạm vi cắt giảm rõ ràng.
