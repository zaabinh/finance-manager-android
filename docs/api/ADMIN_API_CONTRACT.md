
# Admin API Contract

## 1. Overview

The Admin API provides administrative functionality for the Finance Manager Web Admin application.

Base path:

`/api/v1/admin`

Supported modules:

- Dashboard
- User Management
- Recent Activities
- Default Categories
- System Notifications

The Admin API is restricted to authenticated users with the ADMIN role.

Existing mobile API contracts remain unchanged.

## 2. Authentication and Authorization

All Admin API endpoints require an access token.

Required headers:

```http
Authorization: Bearer <access_token>
Accept: application/json
```

Requests containing a JSON body must also include:

```http
Content-Type: application/json
```

### Authorization rules

- Anonymous requests are rejected with HTTP 401.
- Authenticated USER accounts are rejected with HTTP 403.
- ADMIN accounts can access administrative endpoints.
- The current database role determines authorization.
- An ADMIN claim in a JWT cannot override a USER role in the database.
- Demoted administrators lose administrative access.
- Locked and disabled administrators cannot access the Admin API.
- Unauthorized requests must not modify database records.

## 3. Common Response Format

Successful requests returning data use the following response structure:

```json
{
  "success": true,
  "message": "Operation completed successfully",
  "data": {},
  "code": 200
}
```

| Field | Type | Description |
| --- | --- | --- |
| success | boolean | Operation result |
| message | string | Human-readable response message |
| data | object or array | Endpoint-specific response |
| code | integer | HTTP status code |

HTTP 204 responses do not contain a response body.

UUID values are represented as strings.

Instant values are represented as ISO 8601 timestamps.

### Pagination

Paginated endpoints return:

```json
{
  "items": [],
  "page": 0,
  "size": 10,
  "totalElements": 0,
  "totalPages": 0
}
```

Pagination rules:

- Page indexes start at zero.
- Default page size is 10.
- Maximum page size is 100.
- Search keywords must not exceed 200 characters.

## 4. Endpoint Summary

| Method | Endpoint | Success |
| --- | --- | --- |
| GET | /api/v1/admin/dashboard | 200 |
| GET | /api/v1/admin/users | 200 |
| GET | /api/v1/admin/users/{id} | 200 |
| GET | /api/v1/admin/users/{id}/activities | 200 |
| GET | /api/v1/admin/default-categories | 200 |
| POST | /api/v1/admin/default-categories | 201 |
| PUT | /api/v1/admin/default-categories/{id} | 200 |
| DELETE | /api/v1/admin/default-categories/{id} | 204 |
| GET | /api/v1/admin/notifications | 200 |
| GET | /api/v1/admin/notifications/{id} | 200 |
| POST | /api/v1/admin/notifications | 201 |
| DELETE | /api/v1/admin/notifications/{id} | 204 |

All endpoints require ADMIN authorization.

## 5. Dashboard

### GET /api/v1/admin/dashboard

Returns system statistics, monthly growth, transaction activity,
AI usage statistics and recently registered users.

### Query parameters

| Parameter | Type | Default | Allowed values |
| --- | --- | --- | --- |
| period | string | 7d | 7d, 30d, 3m, 1y |

### Transaction aggregation

| Period | Aggregation |
| --- | --- |
| 7d | Daily |
| 30d | Daily |
| 3m | Weekly |
| 1y | Monthly |

Date boundaries use the Asia/Ho_Chi_Minh timezone.

Missing transaction buckets are returned with a count of zero.

### Response data

