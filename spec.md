# Boxaro: Inventory and Order Management System: Specification

Status: Draft v1
Purpose: Single source of truth for project scope, architecture, database design, roles, workflows, and every decision taken.

Legend used in this document:
- **[CONFIRMED]**: chosen by the project owner during the Q&A.
- **[PROPOSED]**: not asked; proposed by Claude to complete the design. These need confirmation (collected in Section 16).

---

## 1. Project Summary

Boxaro is a multi-tenant inventory and order management system. It manages products, suppliers, customers, warehouses, purchases, sales, returns, stock transfers, invoicing, and payments, with automated low-stock alerts.

**Tech stack [CONFIRMED]:** Java, Spring Boot, Spring Data JPA, React.js, TypeScript, PostgreSQL.
**Infrastructure [CONFIRMED]:** Docker Compose, Flyway migrations, Redis cache.

Resume-level goals the design must demonstrably satisfy:
1. Database transactions and concurrent-update safeguards that keep inventory consistent.
2. Fast data retrieval through SQL indexing, query optimization, and pagination.
3. Automated low-stock alerts for timely replenishment.

---

## 2. Decision Log (all confirmed answers)

| # | Topic | Decision |
|---|-------|----------|
| D1 | Tenancy | Multi-tenant; many companies, data isolated |
| D2 | Tenant isolation | Shared schema, `tenant_id` column on every tenant-owned table |
| D3 | Stock tracking | Simple quantity per product per warehouse (no batch, lot, expiry, serial) |
| D4 | Workflows in scope | Purchases, sales, returns, stock transfers, invoicing, payments |
| D5 | Roles | Fixed granular roles: Owner, Admin, Warehouse Manager, Warehouse Staff, Purchase Officer, Sales Officer, Accountant, Viewer |
| D6 | Login | Email + password, plus Google and Microsoft SSO (OAuth2) |
| D7 | Low-stock alert delivery | In-app notifications + email |
| D8 | Concurrency control | Pessimistic row locks (`SELECT ... FOR UPDATE`) on stock rows |
| D9 | Currency and tax | One currency per tenant; tax applied on invoices |
| D10 | Low-stock threshold level | Per product per warehouse, plus a suggested reorder quantity |
| D11 | Insufficient stock on sale | Configurable per tenant (reject vs. allow negative with warning) |
| D12 | Approvals | Both purchase orders and sales orders need approval |
| D13 | Costing method | Weighted average cost |
| D14 | Fulfilment | Single full receipt / single full shipment only (no partials) |
| D15 | Product model | Simple: SKU, barcode, category, one unit of measure |
| D16 | Payments | Manual recording; partial payments allowed; methods: cash, bank, UPI, card |
| D17 | Audit and reporting | Audit log, stock ledger, dashboards, reports, plus CSV/PDF export of reports and invoices |
| D18 | Infrastructure | Docker Compose, Flyway migrations, Redis cache |
| D19 | Tax detail | Simple tax rates per product (e.g. 5%, 12%, 18%) applied per line; no GST CGST/SGST/IGST split |
| D20 | Tenant onboarding | Both: public self-signup (creates tenant + Owner) and platform super-admin creation |
| D21 | Returns | Need approval; restock into a chosen warehouse; produce credit note / refund |

---

## 3. High-Level Architecture

```
React + TypeScript SPA  --HTTPS-->  Spring Boot REST API  -->  PostgreSQL
        (nginx)                      |   |   |                  (Flyway-managed)
                                     |   |   +--> Redis (cache, rate limit, token denylist)
                                     |   +------> Email (SMTP) via outbox worker
                                     +----------> OAuth2 providers (Google, Microsoft)
```

Backend module layout [PROPOSED]: modular monolith, package-per-domain:
`auth`, `tenant`, `user`, `catalog` (product, category, tax), `partner` (supplier, customer), `warehouse`, `inventory` (stock levels, movements, adjustments, transfers), `purchasing`, `sales`, `returns`, `billing` (invoices, payments, credit notes), `notification`, `reporting`, `audit`, `common`.

Cross-cutting:
- **Tenant context:** `tenant_id` resolved from the JWT on every request, held in a request-scoped context, applied automatically to all queries (Hibernate `@TenantId` or filter) and enforced by PostgreSQL Row-Level Security as defence in depth [PROPOSED].
- **Error model:** RFC 7807 problem+json responses.
- **API style:** REST, JSON, versioned under `/api/v1`.

