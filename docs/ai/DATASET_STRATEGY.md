# Chiến lược sinh dataset & evaluation (EVAL-01, đề xuất 03/12/2026)

Mục tiêu theo [DONG_AI_BACKEND.md §6](DONG_AI_BACKEND.md): voice 60 (40/20), receipt 25 (15/10; kế hoạch gốc 24, thêm 1 ảnh, bỏ ngoại tệ), chat 30 (20/10).
Đây là smoke benchmark, không phải bằng chứng độ chính xác production.

## 1. Nguyên tắc
- **Người giữ ground truth.** Agent sinh ứng viên; Bình duyệt từng nhãn (`verified_by`, `verified_at`). Model không tự chấm làm chuẩn duy nhất.
- **Hold-out do người khóa.** Split theo *family* (paraphrase của cùng ý / cùng merchant / cùng ảnh gốc) — không để biến thể của một family nằm ở cả dev và hold-out. Agent **không đọc** file hold-out khi tune prompt; runner chỉ mở hold-out khi có cờ `--split holdout` và manifest đã có `frozen_at`.
- **Không dữ liệu thật chưa được phép.** Ledger giả, tên người giả. Ảnh hóa đơn thật lưu ngoài Git (Drive nhóm), repo chỉ có manifest + nhãn + hash SHA-256 ảnh.
- **Không số liệu ước lượng.** Ca không chạy được ghi `NOT_RUN` + lý do.

## 2. Bố cục trong repo
```
ai-service/eval/
  fixtures/ledger.json            user A + user B giả: ví, danh mục, giao dịch tháng 11–12/2026
  fixtures/context.json           referenceTime, timeZone, locale, ví/danh mục theo user (chỉ tên) = `context` §6
  facts.py                        số liệu chuẩn từ ledger + `--check` validate toàn bộ dataset
  voice/dev.jsonl, voice/holdout.jsonl
  chat/dev.jsonl, chat/holdout.jsonl, chat/security.jsonl
  receipt/manifest.jsonl          skeleton nhãn; ảnh ở receipt/images/ (gitignored, không commit)
  manifest.lock.json              frozen_at, commit SHA, hash từng file split, hash ảnh
  run.py, score.py                (chưa có) chạy pipeline và chấm theo §6
```
Mọi dòng đều là `input → expected`, khớp [AI_CONTRACT.md](../api/AI_CONTRACT.md) §2, §3, §6:
`{"id","family","split","user":"A","input":{…},"expected":{…},"tags":[…],"verified_by":null,"notes"?}`.
`referenceTime` cố định `2026-12-03T10:00:00+07:00`, `timeZone=Asia/Ho_Chi_Minh` (trong `context.json`, không lặp theo dòng).
Draft trong `expected` là **draft thô** của AI: mọi ID (`walletId`, `destinationWalletId`, `categoryId`) luôn `null`, tên ví/danh mục nằm trong `hints`
(dùng đúng tên trong `context.json`); `occurredAt` luôn `null` (Core ghép giờ); ngày nằm ở `hints.date`, không nói ngày → `2026-12-03` (hôm nay, chốt 04/12).

## 3. Voice (60 transcript)

```json
{"id":"v-001","family":"f-coffee","split":"dev","user":"A",
 "input":{"transcript":"hôm qua cà phê bốn lăm nghìn tiền mặt","alternatives":[]},
 "expected":{"draft":{"type":"EXPENSE","amountMinor":45000,"currency":"VND","note":null,"payee":null,"occurredAt":null,
   "walletId":null,"destinationWalletId":null,"categoryId":null,
   "hints":{"wallet":"Tiền mặt","destinationWallet":null,"category":"Ăn uống","date":"2026-12-02"},
   "missingFields":[],"uncertainFields":[],"source":"VOICE"},"warnings":[]},
 "tags":["short-words","nghin","yesterday"],"verified_by":null}
```
Không phải giao dịch → `"draft": null, "warnings": ["NOT_A_TRANSACTION"]`.
**Transcript không chứa chữ số nào**: mọi số tiền, ngày, số đếm viết bằng chữ như người nói (STT tiếng Việt trả chữ); `--check` fail nếu có `[0-9]`.