```json
{
  "statistics": {
    "totalUsers": 100,
    "totalTransactions": 500,
    "totalWallets": 150,
    "totalCategories": 300
  },
  "monthlyGrowth": {
    "users": {
      "current": 20,
      "previous": 10,
      "percentage": 100.0
    },
    "transactions": {
      "current": 100,
      "previous": 80,
      "percentage": 25.0
    },
    "wallets": {
      "current": 10,
      "previous": 10,
      "percentage": 0.0
    },
    "categories": {
      "current": 15,
      "previous": 0,
      "percentage": null
    }
  },
  "transactions": [
    {
      "date": "2026-12-07",
      "count": 12
    }
  ],
  "ocr": {
  "available": true,
  "total": 32,
  "successful": 27,
  "failed": 5
},
"aiUsage": [
  {
    "feature": "VOICE",
    "total": 48,
    "successful": 43,
    "noResult": 3,
    "failed": 2
  },
  {
    "feature": "OCR",
    "total": 32,
    "successful": 27,
    "noResult": 3,
    "failed": 2
  },
  {
    "feature": "CHAT",
    "total": 75,
    "successful": 72,
    "noResult": 0,
    "failed": 3
  }
],
```

A growth percentage is null when the previous value is zero.


### AI Usage Statistics

AI usage statistics are aggregated from `fintrack.ai_usage_events`
and use the same period filter as transaction activity.

Supported features:

- VOICE: Voice transaction extraction.
- OCR: Receipt recognition and extraction.
- CHAT: AI assistant conversations.

Supported outcomes:

- SUCCESS: A valid transaction draft or chatbot response is returned.
- NO_RESULT: A valid response does not contain a usable result.
- ERROR: A technical failure occurs during AI processing.

Aggregation rules:

- Each gateway invocation records at most one usage event.
- Multiple chatbot tool-calling rounds count as one invocation.
- HTTP 4xx errors, including validation errors and rate limits,
  are excluded from usage statistics.
- All three features are returned, including features with zero usage.
- Total equals successful + noResult + failed.
- Success rate equals successful / total * 100.
- Success rate is undefined when total is zero.
- Date boundaries use the Asia/Ho_Chi_Minh timezone.
- Historical usage before monitoring was enabled is not backfilled.

Privacy and compatibility:

- Only feature, outcome, latency and timestamp metadata are stored,
  together with the event UUID.
- User IDs, voice transcripts, receipt images and chat content
  are not stored in the usage events table.
- Usage recording exceptions must not replace AI responses
  or original AI exceptions.
- Existing Android AI API contracts remain unchanged.
- The legacy OCR field is retained for compatibility.
- Legacy OCR failed includes both NO_RESULT and ERROR.


## 6. User Management

### GET /api/v1/admin/users

Returns a paginated list of USER accounts.

### Query parameters

| Parameter | Type | Default |
| --- | --- | --- |
| page | integer | 0 |
| size | integer | 10 |
| keyword | string | Empty |
| status | string | ALL |

Supported status filters:

- ALL
- ACTIVE
- LOCKED
- DISABLED

Search supports username, email and display name.

### User response fields

| Field | Type |
| --- | --- |
| id | UUID |
| username | string |
| displayName | string or null |
| email | string |
| createdAt | Instant |
| status | string |
| totalTransactions | integer |
| totalWallets | integer |

### GET /api/v1/admin/users/{id}

Returns account information and activity statistics for a specific USER account.

The detail response contains the fields from the user list response and the following additional fields:

| Field | Type |
| --- | --- |
| emailVerified | boolean |
| onboardingCompleted | boolean |
| updatedAt | Instant |
| totalCategories | integer |

A nonexistent or unsupported target account returns HTTP 404.

These endpoints provide administrative account information and do not expose individual transaction amounts or wallet balances.

## 7. Recent Activities

### GET /api/v1/admin/users/{id}/activities

Returns up to 10 recent activities belonging to the selected USER account.

### Supported activity types

| Activity type | Description |
| --- | --- |
| TRANSACTION_CREATED | Transaction creation |
| WALLET_CREATED | Wallet creation |
| CATEGORY_CREATED | Category creation |
| LOGIN_SESSION | Login session creation |

### Response example

```json
{
  "success": true,
  "message": "Recent user activities retrieved successfully",
  "data": [
    {
      "activityType": "TRANSACTION_CREATED",
      "activityAt": "2026-12-07T07:00:00Z"
    },
    {
      "activityType": "LOGIN_SESSION",
      "activityAt": "2026-12-07T06:30:00Z"
    }
  ],
  "code": 200
}
```