---

## 4. Multi-Tenancy

- Every tenant-owned table has `tenant_id UUID NOT NULL` with a foreign key to `tenants`.
- Every unique constraint is scoped by tenant (e.g. `UNIQUE (tenant_id, sku)`).
- Every index used for tenant queries starts with `tenant_id`.
- A user belongs to exactly one tenant [PROPOSED]; platform super-admins have `tenant_id = NULL`.
- Tenant settings (stored on `tenants`): `currency_code`, `allow_negative_stock` (D11), `invoice_due_days`, `low_stock_email_enabled`.
- Cross-tenant access attempts return 404 (not 403) to avoid leaking existence.

**Onboarding (D20):**
1. Self-signup: public form creates the tenant (status `ACTIVE`) and its first user with role `OWNER`.
2. Platform admin: `PLATFORM_ADMIN` creates a tenant and invites the Owner by email.
3. Owner/Admin invite other users by email with a role; the invite link sets a password or links an SSO identity.

---

## 5. Roles and Permissions (D5)

Platform-level role (outside the eight tenant roles, needed for D20): `PLATFORM_ADMIN` manages tenants only and cannot see tenant business data [PROPOSED].

Tenant roles: one role per user [PROPOSED].

| Role | Summary |
|------|---------|
| OWNER | Full control of the tenant, including tenant settings and managing Admins |
| ADMIN | Everything operational plus user management and all approvals; cannot change tenant ownership or manage the Owner |
| WAREHOUSE_MANAGER | Warehouses, stock thresholds, adjustments, transfers, goods receipt and shipment |
| WAREHOUSE_STAFF | Executes receipt and shipment on approved orders; views stock |
| PURCHASE_OFFICER | Suppliers, purchase orders, purchase returns |
| SALES_OFFICER | Customers, sales orders, sales returns |
| ACCOUNTANT | Invoices, payments, credit notes, tax rates, financial reports |
| VIEWER | Read-only across the tenant |

Permission matrix [PROPOSED; to be confirmed]. R=read, C=create, U=update, D=delete/deactivate, S=submit for approval, A=approve/reject, X=execute (receive/ship/complete), P=record payment.

| Resource                     | Owner | Admin |   WH Manager   |    WH Staff    |      Purchase      |      Sales      | Accountant | Viewer |
| ---------------------------- | :---: | :---: | :------------: | :------------: | :----------------: | :-------------: | :--------: | :----: |
| Tenant settings              |  RU   |   R   |       -        |       -        |         -          |        -        |     -      |   -    |
| Users and invites            | CRUD  | CRUD* |       -        |       -        |         -          |        -        |     -      |   -    |
| Categories, products         | CRUD  | CRUD  |       R        |       R        |         R          |        R        |     R      |   R    |
| Tax rates                    | CRUD  | CRUD  |       R        |       -        |         R          |        R        |    CRUD    |   R    |
| Suppliers                    | CRUD  | CRUD  |       R        |       -        |        CRUD        |        R        |     R      |   R    |
| Customers                    | CRUD  | CRUD  |       R        |       -        |         R          |      CRUD       |     R      |   R    |
| Warehouses                   | CRUD  | CRUD  |      CRUD      |       R        |         R          |        R        |     R      |   R    |
| Stock levels, thresholds     |  RU   |  RU   |       RU       |       R        |         R          |        R        |     R      |   R    |
| Stock adjustments            |  CA   |  CA   |       C        |       -        |         -          |        -        |     R      |   R    |
| Stock transfers              |  CX   |  CX   |       CX       |       RX       |         R          |        R        |     R      |   R    |
| Purchase orders              | CUSA  | CUSA  | R, X (receive) | R, X (receive) |        CUS         |        R        |     R      |   R    |
| Sales orders                 | CUSA  | CUSA  |  R, X (ship)   |  R, X (ship)   |         R          |       CUS       |     R      |   R    |
| Returns (sales and purchase) |  CSA  |  CSA  | R, X (restock) |       R        | C, U, S (purchase) | C, U, S (sales) |     R      |   R    |
| Invoices, bills              |  CRU  |  CRU  |       R        |       -        |         R          |        R        |    CRU     |   R    |
| Payments                     |  CP   |  CP   |       -        |       -        |         -          |        -        |     CP     |   R    |
| Credit notes                 |  CR   |  CR   |       R        |       -        |         R          |        R        |     CR     |   R    |
| Reports and exports          |   R   |   R   |   R (stock)    |   R (stock)    |   R (purchasing)   |    R (sales)    |  R (all)   |   R    |
| Audit log                    |   R   |   R   |       -        |       -        |         -          |        -        |     R      |   -    |
| Notifications (low stock)    |  yes  |  yes  |      yes       |       -        |        yes         |        -        |     -      |   -    |

