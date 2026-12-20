# SmartBiz — AI-Powered Business Management Platform

[![Live Demo](https://img.shields.io/badge/Live%20Demo-smartbiz--app.vercel.app-blue)](https://smartbiz-app.vercel.app)
[![Backend Tests](https://img.shields.io/badge/backend%20tests-78%20passed-brightgreen)](#testing)
[![AI Tests](https://img.shields.io/badge/AI%20tests-12%20passed-brightgreen)](#testing)
[![Frontend Tests](https://img.shields.io/badge/frontend%20tests-27%20passed-brightgreen)](#testing)
[![License](https://img.shields.io/badge/license-MIT-green)](LICENSE)

SmartBiz is a full-stack evolution of the legacy Billing Management System into a modular, secure, AI-enabled SaaS platform. It helps small businesses manage products, stock, billing, payments, expenses, reports, and AI-assisted business insights in one place.

**Live application:** https://smartbiz-app.vercel.app

No shared public admin account is provided. Each new user creates their own account and workspace, and business data is isolated per tenant.

---

## What Problem Does SmartBiz Solve?

Small businesses often track billing in spreadsheets or a single static billing page. This creates several common problems:

| Problem | How SmartBiz solves it |
| --- | --- |
| Sales, stock, and customer data live in separate places | One connected workspace: products, inventory, customers, invoices, payments, and expenses |
| Stock counts go wrong after sales and cancellations | An inventory ledger records opening stock, stock-in, stock-out, adjustments, sale deduction, and cancellation returns |
| Manual invoices and reports take time | POS checkout with sequential invoices, tax calculation, and downloadable PDF invoices |
| No clear view of profit or GST | Dashboard, analytics, and PDF/XLSX exports for sales, profit, GST, inventory, expenses, and customers |
| Owners cannot see future demand | AI service forecasts revenue and SKU demand, flags stockout risk and low stock, and finds revenue/expense anomalies |
| One login sees everyone's data | Multi-tenant workspaces with `OWNER`, `ADMIN`, and `STAFF` roles; data is isolated per business and staff cannot see cost prices |
| Static frontend is hard to secure and extend | Separate React SPA, Spring Boot API, FastAPI AI service, and PostgreSQL database with JWT, CSRF, and refresh-token rotation |

---

## Architecture Overview

![SmartBiz architecture](docs/diagrams/architecture.svg)

| Layer | Directory | Stack |
| --- | --- | --- |
| Frontend SPA | `/frontend` | React 18, TypeScript, Vite, Tailwind CSS, React Router, Axios, Vitest |
| Core Backend | `/backend` | Java 21 (target), Spring Boot 3.4.5, Spring Web, Data JPA, Security, Validation, Flyway, PostgreSQL, JUnit 5 |
| AI Service | `/ai-service` | Python, FastAPI, Pydantic, Uvicorn, Pytest |
| Local infrastructure | `/` | Docker Compose, PostgreSQL 16, Nginx |

The frontend sends requests to `/api/v1`. The backend checks authentication, CSRF, roles, and tenant ownership on every request. The backend calls the AI service over a private network with a shared service key. Only the backend connects to PostgreSQL.

---

## Legacy Preservation Notice

The original static Billing Management application (`index.html`, `style.css`, `app.js`, `auth.js`, `products.js`, `sales.js`, `bills.js`, `reports.js`) is preserved untouched on branch `backup/legacy-billing-v1` (baseline commit `34598c2`) and remains unmodified at the repository root during the Phase 1 foundation build.

---

## Product Screenshots & Live Preview

All screenshots below are captured from the live SmartBiz production app at https://smartbiz-app.vercel.app. They show a demo workspace with demo business data.

### Dashboard

<img src="docs/screenshots/03-dashboard.png" alt="SmartBiz dashboard with sales, expenses, profit, and stock summary" width="900" />

The main dashboard shows total sales, net revenue, net profit, GST collected, invoice status, customers, and low-stock alerts for the selected period.

### Login and Registration

| Sign in | Create account |
| --- | --- |
| <img src="docs/screenshots/01-login.png" alt="SmartBiz sign in page" width="440" /> | <img src="docs/screenshots/02-register.png" alt="SmartBiz create account page" width="440" /> |
| Users sign in with their email and password. | New users create their own account and workspace without a shared admin login. |

### Business Management

| Customers | Expenses |
| --- | --- |
| <img src="docs/screenshots/11-customers.png" alt="SmartBiz customers directory" width="440" /> | <img src="docs/screenshots/13-expenses.png" alt="SmartBiz expense management page" width="440" /> |
| Add and manage customer profiles, contact details, GSTIN and state information, and purchase history. | Record operating expenses, filter by category and date, and view or cancel expense records. |

### Products and Inventory

<img src="docs/screenshots/04-products.png" alt="SmartBiz products catalog" width="900" />

The product catalog shows SKU, barcode, price, tax rate, unit, reorder threshold, and stock status for each product.

<img src="docs/screenshots/12-inventory.png" alt="SmartBiz inventory and stock ledger" width="720" />

The inventory ledger tracks opening stock, stock in, stock out, adjustments, sale deduction, cancellation returns, low-stock status, and the full movement history.

### Billing and POS

| Sales and POS | Invoices |
| --- | --- |
| <img src="docs/screenshots/08-sales-pos.png" alt="SmartBiz sales and POS checkout page" width="440" /> | <img src="docs/screenshots/09-invoices.png" alt="SmartBiz bills and invoices page" width="440" /> |
| The POS checkout builds a customer cart, calculates GST, deducts stock, and records payment at checkout. | The invoice list shows issued, paid, and cancelled invoices with balance, status, and PDF download. |

<img src="docs/screenshots/10-payments.png" alt="SmartBiz payment history page" width="900" />

Payment history records full and partial payments with payment method, reference code, status, and who recorded the payment.

### Analytics and Reports

<img src="docs/screenshots/14-reports.png" alt="SmartBiz reports and business analytics page" width="820" />

Reports cover sales, profit and expenses, GST, inventory, and customer analytics. Each report can be exported as PDF or XLSX.

### AI Insights

<img src="docs/screenshots/15-ai-insights.png" alt="SmartBiz AI insights and forecasting page" width="900" />

AI Insights shows revenue forecasts, SKU demand and stockout risk, low-stock predictions, trends, and revenue or expense anomalies. A new business shows `INSUFFICIENT_DATA` until enough sales history exists.

### Mobile Responsive View

| Sign in | Dashboard | Products |
| --- | --- | --- |
| <img src="docs/screenshots/05-mobile-login.png" alt="SmartBiz mobile sign in page" width="260" /> | <img src="docs/screenshots/06-mobile-dashboard.png" alt="SmartBiz mobile dashboard" width="260" /> | <img src="docs/screenshots/07-mobile-products.png" alt="SmartBiz mobile products page" width="260" /> |
| Mobile sign in with a single-column form. | Mobile dashboard with stacked key metrics. | Mobile product catalog with touch-friendly cards. |

The app adapts to mobile screens with a responsive navigation menu, stacked cards, and scrollable tables.

---

## Features

- **Self-service registration and onboarding**: create an account, then create a business profile or provide the business name during registration.
- **Multi-tenant access control**: `OWNER`, `ADMIN`, and `STAFF` roles with per-business data isolation. Staff cannot see cost prices or cost valuation.
- **Product and category management**: SKU, barcode, pricing, tax rate, unit, reorder threshold, active/inactive state.
- **Inventory ledger**: opening stock, stock in, stock out, adjustments, sale deduction, cancellation return, low-stock status, and movement history.
- **Customers**: contact details, customer code, GSTIN/state information, purchase history, active/inactive state.
- **Sales and POS**: checkout with customer, quantity, discounts, stock deduction, sequential invoices, and tax calculation.
- **Invoices and PDF**: issued, partially paid, paid, draft, issued, and cancelled invoice states; downloadable PDF invoices.
- **Payments**: partial and full payments with payment method, reference code, notes, and history.
- **Expenses**: create, update, list, filter, and cancel operating expenses.
- **Dashboard and analytics**: sales, net revenue, expenses, profit, invoice status, customer counts, low stock, trends, product performance, GST, inventory, and customer analytics.
- **Reports and exports**: PDF and XLSX exports for sales, profit, GST, inventory, expenses, and customers.
- **AI insights and forecasting**: sales revenue forecast, SKU demand and stockout risk, low-stock alerts, trend detection, and revenue/expense anomaly detection. A new business needs at least 7 days of sales history for revenue forecasting and 14 days for anomaly detection; until then the UI shows a clear `INSUFFICIENT_DATA` state.
- **Security**: JWT access tokens kept in memory, refresh-token rotation with `HttpOnly` cookies, CSRF protection, secure production cookies, security headers, login/registration rate limits, and server-side role checks.

---

## Technology Stack

| Layer | Stack |
| --- | --- |
| Frontend | React 18, TypeScript, Vite, Tailwind CSS, React Router, Axios, Vitest |
| Backend | Java 21, Spring Boot 3.4.5, Spring Web, Spring Security, Data JPA, Validation, Flyway, PostgreSQL driver, OpenPDF, JUnit 5 |
| AI service | Python, FastAPI, Pydantic, Uvicorn, Pytest |
| Local infrastructure | Docker Compose, PostgreSQL 16, Nginx |
| Production hosting | Vercel (frontend and `/api` rewrite), Railway (backend and private AI service), Supabase PostgreSQL |

---

## Registration and First-Time Use

1. Open https://smartbiz-app.vercel.app. Unauthenticated visitors are sent to the sign-in page.
2. Select **Create account**.
3. Enter your full name, email, password (at least 8 characters), and optionally a business name.
4. If you did not enter a business name, complete **Business Onboarding** to set the business name, currency, default tax rate, invoice prefix, and address.
5. Open **Products** or **Categories** to add your catalog. Opening stock is recorded automatically.
6. Add **Customers**, then use **Sales & POS** to create an invoice or **Invoices** to manage draft and issued invoices.
7. Record payments from the invoice or **Payments** page.
8. Add **Expenses** and review **Dashboard**, **Reports**, and **AI Insights**.
9. Invite teammates from **Settings** with `ADMIN` or `STAFF` roles. Only `OWNER` accounts can grant ownership or change member roles.

New accounts start with their own empty workspace. Existing businesses and customer data are never shared between tenants.

---

## Local Setup

### Prerequisites

- Docker Desktop or Docker Engine with Docker Compose
- Node.js 20+ and npm for running the frontend directly
- Java 21 for running the backend directly
- Python 3.11+ for running the AI service directly

### 1. Configure environment variables

Copy the template and replace every `CHANGE_ME_*` placeholder with your own local values. Never commit `.env`.

```bash
cp .env.example .env
```

The container stack reads `.env` through `--env-file .env`:

```bash
docker compose --env-file .env up --build
```

Local endpoints:

- Frontend: `http://localhost:5173`
- Backend health: `http://localhost:8080/api/v1/health`
- AI service health: `http://localhost:8000/health`

### 2. Run services individually

#### Frontend

```bash
cd frontend
npm install
npm run dev       # Vite dev server on http://localhost:5173, proxies /api to localhost:8080
npm test          # Vitest suite
npm run build     # TypeScript check and production build
```

#### Backend

Start PostgreSQL locally, then run with the `dev` profile, or use the `local` profile for H2:

```bash
cd backend
./mvnw test                 # Windows: .\mvnw.cmd test
./mvnw spring-boot:run      # Windows: .\mvnw.cmd spring-boot:run
```

Production profile notes (`SPRING_PROFILES_ACTIVE=prod`):

- [application-prod.yml](backend/src/main/resources/application-prod.yml) forces `Secure` cookies and enables `server.forward-headers-strategy=framework`.
- Terminate TLS at the reverse proxy or platform edge and forward `X-Forwarded-Proto: https` and `Host`.
- Set secure values for `JWT_SECRET`, `INTERNAL_SERVICE_KEY`, `POSTGRES_PASSWORD`, and the allowed HTTPS origins in `CORS_ALLOWED_ORIGINS`.
- `JWT_SECRET` must be at least 32 characters.

#### AI Service

```bash
cd ai-service
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8000
pytest -v
```

---

## Environment Variable Names

Never commit real secrets. The list below contains names only; see `.env.example` for local placeholder values.

### PostgreSQL and backend

| Variable | Purpose |
| --- | --- |
| `POSTGRES_DB` | Local PostgreSQL database name |
| `POSTGRES_USER` | Local PostgreSQL user |
| `POSTGRES_PASSWORD` | Local PostgreSQL password (secret) |
| `POSTGRES_PORT` | Local database port |
| `SPRING_PROFILES_ACTIVE` | Active Spring profile (`dev`, `local`, or `prod`) |
| `BACKEND_PORT` | Local backend port |
| `SERVER_PORT` | Runtime backend port when set by the platform |
| `FORWARD_HEADERS_STRATEGY` | Forwarded-header handling for local/prod profiles |
| `DB_HOST` | PostgreSQL host |
| `DB_PORT` | PostgreSQL port |
| `DB_SSL_MODE` | PostgreSQL SSL mode (`prefer`, `require`, or future `verify-full`) |
| `DB_POOL_MAX_SIZE` | Hikari maximum pool size |
| `DB_POOL_MIN_IDLE` | Hikari minimum idle connections |
| `CORS_ALLOWED_ORIGINS` | Allowed frontend origins |
| `JWT_SECRET` | JWT signing key, at least 32 characters (secret) |
| `JWT_ACCESS_EXPIRATION_MS` | Access token lifetime in milliseconds |
| `JWT_REFRESH_EXPIRATION_MS` | Refresh token lifetime in milliseconds |
| `JWT_COOKIE_SECURE` | Secure flag for local development cookies |
| `CSRF_COOKIE_SECURE` | Secure flag for local development CSRF cookie |
| `TRUSTED_PROXY_CIDRS` | Optional verified proxy CIDR allowlist for forwarded headers |
| `EDGE_CLIENT_IP_HEADER` | Optional `X-Real-IP` edge mode for Railway public edge only |

### AI service and backend-to-AI connection

| Variable | Purpose |
| --- | --- |
| `AI_SERVICE_ENV` | AI service environment name |
| `AI_SERVICE_PORT` | Local AI service port |
| `AI_LOG_LEVEL` | AI service log level |
| `INTERNAL_SERVICE_KEY` | Shared backend-to-AI service key (secret) |
| `AI_SERVICE_URL` | Backend URL for the AI service |
| `AI_SERVICE_CONNECT_TIMEOUT_MS` | AI connection timeout |
| `AI_SERVICE_READ_TIMEOUT_MS` | AI read timeout |

### Frontend

| Variable | Purpose |
| --- | --- |
| `FRONTEND_PORT` | Local frontend container port |
| `VITE_API_BASE_URL` | API base path used by the browser; defaults to `/api/v1` |

Production deployment values and operations details are in [docs/PRODUCTION_OPERATIONS_RUNBOOK.md](docs/PRODUCTION_OPERATIONS_RUNBOOK.md). A separate, not-yet-deployed PostgreSQL TLS `verify-full` proposal is in [docs/POSTGRES_TLS_VERIFY_FULL_PROPOSAL.md](docs/POSTGRES_TLS_VERIFY_FULL_PROPOSAL.md).

---

## Testing

```bash
# Backend
cd backend
./mvnw test

# AI service
cd ai-service
python -m pytest -q

# Frontend
cd frontend
npm test -- --run
npm run build
```

---

## Documentation

- [Production Operations Runbook](docs/PRODUCTION_OPERATIONS_RUNBOOK.md) — architecture, deployment, roles, backups, security and troubleshooting
- [PostgreSQL TLS `verify-full` Proposal](docs/POSTGRES_TLS_VERIFY_FULL_PROPOSAL.md) — proposed certificate validation rollout and rollback plan (not deployed)
- [API requirements](API_REQUIREMENTS.md), [database design](DATABASE_DESIGN.md), and [system architecture](SYSTEM_ARCHITECTURE.md) — design references
- [Phase 1](PHASE_1_REPORT.md), [Phase 2](PHASE_2_REPORT.md), [Phase 3](PHASE_3_REPORT.md), [Phase 4](PHASE_4_REPORT.md), and [Phase 5](PHASE_5_REPORT.md) reports — implementation history
- [AI documentation](PHASE_5_AI_DOCUMENTATION.md) — AI service architecture, authentication, and limitations

---

## License

MIT © 2026 Devanshu Raut
