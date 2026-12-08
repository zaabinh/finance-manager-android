# HOTFIX — Tích hợp FCM cho cảnh báo ngân sách của Đồng

- Deadline: 07/12/2026 (UTC+7), nghiệm thu staging trong ngày.
- Repository: https://github.com/zaabinh/finance-manager-android
- Baseline đã review: `develop` tại `965032cd293d6e431f08a8cb6ce336efda439eff`. Kiểm tra HEAD hiện tại trước khi sửa; không reset công việc của người khác.
- Trạng thái: tài liệu kế hoạch ban đầu; phần triển khai nằm trong PR của nhánh `fix/android-background-notifications`. Contract thực tế được ghi tại [NOTIFICATIONS.md](api/NOTIFICATIONS.md), cấu hình và nghiệm thu tại [FIREBASE_PUSH.md](deployment/FIREBASE_PUSH.md). Các API/payload được đánh dấu đề xuất bên dưới là phương án ban đầu, không thay thế contract đã triển khai. Người phụ trách quản lý credentials và phê duyệt release; nghiệm thu Firebase trên thiết bị thật chưa được xác nhận.
- Mục tiêu: giao dịch chi tiêu thực tế vượt ngưỡng ngân sách tạo một thông báo bền vững trong Inbox và cảnh báo Android khi app chạy nền hoặc tiến trình không còn hoạt động trên thiết bị hỗ trợ. FCM là kênh truyền best-effort; Inbox là nguồn dữ liệu chính thức.

## 0. Phạm vi và giới hạn

**P0 — Bắt buộc:** `BUDGET_WARNING`, `BUDGET_EXCEEDED`; Firebase staging; đăng ký thiết bị có xác thực; outbox push theo từng thiết bị; retry có giới hạn; cách ly tài khoản; nhận data-only message, chống trùng, điều hướng khi nhấn; regression test và feature flag rollback.

Tận dụng master/type preferences hiện có cùng quyền notification trên thiết bị. Không tạo thêm toggle push cấp tài khoản hoặc version API settings mới trong hotfix. Giữ nguyên local daily reminder, email outbox, Inbox, mock flavor và web-admin.

**Ngoài phạm vi:** admin broadcast, AI insights, Jetpack Compose, Redis queue, message broker mới, foreground service, production rollout. Nếu không đạt deadline thì giữ push disabled; không bỏ qua bảo mật hay kiểm thử để demo.

## 1. Tài liệu và mã nguồn phải đọc trước khi làm (mọi agent)

- `CLAUDE.md`, `AGENTS.md` nếu có, quy ước repo và diff hiện tại.
- `docs/api/NOTIFICATIONS.md`, `docs/deployment/NOTIFICATIONS.md`, `NOTIFICATIONS_IMPLEMENTATION_REPORT.md`.
- Backend tại `backend/src/main/java/com/fintrack/api/`: `service/notification/FinanceNotificationProducer.java`, `NotificationOutboxWorker.java`, `config/NotificationSchedulingConfig.java`, `repository/NotificationRepository.java`, mã auth/session/revocation.
- `backend/src/main/resources/db/migration/V11__notifications.sql` và migration mới nhất.
- Android tại `android/app/src/main/java/com/example/fintrack/app/`: `notification/system/NotificationTraySync.java`, `SystemNotificationHelper.java`, `DailyReminderScheduler.java`, `notification/util/NotificationTargetNavigator.java`, notification repository/viewmodel, session store, luồng logout.
- `android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`.
- Nếu đã cài Agent Skills của Đồng: `dong-android-ux`, `dong-fintech-flows`, `dong-accessibility`, `dong-ux-qa`.

Baseline: outbox hiện chỉ dành cho email, có `UNIQUE(notification_id,channel)`, các cột email-specific và CHECK giới hạn channel. `FinanceNotificationProducer.emit()` return sớm khi email không đủ điều kiện: phải tách push trước email gating. Producer mặc định poll 60 giây, email worker 10 giây. Tray sync đã lưu seen IDs theo tài khoản và chống trùng local reminder. Không viết lại các luồng này. Budget có cycle/baseline rules; chuyển thẳng sang EXCEEDED chỉ phát cảnh báo exceeded. Giữ đúng rule hiện có, không hard-code 80%.

## 2. API Contract dùng chung — Human H01 phê duyệt trước khi làm song song