\* Admin cannot create, edit, or remove an Owner.
Rule: the creator of a document cannot approve it [PROPOSED] (segregation of duties); Owner may override, and the override is audited.

---

## 6. Authentication and Security (D6)

- Email + password: passwords hashed with BCrypt (or Argon2).
- SSO: OAuth2/OIDC with Google and Microsoft. `user_identities` links (provider, subject) to a user.
- Sessions: short-lived JWT access token (15 min) + rotating refresh token (7 days), stored hashed in `refresh_tokens`; revoked tokens kept in a Redis denylist [PROPOSED].
- Authorization: Spring Security method-level checks (`@PreAuthorize`) mapped to the matrix in Section 5, plus tenant scoping.
- Rate limiting on login, signup, and invite endpoints via Redis [PROPOSED].
- All stock-changing and approval endpoints write to `audit_logs`.

---

## 7. Database Design (PostgreSQL)

Conventions:
- Primary keys: `UUID` (generated by the application).
- Money: `NUMERIC(14,2)`; unit costs: `NUMERIC(14,4)`; quantities: `NUMERIC(14,3)` [PROPOSED; allows kg/litre units].
- All tables: `created_at`, `updated_at` (`TIMESTAMPTZ`), `created_by`, `updated_by` where relevant.
- Master data is deactivated (`is_active = false`), never hard-deleted.
- Status columns: `VARCHAR` with `CHECK` constraints (enums mirrored in Java).
- `tenant_id` is present on every table below except `tenants` and platform-level tables.

### 7.1 Tenancy and identity

**tenants**: `id`, `name`, `slug` (unique), `status` (ACTIVE, SUSPENDED), `currency_code`, `allow_negative_stock` (bool, default false), `invoice_due_days` (int), `address`, `tax_registration_no` (nullable), `created_at`.

**users**: `id`, `tenant_id` (nullable for PLATFORM_ADMIN), `email` (unique globally), `password_hash` (nullable if SSO-only), `full_name`, `role` (OWNER, ADMIN, WAREHOUSE_MANAGER, WAREHOUSE_STAFF, PURCHASE_OFFICER, SALES_OFFICER, ACCOUNTANT, VIEWER, PLATFORM_ADMIN), `status` (INVITED, ACTIVE, DISABLED), `last_login_at`.

**user_identities**: `id`, `user_id`, `provider` (GOOGLE, MICROSOFT), `provider_subject`; unique (`provider`, `provider_subject`).

**user_invites**: `id`, `tenant_id`, `email`, `role`, `token_hash`, `expires_at`, `accepted_at`, `invited_by`.

**refresh_tokens**: `id`, `user_id`, `token_hash`, `expires_at`, `revoked_at`.

### 7.2 Catalog and partners

**categories**: `id`, `tenant_id`, `name`, `parent_id` (nullable); unique (`tenant_id`, `name`, `parent_id`).

**tax_rates**: `id`, `tenant_id`, `name`, `rate_percent` NUMERIC(5,2), `is_active`.

**products**: `id`, `tenant_id`, `sku`, `barcode` (nullable), `name`, `description`, `category_id`, `unit` (e.g. PCS, KG), `tax_rate_id`, `purchase_price`, `selling_price`, `is_active`; unique (`tenant_id`, `sku`); unique (`tenant_id`, `barcode`) where barcode is not null.

**suppliers**: `id`, `tenant_id`, `code`, `name`, `contact_name`, `email`, `phone`, `address`, `payment_terms_days`, `is_active`; unique (`tenant_id`, `code`).

**customers**: `id`, `tenant_id`, `code`, `name`, `contact_name`, `email`, `phone`, `billing_address`, `shipping_address`, `payment_terms_days`, `is_active`; unique (`tenant_id`, `code`).

