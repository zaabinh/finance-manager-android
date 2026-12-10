# Firebase push (FCM) cho staging - cảnh báo ngân sách

Phạm vi: `BUDGET_WARNING`, `BUDGET_EXCEEDED` và admin `SYSTEM` (từ migration V18). Nhắc nhở hằng ngày vẫn là thông báo cục bộ trên máy. Không có secret nào được commit vào Git; backend dùng Firebase HTTP v1 với service account, Android dùng cấu hình build, **không** dùng `google-services.json`.

## a) Tạo Firebase project staging (người phụ trách làm)

1. Vào Firebase console, tạo project riêng cho staging, gói Spark (miễn phí; FCM không tính phí).
2. Thêm ứng dụng Android với package `com.example.fintrack.staging` (kiểm tra lại `applicationId` của flavor staging trong Gradle).
3. Bật Firebase Cloud Messaging API (v1) trong Google Cloud console của project.
4. Tạo service account chỉ để gửi tin nhắn: role `roles/firebasecloudmessaging.admin` (hoặc role hẹp hơn nếu có, chỉ cần quyền `cloudmessaging.messages.create`). Không dùng role Owner/Editor.
5. Tạo key JSON cho service account và tải về; chỉ đặt key trên server, không gửi qua chat, không commit, không đưa vào APK.
6. Từ Project settings > General > ứng dụng Android, ghi lại: Project ID, Project number (sender ID), App ID (`mobilesdk_app_id`), Web API key.

## b) Server

Migration V17 dành cho AI usage events (PR #45); SYSTEM dùng `V18__system_notification_push.sql` (PR #46). Merge PR #45 trước PR #46 và triển khai đủ cả hai migration để giữ đúng thứ tự Flyway.

```bash
install -d -o root -g 10001 -m 750 /srv/dong/firebase-secrets
install -o root -g 10001 -m 640 service-account.json /srv/dong/firebase-secrets/service-account.json
```

Compose đã mount thư mục này chỉ đọc vào `/run/finance-firebase` (xem `VULTR_STAGING_GUIDE.md`). Biến môi trường `.env`:

```dotenv
NOTIFICATION_PUSH_ENABLED=false          # giữ false trước, bật sau khi kiểm tra
NOTIFICATION_FCM_PROJECT_ID=<project-id>
NOTIFICATION_PUSH_DELAY_MS=2000          # staging 2000-5000
GOOGLE_APPLICATION_CREDENTIALS=/run/finance-firebase/service-account.json
NOTIFICATION_PRODUCERS_ENABLED=true      # bắt buộc cho E2E
# Tùy chọn để giảm độ trễ producer: APP_NOTIFICATIONS_POLL_DELAY_MS=5000 (đã truyền qua compose, mặc định 60000)
```

Triển khai backend (Flyway chạy V16 sau V15 admin) khi cờ push còn `false`; kiểm tra health, API Inbox/email hiện có và không lộ credential trong log. Backend vẫn khởi động bình thường khi push tắt và thiếu key.

## c) Cấu hình build Android (không có google-services.json)

Thêm vào `android/local.properties` (đã gitignore) hoặc truyền bằng `-P` cho Gradle:

```properties
firebase.staging.enabled=true
firebase.staging.applicationId=<mobilesdk_app_id>
firebase.staging.apiKey=<web api key>
firebase.staging.senderId=<project number>
firebase.staging.projectId=<project id>
```

Build: `cd android && ./gradlew assembleStagingDebug` (Windows: `gradlew.bat assembleStagingDebug`). Cài APK lên thiết bị có Google Play Services và cấp quyền thông báo.

## d) Bật và kiểm thử E2E

1. Đăng nhập tài khoản test trên APK staging; app tự đăng ký thiết bị (PUT `/api/v1/notifications/devices/{installationId}`). Kiểm tra bảng `notification_devices` có 1 dòng enabled (không in token).
2. Đặt `NOTIFICATION_PUSH_ENABLED=true`, recreate backend (`docker compose up -d --force-recreate backend`).
3. Tạo ngân sách an toàn, đưa app vào nền (hoặc vuốt khỏi Recent Apps), từ client khác tạo giao dịch chi tiêu vượt ngưỡng cảnh báo rồi vượt hạn mức.
4. Kiểm tra: dòng Inbox mới; `notification_push_outbox.state='SENT'`; thông báo hiện ở tray với nội dung chung; chạm vào mở đúng chi tiết ngân sách sau xác thực; không lặp warning khi chi tiếp cùng ngưỡng.
5. Kịch bản bổ sung: tắt master/type preference, đọc/xóa thông báo trước khi gửi (phải CANCELLED), warning bị exceeded thay thế (CANCELLED/STALE), đăng xuất tài khoản A rồi đăng nhập B (A không hiển thị cho B), nhiều thiết bị, token xoay (UNREGISTERED token cũ không vô hiệu token mới), force stop/offline (không cam kết realtime).
6. Ghi timestamp (đã bỏ thông tin nhạy cảm): commit giao dịch, `notifications.created_at`, claim/`sent_at` của outbox, thời điểm hiện tray. Mục tiêu p95 <= 15 giây trên thiết bị online, không phải SLA. Theo dõi gauge `fintrack.notification.push.backlog` và `...oldest.pending.seconds`.

### Kiểm tra thêm SYSTEM

Kiểm tra SYSTEM: triển khai backend để Flyway áp dụng V18 và cài APK có receiver SYSTEM; bật thông báo tổng và “Thông báo khác” cho tài khoản test, đăng nhập để đăng ký thiết bị. Từ webadmin gửi SYSTEM tới tài khoản đó khi app ở nền: Inbox phải có nội dung admin, outbox chuyển SENT và tray hiện “Thông báo từ Đồng” với nội dung chung. Chạm để mở Inbox sau xác thực. Kiểm tra không gửi trùng khi đồng bộ Inbox; tắt một trong hai cài đặt, đọc/xóa thông báo trước khi worker chạy, đăng xuất hoặc đổi tài khoản phải chặn push cũ. Không phát lại SYSTEM được tạo trước migration V18 hoặc trước khi đăng ký thiết bị. Không cần bật finance producers hoặc cấu hình email để gửi SYSTEM.

## e) Rollback

Đặt `NOTIFICATION_PUSH_ENABLED=false` rồi recreate backend. Inbox, email và nhắc nhở cục bộ không bị ảnh hưởng. Các dòng outbox còn chờ hết hạn trong 1 giờ (không bị phát lại mù khi bật lại: worker kiểm tra lại binding/freshness/expiry). Không có down migration; V16/V18 và dữ liệu được giữ nguyên. Nếu một database local dùng riêng cho thử nghiệm đã áp dụng bản V15 FCM chưa phát hành trước đó, chạy lại trên database thử nghiệm mới. Không dùng `flyway repair` để bỏ qua checksum và không reset database staging/production.