### Privacy requirements

Each activity item must contain exactly:

- activityType
- activityAt

The endpoint must not expose:

- Transaction amounts
- Wallet balances
- Transaction notes
- Payee information
- Wallet names
- Category names
- Transaction identifiers
- Session identifiers
- Access tokens
- Refresh tokens
- Token hashes
- Password hashes
- IP addresses
- User agents

Activities must belong only to the requested user.

Activities are sorted by activityAt in descending order, with activityType as the secondary sorting field.

A maximum of 10 activities is returned.

Refresh token rotations belonging to the same session family are grouped as one login session using the earliest issued timestamp.

An empty activity history returns an empty array.

A nonexistent USER account returns HTTP 404.

## 8. Default Categories

Default categories are administrative templates, distinct from users' personal category records.

### GET /api/v1/admin/default-categories

Returns a paginated list of default categories.

### Query parameters

| Parameter | Type | Default |
| --- | --- | --- |
| page | integer | 0 |
| size | integer | 10 |
| keyword | string | Empty |
| categoryType | string | ALL |

Supported category filters:

- ALL
- EXPENSE
- INCOME

### POST /api/v1/admin/default-categories

Creates a default category.

Success: HTTP 201.

Request body:

```json
{
  "name": "Coffee",
  "categoryType": "EXPENSE",
  "iconKey": "coffee",
  "colorHex": "#123456"
}
```

### PUT /api/v1/admin/default-categories/{id}

Updates an existing default category.

Success: HTTP 200.

The request body follows the same structure as the create endpoint.

### DELETE /api/v1/admin/default-categories/{id}

Removes a default category from active administrative use.

Success: HTTP 204.

### Validation

| Field | Requirement |
| --- | --- |
| name | 1 to 100 characters |
| categoryType | EXPENSE or INCOME |
| iconKey | Supported category icon key |
| colorHex | Null or valid #RRGGBB value |

The image_placeholder icon is not supported.

Duplicate category names within the same category type return HTTP 409 with CATEGORY_NAME_CONFLICT.

Invalid request values return HTTP 400 with BAD_REQUEST.

An unavailable category returns HTTP 404 with NOT_FOUND.

### Category response fields

| Field | Type |
| --- | --- |
| id | UUID |
| name | string |
| categoryType | string |
| iconKey | string |
| colorHex | string or null |
| sortOrder | integer |
| createdAt | Instant |
| updatedAt | Instant |

## 9. System Notifications

The Admin Notification API supports creating and managing SYSTEM notifications.

Notification history and user inbox records are separate.

### GET /api/v1/admin/notifications

Returns paginated administrative notification history.

### Query parameters

| Parameter | Type | Default |
| --- | --- | --- |
| page | integer | 0 |
| size | integer | 10 |
| keyword | string | Empty |
| targetType | string | ANY |
| period | string | ALL |

Supported target filters:

- ANY
- ALL
- SPECIFIC

Supported periods:

- ALL
- TODAY
- 7D
- 30D
- 3M

Period boundaries use the Asia/Ho_Chi_Minh timezone.

### GET /api/v1/admin/notifications/{id}

Returns an administrative notification by its UUID.

Success: HTTP 200.

An unavailable or deleted history record returns HTTP 404.

### POST /api/v1/admin/notifications

Creates a SYSTEM notification.

Success: HTTP 201.

Required headers:

```http
Authorization: Bearer <access_token>
Content-Type: application/json
Idempotency-Key: 550e8400-e29b-41d4-a716-446655440000
```

Idempotency-Key must be a valid UUID.

### Send to all eligible users

```json
{
  "title": "System maintenance",
  "body": "The system will undergo scheduled maintenance.",
  "targetType": "ALL",
  "recipientIds": []
}
```

### Send to specific users

```json
{
  "title": "System notification",
  "body": "Please review the latest application update.",
  "targetType": "SPECIFIC",
  "recipientIds": [
    "7ac98f28-4ed3-4c5a-bf2c-9e90dd48c217"
  ]
}
```