**warehouses**: `id`, `tenant_id`, `code`, `name`, `address`, `is_active`; unique (`tenant_id`, `code`).

### 7.3 Inventory

**stock_levels** (one row per product per warehouse; the locked row for D8):
`id`, `tenant_id`, `product_id`, `warehouse_id`, `quantity_on_hand` NUMERIC(14,3) (CHECK >= 0 unless tenant allows negative; enforced in service), `avg_cost` NUMERIC(14,4), `low_stock_threshold` NUMERIC(14,3), `reorder_quantity` NUMERIC(14,3), `updated_at`.
Unique (`tenant_id`, `product_id`, `warehouse_id`).

**stock_movements** (immutable ledger; every quantity change writes exactly one row):
`id`, `tenant_id`, `product_id`, `warehouse_id`, `movement_type` (PURCHASE_RECEIPT, SALE_SHIPMENT, TRANSFER_OUT, TRANSFER_IN, SALES_RETURN, PURCHASE_RETURN, ADJUSTMENT_IN, ADJUSTMENT_OUT), `quantity_delta` (signed), `unit_cost`, `balance_after`, `avg_cost_after`, `reference_type`, `reference_id`, `created_by`, `created_at`.

**stock_adjustments** [PROPOSED]: `id`, `tenant_id`, `adjustment_no`, `warehouse_id`, `reason` (DAMAGE, LOSS, COUNT_CORRECTION, OTHER), `status` (DRAFT, APPROVED, POSTED), `note`, audit columns; **stock_adjustment_items**: `id`, `tenant_id`, `adjustment_id`, `product_id`, `quantity_delta`.

**stock_transfers**: `id`, `tenant_id`, `transfer_no`, `from_warehouse_id`, `to_warehouse_id`, `status` (DRAFT, COMPLETED, CANCELLED), `note`, `completed_at`, audit columns; CHECK `from_warehouse_id <> to_warehouse_id`.
**stock_transfer_items**: `id`, `tenant_id`, `transfer_id`, `product_id`, `quantity`.

### 7.4 Purchasing

**purchase_orders**: `id`, `tenant_id`, `po_no`, `supplier_id`, `warehouse_id` (receiving warehouse), `status` (DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, RECEIVED, CANCELLED), `order_date`, `expected_date`, `subtotal`, `tax_total`, `grand_total`, `note`, `submitted_by/at`, `approved_by/at`, `rejected_by/at`, `rejection_reason`, `received_by/at`, `version`, audit columns.
**purchase_order_items**: `id`, `tenant_id`, `purchase_order_id`, `product_id`, `quantity`, `unit_price`, `tax_rate_percent` (snapshot), `line_subtotal`, `line_tax`, `line_total`.

### 7.5 Sales

**sales_orders**: `id`, `tenant_id`, `so_no`, `customer_id`, `warehouse_id` (shipping warehouse), `status` (DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, SHIPPED, CANCELLED), `order_date`, `subtotal`, `tax_total`, `grand_total`, `note`, approval/rejection/shipping columns as for purchase orders, `version`, audit columns.
**sales_order_items**: `id`, `tenant_id`, `sales_order_id`, `product_id`, `quantity`, `unit_price`, `tax_rate_percent` (snapshot), `unit_cost_at_sale` (COGS snapshot from `avg_cost`), `line_subtotal`, `line_tax`, `line_total`.

### 7.6 Returns (D21)

**sales_returns**: `id`, `tenant_id`, `return_no`, `sales_order_id`, `customer_id`, `restock_warehouse_id`, `status` (DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, RESTOCKED, CANCELLED), `reason`, `refund_total`, approval columns, audit columns.
**sales_return_items**: `id`, `tenant_id`, `sales_return_id`, `sales_order_item_id`, `product_id`, `quantity`, `unit_price`, `tax_rate_percent`, `unit_cost` (copied from `unit_cost_at_sale`).

**purchase_returns**: `id`, `tenant_id`, `return_no`, `purchase_order_id`, `supplier_id`, `source_warehouse_id`, `status` (same set, final state `DISPATCHED`), `reason`, `credit_total`, approval columns, audit columns.
**purchase_return_items**: `id`, `tenant_id`, `purchase_return_id`, `purchase_order_item_id`, `product_id`, `quantity`, `unit_price`, `tax_rate_percent`.

Validation: returned quantity per order item cannot exceed shipped/received quantity minus quantity already returned.

