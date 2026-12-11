# Số liệu kỳ vọng — student-2026

Số liệu baseline đầy đủ đến 29/12/2026, sau 00:01 giờ Việt Nam; chưa có giao dịch bạn thao tác thêm.

| Tháng | Thu | Chi | Dòng tiền ròng | Giới hạn ngân sách |
|---|---:|---:|---:|---:|
| 11/2026 | 7.500.000 | 4.900.000 | 2.600.000 | 5.200.000 |
| 12/2026 đến 29/12 | 7.500.000 | 4.850.000 | 2.650.000 | 5.500.000 |

Opening ngày 01/11: Tiền mặt 300.000, Ngân hàng 1.200.000, Tiết kiệm 2.000.000, Khẩn cấp 1.000.000 = **4.500.000**.

| Ví | Loại | Số dư cuối baseline |
|---|---|---:|
| Tiền mặt | CASH | 2.687.000 |
| Ngân hàng | BANK | 2.663.000 |
| Tiết kiệm | SAVINGS | 3.000.000 |
| Khẩn cấp | SAVINGS | 1.400.000 |

Tổng tài sản **9.750.000 = 4.500.000 + 15.000.000 − 9.750.000**. Khả dụng **5.350.000**, tổng SAVINGS **4.400.000**. Không đồng nhất khả dụng, tài sản và dòng tiền ròng tháng.

Mỗi tháng chuyển Ngân hàng → Tiền mặt 2.800.000, → Tiết kiệm 500.000, → Khẩn cấp 200.000. Chuyển ví không phải thu nhập/chi phí và không đổi tổng tài sản.

| Danh mục | Chi T11 | Limit T11 | Chi T12 | Limit T12 | Trạng thái T12, threshold 90% |
|---|---:|---:|---:|---:|---|
| Ăn uống | 1.800.000 | 1.500.000 | 1.900.000 | 2.100.000 | WARNING |
| Mua sắm | 600.000 | 650.000 | 500.000 | 400.000 | EXCEEDED |
| Hóa đơn định kì | 300.000 | 400.000 | 300.000 | 350.000 | SAFE |
| Đi lại | 450.000 | 500.000 | 400.000 | 450.000 | SAFE, gần ngưỡng |
| Nhà ở | 1.500.000 | 1.600.000 | 1.500.000 | 1.800.000 | SAFE |
| Khác | 250.000 | 550.000 | 250.000 | 400.000 | SAFE |

Các khoản Hóa đơn định kì chỉ là giao dịch có ngày/nội dung định kỳ trong dataset; không phải chức năng tự động thu tiền hoặc lập lịch hóa đơn mới.

Main có **165 giao dịch**: 151 EXPENSE + 6 INCOME + 8 TRANSFER. Mỗi ngày có ít nhất một EXPENSE, từ 01/11 đến 29/12. Bộ 13 USER có 209 giao dịch, 217 entries, 15 ví, 117 danh mục, 2 monthly budgets và 12 category budgets. Tài khoản fresh có 0 ví/giao dịch và onboarding=false; không tính ADMIN local vào 13 USER.

Story: chọn Report **12/2026**, Story mở **11/2026**. Ăn uống là khoản chi lớn nhất, vượt limit 300.000; tuần 2 ngày 8–14 có tỷ trọng >=40%, đủ dữ liệu để kiểm tra chương MOMENT. Không có dữ liệu tháng 10, nên so sánh tháng 11 với tháng 10 có thể không có mẫu nền.

Cảnh báo live không cần AI: sau khi producer đã baseline và thiết bị đăng ký, thêm chi **Đi lại 10.000** → spent 410.000, WARNING; đợi Inbox rồi thêm **50.000** → spent 460.000, EXCEEDED. Chọn đúng danh mục/ví trên điện thoại, xác nhận từng khoản. Khi thêm khoản khác, tự tính lại số tiền cần qua ngưỡng.

Seed tạo dữ liệu và các finance events thật; baseline reset khiến producer không phát lại cảnh báo lịch sử. Không seed notification/outbox, trạng thái SENT, device token, refresh session hay AI usage. Đăng nhập, đăng ký thiết bị, consent và provider là bước runtime.

Local trước 29/12: kiểm chứng Report theo `snapshotAt` thật. Report tháng 12 chưa nhất thiết bằng 4.850.000; không lấy tổng forecast để nói Report sai.