### Validation rules

| Field | Requirement |
| --- | --- |
| title | 1 to 300 characters after trimming |
| body | 1 to 500 characters after trimming |
| targetType | ALL or SPECIFIC |
| recipientIds | Maximum 1000 entries |
| Idempotency-Key | Required UUID header |

Additional rules:

- ALL requires an empty or omitted recipientIds list.
- SPECIFIC requires at least one recipient ID.
- Null recipient IDs are rejected.
- Duplicate recipient IDs are removed.
- Eligible recipients must have the USER role and ACTIVE status.
- Invalid or inactive specific recipients cause the entire request to fail.
- Requests without eligible recipients are rejected.

### Notification response example

```json
{
  "success": true,
  "message": "Notification sent successfully",
  "data": {
    "id": "d184d718-c0fa-42c0-a8cc-f743c7531bbb",
    "senderId": "9b5eb32d-0bd1-4c22-9342-f52c8a7b8180",
    "title": "System notification",
    "body": "Please review the latest application update.",
    "targetType": "SPECIFIC",
    "recipientCount": 1,
    "sentAt": "2026-12-07T07:00:00Z",
    "status": "SENT"
  },
  "code": 201
}
```

SENT indicates that the notification creation operation completed successfully. It does not guarantee that an Android device displayed the notification or that the user read it.

## 10. Notification Idempotency

The idempotency scope is the combination of:

- Sender ADMIN UUID
- Idempotency-Key UUID

The server generates a SHA-256 hash of the normalized request.

Request normalization includes:

- Trimming title and body.
- Trimming and uppercasing targetType.
- Removing duplicate recipient IDs.
- Sorting recipient IDs.

### Idempotency behavior

| Scenario | Result |
| --- | --- |
| New key and valid request | Create notification; HTTP 201 |
| Same sender, same key, same normalized request | Return original response; HTTP 201 |
| Same sender, same key, different valid normalized request | HTTP 409 REQUEST_ERROR |
| Concurrent identical requests | Create only one notification |
| Different keys | Create independent notifications |
| Different ADMIN accounts using the same key | Independent operations |
| Retry after history deletion | Return original notification without resending |
| Previous request rolled back | Same key can be used again |

A successful replay preserves the original notification ID and sentAt value.

A successful replay must not create additional SYSTEM inbox records.

### Client requirements

The Web Admin client must:

1. Generate a new UUID for each new logical notification request.
2. Preserve the same UUID when retrying the same request.
3. Avoid generating a new UUID for automatic retries.
4. Generate a new UUID when intentionally submitting a new notification.
5. Handle HTTP 409 without automatically resubmitting a changed request under a new key.

### Transactional guarantees

Notification history and recipient inbox creation are performed within one database transaction.

Concurrent requests are synchronized by the sender and idempotency key.

If recipient insertion fails, the operation is rolled back.

If recipient status changes during notification creation, the server returns HTTP 409 REQUEST_ERROR.

A rolled-back operation does not permanently consume the idempotency key.

### DELETE /api/v1/admin/notifications/{id}

Soft-deletes the administrative notification history record.

Success: HTTP 204.

Deleting history does not remove existing recipient inbox records or permit the same idempotency key to resend the original notification.

Repeated deletion of an unavailable history record returns HTTP 404.

## 11. Android Integration Boundary

Administrative notifications are stored in the user notification inbox using the SYSTEM notification type.

The Android application must consume SYSTEM notifications through the existing user notification API.

Integration requirements:

- Accept the SYSTEM notification type.
- Display the notification title and body.
- Display the notification timestamp.
- Preserve existing notification behavior.
- Avoid duplicate display for repeated retrieval of the same notification ID.
- Handle read-state operations consistently with the existing notification contract.

Existing notification types and mobile API contracts must remain compatible.

Android SYSTEM notification presentation and complete Web Admin-to-Android end-to-end verification remain separate integration tasks.

## 12. Error Handling