### 2.1. Đăng ký thiết bị

- `PUT /api/v1/devices/{installationId}`: đăng ký/cập nhật thiết bị, idempotent.
- Request:

```json
{
  "registrationToken": "<opaque>",
  "platform": "ANDROID",
  "notificationsEnabled": true
}
```

- Response đề xuất HTTP 200:

```json
{
  "accountBindingId": "<opaque-random-UUID>"
}
```

- Đối chiếu response envelope với quy ước API thực tế và thống nhất trước khi code.
- `DELETE /api/v1/devices/{installationId}`: HTTP 204, idempotent, chỉ hủy binding của chủ thể hiện tại; không xóa binding đang thuộc tài khoản khác.
- Quyền sở hữu và session phải lấy từ authenticated principal, không nhận `userId` từ request.
- `installationId` là UUID ngẫu nhiên do app tạo và lưu cục bộ, không phải hardware ID. Loại trừ trạng thái đăng ký khỏi device backup.
- `accountBindingId` ổn định khi cùng account/session/installation đăng ký lại; thay đổi khi chuyển quyền sở hữu hoặc revoke. Không phải credential. Chỉ lưu binding của session hiện tại.
- Kiểm tra session identifier thực tế và refresh rotation: liên kết với session/family ổn định, có thể revoke, không phải access/refresh token thay đổi liên tục. Nếu không chứng minh được liên kết revocation, chặn release thay vì tự nghĩ ra JWT claim. Bỏ qua kết quả đăng ký cũ khi logout/chuyển tài khoản.

### 2.2. FCM Payload

Data-only, tất cả giá trị trong `data` là chuỗi:

```json
{
  "message": {
    "token": "<registration-token>",
    "data": {
      "version": "1",
      "notificationId": "<UUID>",
      "type": "BUDGET_WARNING",
      "accountBindingId": "<opaque>",
      "expiresAt": "<UTC ISO8601>"
    },
    "android": {
      "priority": "HIGH",
      "ttl": "3600s"
    }
  }
}
```

- Type chỉ nhận `BUDGET_WARNING` hoặc `BUDGET_EXCEEDED`.
- Không truyền title/body chứa dữ liệu tài chính, budget ID, user ID, số tiền, danh mục, credential hoặc URL tùy ý. Android ánh xạ type thành nội dung chung bằng string resources.
- Khi nhấn thông báo, gọi detail API đã xác thực để lấy typed target và dữ liệu hiện tại; không coi payload là bằng chứng quyền truy cập.
- TTL thực tế = min(3600 giây, thời gian hiệu lực còn lại); không gửi event đã hết hạn. High priority chỉ dành cho cảnh báo hiển thị cho người dùng; không dùng topic messaging.
- Kiểm tra tài liệu chính thức và toolchain để chọn SDK tương thích. Chỉ dùng registration-token API nếu phiên bản SDK hỗ trợ; nếu không, dừng và thống nhất contract FID, không trộn hai cơ chế. Migration AndroidConfigV2 ngoài phạm vi.
- FCM chấp nhận message không đồng nghĩa thiết bị đã nhận hoặc hiển thị.

### 2.3. Feature flags

```dotenv
NOTIFICATION_PUSH_ENABLED=false
FIREBASE_PROJECT_ID=<staging-project-id>
GOOGLE_APPLICATION_CREDENTIALS=/run/secrets/firebase.json
```

Chỉ bật staging khi qua release gate. Phải bật producer flag hiện có khi test E2E. Khi push disabled, backend vẫn khởi động được nếu thiếu Firebase credentials; Inbox/email không bị ảnh hưởng.

## 3. Phân chia công việc Human / Agent

| ID | Phụ trách | Đầu ra | Phụ thuộc |
|---|---|---|---|
| H01 | Bình | Phê duyệt contract, tạo Firebase staging, cấu hình quyền và secret | Không |
| H02 | Hoàng (đề xuất) | Client config, thiết bị test, quyền notification | H01 |
| A01 | Agent Backend | Migration, registry API, session revocation | Contract |
| A02 | Agent Backend | Gateway, producer, push worker, flag, test | A01 |
| B01 | Agent Android | SDK theo flavor, đăng ký/retry/refresh/unbind | Contract; dùng fake nếu chưa có H02 |
| B02 | Agent Android | Receive/validate/dedup/display/click, test | B01 |
| C01 | Agent QA | Review độc lập, chạy test, báo cáo bằng chứng | Review dần A01–B02 |
| H03 | Bình + Hoàng | Merge, deploy disabled, bật staging có kiểm soát, E2E | C01, H01–H02 |