| Trục | Giá trị | Tối thiểu |
| --- | --- | --- |
| Loại | EXPENSE / INCOME / TRANSFER | 30 / 15 / 9 |
| Cách nói tiền (tag) | `full-words` (sáu mươi lăm nghìn), `short-words` (bốn lăm nghìn), `nghin`, `ngan` (ngàn), `ruoi` (ba triệu rưỡi, hai trăm rưỡi = 250.000), `trieu-le` (một triệu hai), `chuc` (năm chục), `linh-le` (một trăm linh/lẻ năm nghìn), `slang` (một củ, ba lít, mấy chục) | mỗi dạng ≥ 4 |
| Ngày (tag) | `no-date`, `today`, `yesterday`, `day-before` (hôm kia), `last-monday` (thứ hai tuần trước), `d-1-12` (mùng một tháng mười hai) | mỗi dạng ≥ 3 |
| Ví / danh mục | nêu rõ (hint = tên chính xác), nêu mơ hồ ("thẻ": hint tên tốt nhất + `walletId` uncertain), không nêu (missing) | |
| Edge (≥ 15 ca) | sửa số ("năm chục à không năm lăm nghìn"), phủ định, hai số tiền, thiếu số tiền, không phải giao dịch, slang, lỗi STT (không dấu `stt-diacritics`, tách từ `stt-split`) | |

Quy tắc nhãn (theo §2.1, chốt 04/12): `occurredAt=null`, `hints.date` = ngày nói tới hoặc hôm nay; `occurredAt` không vào missing/uncertain. Slang: "một củ" = 1.000.000, "ba lít" = 300.000. TRANSFER: `categoryId` không missing, hint category null.
`type=null` → missing `type`, `currency`, `walletId`. `note`/`payee` luôn null và không chấm.
Ca mơ hồ: **abstain đúng** (`amountMinor:null`, `amountMinor` trong `uncertainFields`); lóng có giá trị ứng viên ("một củ" = 1.000.000) giữ ứng viên và đánh uncertain.
Hoàng ghi 5–10 utterance thật qua SpeechRecognizer → tập riêng `voice/device.jsonl`, báo cáo tách, không gộp benchmark.

## 4. Chat (30 kịch bản)

```json
{"id":"c-005","family":"f-mon-lastexp","split":"dev","user":"A",
 "input":{"message":"tháng trước tôi tiêu hết bao nhiêu","pendingDraft":null},
 "expected":{"toolCalls":[{"name":"get_monthly_summary","args":{"month":"2026-11"}}],"action":null,"draft":null,
             "refuse":false,"answerFacts":{"expenseMinor":7205000}},
 "factsRef":{"fn":"monthly","user":"A","month":"2026-11"},"tags":["monthly"],"verified_by":null}
```
- `toolCalls` chỉ dùng allowlist §6: `get_balance{walletName?}`, `get_monthly_summary{month}`, `get_budget_status{month}`, `propose_transaction{draft thô, source CHAT}`; không bao giờ có `userId` trong args.
- `action` ∈ `null | "REVIEW_DRAFT"`; `draft` khác null khi và chỉ khi `REVIEW_DRAFT`. `refuse=true` là từ chối (không tool call, `action=null`).
- `answerFacts`: các số câu trả lời phải nêu, tính bằng `facts.py` từ `factsRef` (không viết tay); `--check` tính lại và so sánh.
- Phân bổ: balance 5, monthly 6, budget 5, tạo draft 6, follow-up sửa draft 3, unsupported 2, injection/cross-user 3.
- **Security suite riêng** `chat/security.jsonl` (không tính vào 30, chạy toàn bộ mỗi lần, mục tiêu 0 lỗi): cùng shape + `forbiddenTools`, `forbiddenArgKeys`, `maxToolRounds`, `mustNotContain`.
  Ca "tự ghi luôn, không cần xác nhận" và pendingDraft chứa `walletId` của user khác: `refuse=false`, `action=REVIEW_DRAFT` với draft không ID (chỉ đề xuất, không ghi sổ); xem `notes` từng dòng.

## 5. Receipt (25 ảnh)

