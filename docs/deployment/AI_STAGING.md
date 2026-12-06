# Deploy AI lên staging (INF-02)

> Hướng dẫn thao tác thống nhất: [VULTR_STAGING_GUIDE.md](VULTR_STAGING_GUIDE.md).
> Bootstrap cả hai service ở bước 6–8; cấu hình model thật và nghiệm thu AI ở bước 13.

Workflow/script trong repo đã hỗ trợ backend và ai-service. Điều này chưa phải bằng chứng server đã được cấu hình,
script mới đã được admin cài hoặc deployment đã chạy. Đọc kèm [CD_STAGING.md](CD_STAGING.md) và [ARCHITECTURE.md](../ai/ARCHITECTURE.md).

## 1. Mục tiêu và nguyên tắc

- Staging chạy thêm `ai-service` cạnh backend trong `/srv/dong/compose.yaml`. Android chỉ gọi backend qua HTTPS.
- `ai-service` không có port ra host và không đi qua Caddy. Backend gọi nó tại `http://ai-service:8000` trong network nội bộ
  của Compose, kèm header `X-Internal-Token`.
- AI lỗi không được làm hỏng Core Finance: backend phải khởi động và phục vụ giao dịch kể cả khi `ai-service` chết hay
  thiếu key. `AI_ENABLED=false` là công tắc tắt toàn bộ `/api/v1/ai/**` (trả 503 `AI_UNAVAILABLE`).
- Mỗi service có image riêng gắn SHA, deploy và rollback riêng. CD build trên GitHub; bootstrap lần đầu có thể build tuần tự trên server theo hướng dẫn thống nhất.

## 2. Khả năng đã có trong repo

| Việc | File | Ghi chú |
|---|---|---|
| CI mock cho ai-service | `.github/workflows/ai-service-ci.yml` (đã có) | PR chạm `ai-service/**`: `pip install .[dev]` rồi `pytest -q` với `LLM_PROVIDER=mock`. Không dùng key. |
| Build cả hai image | `deploy-staging.yml` | Matrix backend/ai-service, cùng full SHA và label `org.opencontainers.image.revision`; trigger có `ai-service/**`. Test merged commit bao gồm pytest mock và dataset check. |
| Deploy theo service | `deploy/staging/deploy.sh` + tests | Nhận `deploy.sh <backend\|ai-service> <sha>`; tag riêng `BACKEND_TAG` / `AI_SERVICE_TAG`; rollback chỉ service vừa đổi. Một SHA vẫn deploy backend như trước. |
| Thứ tự trong workflow | `deploy-staging.yml` | Deploy `ai-service` trước và kiểm tra health, rồi `backend`. `/internal/v1/*` của AI mới phải tương thích backend cũ. Backend lỗi không tự rollback AI đã healthy. |

## 3. Thay đổi trên server (admin làm, ngoài Git)

Thêm vào `/srv/dong/compose.yaml`:

```yaml
  ai-service:
    image: finance-manager-ai-service:${AI_SERVICE_TAG:?}
    environment:
      LLM_PROVIDER: ${LLM_PROVIDER:-mock}
      LLM_API_KEY: ${LLM_API_KEY:-}
      LLM_BASE_URL: ${LLM_BASE_URL:-}
      LLM_MODEL: ${LLM_MODEL:-}
      LLM_TIMEOUT_SECONDS: ${LLM_TIMEOUT_SECONDS:-15}
      AI_INTERNAL_TOKEN: ${AI_INTERNAL_TOKEN:?}
    expose: ["8000"]
    restart: unless-stopped
```

Backend thêm `AI_ENABLED`, `AI_SERVICE_URL: http://ai-service:8000`, `AI_INTERNAL_TOKEN`. **Không** để backend
`depends_on: ai-service: condition: service_healthy`: nếu ai-service không lên thì backend cũng không lên, trái nguyên tắc ở mục 1.

Trong `/srv/dong/.env` (root, 0600):

- `AI_INTERNAL_TOKEN`: sinh trên server (`openssl rand -base64 48`), không chép từ máy dev, không đưa vào GitHub.
- `LLM_API_KEY`: key riêng cho staging, giới hạn quota ở provider đã chọn. Key không đi qua GitHub Actions vì CD chỉ đổi tag image.
- `LLM_TIMEOUT_SECONDS=15`: thấp hơn `read-timeout: 20s` của backend. Với 30s, backend bỏ cuộc trước mà ai-service vẫn gọi
  provider và vẫn tốn quota. Receipt có `receipt-read-timeout: 40s`; nếu ảnh hay bị timeout, tăng cả hai cùng lúc.

## 4. Thứ tự triển khai lần đầu

1. Merge `feature/ai-backend` vào `develop` qua PR (Backend CI + AI CI xanh, Bình review).
2. Admin bootstrap cả backend/AI và biến môi trường theo hướng dẫn thống nhất với `LLM_PROVIDER=mock`, `AI_ENABLED=true`.
   Cài script mới root-owned và cấp quyền GHCR cho cả hai packages trước khi bật CD.
3. Smoke với mock: `/actuator/health/readiness` UP; voice/receipt/chat trả draft hoặc answer mock; không JWT → 401;
   file không phải ảnh → 415; từ ngoài server không truy cập được cổng 8000.
4. Thử tắt AI: `docker compose stop ai-service`. Đăng nhập, xem ví, tạo giao dịch vẫn chạy; `/api/v1/ai/*` trả 503. Bật lại.
5. Đặt `LLM_PROVIDER=openai_compat`, `LLM_API_KEY`, `LLM_BASE_URL` và `LLM_MODEL` theo provider đã chọn;
   xem bước 13 của hướng dẫn thống nhất. Recreate `ai-service`, smoke lại bằng tài khoản test và ảnh hóa đơn đã ẩn thông tin.
6. Hoàng chạy 3 luồng trên Android bản staging. Ghi SHA của hai image, prompt version và model vào báo cáo.

## 5. Rollback

- Lỗi chất lượng AI: đặt `AI_ENABLED=false`, recreate backend. Core không bị ảnh hưởng.
- Image ai-service lỗi: `sudo /usr/local/sbin/dong-deploy-staging ai-service <sha-cũ>`. Backend không cần đổi.
- Backend lỗi: như CD hiện có. ai-service không đổi.
- AI không có migration DB, nên rollback image không đụng schema.

## 6. Dữ liệu và chi phí

- Gói miễn phí của Gemini API có thể dùng dữ liệu gửi lên để cải thiện sản phẩm. Staging chỉ dùng tài khoản test và ảnh
  đã ẩn thông tin cá nhân. Trước khi cho người dùng thật dùng, phải chuyển sang gói trả phí và đọc lại điều khoản lưu dữ liệu.
- Quota theo user nằm ở backend (Redis, rơi về in-memory khi Redis lỗi). Giới hạn tổng nằm ở quota của key.
- Log: không log transcript, tin nhắn, ảnh hay output của model. Kiểm tra `docker compose logs ai-service` sau smoke.

## 7. Chưa thuộc phạm vi

Production, zero-downtime, autoscaling và giám sát chi phí theo token đều để sau sprint.
