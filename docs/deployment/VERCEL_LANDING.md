# Deploy trang giới thiệu lên Vercel

Trang giới thiệu (landing) và tài liệu kiến trúc là HTML tĩnh trong `docs/architecture/`, không cần build. Hướng dẫn này đưa trang lên Vercel và gắn tên miền `dongfinance-introduction.zaabinh.id.vn`.

| Mục | Giá trị |
|---|---|
| Thư mục trang | `docs/architecture/` |
| Trang chủ | `index.html` (landing, hai tab Giao diện và Kiến trúc) |
| Tài liệu chi tiết | `overview.html` và `features/*.html` |
| Nhánh production | `develop` (nhánh mặc định của repo) |
| Tên miền | `dongfinance-introduction.zaabinh.id.vn`, DNS ở Cloudflare |

## 1. Tạo project trên Vercel

1. Đăng nhập [vercel.com](https://vercel.com) bằng GitHub, chọn **Add New → Project**.
2. Chọn repo `zaabinh/finance-manager-android` → **Import**. Nếu không thấy repo, bấm **Adjust GitHub App Permissions** và cấp quyền cho repo này.
3. Ở màn cấu hình:
   - **Project Name**: `dongfinance-introduction` (tùy ý, chỉ ảnh hưởng URL `*.vercel.app`).
   - **Root Directory**: bấm **Edit**, chọn `docs/architecture`.
   - **Framework Preset**: `Other`.
   - **Build and Output Settings**: để trống Build Command và Install Command. Nếu Vercel bắt buộc Output Directory, điền `.`.
   - Không cần Environment Variables.
4. Bấm **Deploy**. Sau khoảng một phút Vercel cho một URL dạng `https://dongfinance-introduction.vercel.app`.
5. Mở URL đó và kiểm:
   - `/` là landing, có ảnh điện thoại và font tiếng Việt hiển thị đúng.
   - `/#kien-truc` mở thẳng tab Kiến trúc; chọn "Nhập bằng AI" thì sơ đồ sáng từng bước.
   - `/overview.html` và một trang tính năng, ví dụ `/features/ai.html`, vẽ được sơ đồ.

`vercel.json` trong thư mục trang đặt cache dài cho font và Mermaid, và hai header bảo mật cơ bản. `.vercelignore` loại ảnh chụp gốc `.jpg` khi deploy bằng Vercel CLI từ máy, vì ảnh gốc chưa làm mờ thông tin trên hóa đơn.

## 2. Gắn tên miền `dongfinance-introduction.zaabinh.id.vn`

### Trên Vercel

1. Vào project → **Settings → Domains** → **Add Domain**.
2. Nhập `dongfinance-introduction.zaabinh.id.vn` → **Add**. Chọn gắn vào môi trường **Production**.
3. Vercel báo **Invalid Configuration** kèm bản ghi DNS cần tạo, thường là:

   | Type | Name | Value |
   |---|---|---|
   | CNAME | `dongfinance-introduction` | giá trị Vercel hiển thị, dạng `xxxxxxxx.vercel-dns-017.com` hoặc `cname.vercel-dns.com` |

   Chép đúng giá trị Vercel đưa, không tự gõ theo ví dụ trên.

### Trên Cloudflare

1. Vào [dash.cloudflare.com](https://dash.cloudflare.com) → zone `zaabinh.id.vn` → **DNS → Records** → **Add record**.
2. Điền:
   - **Type**: `CNAME`
   - **Name**: `dongfinance-introduction`
   - **Target**: giá trị CNAME lấy từ Vercel
   - **Proxy status**: tắt, để **DNS only** (đám mây xám)
   - **TTL**: Auto
3. **Save**.

Để **DNS only** vì Vercel tự cấp chứng chỉ HTTPS và có CDN riêng. Bật proxy (đám mây cam) khiến Vercel khó xác minh tên miền, có thể kẹt ở bước cấp chứng chỉ và tạo thêm một lớp cache chồng lên Vercel. Các bản ghi API staging hiện có giữ nguyên, không ảnh hưởng.

Nếu Vercel yêu cầu thêm bản ghi **TXT** `_vercel` (xảy ra khi tên miền từng gắn với tài khoản Vercel khác), thêm đúng Name và Value Vercel đưa, cũng ở chế độ DNS only.

### Xác nhận

1. Quay lại **Settings → Domains** trên Vercel, bấm **Refresh**. Trạng thái chuyển sang **Valid Configuration**, sau đó chứng chỉ HTTPS được cấp trong vài phút.
2. Kiểm từ máy:

   ```bash
   nslookup dongfinance-introduction.zaabinh.id.vn
   curl -I https://dongfinance-introduction.zaabinh.id.vn
   ```

   `nslookup` trả về tên `*.vercel-dns*.com` hoặc IP của Vercel; `curl` trả `HTTP/2 200` và header `server: Vercel`.

## 3. Cập nhật trang

- Mỗi lần merge vào `develop`, Vercel tự deploy bản mới lên production. Mỗi pull request có một URL preview riêng để xem trước.
- Không muốn deploy khi chỉ code app thay đổi: **Settings → Git → Ignored Build Step**, chọn **Custom** và điền:

  ```bash
  git diff --quiet HEAD^ HEAD -- .
  ```

  Lệnh chạy trong Root Directory, nên chỉ build khi `docs/architecture/` thay đổi.
- Thêm ảnh màn hình mới: xuất `.webp` khoảng 600 px chiều ngang, đặt vào `assets/screens/` đúng tên mà trang đang chờ (ví dụ `auth-login.webp`), sửa `data-src` tương ứng rồi commit. Ảnh chưa commit sẽ không lên Vercel.

## 4. Lỗi thường gặp

| Hiện tượng | Nguyên nhân thường gặp | Cách xử lý |
|---|---|---|
| `/` trả 404 | Root Directory chưa phải `docs/architecture` | Settings → Build and Deployment → Root Directory, sửa rồi Redeploy |
| Domain kẹt ở Invalid Configuration | CNAME sai giá trị hoặc đang bật proxy cam | So lại Target với Vercel, chuyển sang DNS only |
| HTTPS báo lỗi chứng chỉ lâu | Proxy cam, hoặc zone có bản ghi CAA không cho phép `letsencrypt.org` | Tắt proxy; nếu có CAA thì thêm CAA cho `letsencrypt.org` |
| Thiếu ảnh hoặc font | File chưa commit, hoặc bị `.vercelignore` loại | `git status`, commit file `.webp`/`.woff2` còn thiếu |
| Trang tài liệu không có sơ đồ | `assets/vendor/mermaid.min.js` thiếu | Kiểm file đã commit và tải được tại `/assets/vendor/mermaid.min.js` |
