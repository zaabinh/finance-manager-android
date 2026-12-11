# Checklist bàn giao 6 video

Nhóm tự quay và tự thuyết minh bằng giọng người thật, tự làm subtitles theo rubric. Checklist này mô tả thao tác/kết quả, không cung cấp giọng đọc, phụ đề hay video do AI tạo.

Cấu trúc gợi ý:

~~~text
Video/
  Introduction/01-introduction.mp4
  Front-end/02-web-admin.mp4
  Front-end/03-android.mp4
  Back-end/04-deployment.mp4
  Back-end/05-api-validation.mp4
  Reproducibility/06-reproduce-server.mp4
~~~

Đặt subtitle track hoặc bản burn-in phù hợp tiêu chí môn học; có thể kèm .srt do nhóm tự làm. Giữ video có tiếng nói tự nhiên, phụ đề khớp lời và màn hình đủ đọc.

| Video | Cảnh bắt buộc | Điều reviewer cần thấy |
|---|---|---|
| Introduction | Bài toán quản lý tài chính sinh viên, nhóm người dùng, Android/Admin, sơ đồ backend/AI/DB, phạm vi demo | Hiểu dự án giải quyết gì; phân biệt chức năng có thật với định hướng |
| Web Admin | Dashboard thống kê là chính; filter/thời gian, user detail, AI usage từ request thật; CRUD ngắn với đối tượng tạm; SYSTEM SPECIFIC | Số liệu từ backend; USER không có quyền admin; không broadcast shared staging |
| Android | Login, onboarding account riêng, Home/4 ví, thu/chi/chuyển, categories, ngân sách, Inbox/tray, report/Story, AI tự thao tác trên phone | Một luồng đầy đủ; kiểm tra số dư và confirmation; không nhầm forecast local với report snapshot |
| Deployment | SHA, config đã che secrets, build/pull, services/network, migrations, health, truy cập VPS, restart/persistence và rollback | Backend thực sự trên cloud/VPS; không chỉ quay localhost |
| API validation | Positive/negative auth, validation, ownership/RBAC, idempotency, insufficient balance, CRUD/void | Status/errorCode và DB/balance thay đổi đúng; không lưu trùng |
| Reproducibility | Checkout SHA trên server riêng, cài prerequisite, chạy bootstrap_demo.py, tests, health, login, restart | Một lệnh tự build, tạo database/schema và nạp dữ liệu chốt29/12; reviewer không cần account hạ tầng của nhóm |

## Hai tài liệu thao tác chính

- [BACKEND_VIDEO_GUIDE.md](BACKEND_VIDEO_GUIDE.md): quay Deployment và API validation; có cách backup/nạp SQL staging.
- [REPRODUCIBILITY_SERVER.md](REPRODUCIBILITY_SERVER.md): từng bước dựng lại trên server reviewer.

## Chia cảnh để tránh làm hỏng baseline

Trước live recording: chạy verify và đối chiếu expected results. Quay các cảnh read-only/report trước; CRUD dùng account riêng; onboarding dùng fresh; AI/notification live để sau các cảnh tổng tiền. Sau khi tương tác, không ép SQL ghi đè để làm totals quay về.

## Trước khi xuất video

- Ghi SHA, ngày, môi trường và URL thật đã dùng. Xác nhận endpoint APK đúng DB đã seed.
- Che password, access/refresh token, SSH private key, API key và credential JSON.
- Cảnh lỗi là lỗi test có chủ đích, dữ liệu fixture rõ ràng.
- Report/Story chọn đúng tháng. Tháng12 trước ngày29 có cutoff thật khác forecast.
- Có bằng chứng nhận FCM/email thật nếu nói đã nhận; chưa có thì ghi đúng phạm vi kiểm thử.
- Không bịa AI usage, không gọi mock response là provider thật.
- Kiểm tra âm lượng, phụ đề, độ đọc chữ, nhịp chuyển cảnh và đường dẫn file bàn giao.
