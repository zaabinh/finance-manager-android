# Chiến lược deploy AI lên staging (INF-02)

Tài liệu này là kế hoạch. Nó chưa phải bằng chứng là server đã được cấu hình. Đọc kèm [CD_STAGING.md](CD_STAGING.md)
(CD hiện có cho backend) và [ARCHITECTURE.md](../ai/ARCHITECTURE.md).

## 1. Mục tiêu và nguyên tắc

- Staging chạy thêm `ai-service` cạnh backend trong `/srv/dong/compose.yaml`. Android chỉ gọi backend qua HTTPS.
- `ai-service` không có port ra host và không đi qua Caddy. Backend gọi nó tại `http://ai-service:8000` trong network nội bộ
  của Compose, kèm header `X-Internal-Token`.
- AI lỗi không được làm hỏng Core Finance: backend phải khởi động và phục vụ giao dịch kể cả khi `ai-service` chết hay
  thiếu key. `AI_ENABLED=false` là công tắc tắt toàn bộ `/api/v1/ai/**` (trả 503 `AI_UNAVAILABLE`).
- Mỗi service có image riêng gắn SHA, deploy và rollback riêng. Không build trên server.

## 2. Thay đổi cần làm trong repo

| Việc | File | Ghi chú |
|---|---|---|
| CI mock cho ai-service | `.github/workflows/ai-service-ci.yml` (đã có) | PR chạm `ai-service/**`: `pip install .[dev]` rồi `pytest -q` với `LLM_PROVIDER=mock`. Không dùng key. |
| Build image ai-service | `deploy-staging.yml` | Thêm job build `ghcr.io/zaabinh/finance-manager-ai-service:<sha>` với label `org.opencontainers.image.revision`, giống backend. Thêm `ai-service/**` vào `paths`. |
| Deploy theo service | `deploy/staging/deploy.sh` + tests | Nhận `deploy.sh <backend\|ai-service> <sha>`; biến tag riêng `BACKEND_TAG` / `AI_SERVICE_TAG`; rollback chỉ service vừa đổi. Cập nhật `deploy/staging/tests`. |
| Thứ tự trong workflow | `deploy-staging.yml` | Deploy `ai-service` trước, rồi `backend`. Contract nội bộ là `/internal/v1/*`, nên ai-service mới phải chạy được với backend cũ. |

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
- `LLM_API_KEY`: key riêng cho staging, giới hạn quota trên Google AI Studio. Key không đi qua GitHub Actions vì CD chỉ đổi tag image.
- `LLM_TIMEOUT_SECONDS=15`: thấp hơn `read-timeout: 20s` của backend. Với 30s, backend bỏ cuộc trước mà ai-service vẫn gọi
  Gemini và vẫn tốn quota. Receipt có `receipt-read-timeout: 40s`; nếu ảnh hay bị timeout, tăng cả hai cùng lúc.

## 4. Thứ tự triển khai lần đầu

1. Merge `feature/ai-backend` vào `develop` qua PR (Backend CI + AI CI xanh, Bình review).
2. Admin thêm service và biến môi trường ở mục 3 với `LLM_PROVIDER=mock`, `AI_ENABLED=true`. Deploy.
3. Smoke với mock: `/actuator/health/readiness` UP; voice/receipt/chat trả draft hoặc answer mock; không JWT → 401;
   file không phải ảnh → 415; từ ngoài server không truy cập được cổng 8000.
4. Thử tắt AI: `docker compose stop ai-service`. Đăng nhập, xem ví, tạo giao dịch vẫn chạy; `/api/v1/ai/*` trả 503. Bật lại.
5. Đổi `LLM_PROVIDER=openai_compat` + key thật, recreate `ai-service`. Smoke lại bằng tài khoản test và ảnh hóa đơn đã ẩn thông tin.
6. Hoàng chạy 3 luồng trên Android bản staging. Ghi SHA của hai image, prompt version và model vào báo cáo.

## 5. Rollback

- Lỗi chất lượng AI: đặt `AI_ENABLED=false`, recreate backend. Core không bị ảnh hưởng.
- Image ai-service lỗi: `deploy.sh ai-service <sha-cũ>`. Backend không cần đổi.
- Backend lỗi: như CD hiện có. ai-service không đổi.
- AI không có migration DB, nên rollback image không đụng schema.

## 6. Dữ liệu và chi phí

- Gói miễn phí của Gemini API có thể dùng dữ liệu gửi lên để cải thiện sản phẩm. Staging chỉ dùng tài khoản test và ảnh
  đã ẩn thông tin cá nhân. Trước khi cho người dùng thật dùng, phải chuyển sang gói trả phí và đọc lại điều khoản lưu dữ liệu.
- Quota theo user nằm ở backend (Redis, rơi về in-memory khi Redis lỗi). Giới hạn tổng nằm ở quota của key.
- Log: không log transcript, tin nhắn, ảnh hay output của model. Kiểm tra `docker compose logs ai-service` sau smoke.

## 7. Chưa thuộc phạm vi

Production, zero-downtime, autoscaling và giám sát chi phí theo token đều để sau sprint.