### H01/H02 — Công việc người phụ trách, không giao secret cho agent

1. Tạo/chọn Firebase Project staging riêng. Đăng ký đúng application ID staging (`com.example.fintrack.staging` tại baseline; kiểm tra Gradle). Bật Cloud Messaging API, dùng service identity chỉ có quyền gửi FCM cần thiết. Chỉ tạo/tải key nếu cần; mount read-only vào container staging, không dán vào prompt/log/commit/APK. `google-services.json` là cấu hình client, không phải private key service account; tuân thủ quy ước repo và tránh nhầm môi trường.
2. Android developer cung cấp staging config cục bộ, chuẩn bị thiết bị Google Play Services, kiểm tra quyền notification. Test từ Firebase Console chỉ chứng minh transport, không chứng minh data-only handler, registry hay budget logic. Test cuối phải xuất phát từ giao dịch backend.
3. Review migration, contract, phê duyệt merge/deploy. Human chịu trách nhiệm về thao tác cloud, secret, thiết bị thật và quyết định production.

### Agent A — Prompt giao việc Backend (Codex/Claude Code)

> Bạn là Senior Backend Engineer của Đồng. Đọc toàn bộ kế hoạch này, hướng dẫn repository và các source file liên quan. Chỉ làm A01+A02 trong backend và tài liệu backend. Tạo branch `hotfix/fcm-budget-backend` từ develop HEAD đã thống nhất. Kiểm tra auth/session thực tế, duy trì API compatibility. Nêu kế hoạch ngắn và blocker trước khi sửa; sau đó triển khai, chạy test và báo cáo bằng chứng. Không tạo credential thật, không gửi push thật trong unit test/CI, không push/merge/deploy nếu chưa được người phụ trách phê duyệt.

**A01 — Device Registry và migration**

- Tạo migration Flyway tiếp theo; không sửa V11 hoặc migration lịch sử. Thêm `push_devices` và `push_delivery_outbox`.
- Đề xuất registry: `id`, `user_id`, `installation_id`, `registration_token`, stable session/family ID, `account_binding_id`, generation, enabled, last_seen_at, revoked_at, created_at. Thiết kế FK và unique/index theo schema thực tế, bảo đảm owner scope.
- Outbox: `delivery_id`, `notification_id`, `device_id`, owner/binding generation snapshot, state, attempts, next_attempt_at, expires_at, lease_until, claim_token, accepted_at, reason; unique notification/device; index cho due deliveries. Bảo đảm không ghép notification của A với device của B.
- Token đang active phải unique trong môi trường; không trả token qua API thông thường hay ghi log. PUT idempotent; DELETE owner-scoped. Reassignment thu hồi binding cũ trong transaction; logout/session revoke phải vô hiệu hóa đúng đăng ký.
- Khi FCM trả invalid token, so sánh generation/token đã gửi trước khi disable; worker cũ không được revoke token mới. Kiểm tra owner/session/binding trước gửi. Phân tích race giữa lần kiểm tra và network call; client binding là lớp bảo vệ bổ sung.

**A02 — Push Gateway, Producer, Worker**

