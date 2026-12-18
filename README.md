# Boxaro — Multi-Tenant Inventory & Order Management System

Boxaro is a production-oriented, multi-tenant Inventory and Order Management System built with **Java 21**, **Spring Boot 3.3**, **Spring Data JPA**, **PostgreSQL 16**, **Redis 7**, **Flyway**, **React 18**, and **TypeScript**.

---

## Key Engineering Highlights

- **Inventory Consistency & Concurrency Safeguards**
  - Pessimistic row-level locks (`SELECT ... FOR UPDATE` with 5s lock timeout) on `(tenant_id, product_id, warehouse_id)` inside single `@Transactional` boundaries.
  - Deterministic `(product_id, warehouse_id)` locking order across multi-line shipments and transfers to eliminate deadlocks.
  - Per-product, per-warehouse weighted average cost (`avg_cost`) tracked automatically on receipts and snapshotted as `unit_cost_at_sale` on shipments.
  - Immutable `stock_movements` ledger where `SUM(quantity_delta)` matches `stock_levels.quantity_on_hand`.
- **Multi-Tenancy & Defence-in-Depth Isolation**
  - Shared PostgreSQL schema with `tenant_id` on every tenant-owned table and tenant-leading indexes.
  - Request-scoped `TenantContext` + Hibernate `@Filter("tenantFilter")` + PostgreSQL **Row-Level Security (`FORCE ROW LEVEL SECURITY`)** via `SET LOCAL app.current_tenant` (`V13__row_level_security.sql`).
  - Cross-tenant resource lookups return `404 Not Found` to avoid leaking existence.
- **SQL Indexing & Pagination**
  - Trigram GIN search (`pg_trgm`) on product names, partial indexes for low-stock sweeps (`WHERE quantity_on_hand <= low_stock_threshold`), and keyset pagination on append-only tables (`stock_movements`, `audit_logs`).
- **Automated Low-Stock Alerts & Transactional Outbox**
  - `@TransactionalEventListener(AFTER_COMMIT)` evaluates thresholds after stock mutations and inserts deduplicated alerts (`uq_open_alert` partial unique index).
  - Scheduled alert sweep (`LowStockAlertService`), overdue invoice scanner (`InvoiceOverdueScanner`), and `EmailOutboxWorker` with exponential backoff retries (`30s * 2^attempts`, max 5 attempts).
- **Full ERP Lifecycle & Exports**
  - Master data (Categories, Tax Rates, Products, Suppliers, Customers, Warehouses) cached in Redis where read-heavy (never caching stock quantities).
  - Maker-checker approval workflows (`creator cannot approve own document`) across Purchase Orders, Sales Orders, Returns, and Stock Adjustments.
  - Billing: Sales Invoices, Supplier Bills, partial manual Payments (`CASH`, `BANK_TRANSFER`, `UPI`, `CARD`), Credit Notes (refund or apply to open invoice), and PDF invoice rendering (`OpenHTMLtoPDF`).
  - Role-scoped Dashboard, 7 operational/financial Reports with CSV & PDF exports, immutable JSONB Audit Log (`@Aspect`), and Team & Users invites.

---

## Architecture

```
React + TypeScript SPA  ──HTTP/JSON──▶  Spring Boot 3.3 API  ──▶  PostgreSQL 16 (Flyway V1–V13 + RLS)
       (Nginx)                             │     │     └────────▶  Redis 7 (cache, rate limit, JWT denylist)
                                           │     └──────────────▶  SMTP / MailCatcher (email_outbox worker)
                                           └────────────────────▶  OAuth2 (Google / Microsoft SSO)
```

---

## Quick Start (Docker Compose)

From the repository root:

```powershell
docker compose -f infra/docker-compose.yml up -d --build
```

Services started under the `boxaro` stack:

| Service | URL / Port | Purpose |
|---|---|---|
| Frontend SPA (Nginx) | http://localhost | React + TypeScript UI |
| Backend REST API | http://localhost:8080 | Spring Boot 3.3 API |
| Swagger UI / OpenAPI | http://localhost:8080/swagger-ui.html | Interactive API docs (`/v3/api-docs`) |
| MailCatcher | http://localhost:1080 | Dev SMTP UI for invite, alert & email outbox inspection |
| PostgreSQL 16 | `localhost:5432` | Primary database (`boxaro` / `boxaro`) |
| Redis 7 | `localhost:6379` | Cache, rate limiter & JWT denylist |

---

## Role Matrix

| Role | Access Scope |
|---|---|
| `OWNER` | Full tenant control, company settings, team invites (including `ADMIN`), approvals, operations |
| `ADMIN` | All operational workflows, approvals, team invites (except `OWNER`), reports & audit log |
| `WAREHOUSE_MANAGER` | Warehouses, stock thresholds, transfers, adjustments (create), PO receipts, SO shipments, alerts |
| `WAREHOUSE_STAFF` | Execute approved PO receipts, SO shipments, stock transfers, view stock |
| `PURCHASE_OFFICER` | Suppliers, Purchase Orders, Purchase Returns, low-stock alerts & purchase reports |
| `SALES_OFFICER` | Customers, Sales Orders, Sales Returns, sales reports |
| `ACCOUNTANT` | Tax rates, Invoices & Bills, Payments, Credit Notes, all financial reports & audit log |
| `VIEWER` | Read-only access across operational screens & reports |

---

## Running Tests & Checks

Backend unit + Testcontainers (PostgreSQL 16 & Redis 7) integration suites:

```powershell
mvn -f backend/pom.xml test
```

Frontend TypeScript typecheck:

```powershell
cd frontend
npm run typecheck
```

---

## Repository Layout

```
Boxaro/
├── backend/                  # Spring Boot modular monolith (V1–V13 Flyway migrations, REST API, tests)
├── frontend/                 # React 18 + TypeScript + Vite SPA
├── infra/                    # docker-compose.yml, Dockerfiles, nginx.conf
├── spec.md                   # Functional & architectural specification
└── implementation.md         # Engineering design & build plan
```