### 7.7 Billing

**invoices** [PROPOSED structure]: `id`, `tenant_id`, `invoice_no`, `invoice_type` (SALES, PURCHASE_BILL), `sales_order_id` (nullable), `purchase_order_id` (nullable), `customer_id` (nullable), `supplier_id` (nullable), `supplier_invoice_no` (for bills), `status` (DRAFT, ISSUED, PARTIALLY_PAID, PAID, VOID), `issue_date`, `due_date`, `subtotal`, `tax_total`, `grand_total`, `amount_paid`, `credit_applied`, `balance_due`, audit columns. "Overdue" is derived (`due_date < today` and balance > 0), not stored.
**invoice_items**: `id`, `tenant_id`, `invoice_id`, `product_id`, `description`, `quantity`, `unit_price`, `tax_rate_percent`, `line_subtotal`, `line_tax`, `line_total`.

**payments** (D16): `id`, `tenant_id`, `payment_no`, `invoice_id`, `direction` (RECEIVED, PAID), `method` (CASH, BANK_TRANSFER, UPI, CARD), `amount`, `paid_at`, `reference_no`, `note`, `recorded_by`. A payment cannot exceed the invoice's current balance. Payments are append-only; mistakes are reversed with a negative-amount correction entry or by voiding with audit [PROPOSED].

**credit_notes**: `id`, `tenant_id`, `credit_note_no`, `note_type` (CUSTOMER, SUPPLIER), `sales_return_id` (nullable), `purchase_return_id` (nullable), `invoice_id` (nullable), `customer_id`, `supplier_id`, `amount`, `status` (ISSUED, APPLIED, REFUNDED), `refund_method` (nullable), `refunded_at`, audit columns.

### 7.8 Numbering, notifications, audit

**document_sequences**: `tenant_id`, `doc_type` (PO, SO, INV, PAY, SR, PR, ST, SA, CN), `year`, `next_value`; primary key (`tenant_id`, `doc_type`, `year`). Incremented with `SELECT ... FOR UPDATE`. Format example: `PO-2026-000123` [PROPOSED].

**low_stock_alerts**: `id`, `tenant_id`, `product_id`, `warehouse_id`, `status` (OPEN, RESOLVED), `quantity_at_trigger`, `threshold_at_trigger`, `suggested_reorder_qty`, `opened_at`, `resolved_at`. Partial unique index on (`tenant_id`, `product_id`, `warehouse_id`) where `status = 'OPEN'` prevents duplicate alerts.

**notifications**: `id`, `tenant_id`, `user_id`, `type`, `title`, `body`, `link`, `is_read`, `created_at`.

**email_outbox**: `id`, `tenant_id`, `to_address`, `subject`, `body`, `status` (PENDING, SENT, FAILED), `attempts`, `next_attempt_at`, `created_at`.

**audit_logs**: `id`, `tenant_id`, `user_id`, `action`, `entity_type`, `entity_id`, `old_value` JSONB, `new_value` JSONB, `ip_address`, `created_at`. Append-only; no update or delete permissions for the application role.

### 7.9 Entity relationship overview

```
tenants 1--* users, products, suppliers, customers, warehouses, ... (all tenant data)
products 1--* stock_levels *--1 warehouses
stock_levels 1--* stock_movements (ledger)
suppliers 1--* purchase_orders 1--* purchase_order_items *--1 products
customers 1--* sales_orders 1--* sales_order_items *--1 products
sales_orders 1--* sales_returns --> credit_notes
purchase_orders 1--* purchase_returns --> credit_notes
sales_orders / purchase_orders 1--* invoices 1--* payments
warehouses 1--* stock_transfers 1--* stock_transfer_items
stock_levels --> low_stock_alerts --> notifications, email_outbox
```

---

## 8. Indexing and Query Optimization

All indexes lead with `tenant_id`.