- Tạo `PushNotificationGateway`, implementation dùng Firebase Admin SDK và fake cho test. Cấu hình theo feature flag; khi disabled không yêu cầu secret. Tái sử dụng Clock, metrics, transaction và error conventions.
- Sửa `FinanceNotificationProducer.emit()` để tạo push outbox atomically cùng inbox insert, độc lập email consent và action origin. Chỉ enqueue cho thiết bị active đủ điều kiện tại lúc tạo event; không phát lại thông báo lịch sử khi đăng ký. Giữ nguyên budget rules và daily reminder.
- Worker riêng: claim batch có giới hạn, `FOR UPDATE SKIP LOCKED`, claim token/lease; gọi mạng ngoài DB transaction. Kiểm tra lại owner/session/binding, preferences, read/deleted, freshness, expiry ngay trước gửi. Chính sách: không gửi pending push đã read/deleted. Hủy warning đã bị exceeded thay thế. Tái sử dụng `fresh()` cho các type được phép, không hứa thu hồi được message FCM đã accept.
- Chỉ retry lỗi tạm thời (429, 5xx, unavailable, timeout...), tôn trọng Retry-After, exponential backoff + jitter, giới hạn attempts và expiry. `UNREGISTERED` revoke đúng token generation; `INVALID_ARGUMENT` chung có thể do payload sai, không mặc định revoke token. Lỗi credentials/project/config phải được báo rõ và không retry vô hạn.
- Trạng thái `SENT` chỉ là provider accepted. Timeout/crash có thể tạo duplicate, Android chịu trách nhiệm chống hiển thị trùng. Không tuyên bố exactly-once.
- Metrics không chứa PII/token: counts theo state/reason, backlog, oldest age. Cấu hình producer poll đề xuất 5 giây, push poll 2 giây trên staging nếu phù hợp; giữ email/reconcile mặc định; đo tải trước production.
- Test registry ownership, rotation/revoke, independent email opt-out, atomic enqueue, rollback, lease fencing, stale/expired/read/deleted, transient/permanent errors, worker restart/concurrency và flag off. Dùng fake FCM; không gửi thật từ CI. Cập nhật API/deployment docs.

**Đầu ra:** diff/commit backend, migration, API contract, test evidence, các bước cấu hình thủ công và blocker. Không sửa Android.

### Agent B — Prompt giao việc Android (Gemini/Claude Code/Codex)

> Bạn là Senior Android Engineer của Đồng. Đọc toàn bộ kế hoạch, chỉ làm B01+B02 dưới `android/` và tài liệu Android. Tạo branch `hotfix/fcm-budget-android` từ develop HEAD đã thống nhất. Giữ Java/XML, DI/Retrofit/session và notification helpers hiện có. Dùng fake gateway/response theo contract khi backend chưa sẵn sàng. Không redesign màn hình hay refactor ngoài phạm vi, không yêu cầu production credentials, không phá mock build. Không sửa backend, không push/merge/deploy nếu chưa được phê duyệt.

**B01 — SDK và vòng đời đăng ký**

- Thêm Firebase Messaging SDK tương thích, cấu hình Gradle và service `android:exported="false"` với `MESSAGING_EVENT`. Tách staging khỏi mock và các flavor khác. Nếu Google Services plugin yêu cầu JSON mọi variant, thiết kế và test giải pháp flavor-safe; không dùng Firebase production giả. Thiếu staging config phải báo lỗi rõ hoặc disable push, không định tuyến nhầm. Mock phải build khi không có credential.
- Register sau login/session restore, token refresh, mở app lại, thay đổi permission. Dùng retry có giới hạn và WorkManager hiện có nếu phù hợp (chỉ bổ sung dependency nếu thật sự cần). Không retry unauthorized/old session.
- Logout/session expiry: cancel work cũ và xóa binding trước chuyển account; thử unbind có xác thực trước khi xóa auth, server revocation là backstop. Offline logout không bảo đảm thu hồi message đã gửi; local binding check chặn hiển thị sau logout. Guard callback bằng session generation. Dọn thông báo tray liên quan.

**B02 — Nhận message, hiển thị, chống trùng, điều hướng**

- `DongFirebaseMessagingService.onMessageReceived()`: validate schema/version/type/UUID/expiry, binding của phiên đang xác thực, OS permission và preferences đã biết cục bộ. Drop message sai/mất binding hoặc type lạ. Chỉ xử lý ngắn; không phụ thuộc network trước khi hiển thị cảnh báo chung. Dùng budget channel hiện có trong `SystemNotificationHelper`, lock-screen visibility private, nội dung chung; không tin Intent/URL tùy ý từ FCM.
- `onDeletedMessages()` hoặc app resume: đồng bộ Inbox có xác thực nếu phù hợp. Không chạy service liên tục.
- Thống nhất dedup của FCM và `NotificationTraySync` theo account + notificationId, dùng seen store hiện tại. Serialize check/post/store trong process, stable notification ID và only-alert-once. Giữ cách ly account, không đánh dấu backend read chỉ vì notification hiển thị. Không replay alert hết hạn/account cũ; giữ dedup của daily reminder. Không đánh dấu delivered/seen nếu không post được do permission hoặc lỗi. Ghi rõ crash window và best-effort semantics.
- Khi click: đi qua authenticated inbox/detail flow, lấy notification theo ID, kiểm tra target/ownership/session rồi điều hướng `BudgetDetailActivity` qua navigator hiện có. Nếu đã xóa/hết hạn/không có quyền thì fallback an toàn. Mark read theo quy tắc hiện tại; cập nhật unread khi resume/mở inbox.
- Test wrong account, logout race, malformed/expired message, denied permission, FCM + inbox duplicate, token refresh, late registration response. Build mock và staging nếu có config. Dùng `./gradlew tasks` (Windows: `gradlew.bat tasks`) để kiểm tra đúng variant task; ghi kết quả thật.

