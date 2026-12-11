# Dữ liệu demo đã nạp trên staging — 10/12/2026

Theo lựa chọn của Bình: **chỉ nạp đến 10/12/2026**, không nạp giao dịch tương lai. Bộ SQL mặc định trong Git vẫn dành cho local đến29/12.

## Kết quả

- Database: finance_manager_staging, schema FlywayV1–V18.
- Nạp thêm13 USER synthetic,160 transactions và167 entries.
- Main: `demo_student_2026_main`,116 giao dịch, chi mỗi ngày01/11–10/12 (40 ngày).
- Tài khoản onboarding: `demo_student_2026_fresh`; CRUD: `demo_student_2026_crud`.
- Trước:4 users/19 transactions. Sau:17 users/179 transactions.
- Tất cả wallets,transactions,entries của4 user cũ được đối chiếu digest trước/sau: giữ nguyên.
- Không tạo ADMIN staging; dùng ADMIN đã có. Không nạp AI usage hoặc notification delivery giả.

| Kỳ | Thu | Chi |
|---|---:|---:|
| Tháng11/2026 | 7.500.000 | 4.900.000 |
| Tháng12 đến10/12 | 7.000.000 | 2.744.000 |

| Ví main | Số dư |
|---|---:|
| Tiền mặt | 2.763.000 |
| Ngân hàng | 4.193.000 |
| Tiết kiệm | 3.000.000 |
| Khẩn cấp | 1.400.000 |

Tài sản: **11.356.000**. Khả dụng: **6.956.000**. Thưởng tháng12 ngày25 chưa được nạp.

**Ngân sách tháng12 hiện đều SAFE**: giữ hạn mức cả tháng và chỉ tính giao dịch đã nạp đến10/12. Các trạng thái WARNING/EXCEEDED của bản forecast29/12 không được coi là kết quả staging hôm nay. Tháng11 vẫn có ngân sách Ăn uống vượt hạn mức. Muốn quay cảnh báo live trên staging cần tính lại ngưỡng theo số chi hiện tại, không dùng cứng bước10.000/50.000 của forecast.

## Kiểm chứng thực tế

- pg_dump custom-format được tạo trước khi nạp; pg_restore --list đọc thành công.
- SQL chạy thử trong transaction rồi ROLLBACK: PASS, dữ liệu cũ nguyên vẹn.
- Nạp chính thức COMMIT, chạy verify_demo.sql: PASS.
- HTTPS login main/fresh/CRUD: PASS; đã logout các session kiểm thử.
- Dashboard,4 ví,ngân sách và Report11/12: khớp expected cutoff.
- Không có giao dịch tương lai hoặc finance event tồn đọng của bộ demo.
- Inbox main không bị phát lại cảnh báo lịch sử.
- Dịch vụ không bị restart/redeploy; image staging vẫn ở `11c18c119423e0c5546f411919f6d0b21506fd3f`.
- Chưa xác nhận UI điện thoại,FCM,email hoặc provider AI trong lần nạp này.

Cloudflare từ chối User-Agent mặc định của urllib khi kiểm tra login; client kiểm chứng dùng User-Agent nhận diện dong-staging-verification/1.0, giữ nguyên xác minh TLS. Không thay cấu hình Cloudflare.

## Backup và thông tin riêng

Backup trên VPS:

~~~text
/srv/dong/backups/demo-student-20261210-c7a39383e4/before.dump
~~~

SHA256: `def4aaf6665c8500d0de562d8072d6f0aca9cd474c6a3645b4e7b01e0e712fda`.

SQL cutoff và expected.json đã dùng cũng nằm trong thư mục backup đó. Thư mục root-only, không đặt trong web root. Restore toàn DB sẽ ghi đè dữ liệu phát sinh sau backup, nên không chạy restore tùy tiện.

Mật khẩu được sinh mới cho nhóm demo, không dùng lại mật khẩu SSH. File credential riêng chỉ nằm trên máy người vận hành:

~~~text
.demo-state/staging-2026-12-10/credentials.json
~~~

File được Git-ignore và giới hạn Windows ACL cho tài khoản hiện tại; không gửi lên Git/chat/video. Manifest kiểm chứng không chứa password ở operation.json cùng thư mục.

## Xuất lại đúng bản cutoff

Từ Git root:

~~~powershell
python scripts/demo/export_demo_sql.py --as-of 2026-12-10 --output .demo-state/staging-2026-12-10
~~~

`--as-of` chỉ bỏ các postings sau ngày chốt; không dồn số tiền tương lai vào các ngày đã qua. Mặc định vẫn là29/12 và không thay file SQL đang chạy trên server.

**Không dùng SQL29/12 để ghi đè bộ staging10/12 cùng namespace.** Chạy lại bản10/12 chỉ no-op khi baseline nguyên vẹn; khi đã thao tác điện thoại thì seed sẽ từ chối sửa. Muốn bổ sung giai đoạn sau hoặc đổi fixture phải có kế hoạch riêng; không dùng reset local trên staging.