| Table | Index | Purpose |
|-------|-------|---------|
| products | (`tenant_id`, `sku`) unique; (`tenant_id`, `barcode`) unique partial; (`tenant_id`, `category_id`); trigram GIN on `name` | Lookup, scan, filter, search |
| stock_levels | (`tenant_id`, `product_id`, `warehouse_id`) unique; (`tenant_id`, `warehouse_id`); partial index on rows where `quantity_on_hand <= low_stock_threshold` | Lock target, per-warehouse lists, fast low-stock sweeps |
| stock_movements | (`tenant_id`, `product_id`, `warehouse_id`, `created_at` DESC); (`tenant_id`, `reference_type`, `reference_id`) | Ledger views, document traceability |
| purchase_orders / sales_orders | (`tenant_id`, `status`, `order_date` DESC); (`tenant_id`, `supplier_id` / `customer_id`) | List and filter screens |
| *_items tables | (`tenant_id`, parent_id); (`tenant_id`, `product_id`) | Joins, product history |
| invoices | (`tenant_id`, `status`, `due_date`); (`tenant_id`, `customer_id` / `supplier_id`) | Aging and receivables reports |
| payments | (`tenant_id`, `invoice_id`); (`tenant_id`, `paid_at`) | Balance checks, cash reports |
| audit_logs | (`tenant_id`, `entity_type`, `entity_id`, `created_at` DESC); (`tenant_id`, `created_at` DESC) | Entity history, recent activity |
| notifications | (`tenant_id`, `user_id`, `is_read`, `created_at` DESC) | Inbox and unread badge |
| email_outbox | (`status`, `next_attempt_at`) | Worker polling |

Query and pagination rules:
- Lists use server-side pagination with a hard max page size (100). Offset pagination for ordinary lists; **keyset pagination** for large append-only tables (`stock_movements`, `audit_logs`, `notifications`) [PROPOSED].
- Avoid N+1: use entity graphs / fetch joins or DTO projections for list endpoints; never return entities directly.
- Reports run aggregate SQL with DTO projections; verify plans with `EXPLAIN (ANALYZE, BUFFERS)` and record results in the performance notes [PROPOSED].
- Optional materialized views or summary tables for dashboard aggregates if reports exceed latency targets; refreshed on schedule [PROPOSED].

---

## 9. Core Workflows and State Machines

### 9.1 Purchase order (D12, D14)

```
DRAFT -> PENDING_APPROVAL -> APPROVED -> RECEIVED
              |                 |
              +-> REJECTED      +-> CANCELLED
DRAFT -> CANCELLED
```
- Submit: Purchase Officer (creator) -> `PENDING_APPROVAL`.
- Approve/Reject: Owner or Admin (not the creator). Rejection requires a reason; a rejected PO may be edited and resubmitted (returns to `DRAFT`).
- Receive: Warehouse Manager or Staff performs one full receipt into the PO's warehouse (D14). Effects in one transaction: lock `stock_levels`, recompute weighted average cost, increase quantity, write `stock_movements`, set `RECEIVED`, trigger alert resolution check.
- After receipt, the Accountant records the supplier bill (`invoices` type `PURCHASE_BILL`).

### 9.2 Sales order

```
DRAFT -> PENDING_APPROVAL -> APPROVED -> SHIPPED
              |                 |
              +-> REJECTED      +-> CANCELLED
```
- Submit: Sales Officer. Approve/Reject: Owner or Admin.
- At approval, available stock is checked and a warning shown; **no stock is reserved** (D14 does not include reservations) [PROPOSED].
- Ship: Warehouse Manager or Staff performs one full shipment. In one transaction: lock `stock_levels` rows, re-check availability, apply D11 (reject if tenant disallows negative stock, else proceed and flag), decrease quantity, store `unit_cost_at_sale` on each line, write `stock_movements`, set `SHIPPED`, run low-stock check.
- Sales invoice is created from a shipped order (Accountant or Sales Officer).

### 9.3 Invoice and payment (D9, D16, D19)

```
DRAFT -> ISSUED -> PARTIALLY_PAID -> PAID
            |
            +-> VOID (only if no payments)
```
- Line tax = `line_subtotal x tax_rate_percent / 100`, using the rate snapshot stored on the order line.
- Payments are recorded manually; multiple partial payments allowed; each updates `amount_paid`, `balance_due`, and status in the same transaction while holding a lock on the invoice row.
- Payment methods: CASH, BANK_TRANSFER, UPI, CARD.
- Sales invoice payments have direction RECEIVED; purchase bill payments have direction PAID.
- Invoice PDF export available (D17).

### 9.4 Returns (D21)