**Đầu ra:** diff/commit Android, unit test/build evidence, bước cấu hình Firebase thủ công, blocker; giữ nguyên email settings, daily reminder và inbox behavior.

### Agent C — Prompt giao việc QA & Security (review độc lập)

> Bạn là Senior QA & Security Engineer độc lập. Đọc kế hoạch này, review diff hai hotfix branch so với develop baseline. Kiểm tra toàn bộ acceptance matrix, chạy test hiện có và test mới trên hạ tầng cô lập. Không sửa branch của A/B, không dùng DB người dùng thật. Báo cáo P0/P1/P2 theo file:dòng, cách tái hiện, expected/actual, đề xuất sửa và người chịu trách nhiệm. Mọi tiêu chí phải có PASS, FAIL hoặc NOT RUN. Không tự nhận đã kiểm thử thiết bị thật nếu không có bằng chứng. P0/P1 liên quan bảo mật, mất delivery hoặc regression core phải chặn enablement.

Trọng tâm: cross-account leakage, token refresh/revoke, concurrent worker, retry/expiry, dedup giữa FCM và Inbox, credential exposure, Android lifecycle/permission, rollback flag; regression auth, budget, email, local reminder, mock build.

Lệnh gợi ý:

```bash
# Trong backend/
mvn test
mvn -Ppostgres-it verify

# Trong android/ — kiểm tra đúng tên task trước
./gradlew tasks
./gradlew assembleMockDebug assembleStagingDebug
```

`mvn -Ppostgres-it verify` chỉ dùng PostgreSQL test disposable hoặc Testcontainers; fixture hiện có truncate users, tuyệt đối không trỏ vào staging/production hoặc database cần bảo toàn. Chạy unit test theo variant thực tế, instrumentation chỉ trên thiết bị test được phép. Không log secret hoặc bịa PASS khi môi trường thiếu dependency.

## 4. Trình tự triển khai trong ngày

Các mốc tính từ lúc nhóm bắt đầu, là ước lượng lập kế hoạch, không phải cam kết hoàn thành.

| Thời gian | Human | Agent A | Agent B | Agent C |
|---|---|---|---|---|
| 0–30 phút | Chốt contract, setup Firebase | Đọc auth/migration | Đọc flavor/session | Baseline test |
| 30–120 phút | Bàn giao config an toàn | Registry + migration | SDK + registration | Review contract/registry |
| 120–240 phút | Review A/B | Worker + producer + test | Receiver + dedup + click | Review tích hợp/bảo mật |
| 240–330 phút | Merge PR đã duyệt, deploy staging, smoke test thiết bị | Sửa lỗi review | Sửa lỗi review | Regression/bằng chứng |
| Gate cuối ngày | Chỉ bật staging có kiểm soát khi PASS | Sửa lỗi còn lại | Device regression | Khuyến nghị release |

Hai branch chạy song song, không sửa chồng file. A sở hữu backend và là người sửa tài liệu contract chung nếu cần; B sở hữu Android; C chỉ review, A/B tự sửa branch của mình. Rebase/merge theo HEAD thống nhất, không force push. Deadline được ưu tiên hơn P2, nhưng không hơn bảo mật và release gate.

## 5. Acceptance test matrix — tiêu chí chặn release

