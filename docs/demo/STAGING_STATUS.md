# Dữ liệu demo staging — đủ đến29/12/2026

## Đăng nhập hiện tại — cập nhật 11/12/2026

Main: **`demouser123` / `Demo@123`**, áp dụng cả staging và local. Đã chuyển từ `demo_student_2026_main`, giữ nguyên ID/email,165 giao dịch,4 ví và toàn bộ dữ liệu tài chính. Tài khoản phụ/Admin giữ mật khẩu riêng. Refresh session cũ của main được thu hồi; đăng xuất rồi đăng nhập lại trên app.

Đã kiểm chứng login/logout qua HTTPS staging và backend local,4 ví, tài sản9.750.000/khả dụng5.350.000; tên đăng nhập cũ bị từ chối. SQL verify và chạy lại migration: PASS. Đối chiếu các dòng tài chính và tài khoản khác trước/sau: giữ nguyên.

Backup trước đổi đăng nhập: `/srv/dong/backups/demo-login-20261211-66f90fc8d8/before.dump`, SHA256 `6e5f774c5247115eb57a0ddfe6f8d45e50298ede9047c3b4c553017265023a28`. Manifest local/staging nằm trong `.demo-state/local-2026-12-11-login/operation.json` và `.demo-state/staging-2026-12-11-login/operation.json` (Git-ignore). File credential cũ đã cập nhật `accounts.main.username` và `main_password`; trường `password` vẫn dành cho các tài khoản phụ.

## Nạp bổ sung dữ liệu — 11/12/2026

Theo quyết định mới của Bình, đã dùng `extend_demo.sql` bổ sung bộ10/12 lên đủ **01/11–29/12/2026**, kể cả giao dịch tương lai. Không reset tài khoản, không đổi mật khẩu, không restart/redeploy dịch vụ.

- Thêm **49 transactions và50 entries**. Toàn DB: **17 users,231 transactions,241 entries** (trước lần bổ sung:17/182/191).
- Nhóm demo:13 USER,209 transactions,217 entries. Main `demouser123`: **165 giao dịch,59 ngày có chi tiêu**.
- Tất cả dòng hiện hữu của9 bảng dữ liệu seed được đối chiếu digest trước/sau: giữ nguyên. Bao gồm các giao dịch thực đã phát sinh ngoài nhóm demo từ lần nạp10/12.
- Tài sản main: **9.750.000**, khả dụng: **5.350.000**. Số dư Tiền mặt2.687.000, Ngân hàng2.663.000, Tiết kiệm3.000.000, Khẩn cấp1.400.000.
- Tháng11 thu7.500.000/chi4.900.000; tháng12 đến29/12 thu7.500.000/chi4.850.000 theo bộ dữ liệu đã nạp.
- Ngân sách tháng12 có đủ **SAFE/WARNING/EXCEEDED**; có thể dùng bước live Đi lại10.000 rồi50.000 sau khi quay các cảnh baseline.

SQL verify baseline và extension chạy lại không nhân dữ liệu: PASS. Finance event demo đã xử lý hết. Bước extension phát baseline event cho fixture mới để không phát lại cảnh báo lịch sử, không tạo Inbox/push/email delivery giả.

HTTPS login/logout main, fresh, CRUD: PASS. API Dashboard/4 ví/ngân sách khớp bộ29/12; Inbox main rỗng. Report11/12 khớp SQL tại `snapshotAt` thực. Lúc kiểm tra `2026-12-11T06:09:25Z`, Report12 trả thu7.000.000/chi2.812.000; còn47 giao dịch main có thời điểm ở tương lai. Chưa kiểm tra lại UI điện thoại/FCM/email/provider AI.

**Trước29/12, Report tháng12 vẫn cắt ở snapshotAt thực**, khác Dashboard/ví/ngân sách đang tính cả giao dịch POSTED tương lai. Dùng Report tháng11 để quay tháng hoàn chỉnh; không đổi clock hoặc sửa backend để ép số liệu khớp.

Backup mới trước khi bổ sung, đã kiểm tra `pg_restore --list`:

~~~text
/srv/dong/backups/demo-student-20261211-3a4a109fb8/before.dump
~~~

SHA256: `4a5bc24653ceb9ede4086a07464806bef3b0d6abd0ddb3d900a826eb54b90b02`.

Thư mục root-only đó giữ SQL extension/verifier, expected.json và verification.json. Manifest riêng trên máy vận hành: `.demo-state/staging-2026-12-11-dec29/operation.json`. Mật khẩu **giữ nguyên** trong file credential10/12 bên dưới; không đưa vào Git/chat/video.

Quy trình cho staging đã có bộ10/12 nằm trong [BACKEND_VIDEO_GUIDE.md](BACKEND_VIDEO_GUIDE.md). Server reviewer mới dùng [REPRODUCIBILITY_SERVER.md](REPRODUCIBILITY_SERVER.md): một lệnh `bootstrap_demo.py` tự tạo DB qua PostgreSQL, schema qua Flyway, rồi nạp SQL29/12 và ADMIN riêng. Không dùng extension để tạo mới một DB chưa có dữ liệu10/12.

## Lịch sử — lần nạp ban đầu10/12/2026

Phần dưới lưu kết quả của **bản10/12 trước khi bổ sung**; không phải số liệu staging hiện tại. Lúc đó chỉ nạp đến10/12, không nạp giao dịch tương lai.

## Kết quả

- Database: finance_manager_staging, schema FlywayV1–V18.
- Nạp thêm13 USER synthetic,160 transactions và167 entries.
- Main: `demouser123`,116 giao dịch, chi mỗi ngày01/11–10/12 (40 ngày).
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

Bản10/12 được giữ để audit, không chạy lại seed/verifier10/12 trên staging đã nâng lên29/12. Dùng extension theo quy trình cập nhật ở đầu trang; không dùng reset local trên staging.