Sales return: `DRAFT -> PENDING_APPROVAL -> APPROVED -> RESTOCKED` (or `REJECTED`/`CANCELLED`).
- Created against a shipped sales order; approval by Owner/Admin; on restock, Warehouse Manager/Staff confirms into the chosen warehouse.
- Stock effect: quantity increases in the restock warehouse at the line's original `unit_cost` (avoids distorting average cost) [PROPOSED].
- Financial effect: a customer credit note is created for the returned value including tax; it can be refunded (payment direction PAID) or applied against open invoices [PROPOSED].

Purchase return: same state set, ending in `DISPATCHED`.
- Stock decreases in the source warehouse at the current `avg_cost` (average cost is unchanged by outbound movements); a supplier credit note records the amount due back [PROPOSED].

### 9.5 Stock transfer

`DRAFT -> COMPLETED` (or `CANCELLED`) [PROPOSED; single-step, no in-transit state, no approval].
- One transaction: lock source and destination `stock_levels` rows in a deterministic order, check availability at source, deduct, add at destination, write `TRANSFER_OUT` and `TRANSFER_IN` movements.
- Destination average cost is recomputed using the source `avg_cost` as the incoming unit cost.

### 9.6 Stock adjustment [PROPOSED]

Warehouse Manager creates; Owner/Admin approve; posting writes `ADJUSTMENT_IN`/`ADJUSTMENT_OUT` movements. Needed so counts, damage, and loss can be corrected without editing the ledger.

---

## 10. Inventory Consistency and Concurrency (D8)

Rules applied to every stock-changing operation (receipt, shipment, transfer, return restock, adjustment):

1. Run inside a single `@Transactional` service method (`READ COMMITTED`, which is sufficient because rows are explicitly locked).
2. Load the affected `stock_levels` rows with `SELECT ... FOR UPDATE` (JPA `@Lock(PESSIMISTIC_WRITE)`), **ordered by (`product_id`, `warehouse_id`)** so concurrent multi-line operations always lock in the same order and cannot deadlock each other.
3. Missing `stock_levels` rows (first receipt of a product in a warehouse) are created with `INSERT ... ON CONFLICT DO NOTHING`, then locked and re-read.
4. After acquiring the locks, re-validate the document status (e.g. still `APPROVED`) so a double-click or two operators cannot ship the same order twice. The status transition and stock change commit together.
5. Check availability against the locked row, apply the tenant's negative-stock policy (D11).
6. Update `quantity_on_hand` and `avg_cost`, append `stock_movements` with `balance_after`, in the same transaction.
7. Set a lock timeout (e.g. 5 s) and map timeouts to HTTP 409/503 with a retry hint.
8. Business documents also carry a `version` column (optimistic locking) to protect edits to drafts from lost updates [PROPOSED].
9. Database `CHECK` constraints and the unique key on `stock_levels` act as the last line of defence.
10. Low-stock alert evaluation and email enqueueing happen **after commit** (`@TransactionalEventListener(AFTER_COMMIT)`) or via the outbox so a failed email never rolls back stock.

**Weighted average cost (D13):**
- On receipt: `new_avg = (qty_on_hand x avg_cost + received_qty x unit_price) / (qty_on_hand + received_qty)`.
- Outbound movements do not change `avg_cost`; COGS for a sale line = `avg_cost` at ship time, stored on the line.
- Average cost is tracked **per product per warehouse** [PROPOSED].
- If quantity is zero or negative before a receipt, the new average equals the receipt unit price [PROPOSED].

**Verification:** an integration test suite must run concurrent shipments and transfers against the same stock row (Testcontainers + PostgreSQL) and assert no lost updates, no negative stock when disallowed, no deadlocks, and ledger totals equal `quantity_on_hand`.

---

## 11. Low-Stock Alerts (D7, D10)

- Each `stock_levels` row has `low_stock_threshold` and `reorder_quantity`.
- Trigger: after any stock decrease commits, if `quantity_on_hand <= low_stock_threshold` and no OPEN alert exists, create a `low_stock_alerts` row (the partial unique index guarantees one open alert).
- Delivery: in-app `notifications` for target users, plus email through `email_outbox`, sent by a scheduled worker with retry and backoff.
- Recipients [PROPOSED]: Owner, Admin, Warehouse Manager, Purchase Officer.
- Content: product, warehouse, current quantity, threshold, suggested reorder quantity, link to create a purchase order.
- Resolve: when stock rises above the threshold (receipt, transfer in, return restock, adjustment), the alert is marked RESOLVED.
- Safety net: a scheduled sweep (e.g. every 15 minutes) uses the partial index to catch missed alerts [PROPOSED].
- Optional daily digest email, controlled by the tenant setting `low_stock_email_enabled` [PROPOSED].