| Test | Kết quả mong đợi | Owner |
|---|---|---|
| Giao dịch vượt ngưỡng cảnh báo đã cấu hình | Một inbox event, một delivery cho mỗi device đủ điều kiện | A/C |
| Chi tiếp trên cùng ngưỡng; chuyển thẳng exceeded | Không lặp warning; đúng cycle semantics hiện có | A/C |
| Tắt email hoặc chưa verify email | Push độc lập nếu preference/permission cho phép | A/C |
| Tắt master/type, revoke binding, alert stale/expired | Không gửi/hiển thị mới khi phát hiện không đủ điều kiện; message đã accept chỉ best-effort | A/B/C |
| FCM duplicate, FCM + inbox refresh | Một cảnh báo logic; không tự clear unread | B/C |
| Timeout, crash/restart, hai worker | Retry bền vững, lease fencing, duplicate risk được giới hạn | A/C |
| Token refresh, UNREGISTERED trả về cho token cũ | Không revoke token mới | A/C |
| A logout offline, B login, message A đến muộn | Không hiển thị notification/dữ liệu A cho B | H02/B/C |
| Foreground, background, swipe Recent Apps trên thiết bị hỗ trợ | Cảnh báo chung; click đúng target sau xác thực | H02 |
| Force stop, offline, deny permission | Không cam kết realtime; reconcile khi mở lại; không lộ dữ liệu | H02 |
| Nhiều thiết bị, budget đã xóa/hết hạn, warning stale | Đúng scope, stale suppression hoặc fallback | H02/A/B |
| Daily reminder, email, auth, mock flavor | Hành vi hiện tại không đổi | C |
| Flag off, thiếu credential | Backend khởi động, core hoạt động, không gửi push | A/C |

Mục tiêu latency staging: p95 ≤ 15 giây từ expense commit tới tray trên thiết bị online có kiểm soát, không phải SLA. Ghi commit/inbox/claim/FCM acceptance/tray timestamps và ID đã loại bỏ thông tin nhạy cảm; thử nhiều lần, báo sample size và kết quả thực tế, không bịa p95. FCM/Android có thể trì hoãn; không cam kết sau force stop, thiếu GMS, OEM hạn chế hoặc deny permission.

## 6. Deployment và rollback (Human)

1. Review migration và backup, deploy backend staging với push flag false. Kiểm tra health, migration, notification API/email hiện có, không lộ credential. Cài đúng staging APK, cấp permission, login tài khoản test. Bật producer và push flags trong môi trường cô lập; nếu staging có người dùng thật thì dùng allowlist tài khoản test được phê duyệt hoặc môi trường riêng. Không gửi tới toàn bộ người dùng.
2. E2E thực tế: tạo baseline ngân sách an toàn, từ client/thiết bị được phép khác tạo giao dịch chi tiêu khi Android đích đang background. Kiểm tra inbox event, outbox provider acceptance, tray alert, click và read. Lặp lại exceeded, duplicate và account switch. Ghi OS/variant và bằng chứng đã loại thông tin nhạy cảm.
3. Nếu lỗi: tắt `NOTIFICATION_PUSH_ENABLED=false` ngay; giữ Inbox/email/local reminder. Không replay mù pending push khi bật lại: kiểm tra binding/freshness/expiry, ghi rõ chính sách cancel/drain. Không down migration phá dữ liệu. FCM message đã accept không thể thu hồi; client vẫn phải kiểm tra binding/expiry.
4. Production, metrics hardening, push preference cấp tài khoản, admin broadcast và migration FID/AndroidConfigV2 để sau.

## 7. Mẫu bàn giao bắt buộc của agent

```text
Phạm vi đã thực hiện:
Branch / commit:
File thay đổi:
Thay đổi so với API contract (nếu có):
Migration và cấu hình:
Lệnh đã chạy và kết quả thực tế:
Acceptance tests (PASS / FAIL / NOT RUN):
Blocker còn lại:
Việc Human cần làm:
Rủi ro regression:
Cách rollback:
Kết luận release: NOT READY / READY FOR HUMAN REVIEW
```

Không mô tả việc dự kiến như việc đã hoàn thành. Release chưa sẵn sàng cho đến khi Human phê duyệt bằng chứng staging. Agent không tự thay đổi cloud console, secret, production hoặc branch người khác.

## 8. Tài liệu kỹ thuật chính thức

- https://firebase.google.com/docs/cloud-messaging/android/receive-messages
- https://firebase.google.com/docs/cloud-messaging/android-message-priority
- https://firebase.google.com/docs/cloud-messaging/manage-tokens
- https://firebase.google.com/docs/cloud-messaging/error-codes
- https://firebase.google.com/docs/reference/fcm/rest/v1/projects.messages
- https://firebase.google.com/docs/cloud-messaging/customize-messages/set-message-type
- https://developer.android.com/develop/ui/views/notifications/notification-permission