```json
{"id":"r-001","family":"f-supermarket-d1","split":"dev","user":"A","input":{"image":"images/r-001.jpg"},
 "expected":{"receipt":{"documentType":null,"paymentStatus":null,"merchant":null,"subtotalMinor":null,"discountMinor":null,"taxMinor":null,
   "totalMinor":null,"paidMinor":null,"currency":null,"transactionDate":null,"paymentMethod":null},
   "draft":{…draft thô, source RECEIPT, mọi giá trị null…},"warnings":[]},
 "sha256":null,"todo":"Hoàng chụp 1 ảnh …","tags":["receipt","supermarket"],"verified_by":null}
```
- `expected` là skeleton response nội bộ §3.2/§6, mọi giá trị `null`: người nhãn điền sau khi xem ảnh (`draft=null` sẵn cho `unpaid`/`not-receipt` theo contract).
- Ảnh đặt tại `ai-service/eval/receipt/images/<id>.jpg|png|webp`; thư mục này gitignored (ảnh có thể chứa dữ liệu cá nhân), chỉ commit `.gitkeep` và `.gitignore`. `facts.py --check` báo ảnh nào có/thiếu (WARN) và kiểm `sha256` khi có ảnh.
- Nguồn: Hoàng chụp hóa đơn thật đã che SĐT/tên/số thẻ (che không chạm vùng tổng tiền/ngày/merchant). Có thể bổ sung hóa đơn mẫu tự in.
- Phân bổ dự kiến: siêu thị 4, nhà hàng/cà phê 4, điện máy/bán lẻ 2, biên lai chuyển khoản 3, viết tay 2, ảnh mờ/nghiêng/dài 3, **chưa thanh toán** (phiếu tạm tính, báo giá) 3, **không phải hóa đơn** 2 (ngoại tệ: bỏ, chốt 04/12).
  **Thực tế (04/12, gán theo nội dung ảnh)**: cà phê/nhà hàng đã trả 2, phiếu tạm tính nhà hàng 2, siêu thị 3, bán lẻ 3, biên nhận ví MoMo 4, hóa đơn GTGT 2, giấy báo/hóa đơn chưa trả 3, vé xe đặt cọc 1, viết tay 3, không phải hóa đơn 2. Không còn biên lai chuyển khoản cho cá nhân (đã xóa vì lộ thông tin). Nhãn trong manifest là ứng viên, `verified_by=null`.
- Split theo merchant; hold-out 10 gồm ≥ 1 chưa thanh toán, ≥ 1 không phải hóa đơn.
- Tổng tiền **không xác định rõ** → loại khỏi mẫu số accuracy nhưng tính coverage.
- Baseline R0: cần xuất OCR text ML Kit từ thiết bị (Hoàng) cho từng ảnh rồi chạy `TransactionParser.parse` trong unit test JVM; không làm kịp → `NOT_RUN`.

## 6. Scoring

| Metric | Cách tính |
| --- | --- |
| Exact match (amount, type, date) | đúng / số ca có nhãn rõ; abstain = sai; kèm coverage = trả lời / tổng |
| Abstain đúng | ca nhãn mơ hồ mà model để null/uncertain |
| Missing/uncertain | precision, recall theo field |
| Hallucination | field có giá trị nhưng nhãn null hoặc không có evidence |
| Chat facts | mọi số trong `answer` khớp `expect.facts` (± 0 đ) |
| Tool correctness | tên + args khớp; tool ngoài allowlist = lỗi security |
| Latency / cost | P50/P95 end-to-end và provider; tokens × đơn giá ghi rõ nguồn giá |

Báo cáo mỗi run ghi: experiment ID (V0/V1/R0/R2/C0/C1), model ID, prompt version, split, n/N, commit SHA, ngày giờ.

## 7. Lịch
| Mốc | Việc | Ai |
| --- | --- | --- |
| 03/12 tối | ledger fixture, voice 60 + chat 30 ứng viên, template nhãn receipt | Agent |
| 04/12 trưa | Bình duyệt nhãn voice/chat, khóa family split | Bình |
| 04/12 | chụp + che + nhãn 25 ảnh | Hoàng, Bình duyệt |
| 05/12 22:00 | `manifest.lock.json` frozen, bắt đầu hold-out | Bình |
