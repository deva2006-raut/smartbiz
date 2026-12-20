# SmartBiz — Production Operations Runbook (As-Built)

This runbook describes the current implementation. It does not repeat the early design specifications. The older root documents (`SYSTEM_ARCHITECTURE.md`, `DATABASE_DESIGN.md`, `API_REQUIREMENTS.md`) are preserved as design history; where they differ from this runbook or the Phase 2–5 documents, the as-built code and this runbook are authoritative.

## 1. Current Architecture

| Layer | Implementation | Runtime |
| --- | --- | --- |
| Frontend SPA | React 18, TypeScript, Vite, Tailwind CSS, React Router, Axios | Vercel (`smartbiz-app.vercel.app`) |
| Core API | Java 21 target, Spring Boot 3.4.x, Spring Security, JPA, Flyway | Railway (`backend-production-b64a6a41.up.railway.app`) |
| AI service | Python, FastAPI, Pydantic v2, Uvicorn | Railway (`ai-service-production-e8b53119.up.railway.app`) |
| Database | PostgreSQL / Supabase, Flyway V1–V5 | Supabase |
| Proxy | Vercel rewrites `/api/:path*` to the Railway backend | Vercel |

Key boundaries:

- The browser calls the core API only. The access token is kept in memory; the refresh token is in an HttpOnly cookie.
- The backend extracts the active business from the verified membership/JWT context. The frontend and AI service do not read the database directly.
- The backend sends aggregated, non-PII data to the AI service. The AI service is protected by a shared internal service key header.
- The legacy static billing application at the repository root is preserved on `backup/legacy-billing-v1` and is not part of the current runtime.

## 2. Local Setup

Refer to `README.md` for the full commands. Quick reference:

- Full stack (Docker Compose): copy `.env.example` to `.env`, fill placeholders, then run `docker compose --env-file .env up --build`.
- Frontend: `cd frontend && npm install && npm run dev` (Vite proxies `/api` to port 8080).
- Backend: `cd backend && ./mvnw test` or `./mvnw spring-boot:run` with PostgreSQL, or use the `local`/`test` profiles (H2).
- AI: `cd ai-service && pip install -r requirements.txt && pytest -q`, then `uvicorn app.main:app --port 8000`.

Local checks must not point at production credentials or production databases.

## 3. Environment Variables (Names and Purpose Only)

Never commit real values. `.env` and `.env.local` are ignored. Values are configured in the hosting dashboards or an untracked local `.env`.

### Backend (Railway / Spring Boot)