Ghi chú: tài liệu Firebase có mô tả FID và AndroidConfigV2 song song với cơ chế cũ. Hotfix ưu tiên data-only path tương thích với cơ chế registration token nếu SDK hỗ trợ, giữ account-aware tray handler. Agent phải xác minh SDK thực tế thay vì giả định API tồn tại.

## 9. Chốt nghiệm thu

Hotfix kết thúc khi Human xác nhận tất cả gate P0 đạt, E2E trên thiết bị thật có bằng chứng, không có blocker bảo mật/regression nghiêm trọng, rollback đã kiểm tra. Nếu chưa đạt, giữ flag disabled và ghi các test NOT RUN/FAIL cùng lý do. Phân công Hoàng và các mốc thời gian là đề xuất, cần nhóm thống nhất. Kế hoạch này không thực hiện thay đổi source code, tạo Firebase Project hoặc deploy.


Prompt khởi động dành cho Agent
Chỉ cần gửi từng prompt dưới đây sau khi đưa file kế hoạch vào repository.
Agent A — Backend
Đọc toàn bộ file docs/development/FCM-HOTFIX-PLAN.md và các tài liệu hướng dẫn trong repository.

Đảm nhận nhóm công việc A01 và A02. Tạo branch hotfix/fcm-budget-backend từ develop.

Kiểm tra hiện trạng mã nguồn, sau đó triển khai đầy đủ Device Registry, Database Migration, FCM Gateway, Push Outbox Worker và tích hợp vào Notification Producer hiện tại.

Tuân thủ API Contract, yêu cầu bảo mật và tiêu chí nghiệm thu trong kế hoạch. Tận dụng các thành phần hiện có, không thay đổi nghiệp vụ ngân sách, email hay authentication ngoài phạm vi cần thiết.

Chủ động viết và chạy test, sửa lỗi phát hiện được. Báo cáo những công việc cần con người thực hiện, các blocker và kết quả kiểm thử thực tế.

Không sửa mã nguồn Android, không tự ý merge hoặc deploy.




Agent B — Android
Đọc toàn bộ file docs/development/FCM-HOTFIX-PLAN.md và các tài liệu hướng dẫn trong repository.

Đảm nhận nhóm công việc B01 và B02. Tạo branch hotfix/fcm-budget-android từ develop.

Triển khai Firebase Messaging SDK, đăng ký thiết bị với backend, quản lý vòng đời FCM token, nhận data-only message, kiểm tra phiên đăng nhập, chống thông báo trùng lặp và điều hướng khi người dùng nhấn vào thông báo.

Tái sử dụng NotificationTraySync, SystemNotificationHelper, NotificationTargetNavigator và các component hiện có.

Đảm bảo không ảnh hưởng mock flavor, Daily Reminder, Email Notification và Notification Inbox.

Nếu backend chưa hoàn thành, sử dụng mock response dựa trên API Contract đã thống nhất.

Chủ động viết test, kiểm tra build và báo cáo những bước cấu hình Firebase cần con người thực hiện.

Không sửa backend, không redesign các màn hình ngoài phạm vi hotfix.




Agent C — QA và Security
Đóng vai trò Senior QA Engineer và Security Reviewer độc lập.

Đọc file docs/development/FCM-HOTFIX-PLAN.md, kiểm tra các thay đổi trên hai branch hotfix backend và Android.

Tập trung kiểm tra:
- Rò rỉ thông báo giữa các tài khoản.
- Token refresh, logout và session revocation.
- Thông báo trùng lặp.
- Xử lý đồng thời của Push Outbox Worker.
- Retry, expiry và cảnh báo ngân sách không còn hợp lệ.
- Firebase credentials và feature flags.
- Android background lifecycle.
- Regression của các chức năng hiện có.
Thực hiện các bài kiểm thử khả dụng trên môi trường cô lập. Phân loại lỗi theo P0, P1, P2, chỉ rõ file, dòng code, nguyên nhân và hướng sửa.

Đánh giá từng tiêu chí nghiệm thu theo PASS, FAIL hoặc NOT RUN.

Không tự ý chỉnh sửa branch của các agent khác. Không đề xuất bật FCM nếu còn lỗi nghiêm trọng về bảo mật hoặc nghiệp vụ.
