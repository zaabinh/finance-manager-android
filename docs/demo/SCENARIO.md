# Kịch bản thao tác Android / Admin

## Chuẩn bị

1. Nạp SQL, chạy verifier trước mọi thao tác live; đối chiếu [EXPECTED_RESULTS.md](EXPECTED_RESULTS.md).
2. Đăng nhập main `demouser123` / `Demo@123`. Nếu app còn phiên cũ, đăng xuất rồi đăng nhập lại.
3. Kiểm tra đúng môi trường. Điện thoại dùng APK staging hiện tại sẽ vào API staging của dự án, không tự trỏ đến local SQL database.
4. Để Android dev emulator vào stack local/server reviewer, dùng port8080 theo [REPRODUCIBILITY_SERVER.md](REPRODUCIBILITY_SERVER.md). Không mặc định rằng adb reverse đổi được BASE_URL.
5. Nếu đang trước 29/12 (local hoặc staging), nói rõ dataset đã nạp trước đến29/12; quay Report/Story tháng11 để thể hiện tháng hoàn chỉnh. Report tháng12 vẫn có cutoff thời gian thực.
6. Chờ producer xử lý baseline trước khi thử cảnh báo. FCM/Resend/AI cần cấu hình runtime riêng; stack reviewer mặc định không có các credential đó.

## Android

- Home: phân biệt tổng tài sản 9.750.000, khả dụng 5.350.000, savings 4.400.000.
- Ví: mở cả 4 ví; chuyển một khoản từ Ngân hàng sang Tiền mặt. Hai số dư thay đổi ngược chiều, tài sản và thu/chi không đổi.
- Danh mục: đúng 6 chi + 3 thu, Hóa đơn định kì có điện/nước/internet; tiền thuê phòng ở Nhà ở.
- Giao dịch: chuyển tháng 11/12, lọc ví/danh mục/loại, tìm note/payee, mở chi tiết; thể hiện ngày nào cũng có chi.
- Ngân sách: SAFE/WARNING/EXCEEDED; dùng Đi lại theo bước 10.000 rồi 50.000 trong expected results để kiểm tra cảnh báo mới.
- Inbox và tray: phải phân biệt dữ liệu có trong Inbox, provider chấp nhận gửi và thiết bị thật đã hiện thông báo. Bấm notification phải mở đúng nội dung.
- Report: tổng tháng, tỷ trọng danh mục, tuần cao nhất, dòng tiền, ngân sách. Story tháng 11 từ Report tháng12.
- CRUD: dùng `demo_student_2026_crud`. Tạo/sửa/void giao dịch hoặc tạo/archive ví/danh mục tạm; tránh sửa baseline main trước các cảnh đối chiếu số liệu.
- Onboarding: dùng `demo_student_2026_fresh`. Sau khi hoàn tất, verifier baseline báo khác là hợp lý.
- AI: bạn tự thao tác giọng nói/OCR/chat trên điện thoại bằng dữ liệu của bạn. Kiểm tra draft trước xác nhận; hủy một draft để chứng minh ledger không đổi. Bộ script không cung cấp ảnh, câu lệnh fixture hoặc replay giao dịch AI.

## Web Admin

Đăng nhập admin riêng. Trên reviewer local có `admin_local.sql`; staging dùng admin hiện có. Không promote main/fresh/CRUD thành admin.

- Dashboard tập trung thống kê từ DB, đọc đúng filter/thời gian, phân biệt USER/ADMIN và trạng thái.
- Tìm main theo username, mở user detail. Có USER ACTIVE/LOCKED/DISABLED để kiểm chứng filter.
- CRUD default categories bằng đối tượng tạm, không thay default đang dùng chung.
- Gửi SYSTEM target SPECIFIC tới main bằng ID trong `expected.json`; không gửi ALL trên shared staging.
- AI usage ban đầu không được bịa. Chỉ sau request AI thật mới kỳ vọng thay đổi thống kê.

## Điểm dễ bỏ quên

Đổi tài khoản/logout không để dữ liệu cũ còn hiển thị; lỗi API không làm lưu trùng; transfer không là chi tiêu; ngân sách không dùng tiền SAVINGS; từ chối permission vẫn đọc được Inbox; email cần địa chỉ thật do nhóm kiểm soát, vì `@example.com` của SQL không nhận thư.

Nhóm tự viết lời nói, thu giọng tự nhiên và làm subtitles theo rubric; dùng checklist thao tác làm tài liệu chuẩn bị.