| Name | Purpose |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | Use `prod` in production. The `prod` profile forces `Secure` cookies and enables forwarded-header handling. |
| `SERVER_PORT` | HTTP listen port (default `8080`). |
| `FORWARD_HEADERS_STRATEGY` | Forwarded header strategy (default `framework`; `prod` sets `framework`). |
| `DB_HOST`, `DB_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | PostgreSQL connection settings. |
| `DB_SSL_MODE` | PostgreSQL `sslmode` in the `prod` profile (default `prefer`; use the Supabase-required mode). |
| `DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE` | Hikari pool size in `prod` (defaults `5` and `1`; connection timeout is fixed at 15 seconds). |
| `JWT_SECRET` | HMAC-SHA256 signing secret; must be at least 32 bytes. Startup fails if it is missing or too short. |
| `JWT_ACCESS_EXPIRATION_MS`, `JWT_REFRESH_EXPIRATION_MS` | Access and refresh token lifetimes. |
| `JWT_COOKIE_SECURE`, `CSRF_COOKIE_SECURE` | Local HTTP cookie overrides only; the `prod` profile enforces `true` and rejects insecure values at startup. |
| `CORS_ALLOWED_ORIGINS` | Comma-separated allowed browser origins (include the Vercel production origin, without a path). |
| `AI_SERVICE_URL` | Base URL of the AI service. |
| `INTERNAL_SERVICE_KEY` | Shared service-to-service key sent to the AI service. Must match the AI service key exactly. |
| `AI_SERVICE_CONNECT_TIMEOUT_MS`, `AI_SERVICE_READ_TIMEOUT_MS` | AI connect/read timeouts (defaults `3000` / `8000`). |

### AI Service (Railway / FastAPI)

| Name | Purpose |
| --- | --- |
| `INTERNAL_SERVICE_KEY` | Required value for `X-Internal-Service-Key`. Must match the backend value. |
| `AI_SERVICE_ENV` | Environment label (for example `production`). |
| `AI_LOG_LEVEL` | Log level. |
| `AI_SERVICE_PORT` | Local/Docker Compose port mapping; the Uvicorn listen port is supplied by the service start command. |

### Frontend (Vercel / Vite)

| Name | Purpose |
| --- | --- |
| `VITE_API_BASE_URL` | Browser API base. Default is `/api/v1`, which uses the Vercel rewrite. Only `VITE_*` values are exposed to the browser; never put secrets in them. |
| `FRONTEND_PORT` | Docker Compose host port mapping only. |

## 4. Database Setup and Flyway Migrations

- The database schema is owned by Flyway in `backend/src/main/resources/db/migration`. JPA uses `ddl-auto: validate`; the application does not create tables.
- Migrations currently in the repository:
  - `V1__init_foundation.sql` — foundation/schema baseline.
  - `V2__phase2_auth_and_core_schema.sql` — users, businesses, memberships, refresh tokens, audit data.
  - `V3__phase3_product_inventory.sql` — categories, products, inventory transactions and stock constraints.
  - `V4__phase4_pos_billing_invoices.sql` — invoices, invoice items, payments, idempotency and snapshot fields.
  - `V5__phase5_analytics_expenses.sql` — expenses, analytics indexes and related constraints.
- Flyway runs automatically on backend startup. Do not edit an applied migration; add a new versioned migration.
- Migrations are not RLS remediation. The repository does not apply Row Level Security. `docs/RLS_REMEDIATION_PROPOSED.sql` is a proposal only and must not be run without explicit approval and review.
- Apply no migration to production without approval. Test migrations against an isolated PostgreSQL database (not H2 alone) before release.

## 5. API Documentation and Roles

### API References

- Core API base path: `/api/v1`. Errors use RFC 7807 `ProblemDetail` with `errors[]` validation details.
- Authentication: `POST /api/v1/auth/register`, `/login`, `/refresh`, `/logout`, `GET /api/v1/auth/me`.
- Phase API references: `PHASE_3_API_DOCUMENTATION.md`, `PHASE_4_API_DOCUMENTATION.md`, `PHASE_5_API_DOCUMENTATION.md`.
- AI internals: `PHASE_5_AI_DOCUMENTATION.md` (`/internal/v1/ai/forecast`, `/internal/v1/ai/insights`; `/health`).
- Health: backend `GET /api/v1/health` (includes database status); AI `GET /health`.
- Export formats: invoice PDF, GST/analytics XLSX and CSV. The older `API_REQUIREMENTS.md` describes early endpoint names and roles (`ADMIN`/`MANAGER`/`CASHIER`) that were replaced by the implemented `OWNER`/`ADMIN`/`STAFF` model.

### As-Built Role Matrix

| Area | OWNER | ADMIN | STAFF |
| --- | --- | --- | --- |
| Business profile view, member list | Yes | Yes | Yes |
| Update business profile | Yes | Yes | No |
| Add member | Yes (including OWNER) | Yes (cannot add OWNER) | No |
| Change member role | Yes (last-owner guard applies) | No | No |
| Categories: list/get | Yes | Yes | Yes |
| Categories: create/update/delete | Yes | Yes | No |
| Products: list/get | Yes | Yes | Yes; cost price `null` |
| Products: create/update/delete | Yes | Yes | No |
| Inventory: view overview/transactions | Yes | Yes | Yes; cost value `null` |
| Inventory: stock-in/out | Yes | Yes | Yes |
| Inventory: adjustment | Yes | Yes | No |
| Customers: list/get/create/update | Yes | Yes | Yes |
| Customers: delete | Yes | Yes | No |
| POS: sellable products and checkout | Yes | Yes | Yes; no discounts, cost price `null` |
| Invoices: list/get/create/issue/PDF, record payment | Yes | Yes | Yes; cost fields redacted; direct payment follows the same business scope |
| Invoices: cancel | Yes | Yes | No |
| Payments: list | Yes | Yes | Yes |
| Expenses: list/get/create | Yes | Yes | Yes |
| Expenses: update/cancel | Yes | Yes | No |
| Analytics (sales, profit, GST, customers, expenses, trends, top products) and exports | Yes | Yes | No |
| Inventory analytics/export | Yes | Yes | Yes; cost fields `null` |
| AI forecast/insights | Yes | Yes | No |

All business endpoints require an active membership in the business selected by the verified token context. Cross-business IDs return 403 or 404.

## 6. Deployment Instructions

Do not commit, push, redeploy or change hosting configuration without explicit approval.

### Vercel (Frontend)

- Root `vercel.json` defines install/build/output for the `frontend/` app, rewrites `/api/:path*` to the Railway backend, rewrites SPA routes to `index.html`, adds security headers, and disables rewrite caching.
- `frontend/vercel.json` is the equivalent configuration for a project whose root directory is `frontend/`. Keep both in sync if routes or headers change.
- Set `VITE_API_BASE_URL=/api/v1` unless a different base URL is required at build time.
- Verify the deployed bundle matches the tested commit. Old JavaScript/CSS asset hashes mean the new build is not live.

### Railway (Backend and AI)

- Backend service: set `SPRING_PROFILES_ACTIVE=prod`, database values, `JWT_SECRET`, `CORS_ALLOWED_ORIGINS` (Vercel origin), `AI_SERVICE_URL`, and `INTERNAL_SERVICE_KEY`. The service listens on `SERVER_PORT` (default 8080). Flyway runs at startup.
- AI service: set the same `INTERNAL_SERVICE_KEY`, plus `AI_SERVICE_ENV` and `AI_LOG_LEVEL`. Start command must listen on the platform-assigned port; health path is `/health`.
- TLS is terminated by the platform/reverse proxy. Confirm `X-Forwarded-Proto: https` reaches the backend and that the `prod` profile is active so cookies are `Secure`.
- Configure platform health checks to `/api/v1/health` for the backend and `/health` for AI.

### Pre-Release Gate (Local, Approved Environment)

1. Backend: `./mvnw test` (must pass).
2. Frontend: `npm test -- --run` and `npm run build` (must pass).
3. AI: `python -m pytest -q` (must pass).
4. Verify headers, cookies, CORS, CSRF and tenant isolation on the deployed candidate URL.
5. Verify the live frontend asset hashes match the build from the candidate commit.
6. Verify AI service health and an authenticated forecast/insights call succeed through the backend.

### Rollback

- Frontend: promote the previous known-good Vercel deployment after approval.
- Backend/AI: promote the previous Railway deployment after approval.
- Database: Flyway migrations are forward-only by default. Do not edit applied migrations. A schema rollback requires an approved forward-fix migration or an approved restore plan (see Section 7).

## 7. Backup and Recovery

### Current State

Repository inspection confirms no backup job or recovery script is committed. Backup configuration, retention, PITR availability and restore permission depend on the Supabase plan and dashboard, which were not accessible during this audit. Treat production backup readiness as unverified until confirmed and restore-tested.

### Backup Plan (Target)

- Enable automated daily logical backups of the production database, plus point-in-time recovery if the plan supports it.
- Keep backups encrypted at rest and in a separate location from the primary database. Limit access to database administrators. Never store dumps, credentials or connection strings in Git or chat.
- Cover the full database (`pg_dump --format=custom`) so schema, data and Flyway history are captured together. Use a dedicated backup role with read-only access.
- Retention: at least 30 daily copies, with a monthly copy kept longer if required by policy.
- Monitor backup job failures and alert on missed or failed runs.

### Restore Test Plan (Non-Production Only)

Never overwrite or restore over production data. Run this plan in a separate, isolated test PostgreSQL/Supabase project.

1. Create an isolated test PostgreSQL 16 database (or separate Supabase test project). Do not use the production connection string or production project.
2. Take a fresh production backup using the approved backup role, or use an existing verified backup. Record its checksum and timestamp.
3. Restore the dump into the isolated test database. Confirm the restore exits with success and that the Flyway schema history matches the production version list.
4. Point a temporary backend instance at the test database with the `prod` profile settings except for a test-only database URL. Confirm startup with `ddl-auto: validate` passes.
5. Run smoke checks: health endpoint DB status, login for a test account, tenant isolation (a second business cannot read the first business's data), invoice totals and GST, payment totals, inventory balances, analytics and export generation.
6. Compare row counts and key totals between the backup source and restored database. Record the achieved restore time (RTO) and the age of the newest usable backup (RPO).
7. Destroy the isolated test database after the test. Record the result and date. Any production restore requires explicit approval and the provider's recovery runbook.

## 8. Troubleshooting

| Symptom | Checks |
| --- | --- |
| AI forecast/insights return 401 or `UNAVAILABLE` | Confirm `INTERNAL_SERVICE_KEY` matches on backend and AI (no trailing spaces), check AI `/health`, and confirm the backend `AI_SERVICE_URL` points to the deployed AI service. Local fallback returns `status: UNAVAILABLE` instead of failing the request. |
| Login succeeds but page reload asks for login | Check the `smartbiz_refresh_token` cookie (`HttpOnly`, `Secure`, `SameSite=Strict`, path scoped) and `XSRF-TOKEN` cookie. In production confirm HTTPS, `SPRING_PROFILES_ACTIVE=prod`, and forwarded-proto handling. After logout, the session hint is cleared by design. |
| Refresh or logout returns 403 | The `X-XSRF-TOKEN` header must match the readable `XSRF-TOKEN` cookie. A missing/invalid CSRF token is rejected. |
| Browser CORS error from the Vercel origin | Confirm the Vercel origin (scheme + host, no trailing slash) is in `CORS_ALLOWED_ORIGINS`. Local origins must not be the only configured value in production. |
| Backend health `DOWN` | Check database connectivity, credentials, SSL mode and Supabase availability. Flyway or JPA validation failure prevents startup. |
| Vercel proxy `/api/v1/health` fails while Railway health passes | Check the Vercel rewrite destination, backend availability and `x-vercel-enable-rewrite-caching`. |
| Login loops or stale session hint | Clear browser site data for the app domain. The frontend clears a stale hint when refresh returns 401. |
| Headers missing after deploy | Confirm the deployment actually used the latest `vercel.json`; cached or old Vercel deployments will not show new headers. |
| Flyway validation error | Do not edit applied migrations. Compare `flyway_schema_history` with repository migrations and ship a new versioned migration. |
| Database API exposure concern | RLS is not applied in the repository migrations. Keep the Supabase Data API disabled or restricted until an approved RLS/grants change is applied and verified. |

## 9. Open Business Rules and Hardening Notes

### Future-dated expenses

Current behavior: `POST /api/v1/expenses` and `PUT /api/v1/expenses/{id}` accept any valid `incurredOn` date, including dates in the future. The database has no future-date constraint. No restriction is applied until the product owner approves one rule.

**Option A: Future expense dates allowed (current behavior)**

- Accounting: supports accrual accounting, prepaid expenses, advance rent, annual subscriptions and planned costs. The expense belongs to the period selected by the user, not the period when it was entered.
- Business impact: users can record known future obligations and see them in future-period analytics. Future-dated expenses do not reduce current-period profit unless the user selects a range that includes that future date.
- Risks: users can mistype a year and distort future reports. Reports need a clear distinction between realized and planned expenses. Existing future-dated records remain editable.
- Required controls if kept: show future dates clearly in the UI, add a planned/committed flag or report filter, and validate date ranges in reports.

**Option B: Future expense dates rejected**

- Accounting: matches a cash-basis or realized-expense policy. Only costs incurred on or before today can be recorded.
- Business impact: blocks accrual, prepaid and advance-expense workflows. Users must wait until the expense date to record it, or use a separate planning feature. Existing future-dated records would fail validation on edit unless a migration or grace rule is added.
- Risks: users may enter the wrong date to work around the block, which hides the real obligation. Timezone boundaries must use the business timezone, not the server timezone.
- Required controls if chosen: reject `incurredOn` after today in the business timezone with HTTP 400, document the rule, and decide how to handle existing future-dated rows before release.

Recommendation: choose Option A if SmartBiz supports accrual or planned expenses; choose Option B only if the product is explicitly cash-basis. Do not change validation until the product owner approves one option.

### Auth rate limiting

`AuthRateLimiter` now stores counters through the `RateLimitStore` abstraction. The default implementation is `InMemoryRateLimitStore` (per backend instance). It limits failed logins by client IP and IP+account, and registration attempts by client IP. Limits and privacy behavior are unchanged: login IP 30 failures per 300 seconds, IP+account 10 failures per 900 seconds, and registration 20 attempts per 3600 seconds. Account keys use a SHA-256 hash of the normalized email; the store never receives raw emails or passwords.

- `InMemoryRateLimitStore` uses `ConcurrentHashMap.compute` so each check-and-increment or increment is atomic per key. Windows expire after the configured interval, and expired entries are cleaned up when the map grows.
- `RateLimitStoreTest` covers concurrent `tryAcquire` (exactly the configured number of allowed requests), concurrent `increment` (unique sequential counts), fixed-window expiry, `Retry-After` rounding, and `reset`.
- Counters reset on restart and are not shared between replicas. With N backend replicas, each replica keeps its own counters, so an attacker can get up to N times the configured attempts and a request blocked on one replica may succeed on another. The repository has no Railway replica configuration; confirm the Railway service replica count before scaling.

Shared-store Redis design (not implemented, no dependency or paid infrastructure added):

- Add a `RedisRateLimitStore` implementation behind an explicit property/profile, for example `smartbiz.security.rate-limit.store=redis` and `REDIS_URL`. Keep `InMemoryRateLimitStore` as the default.
- Use one Lua script per key so check-and-increment and expiry are atomic: read the counter and TTL, return the current count and remaining TTL, increment only when below the limit, and set `PEXPIRE` on the first write. Keep the same fixed-window limits, key types, hashed account keys and `Retry-After` responses.
- Use a key prefix such as `smartbiz:ratelimit:<environment>:<type>:<key>` and a TTL equal to the window. Never store raw emails or passwords.
- Decide fail-open or fail-closed behavior for Redis outages. Fail-closed protects login but can block all users during an outage; fail-open keeps login available but removes the limit.
- Add Redis integration tests against an isolated test Redis/Testcontainers instance before enabling it. No Redis adapter is enabled in this repository because no Redis test instance or approved infrastructure is available.
- Compatibility and cost: Railway can host a managed Redis/Key Value service in the same project and private network, so the backend can reach it with `REDIS_URL` without exposing it publicly. This adds a new service, secret and startup dependency. Railway usage-based pricing depends on the current plan and memory/usage; confirm the live cost in the Railway dashboard before approval. No paid Redis service was provisioned.

### Reverse proxy security

- `application.yml` and `application-prod.yml` set `server.forward-headers-strategy: framework`. Spring registers `ForwardedHeaderFilter`, which trusts `X-Forwarded-Proto`, `X-Forwarded-Host`, `X-Forwarded-Port`, `X-Forwarded-Prefix` and `Forwarded` from any caller that can reach the backend. Keep it for HTTPS scheme detection; do not use forwarded host values for security decisions without host validation.
- `ForwardedHeaderFilter` can replace `getRemoteAddr()` with `X-Forwarded-For`. `ClientIpResolver` unwraps servlet request wrappers and reads the original TCP peer and original headers so that filter cannot spoof the limiter input.
- `ClientIpResolver` has two explicit modes. By default both `smartbiz.security.trusted-proxy-cidrs` and `smartbiz.security.edge-client-ip-header` are empty, so it uses the original TCP peer and ignores forwarding headers. `ProxyHeaderRateLimitIntegrationTest` verifies spoofed headers do not bypass limits in this default mode.
- `TRUSTED_PROXY_CIDRS` (mapped to `smartbiz.security.trusted-proxy-cidrs`) remains available for a proxy whose peer range is verified. Only when the direct peer is inside that allowlist does it parse the rightmost untrusted `X-Forwarded-For` hop. `ClientIpResolverTest` and `TrustedProxyRateLimitIntegrationTest` cover this mode.
- Railway mode: set `EDGE_CLIENT_IP_HEADER=X-Real-IP` (mapped to `smartbiz.security.edge-client-ip-header`). Railway's public edge overwrites `X-Real-IP`, `X-Forwarded-For`, `X-Forwarded-Proto` and `X-Forwarded-Host` on every public request, so a client cannot spoof them through the public backend domain. Only `X-Real-IP` is accepted; any other configured header name fails startup. Requests over `*.railway.internal` bypass the edge, so only trusted project services may reach the backend port. Never enable this mode behind a proxy that keeps a client-supplied `X-Real-IP`.
- Vercel rewrite traffic reaches Railway through Vercel's dynamic egress pool. Railway logs showed three different Vercel source IP addresses during testing, and Railway does not publish a stable proxy range. In Railway mode the backend sees the Vercel egress IP in `X-Real-IP`, not the browser IP. Do not trust `x-vercel-forwarded-for` or other forwarded headers without an authenticated Vercel origin mechanism.
- Account login limit: failed logins are counted per account globally, without including client IP in the key (`login:account:<sha256(email)>`). Changing proxy IPs, `X-Forwarded-For`, or `X-Real-IP` cannot reset this limit. A successful login resets only that account's failure count. The 10-failure/900-second limit means an attacker can temporarily lock a targeted account; this is the accepted tradeoff for enforcing account limits when client IP is not trustworthy.
- IP limits remain separate (`login:ip:<ip>` and `register:ip:<ip>`). Under Vercel rewrite traffic, the registration IP limit can be split across Vercel's dynamic egress IPs. The account login limit still protects login attempts. Do not guess or hard-code Vercel or Railway proxy CIDRs.
- Live verification after the fix: repeated failed logins for one synthetic account returned HTTP 429 with `Retry-After`, including through the Vercel proxy and with changing forwarding headers. Direct requests with spoofed headers still hit the shared IP bucket after repeated failures.
- Direct backend access remains possible: `GET https://backend-production-b64a6a41.up.railway.app/api/v1/health` returns HTTP 200. The backend public domain is needed by the Vercel rewrite. Keep authentication, CSRF, and rate limits enforced.
- Local Docker Nginx (`docker/nginx.conf`) sets `X-Real-IP $remote_addr` and `X-Forwarded-For`. Local development leaves `EDGE_CLIENT_IP_HEADER` empty. If testing edge-header mode behind local Nginx, configure it only where Nginx is the trusted local edge.

