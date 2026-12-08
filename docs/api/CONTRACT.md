# Finance Manager API Contract

## Current finance contract (reviewed 2026-12-04)

[FINANCE_CRUD_CONTRACT.md](FINANCE_CRUD_CONTRACT.md) is the agreed contract for the Wallet, Category,
Budget and Transaction APIs. It takes precedence over older requirements, use cases, roadmap text and
the historical Android handoff. The current source contains implementations under `/api/v1` for
`/wallets`, `/categories`, `/budgets`, `/monthly-budgets` and `/transactions`.
Dashboard is implemented separately at `/api/v1/dashboard`; its payload is defined by its controller/DTOs,
not by the Finance CRUD contract. Source availability does not confirm deployment or acceptance testing.

- Integer VND only; UTC persistence and user-preference IANA timezone for dates/months.
- Every category belongs to one user, including initial seeded categories; no global ownerless categories.
- Wallet balances must never become negative after a financial mutation. Soft-deleting an expense
  restores its contribution once; removing income must be rejected if it would make a wallet negative.
- Archive preserves history. Derived balances use the existing ledger/view; no balance cache yet.
- Transactions support `EXPENSE`, `INCOME` and `TRANSFER` (`destinationWalletId` only for `TRANSFER`).

Implementation plans: [Wallet](../development/wallet-crud-plan.md),
[Category](../development/category-crud-plan.md), [Budget](../development/budget-crud-plan.md),
[Transaction](../development/transaction-implementation-plan.md).

## Terminology

The financial domain is **Wallet** (`wallet`, plural `wallets`), displayed as **Ví** in Vietnamese.
Use Wallet consistently in backend types, Android DTOs, endpoint paths, UI copy and product specifications.
Authentication identities remain User or tài khoản đăng nhập; they are separate from wallets.

| Layer | Canonical naming |
| --- | --- |
| API collection | `/api/v1/wallets` |
| API item | `/api/v1/wallets/{walletId}` |
| JSON identifiers/types | `walletId`, `walletType` |
| Current wallet HTTP types | `WalletController`, `WalletRequest` (POST/PUT), `WalletStatusRequest`, `WalletResponse` |
| PostgreSQL table | `fintrack.wallets` |
| PostgreSQL columns | `wallets.id`, `wallets.wallet_type`; references use `wallet_id` |
| Derived balance view | `fintrack.wallet_balances` |
| UI labels | Ví, Danh sách ví, Thêm ví, Chi tiết ví, Sửa ví |
| Supported wallet types | `CASH`, `BANK`, `SAVINGS` |

An electronic-wallet type requires a separate approved contract and migration before use.
Money is integer VND. User ownership must be checked for every wallet operation and financial posting.
Balances are derived from opening balances and posted ledger entries; changing a displayed balance must
not bypass the ledger. Archive wallets while preserving their transaction history.

## Availability

Infrastructure endpoints, Authentication, User/Profile/Preferences/Notification Settings, Notifications and the
Wallet, Category, Budget, Monthly Budget, Transaction and Dashboard APIs are implemented in the current source.
Health returns its native Actuator payload, such as `{"status":"UP"}`.
AI voice, receipt and chat endpoints (`/api/v1/ai/**`) are implemented; see the agreed [AI API contract v1](AI_CONTRACT.md).
AI returns drafts for review and never writes transactions. Runtime may use `mock` or a real configured provider.
Admin notifications (`/api/v1/admin/notifications`) and notification settings V2
(`/api/v2/users/me/notification-settings`) are implemented; see [Notifications](NOTIFICATIONS.md).
Admin SYSTEM messages currently reach the user inbox, without email or real-time background push.
Do not add compatibility routes using the previous financial-domain name.

The Authentication contract and implemented token lifecycle are documented
in [AUTHENTICATION_IMPLEMENTATION.md](AUTHENTICATION_IMPLEMENTATION.md). Android and backend auth DTOs and routes
must follow that contract.

User/Profile response conventions are documented in
[the User Profile & Settings contract](../development/user_profile_settings_backend_guide.md).

## Environments and base URL

Android flavor URLs are configured in [app/build.gradle.kts](../../android/app/build.gradle.kts).
Use the same backend origins for API clients, with the local host adapted to the client runtime:

| Client/environment | Base URL |
| --- | --- |
| Postman desktop / backend on this machine | `http://localhost:8080` |
| Android Emulator (`dev`, `mock`) | `http://10.0.2.2:8080` |
| Staging | `https://api-staging-dongfinance.zaabinh.id.vn` |

For Postman, use environment variable `BASE-URL` without a trailing slash or `/api/v1`,
for example `{{BASE-URL}}/api/v1/wallets`. The local port is the default; override it if
`SERVER_PORT` or host port mapping differs. The `mock` Android flavor does not establish API availability.
Environment credentials, tokens and resource IDs must remain separate. These URLs are configuration
values, not evidence of a successful live request.

## Response conventions

Wallet and other business APIs return their DTO directly; an empty success uses HTTP 204.
Authentication and User/Profile/Settings are explicit exceptions: successful login uses `ApiResponse<LoginResponse>`
and User/Settings and Admin endpoints use `ApiResponse<T>`. Successful register
returns HTTP 201 with an empty body. Use appropriate HTTP statuses and ISO 8601 UTC timestamps.
Request/response DTOs remain separate from persistence entities. `UserResponse` is reserved for
`GET /api/v1/users/me` and must not be embedded in login or register responses.

Errors use the implemented `ApiErrorResponse`: `timestamp`, `status`, `errorCode`, `message`, `path`,
and `fieldErrors` containing `field`/`message` pairs. No stack traces or submitted secrets are returned.
Validate and test the exact feature DTOs before implementing a business flow on either client or server.

## Database evolution

`backend/src/main/resources/db/migration/` is the only schema source of truth. V1/V2 are immutable history;
V3 changes the financial-domain names to wallet without dropping data. New and existing databases must
run the same Flyway chain. Historical migration names are not the current API or domain vocabulary.
The ignored root `/database/` files are reference material only and must not be executed for deployment.
