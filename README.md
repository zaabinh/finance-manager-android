# Đồng — AI-Assisted Personal Finance Manager

**Đồng tiền · Đồng bộ · Đồng hành**

Đồng is a native Android personal finance application that makes tracking money easier through natural-language voice entry, multimodal receipt understanding and a financial assistant grounded in the user's own records. It combines these AI-assisted interactions with a deterministic financial core, budget alerts and a monthly financial story.

[**Product introduction & interactive architecture**](https://dongfinance-introduction.zaabinh.id.vn/) · [API contract](docs/api/CONTRACT.md) · [AI API contract](docs/api/AI_CONTRACT.md) · [Deployment guide](docs/deployment/VULTR_STAGING_GUIDE.md)

Course project — NT118, University of Information Technology (UIT), VNU-HCM.

## Product experience

Rather than requiring users to fill in a form every time they spend money, Đồng supports four entry points into the same transaction workflow: manual entry, voice, receipt scanning and chat. AI reduces input friction; users remain in control of financial decisions and the final transaction.

| Feature | What it does |
| --- | --- |
| Home & wallets | Asset, available and savings balances; income/expense overview; wallet management and transfers |
| Transactions | Record income, expenses and transfers; browse, search and filter transaction history |
| AI voice entry | Turn spoken Vietnamese into a structured transaction draft |
| AI receipt scanning | Extract financial fields from a receipt image using a vision-language model (VLM) |
| Đồng Bot | Ask about balances, monthly income/expenses and budget status, or propose a transaction in natural language |
| Budgets & notifications | Monthly and category limits, threshold alerts and push delivery via Firebase Cloud Messaging (FCM) |
| Analytics & monthly story | Present monthly financial reports and spending highlights as a swipeable story |
| Authentication & onboarding | Registration, email verification, secure sessions, password management and initial setup |
| Web Admin | System-level dashboard, user administration, default categories and system notifications; no access to individual financial records |

See the [product introduction](https://dongfinance-introduction.zaabinh.id.vn/) for interface previews and interactive feature flows.

## AI module — from natural input to verified financial actions

The AI module is a separate Python/FastAPI service behind the Spring Boot Core API. The configured Gemini model is `gemini-flash-lite-latest`, accessed through the OpenAI-compatible Gemini API. A mock provider supports offline development and testing. Voice, receipt and chat share the provider abstraction but use different input pipelines, prompts, schemas and validation rules.

**Design principle: AI interprets and proposes; the Core API owns business rules; the user authorizes every financial write.** No AI endpoint creates a ledger entry, and the model has no direct database access.

### AI architecture

```mermaid
flowchart LR
    U[Android user] --> V[Voice / SpeechRecognizer]
    U --> I[Receipt image]
    U --> T[Chat message]
    V -->|Transcript| G[Core API / AI Gateway]
    I -->|Multipart image| G
    T --> G
    G -->|Quota| R[(Redis)]
    G -->|Internal token + scoped context| F[FastAPI AI service]
    F --> P[Versioned prompts + rules + schemas]
    P <-->|LLM / VLM / function calling| M[Gemini API]
    F -->|Structured output / tool calls| G
    G <-->|Authorized reads| DB[(PostgreSQL)]
    G --> D[Resolve and validate draft]
    D --> A[Android review form]
    G -->|Financial answer| U
    A -->|Explicit save| C[Transaction API]
    C -->|Validate and commit| DB
```

The Core gateway authenticates requests using JWT, applies quotas, validates input, builds user-scoped context, executes authorized chat tools, resolves wallet/category names to real IDs and checks transaction drafts. FastAPI handles provider calls, structured extraction, Vietnamese normalization, receipt rules and function calling. The model is not given internal wallet/category IDs or unrestricted access to financial records.

### 1. Voice-based transaction entry (STT + LLM)

- Android uses SpeechRecognizer to turn speech into a transcript, optionally with alternative transcriptions. The AI service receives text, not raw audio; Gemini handles semantic extraction rather than speech recognition.
- The `voice-v2` pipeline interprets transaction type, VND amount, date, wallet/category hints and optional descriptive fields. Deterministic normalization handles Vietnamese expressions such as “bốn lăm nghìn”, “ba triệu rưỡi” and relative dates.
- Ambiguous or missing values are flagged instead of silently inventing a wallet, category or amount. The Core resolves valid references and returns a draft for review.

Example: “Hôm qua uống cà phê bốn lăm nghìn bằng tiền mặt” becomes an expense draft for 45,000 VND with the corresponding date and wallet hint. The user confirms or corrects the remaining fields before saving.

### 2. Receipt understanding (multimodal VLM)

- Android captures or selects a receipt image, compresses it and uploads it to the Core API as multipart data. The Core validates its format, size and pixel count before forwarding it internally.
- Gemini processes the image using the `receipt-v2` prompt. Unlike a text-only OCR parser, this pipeline extracts semantic fields such as document type, payment status, merchant, subtotal, discount, tax, total, paid amount, date and payment method.
- Rule-based post-processing checks amount consistency and document eligibility. Unpaid documents, unreadable images or unsupported documents must not automatically become transactions. An unknown payment status requires review.
- Eligible receipts return a structured receipt result plus a transaction draft. Images are handled for the request rather than retained as receipt history; image content is not logged.

### 3. Đồng Bot (LLM + controlled function calling)

Đồng Bot is a task-oriented financial assistant, not a general-purpose autonomous agent. The Core orchestrates a bounded tool-calling loop; FastAPI interprets requests and turns authorized results into a natural-language answer or a transaction proposal.

| Tool | Responsibility |
| --- | --- |
| `get_balance` | Retrieve total assets or the balance of a named wallet |
| `get_monthly_summary` | Retrieve income and expenses for a specified month |
| `get_budget_status` | Retrieve monthly and category budget status |
| `propose_transaction` | Return a draft for user review; never write to the ledger |

```mermaid
sequenceDiagram
    participant A as Android / Đồng Bot
    participant C as Core API
    participant F as FastAPI
    participant M as Gemini
    participant D as Finance services / PostgreSQL
    A->>C: Ask about this month's expenses
    C->>F: Message + scoped context
    F->>M: chat-v2 + allowed tool schemas
    M-->>F: get_monthly_summary(month)
    F-->>C: Tool request
    C->>D: Read summary for authenticated user
    D-->>C: Actual financial figures
    C->>F: Tool results
    F->>M: Compose grounded answer
    M-->>F: Natural-language response
    F-->>C: Answer
    C-->>A: Answer + tool metadata
```

The Core derives identity from the JWT and attaches it to tool execution; a model-supplied user ID is not accepted. Tool execution is limited to the allowlist, with at most three chat turns and five tool calls per user message. Out-of-scope requests and attempts to retrieve internal instructions or secrets are refused. Chat v1 is stateless on the server; history is kept locally by account. Editing an existing draft through chat follow-ups is disabled in v1; users edit it in the review form.

### Shared draft contract and human-in-the-loop validation

All three input flows converge on a typed `TransactionDraft`:

| Field group | Purpose |
| --- | --- |
| `type`, `amountMinor`, `currency` | Transaction type and integer VND amount |
| `note`, `payee`, `occurredAt` | Description and transaction time |
| `hints`, wallet/category IDs | Model-extracted names; IDs resolved by the Core from the user's active records |
| `missingFields`, `uncertainFields` | Explicit incomplete or ambiguous data for review |
| `source` | VOICE, RECEIPT or CHAT |

The Core uses `DraftResolver` and `DraftValidator` to resolve and validate the draft. The Android transaction form is prefilled but remains editable. Only pressing Save invokes `POST /api/v1/transactions`, which independently enforces financial rules and idempotency before committing ledger entries.

### Reliability, security and privacy

- **Structured output:** Pydantic schemas, versioned prompts (`voice-v2`, `receipt-v2`, `chat-v2`) and one retry on invalid model output.
- **Hybrid AI + rules:** deterministic date/money normalization, receipt consistency checks and explicit uncertainty; financial arithmetic and persistence remain in the Core.
- **Access isolation:** FastAPI is internal-only, protected by `X-Internal-Token`; Gemini credentials stay on the server. The provider receives scoped task input and relevant context, including authorized tool results when needed.
- **Resilience:** Redis-backed per-user rate limits with per-instance memory fallback, bounded provider concurrency, circuit breaking and timeouts. The UI can fall back to manual entry.
- **Scope:** no RAG, fine-tuning, autonomous payments or unrestricted SQL tools in v1.

### AI endpoints

All public endpoints require a Core API access JWT. Android never calls the internal FastAPI service directly.

| Public Core API | Internal FastAPI | Purpose |
| --- | --- | --- |
| `POST /api/v1/ai/voice/extract` | `POST /internal/v1/voice/extract` | Transcript → draft |
| `POST /api/v1/ai/receipts/extract` | `POST /internal/v1/receipts/extract` | Image → receipt + optional draft |
| `POST /api/v1/ai/chat/messages` | `POST /internal/v1/chat/turn` | Message → answer or draft |

Full schemas, quotas, warnings and error handling: [AI API contract](docs/api/AI_CONTRACT.md).

### AI evaluation and prompt engineering

The [evaluation toolkit](ai-service/eval/) provides a runner, scorer, synthetic financial ledgers, annotated candidate datasets and security cases. The dataset strategy targets 60 voice transcripts, 25 receipt images and 30 chat scenarios, plus a dedicated security suite.

| Task | Evaluation focus |
| --- | --- |
| Voice | Exact amount/type/date accuracy, coverage, missing/uncertain field detection and abstention |
| Receipt | Document/payment classification, total and date extraction, draft eligibility and warnings |
| Chat | Tool selection, grounded answer facts, draft behavior and security boundaries |

Development and hold-out examples are separated by scenario family; hold-out execution requires a human-frozen manifest. Receipt photos stay outside Git; the manifest records labels and image hashes. The runner can use a mock or real provider, and the scorer generates a report and metrics. These are smoke-benchmark tools, not evidence of production accuracy; no unverified performance numbers are claimed here.

See [dataset strategy](docs/ai/DATASET_STRATEGY.md), [evaluation README](ai-service/eval/README.md) and [AI implementation](ai-service/app/).

## System architecture

```mermaid
flowchart LR
    A[Android app] -->|HTTPS| CF[Cloudflare]
    W[Admin browser] -->|HTTPS| CF
    CF --> N[Host Nginx]
    N --> C[Caddy]
    N --> WA[Web Admin / Nginx]
    WA -->|Same-origin API proxy| B[Spring Boot Core API]
    C --> B
    B --> PG[(PostgreSQL)]
    B --> R[(Redis)]
    B --> AI[FastAPI AI service]
    AI --> G[Gemini API]
    B --> FCM[Firebase Cloud Messaging]
    FCM -->|Push alerts| A
    B --> E[Resend email]
```

The Core API is the sole authority for financial data. The Android and Web Admin clients access business services through it. The staging deployment runs containerized backend, AI service and Web Admin alongside PostgreSQL, Redis and Caddy on Vultr, with host Nginx routing and Cloudflare providing public HTTPS.

### Engineering highlights

- **Ledger-based financial consistency:** balances are derived from transaction entries; transfers generate opposite postings rather than inflating income or expense totals. PostgreSQL constraints and deferred validation protect ledger invariants.
- **Idempotent transaction creation:** client request IDs and payload fingerprints protect against duplicate writes on retries; deterministic wallet lock ordering reduces concurrency risks.
- **Secure sessions:** Spring Security, RS256 access JWTs, rotating refresh token families, reuse detection and resource ownership checks.
- **Reliable notifications:** transactionally recorded notifications/outbox jobs, worker claim tokens and leases; FCM transports budget and system alerts. Financial records remain in PostgreSQL.
- **Reproducible deployments:** Docker Compose, Flyway migrations, separate environments, GitHub Actions checks and SHA-tagged GHCR images with staging deployment and rollback procedures.

## Technology stack

| Layer | Technologies |
| --- | --- |
| Android | Java, XML Views, MVVM, ViewModel/LiveData, Retrofit, OkHttp, CameraX, SpeechRecognizer, FCM |
| Core API | Java 21, Spring Boot, Spring Security, JdbcTemplate, REST, JWT |
| Data | PostgreSQL 17, Flyway, Redis 7.4 |
| AI | Python 3.12+, FastAPI, Pydantic, httpx, Gemini LLM/VLM via OpenAI-compatible API, function calling |
| Web Admin | React 19, TypeScript, Vite, TanStack Query, Tailwind CSS, Nginx |
| Infrastructure | Docker Compose, Vultr, Cloudflare, Nginx, Caddy, GitHub Actions, GHCR, SonarCloud |
| External services | Gemini API, Resend, Firebase Cloud Messaging |
| Testing | JUnit, MockMvc, Testcontainers, Android unit tests, pytest, AI evaluation toolkit |

## Getting started

### Local backend and AI service

Prerequisites: Git, Docker Engine with Compose, and JDK 21 if running the backend outside Docker. Android development requires Android Studio and the configured Gradle JDK.

```bash
git clone -b develop https://github.com/zaabinh/finance-manager-android.git
cd finance-manager-android
cp .env.example .env
```

Set `POSTGRES_PASSWORD` and a shared `AI_INTERNAL_TOKEN` of at least 32 bytes in the root `.env`. For local development, keep `LLM_PROVIDER=mock` to run without a Gemini key. Configure JWT/email settings as required for your flows. Never commit secrets.

```bash
docker compose up -d --build
docker compose ps
curl --fail http://localhost:8080/actuator/health
```

- Core API: http://localhost:8080
- Swagger UI (development): http://localhost:8080/swagger-ui/index.html
- AI service: internal Docker network only (port 8000).

To use Gemini, configure these server-side variables:

```dotenv
AI_ENABLED=true
LLM_PROVIDER=openai_compat
LLM_BASE_URL=https://generativelanguage.googleapis.com/v1beta/openai/
LLM_MODEL=gemini-flash-lite-latest
LLM_API_KEY=<your-server-side-key>
```

Recreate the affected services after changing their configuration. A mock response or health check alone does not establish real provider connectivity; verify all three AI flows with appropriate test inputs.

### Android

Open `android/` in Android Studio. Choose `mockDebug` for UI exploration or `devDebug` for local API integration. The emulator reaches the host API at `http://10.0.2.2:8080/`. The available flavors are `mock`, `dev`, `staging` and `prod`. Configure environment URLs and public Firebase app settings according to [Android environments](android/ENVIRONMENTS.md); server credentials never belong in the APK.

### Web Admin

```bash
cd web-admin
npm install
npm run dev
```

See [Web Admin](web-admin/README.md) for its scope and configure local API connectivity and admin access before testing.

### Staging deployment

Follow the [Vultr staging guide](docs/deployment/VULTR_STAGING_GUIDE.md) for host prerequisites, Cloudflare, Nginx/Caddy, secrets, registry images, health checks and rollback. Use the [demo seed guide](docs/deployment/DEMO_SEED.md) for isolated reviewer data. Local, staging and production configurations are separate; this README does not assert live production deployment.

## Testing and validation

```bash
# Backend (from backend/)
./mvnw test
./mvnw -Ppostgres-it verify

# Android (from android/)
./gradlew :app:assembleMockDebug :app:testMockDebugUnitTest

# AI service (from ai-service/, in a Python virtual environment)
python -m pip install -e ".[dev]"
python -m pytest -q

# AI dataset validation (from ai-service/eval/)
python -I facts.py --check

# Web Admin (from web-admin/)
npm run lint
npm run build
```

Run each block from its indicated directory. PostgreSQL integration tests require Docker. Real-device, provider and staging integration should be validated separately; unit tests and mock evaluation do not establish end-to-end runtime correctness.

## Repository layout

```text
android/          Native Android application
backend/          Spring Boot Core API and Flyway migrations
ai-service/       FastAPI pipelines, provider adapters, prompts, tests and evaluation
web-admin/        React/TypeScript administration dashboard
deploy/           Deployment and demo seed assets
docs/             Product, API, AI and engineering documentation
.github/          CI/CD workflows
docker-compose.yml Local service orchestration
```

## Documentation

- [Product website and interactive architecture](https://dongfinance-introduction.zaabinh.id.vn/)
- [Product context](docs/product/PRODUCT_CONTEXT_VI.md)
- [API contract](docs/api/CONTRACT.md) and [finance CRUD contract](docs/api/FINANCE_CRUD_CONTRACT.md)
- [AI contract](docs/api/AI_CONTRACT.md) and [AI evaluation](ai-service/eval/README.md)
- [Authentication implementation](docs/api/AUTHENTICATION_IMPLEMENTATION.md)
- [Local environment setup](docs/development/LOCAL_ENVIRONMENT.md)
- [Vultr staging guide](docs/deployment/VULTR_STAGING_GUIDE.md) and [demo seed](docs/deployment/DEMO_SEED.md)
- [Documentation index](docs/README.md)

Some internal packages and historical documentation retain the former FinTrack name. The current API contract, implementation and deployment guide take precedence over earlier planning documents.