---

## 12. Reporting, Audit, and Exports (D17)

Dashboards (role-aware): stock value, low-stock count, pending approvals, sales and purchases this month, receivables and payables due.

Reports [PROPOSED list]: stock on hand by warehouse; stock valuation (quantity x average cost); stock ledger per product; low-stock report; sales summary by period/customer/product; purchase summary by period/supplier; gross margin (using stored COGS); receivables aging; payables aging; payments received/paid; returns summary.

Exports: every report as CSV and PDF; invoices and credit notes as PDF. Large exports run as streamed responses with pagination limits to protect memory [PROPOSED].

Audit: `audit_logs` record who did what, when, with old/new values for master data changes, approvals, status changes, and settings. Stock history is the immutable `stock_movements` ledger.

---

## 13. Redis Usage (D18) [PROPOSED scope]

- Cache read-heavy reference data per tenant: categories, tax rates, warehouses, tenant settings (evicted on change).
- JWT denylist / refresh-token revocation.
- Rate limiting (login, signup, invites, exports).
- Short-TTL cache for dashboard aggregates.
- **Never** cache `stock_levels` quantities used for decisions; PostgreSQL with row locks is the source of truth.

---

## 14. Frontend (React + TypeScript) [PROPOSED]

- Single-page app with role-aware routing and menu (hide what the role cannot access; the backend still enforces).
- Typed API client generated from an OpenAPI spec; server-state handling with a query/cache library; form validation with a schema library.
- Main areas: Dashboard, Products and Categories, Suppliers, Customers, Warehouses, Stock (levels, ledger, adjustments, transfers), Purchase Orders, Sales Orders, Returns, Invoices and Payments, Credit Notes, Reports, Notifications, Users and Settings, Audit Log, Platform Admin (super-admin only).
- All tables use server-side pagination, sorting, and filtering.
- Approval inbox for Owner/Admin showing pending POs, SOs, returns, and adjustments.

---

## 15. Deployment and Delivery (D18)

Docker Compose services: `postgres`, `redis`, `backend` (Spring Boot), `frontend` (nginx serving the built SPA), and a dev-only mail catcher for email testing [PROPOSED].

Database: Flyway migrations in `db/migration`, named `V<number>__<description>.sql`; no manual schema changes; Hibernate `ddl-auto` set to `validate`.

Testing [PROPOSED]: unit tests for domain logic (costing, tax, state machines); integration tests with Testcontainers (PostgreSQL, Redis); concurrency tests as described in Section 10; tenant-isolation tests asserting no cross-tenant reads or writes.

Suggested build order: (1) tenancy, auth, users; (2) catalog, partners, warehouses; (3) stock levels and ledger; (4) purchasing and sales with approvals; (5) transfers, adjustments, returns; (6) invoicing, payments, credit notes; (7) alerts and notifications; (8) reports and exports; (9) hardening, performance tuning, and documentation.

---

## 16. Open Items: Decisions Made Without Your Confirmation

Everything marked [PROPOSED] above should be reviewed. The most important ones:

1. A user belongs to one tenant only, with one role each.
2. Who approves what: Owner/Admin approve POs, SOs, returns, and adjustments; creators cannot approve their own documents.
3. Stock adjustments exist as a workflow (needed for damage, loss, and counts).
4. Stock transfers are single-step (no in-transit state, no approval).
5. Quantities are decimal (3 places) rather than whole numbers.
6. Weighted average cost is tracked per product per warehouse.
7. Sales invoices are created after shipment; supplier bills are recorded after receipt.
8. Sales orders do not reserve stock on approval.
9. Credit notes can be refunded or applied against open invoices; purchase returns create supplier credit notes.
10. Low-stock recipients: Owner, Admin, Warehouse Manager, Purchase Officer.
11. SSO behavior: whether SSO login is allowed only for invited users or also for self-signup (currently undecided; the design supports either).
12. Token lifetimes, document number formats, Row-Level Security, trigram search, keyset pagination, and the list of reports.
13. Frontend library choices and Java/Spring Boot version (to be fixed when the project is created).

Update this file whenever a decision changes so it remains the single source of truth.