Clients must use HTTP status and errorCode for error handling instead of relying only on human-readable messages.

| HTTP status | Error code | Description |
| --- | --- | --- |
| 400 | BAD_REQUEST | Invalid service request parameters or values |
| 401 | UNAUTHORIZED | Authentication required |
| 401 | AUTH_ACCESS_TOKEN_INVALID | Invalid access token |
| 403 | FORBIDDEN | Insufficient permissions |
| 404 | NOT_FOUND | Resource unavailable |
| 409 | CATEGORY_NAME_CONFLICT | Duplicate default category |
| 409 | REQUEST_ERROR | Idempotency conflict or recipient status conflict |

Missing or malformed required headers are invalid requests. Framework-level validation errors may use the application's common error-handler format.

Example idempotency conflict:

```text
HTTP 409 Conflict

errorCode: REQUEST_ERROR
message: Idempotency-Key was already used with a different request
```

## 13. Integration Testing

### AdminNotificationPostgresIT

Eight integration tests cover:

- Initial notification creation.
- Idempotent replay.
- Conflicting request content.
- Concurrent request deduplication.
- Independent notification keys.
- Replay after history deletion.
- Retry after transaction rollback.
- Independent idempotency scopes for different administrators.

### AdminRbacIT

Eight integration tests cover:

- Anonymous access rejection.
- USER access rejection.
- ADMIN access to all 12 administrative endpoints.
- Invalid access tokens.
- Database role authorization.
- Administrator demotion.
- Locked administrators.
- Disabled administrators.

Unauthorized mutation attempts are also checked against database state.

### AdminRecentActivitiesIT

Five integration tests cover:

- Allowed response fields.
- Sensitive information protection.
- User activity isolation.
- Maximum activity count.
- Descending timestamp ordering.

### AiUsagePostgresIT

Eight integration tests cover:

- Voice success and no-result recording.
- OCR success and unpaid receipt classification.
- Single-event recording across multiple chatbot tool calls.
- Technical error recording for all three AI features.
- Invalid request exclusion.
- Empty statistics and ADMIN authorization.
- Dashboard period filtering.
- Database constraints and privacy-preserving schema.

The tests use PostgreSQL and Redis Testcontainers with
mocked AI Service responses.

### Running Admin integration tests

From the backend directory:

```bash
./mvnw -Ppostgres-it \
  -Dit.test=AdminNotificationPostgresIT,AdminRbacIT,AdminRecentActivitiesIT \
  verify
```

PowerShell:

```powershell
.\mvnw.cmd verify -Ppostgres-it "-Dit.test=AdminNotificationPostgresIT,AdminRbacIT,AdminRecentActivitiesIT"
```

Docker must be available for Testcontainers.

Local verification result on 2026-12-07:

- Tests run: 21
- Failures: 0
- Errors: 0
- Skipped: 0

AI Usage local verification on 2026-12-10:

- Tests run: 8
- Failures: 0
- Errors: 0
- Skipped: 0
- Full Backend regression: Passed
- Web Admin lint and build: Passed

## 14. Continuous Integration

Workflow:

`.github/workflows/web-admin-ci.yml`

The workflow defines two independent jobs:

- Web Admin Lint and Build
- Admin Integration Tests

Web Admin verification:

```bash
npm ci
npm run lint
npm run build
```

Backend integration tests use Java 21, Maven Failsafe, PostgreSQL and Redis Testcontainers.

The workflow targets pull requests into develop and main.

Hosted GitHub Actions results must be verified before PR acceptance.

## 15. Compatibility Requirements

Administrative changes must not introduce breaking changes to:

- Android authentication.
- User-facing finance APIs.
- Wallet and transaction processing.
- Personal category management.
- Existing notification types.
- Shared JWT authentication.
- Existing Android CI workflows.

Changes affecting shared contracts require coordination with the relevant team members.

## 16. Related Documentation

- [General API Contract](CONTRACT.md)
- [Finance CRUD Contract](FINANCE_CRUD_CONTRACT.md)
- [AI API Contract](AI_CONTRACT.md)