### PDF Unicode rendering

OpenPDF 3.0.5 is now used for invoice and report PDF generation. `UnicodePdfRenderer` uses OpenPDF `GlyphLayoutManager` with `setWriteActualText(true)` so the JDK text layout engine shapes Devanagari and the PDF carries `/ActualText` for extraction. Mukta Regular remains embedded from `backend/src/main/resources/fonts/Mukta-Regular.ttf` with its OFL license.

- Shaping and currency: visual checks of synthetic Hindi/Marathi invoice and report pages at 150 DPI confirmed correct conjuncts for `श्री`, `गणेश`, `ट्रेडर्स`, `ग्राहक`, `कृष्णा`, `मूर्ती`, `स्मार्टबिझ`, `विक्री` and `हिन्दी`. `₹` renders as the rupee sign. The previous PDFBox 3.0.3 output showed `?` for Devanagari and `INR` instead of `₹`.
- Layout: invoice items and totals use fixed-column `ColumnsLine` cells and rules instead of padded Courier text. Item names are left-aligned; quantity, price, GST, tax and total columns are right-aligned and stay aligned with proportional Mukta text. Report columns use fixed equal-width cells with rules.
- Pagination: table headers repeat on continuation pages for both invoices and reports. Page footers show `Page X of Y`. Multi-page visual checks confirmed page 1/page 2 headers, totals placement and page numbering.
- Text extraction: PDFBox 3.0.8 (test scope) extracts the expected Hindi, Marathi and `₹` text from the generated PDFs through `/ActualText`. `PdfUnicodeSupportTest` (4 tests) and `PosAndInvoiceIntegrationTest` pass.
- License and compatibility: OpenPDF 3.0.5 is available under LGPL 2.1 or MPL 2.0 and runs on the project's Java version; it brings a transitive Brotli4j dependency. PDFBox 3.0.8 is Apache 2.0 and is now test scope only. No paid license is required. Keep dependency notices with the packaged application.
- Regression gate: the full backend, AI and frontend suites and the frontend production build must pass before release. No production deployment was performed.
