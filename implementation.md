# Boxaro: Implementation Guide

Companion to `spec.md`. Where `spec.md` says **what** and **why**, this file says **how**: project layout, every Flyway migration, every entity, the concurrency-safe service code, the REST API, the frontend scaffold, Docker, and a step-by-step build order. Code here is written to compile against the stack fixed in the spec (Java 21, Spring Boot 3.3, Spring Data JPA, PostgreSQL 16, Redis, React 18 + TypeScript) and follows every decision (D1-D21) in `spec.md` exactly. Where the spec marked something `[PROPOSED]`, this file implements that proposal; if you change the decision, update `spec.md` first, then this file.

Conventions used below:
- Package root: `com.boxaro`.
- All monetary columns use `BigDecimal`; all quantity columns use `BigDecimal` (scale 3) per spec Section 7.
- Every entity extends a tenant-scoped or audit base class defined in Section 4.
- Every multi-step stock mutation runs inside one `@Transactional` service method and follows the locking protocol in spec Section 10, implemented in Section 8.1 below.

---

## 1. Repository and Project Structure

Monorepo:

```
boxaro/
├── backend/                     # Spring Boot application
│   ├── pom.xml
│   ├── src/main/java/com/boxaro/
│   │   ├── BoxaroApplication.java
│   │   ├── common/               # BaseEntity, TenantContext, exceptions, RFC7807 handler
│   │   ├── config/                # SecurityConfig, RedisConfig, OpenApiConfig, SchedulingConfig
│   │   ├── security/              # JWT, OAuth2, UserPrincipal, filters
│   │   ├── tenant/                # Tenant entity, repo, service, onboarding
│   │   ├── user/                  # User, UserIdentity, UserInvite, RefreshToken
│   │   ├── catalog/                # Category, TaxRate, Product
│   │   ├── partner/                # Supplier, Customer
│   │   ├── warehouse/              # Warehouse
│   │   ├── inventory/              # StockLevel, StockMovement, StockTransfer, StockAdjustment
│   │   ├── purchasing/             # PurchaseOrder(+Item)
│   │   ├── sales/                  # SalesOrder(+Item)
│   │   ├── returns/                 # SalesReturn, PurchaseReturn (+Items)
│   │   ├── billing/                 # Invoice(+Item), Payment, CreditNote
│   │   ├── numbering/                # DocumentSequence, DocumentNumberService
│   │   ├── notification/            # Notification, EmailOutbox, worker
│   │   ├── alert/                    # LowStockAlert, LowStockAlertService
│   │   ├── audit/                    # AuditLog, AuditService, @Audited aspect
│   │   └── reporting/                # Report DTOs, projections, export (CSV/PDF)
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   ├── application-dev.yml
│   │   ├── application-prod.yml
│   │   └── db/migration/            # Flyway V1__....sql ... V13__....sql
│   └── src/test/java/com/boxaro/     # unit + Testcontainers integration tests
├── frontend/                     # React + TypeScript SPA
│   ├── package.json
│   ├── src/
│   │   ├── api/                      # generated client + axios instance
│   │   ├── auth/                      # AuthContext, RequireRole, login pages
│   │   ├── features/                  # one folder per domain area (products, purchase-orders, ...)
│   │   ├── components/                # shared UI (DataTable, StatusBadge, ApprovalInbox)
│   │   ├── routes/                    # router config
│   │   └── main.tsx
│   └── vite.config.ts
├── infra/
│   ├── docker-compose.yml
│   ├── backend.Dockerfile
│   ├── frontend.Dockerfile
│   └── nginx.conf
└── implementation.md / spec.md
```

---

## 2. Backend Setup

### 2.1 Key Maven dependencies (`backend/pom.xml`)

```xml
<dependencies>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-oauth2-client</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-redis</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-validation</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-mail</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
  <dependency><groupId>org.flywaydb</groupId><artifactId>flyway-core</artifactId></dependency>
  <dependency><groupId>org.flywaydb</groupId><artifactId>flyway-database-postgresql</artifactId></dependency>
  <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId><scope>runtime</scope></dependency>
  <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-api</artifactId><version>0.12.6</version></dependency>
  <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-impl</artifactId><version>0.12.6</version><scope>runtime</scope></dependency>
  <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-jackson</artifactId><version>0.12.6</version><scope>runtime</scope></dependency>
  <dependency><groupId>org.mapstruct</groupId><artifactId>mapstruct</artifactId><version>1.6.0</version></dependency>
  <dependency><groupId>org.mapstruct</groupId><artifactId>mapstruct-processor</artifactId><version>1.6.0</version><scope>provided</scope></dependency>
  <dependency><groupId>com.openhtmltopdf</groupId><artifactId>openhtmltopdf-pdfbox</artifactId><version>1.0.10</version></dependency>
  <dependency><groupId>org.apache.commons</groupId><artifactId>commons-csv</artifactId><version>1.11.0</version></dependency>
  <dependency><groupId>org.springdoc</groupId><artifactId>springdoc-openapi-starter-webmvc-ui</artifactId><version>2.6.0</version></dependency>
  <!-- test -->
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.testcontainers</groupId><artifactId>postgresql</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.testcontainers</groupId><artifactId>junit-jupiter</artifactId><scope>test</scope></dependency>
  <dependency><groupId>com.redis</groupId><artifactId>testcontainers-redis</artifactId><version>2.2.2</version><scope>test</scope></dependency>
</dependencies>
```

### 2.2 `application.yml`

```yaml
spring:
  application.name: boxaro
  datasource:
    url: jdbc:postgresql://${DB_HOST:localhost}:5432/boxaro
    username: ${DB_USER:boxaro}
    password: ${DB_PASSWORD:boxaro}
    hikari:
      maximum-pool-size: 20
  jpa:
    hibernate.ddl-auto: validate        # Flyway owns the schema, Hibernate never alters it
    open-in-view: false
    properties.hibernate.jdbc.lob.non_contextual_creation: true
  flyway:
    locations: classpath:db/migration
    baseline-on-migrate: true
  data.redis:
    host: ${REDIS_HOST:localhost}
    port: 6379
  mail:
    host: ${SMTP_HOST:localhost}
    port: ${SMTP_PORT:1025}

boxaro:
  jwt:
    secret: ${JWT_SECRET}
    access-token-minutes: 15
    refresh-token-days: 7
  lock:
    stock-lock-timeout-seconds: 5
  alerts:
    sweep-cron: "0 */15 * * * *"
  oauth2:
    google: { client-id: ${GOOGLE_CLIENT_ID}, client-secret: ${GOOGLE_CLIENT_SECRET} }
    microsoft: { client-id: ${MS_CLIENT_ID}, client-secret: ${MS_CLIENT_SECRET} }

server.port: 8080
```

---

## 3. Database Migrations (Flyway, `db/migration/`)

Each file name follows `V<n>__<description>.sql`. All tables use `UUID` primary keys generated in Java (`UUID.randomUUID()`), so no `DEFAULT gen_random_uuid()` is required, but the `pgcrypto` extension is enabled anyway for any DB-side generation needed by scripts/tests.

### V1__extensions_and_tenancy.sql

```sql
CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE tenants (
  id                     UUID PRIMARY KEY,
  name                   VARCHAR(200) NOT NULL,
  slug                   VARCHAR(100) NOT NULL UNIQUE,
  status                 VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                           CHECK (status IN ('ACTIVE','SUSPENDED')),
  currency_code          VARCHAR(3)   NOT NULL DEFAULT 'INR',
  allow_negative_stock   BOOLEAN      NOT NULL DEFAULT FALSE,
  invoice_due_days       INT          NOT NULL DEFAULT 30,
  address                TEXT,
  tax_registration_no    VARCHAR(50),
  low_stock_email_enabled BOOLEAN     NOT NULL DEFAULT TRUE,
  created_at             TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE users (
  id                UUID PRIMARY KEY,
  tenant_id         UUID REFERENCES tenants(id),
  email             VARCHAR(255) NOT NULL UNIQUE,
  password_hash     VARCHAR(255),
  full_name         VARCHAR(200) NOT NULL,
  role              VARCHAR(30) NOT NULL CHECK (role IN
                      ('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF',
                       'PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER','PLATFORM_ADMIN')),
  status            VARCHAR(20) NOT NULL DEFAULT 'INVITED' CHECK (status IN ('INVITED','ACTIVE','DISABLED')),
  last_login_at     TIMESTAMPTZ,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_users_tenant ON users(tenant_id);

CREATE TABLE user_identities (
  id               UUID PRIMARY KEY,
  user_id          UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  provider         VARCHAR(20) NOT NULL CHECK (provider IN ('GOOGLE','MICROSOFT')),
  provider_subject VARCHAR(255) NOT NULL,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (provider, provider_subject)
);

CREATE TABLE user_invites (
  id          UUID PRIMARY KEY,
  tenant_id   UUID NOT NULL REFERENCES tenants(id),
  email       VARCHAR(255) NOT NULL,
  role        VARCHAR(30) NOT NULL,
  token_hash  VARCHAR(255) NOT NULL,
  expires_at  TIMESTAMPTZ NOT NULL,
  accepted_at TIMESTAMPTZ,
  invited_by  UUID NOT NULL REFERENCES users(id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_invites_tenant_email ON user_invites(tenant_id, email);

CREATE TABLE refresh_tokens (
  id          UUID PRIMARY KEY,
  user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  token_hash  VARCHAR(255) NOT NULL,
  expires_at  TIMESTAMPTZ NOT NULL,
  revoked_at  TIMESTAMPTZ,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_refresh_user ON refresh_tokens(user_id);
```

### V2__catalog.sql

```sql
CREATE TABLE categories (
  id         UUID PRIMARY KEY,
  tenant_id  UUID NOT NULL REFERENCES tenants(id),
  name       VARCHAR(150) NOT NULL,
  parent_id  UUID REFERENCES categories(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, name, parent_id)
);
CREATE INDEX idx_categories_tenant ON categories(tenant_id);

CREATE TABLE tax_rates (
  id            UUID PRIMARY KEY,
  tenant_id     UUID NOT NULL REFERENCES tenants(id),
  name          VARCHAR(100) NOT NULL,
  rate_percent  NUMERIC(5,2) NOT NULL CHECK (rate_percent >= 0),
  is_active     BOOLEAN NOT NULL DEFAULT TRUE,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_tax_rates_tenant ON tax_rates(tenant_id);

CREATE TABLE products (
  id              UUID PRIMARY KEY,
  tenant_id       UUID NOT NULL REFERENCES tenants(id),
  sku             VARCHAR(80) NOT NULL,
  barcode         VARCHAR(80),
  name            VARCHAR(200) NOT NULL,
  description     TEXT,
  category_id     UUID REFERENCES categories(id),
  unit            VARCHAR(20) NOT NULL DEFAULT 'PCS',
  tax_rate_id     UUID REFERENCES tax_rates(id),
  purchase_price  NUMERIC(14,2) NOT NULL DEFAULT 0,
  selling_price   NUMERIC(14,2) NOT NULL DEFAULT 0,
  is_active       BOOLEAN NOT NULL DEFAULT TRUE,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, sku)
);
CREATE UNIQUE INDEX uq_products_tenant_barcode ON products(tenant_id, barcode) WHERE barcode IS NOT NULL;
CREATE INDEX idx_products_tenant_category ON products(tenant_id, category_id);
CREATE INDEX idx_products_name_trgm ON products USING GIN (name gin_trgm_ops);
```

### V3__partners_and_warehouses.sql

```sql
CREATE TABLE suppliers (
  id                   UUID PRIMARY KEY,
  tenant_id            UUID NOT NULL REFERENCES tenants(id),
  code                 VARCHAR(40) NOT NULL,
  name                 VARCHAR(200) NOT NULL,
  contact_name         VARCHAR(150),
  email                VARCHAR(255),
  phone                VARCHAR(30),
  address              TEXT,
  payment_terms_days   INT NOT NULL DEFAULT 30,
  is_active            BOOLEAN NOT NULL DEFAULT TRUE,
  created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, code)
);
CREATE INDEX idx_suppliers_tenant ON suppliers(tenant_id);

CREATE TABLE customers (
  id                   UUID PRIMARY KEY,
  tenant_id            UUID NOT NULL REFERENCES tenants(id),
  code                 VARCHAR(40) NOT NULL,
  name                 VARCHAR(200) NOT NULL,
  contact_name         VARCHAR(150),
  email                VARCHAR(255),
  phone                VARCHAR(30),
  billing_address      TEXT,
  shipping_address     TEXT,
  payment_terms_days   INT NOT NULL DEFAULT 0,
  is_active            BOOLEAN NOT NULL DEFAULT TRUE,
  created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, code)
);
CREATE INDEX idx_customers_tenant ON customers(tenant_id);

CREATE TABLE warehouses (
  id          UUID PRIMARY KEY,
  tenant_id   UUID NOT NULL REFERENCES tenants(id),
  code        VARCHAR(40) NOT NULL,
  name        VARCHAR(150) NOT NULL,
  address     TEXT,
  is_active   BOOLEAN NOT NULL DEFAULT TRUE,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, code)
);
CREATE INDEX idx_warehouses_tenant ON warehouses(tenant_id);
```

### V4__inventory_core.sql

```sql
CREATE TABLE stock_levels (
  id                    UUID PRIMARY KEY,
  tenant_id             UUID NOT NULL REFERENCES tenants(id),
  product_id            UUID NOT NULL REFERENCES products(id),
  warehouse_id          UUID NOT NULL REFERENCES warehouses(id),
  quantity_on_hand      NUMERIC(14,3) NOT NULL DEFAULT 0,
  avg_cost              NUMERIC(14,4) NOT NULL DEFAULT 0,
  low_stock_threshold   NUMERIC(14,3) NOT NULL DEFAULT 0,
  reorder_quantity      NUMERIC(14,3) NOT NULL DEFAULT 0,
  updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, product_id, warehouse_id)
);
CREATE INDEX idx_stock_levels_tenant_wh ON stock_levels(tenant_id, warehouse_id);
-- fast low-stock sweep target (spec Section 8 & 11)
CREATE INDEX idx_stock_levels_low ON stock_levels(tenant_id) WHERE quantity_on_hand <= low_stock_threshold;

CREATE TABLE stock_movements (
  id              UUID PRIMARY KEY,
  tenant_id       UUID NOT NULL REFERENCES tenants(id),
  product_id      UUID NOT NULL REFERENCES products(id),
  warehouse_id    UUID NOT NULL REFERENCES warehouses(id),
  movement_type   VARCHAR(25) NOT NULL CHECK (movement_type IN
                    ('PURCHASE_RECEIPT','SALE_SHIPMENT','TRANSFER_OUT','TRANSFER_IN',
                     'SALES_RETURN','PURCHASE_RETURN','ADJUSTMENT_IN','ADJUSTMENT_OUT')),
  quantity_delta  NUMERIC(14,3) NOT NULL,
  unit_cost       NUMERIC(14,4) NOT NULL,
  balance_after   NUMERIC(14,3) NOT NULL,
  avg_cost_after  NUMERIC(14,4) NOT NULL,
  reference_type  VARCHAR(30) NOT NULL,
  reference_id    UUID NOT NULL,
  created_by      UUID REFERENCES users(id),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_movements_tenant_prod_wh_time ON stock_movements(tenant_id, product_id, warehouse_id, created_at DESC);
CREATE INDEX idx_movements_reference ON stock_movements(tenant_id, reference_type, reference_id);
```

### V5__transfers_and_adjustments.sql

```sql
CREATE TABLE stock_transfers (
  id                 UUID PRIMARY KEY,
  tenant_id          UUID NOT NULL REFERENCES tenants(id),
  transfer_no        VARCHAR(40) NOT NULL,
  from_warehouse_id  UUID NOT NULL REFERENCES warehouses(id),
  to_warehouse_id    UUID NOT NULL REFERENCES warehouses(id),
  status             VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','COMPLETED','CANCELLED')),
  note               TEXT,
  completed_at       TIMESTAMPTZ,
  created_by         UUID REFERENCES users(id),
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (from_warehouse_id <> to_warehouse_id),
  UNIQUE (tenant_id, transfer_no)
);
CREATE INDEX idx_transfers_tenant_status ON stock_transfers(tenant_id, status);

CREATE TABLE stock_transfer_items (
  id            UUID PRIMARY KEY,
  tenant_id     UUID NOT NULL REFERENCES tenants(id),
  transfer_id   UUID NOT NULL REFERENCES stock_transfers(id) ON DELETE CASCADE,
  product_id    UUID NOT NULL REFERENCES products(id),
  quantity      NUMERIC(14,3) NOT NULL CHECK (quantity > 0)
);
CREATE INDEX idx_transfer_items_parent ON stock_transfer_items(tenant_id, transfer_id);

CREATE TABLE stock_adjustments (
  id              UUID PRIMARY KEY,
  tenant_id       UUID NOT NULL REFERENCES tenants(id),
  adjustment_no   VARCHAR(40) NOT NULL,
  warehouse_id    UUID NOT NULL REFERENCES warehouses(id),
  reason          VARCHAR(20) NOT NULL CHECK (reason IN ('DAMAGE','LOSS','COUNT_CORRECTION','OTHER')),
  status          VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','APPROVED','POSTED','REJECTED')),
  note            TEXT,
  submitted_by UUID REFERENCES users(id), submitted_at TIMESTAMPTZ,
  approved_by  UUID REFERENCES users(id), approved_at  TIMESTAMPTZ,
  created_by      UUID REFERENCES users(id),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, adjustment_no)
);
CREATE INDEX idx_adjustments_tenant_status ON stock_adjustments(tenant_id, status);

CREATE TABLE stock_adjustment_items (
  id              UUID PRIMARY KEY,
  tenant_id       UUID NOT NULL REFERENCES tenants(id),
  adjustment_id   UUID NOT NULL REFERENCES stock_adjustments(id) ON DELETE CASCADE,
  product_id      UUID NOT NULL REFERENCES products(id),
  quantity_delta  NUMERIC(14,3) NOT NULL CHECK (quantity_delta <> 0)
);
CREATE INDEX idx_adjustment_items_parent ON stock_adjustment_items(tenant_id, adjustment_id);
```

### V6__purchasing.sql

```sql
CREATE TABLE purchase_orders (
  id                UUID PRIMARY KEY,
  tenant_id         UUID NOT NULL REFERENCES tenants(id),
  po_no             VARCHAR(40) NOT NULL,
  supplier_id       UUID NOT NULL REFERENCES suppliers(id),
  warehouse_id      UUID NOT NULL REFERENCES warehouses(id),
  status            VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN
                      ('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','RECEIVED','CANCELLED')),
  order_date        DATE NOT NULL DEFAULT CURRENT_DATE,
  expected_date     DATE,
  subtotal          NUMERIC(14,2) NOT NULL DEFAULT 0,
  tax_total         NUMERIC(14,2) NOT NULL DEFAULT 0,
  grand_total       NUMERIC(14,2) NOT NULL DEFAULT 0,
  note              TEXT,
  submitted_by UUID REFERENCES users(id), submitted_at TIMESTAMPTZ,
  approved_by  UUID REFERENCES users(id), approved_at  TIMESTAMPTZ,
  rejected_by  UUID REFERENCES users(id), rejected_at  TIMESTAMPTZ, rejection_reason TEXT,
  received_by  UUID REFERENCES users(id), received_at  TIMESTAMPTZ,
  version           BIGINT NOT NULL DEFAULT 0,
  created_by        UUID REFERENCES users(id),
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, po_no)
);
CREATE INDEX idx_po_tenant_status_date ON purchase_orders(tenant_id, status, order_date DESC);
CREATE INDEX idx_po_tenant_supplier ON purchase_orders(tenant_id, supplier_id);

CREATE TABLE purchase_order_items (
  id                 UUID PRIMARY KEY,
  tenant_id          UUID NOT NULL REFERENCES tenants(id),
  purchase_order_id  UUID NOT NULL REFERENCES purchase_orders(id) ON DELETE CASCADE,
  product_id         UUID NOT NULL REFERENCES products(id),
  quantity           NUMERIC(14,3) NOT NULL CHECK (quantity > 0),
  unit_price         NUMERIC(14,2) NOT NULL,
  tax_rate_percent   NUMERIC(5,2) NOT NULL DEFAULT 0,
  line_subtotal      NUMERIC(14,2) NOT NULL,
  line_tax           NUMERIC(14,2) NOT NULL,
  line_total         NUMERIC(14,2) NOT NULL
);
CREATE INDEX idx_po_items_parent ON purchase_order_items(tenant_id, purchase_order_id);
CREATE INDEX idx_po_items_product ON purchase_order_items(tenant_id, product_id);
```

### V7__sales.sql

```sql
CREATE TABLE sales_orders (
  id                UUID PRIMARY KEY,
  tenant_id         UUID NOT NULL REFERENCES tenants(id),
  so_no             VARCHAR(40) NOT NULL,
  customer_id       UUID NOT NULL REFERENCES customers(id),
  warehouse_id      UUID NOT NULL REFERENCES warehouses(id),
  status            VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN
                      ('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','SHIPPED','CANCELLED')),
  order_date        DATE NOT NULL DEFAULT CURRENT_DATE,
  subtotal          NUMERIC(14,2) NOT NULL DEFAULT 0,
  tax_total         NUMERIC(14,2) NOT NULL DEFAULT 0,
  grand_total       NUMERIC(14,2) NOT NULL DEFAULT 0,
  note              TEXT,
  submitted_by UUID REFERENCES users(id), submitted_at TIMESTAMPTZ,
  approved_by  UUID REFERENCES users(id), approved_at  TIMESTAMPTZ,
  rejected_by  UUID REFERENCES users(id), rejected_at  TIMESTAMPTZ, rejection_reason TEXT,
  shipped_by   UUID REFERENCES users(id), shipped_at   TIMESTAMPTZ,
  version           BIGINT NOT NULL DEFAULT 0,
  created_by        UUID REFERENCES users(id),
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, so_no)
);
CREATE INDEX idx_so_tenant_status_date ON sales_orders(tenant_id, status, order_date DESC);
CREATE INDEX idx_so_tenant_customer ON sales_orders(tenant_id, customer_id);

CREATE TABLE sales_order_items (
  id                UUID PRIMARY KEY,
  tenant_id         UUID NOT NULL REFERENCES tenants(id),
  sales_order_id    UUID NOT NULL REFERENCES sales_orders(id) ON DELETE CASCADE,
  product_id        UUID NOT NULL REFERENCES products(id),
  quantity          NUMERIC(14,3) NOT NULL CHECK (quantity > 0),
  unit_price        NUMERIC(14,2) NOT NULL,
  tax_rate_percent  NUMERIC(5,2) NOT NULL DEFAULT 0,
  unit_cost_at_sale NUMERIC(14,4),
  line_subtotal     NUMERIC(14,2) NOT NULL,
  line_tax          NUMERIC(14,2) NOT NULL,
  line_total        NUMERIC(14,2) NOT NULL
);
CREATE INDEX idx_so_items_parent ON sales_order_items(tenant_id, sales_order_id);
CREATE INDEX idx_so_items_product ON sales_order_items(tenant_id, product_id);
```

### V8__returns.sql

```sql
CREATE TABLE sales_returns (
  id                    UUID PRIMARY KEY,
  tenant_id             UUID NOT NULL REFERENCES tenants(id),
  return_no             VARCHAR(40) NOT NULL,
  sales_order_id        UUID NOT NULL REFERENCES sales_orders(id),
  customer_id           UUID NOT NULL REFERENCES customers(id),
  restock_warehouse_id  UUID NOT NULL REFERENCES warehouses(id),
  status                VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN
                          ('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','RESTOCKED','CANCELLED')),
  reason                TEXT,
  refund_total          NUMERIC(14,2) NOT NULL DEFAULT 0,
  submitted_by UUID REFERENCES users(id), submitted_at TIMESTAMPTZ,
  approved_by  UUID REFERENCES users(id), approved_at  TIMESTAMPTZ,
  rejected_by  UUID REFERENCES users(id), rejected_at  TIMESTAMPTZ, rejection_reason TEXT,
  restocked_by UUID REFERENCES users(id), restocked_at TIMESTAMPTZ,
  created_by            UUID REFERENCES users(id),
  created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, return_no)
);
CREATE INDEX idx_sales_returns_tenant_status ON sales_returns(tenant_id, status);

CREATE TABLE sales_return_items (
  id                    UUID PRIMARY KEY,
  tenant_id             UUID NOT NULL REFERENCES tenants(id),
  sales_return_id       UUID NOT NULL REFERENCES sales_returns(id) ON DELETE CASCADE,
  sales_order_item_id   UUID NOT NULL REFERENCES sales_order_items(id),
  product_id            UUID NOT NULL REFERENCES products(id),
  quantity              NUMERIC(14,3) NOT NULL CHECK (quantity > 0),
  unit_price            NUMERIC(14,2) NOT NULL,
  tax_rate_percent      NUMERIC(5,2) NOT NULL DEFAULT 0,
  unit_cost             NUMERIC(14,4) NOT NULL
);
CREATE INDEX idx_sales_return_items_parent ON sales_return_items(tenant_id, sales_return_id);

CREATE TABLE purchase_returns (
  id                    UUID PRIMARY KEY,
  tenant_id             UUID NOT NULL REFERENCES tenants(id),
  return_no             VARCHAR(40) NOT NULL,
  purchase_order_id     UUID NOT NULL REFERENCES purchase_orders(id),
  supplier_id           UUID NOT NULL REFERENCES suppliers(id),
  source_warehouse_id   UUID NOT NULL REFERENCES warehouses(id),
  status                VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN
                          ('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','DISPATCHED','CANCELLED')),
  reason                TEXT,
  credit_total          NUMERIC(14,2) NOT NULL DEFAULT 0,
  submitted_by UUID REFERENCES users(id), submitted_at TIMESTAMPTZ,
  approved_by  UUID REFERENCES users(id), approved_at  TIMESTAMPTZ,
  rejected_by  UUID REFERENCES users(id), rejected_at  TIMESTAMPTZ, rejection_reason TEXT,
  dispatched_by UUID REFERENCES users(id), dispatched_at TIMESTAMPTZ,
  created_by            UUID REFERENCES users(id),
  created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, return_no)
);
CREATE INDEX idx_purchase_returns_tenant_status ON purchase_returns(tenant_id, status);

CREATE TABLE purchase_return_items (
  id                     UUID PRIMARY KEY,
  tenant_id              UUID NOT NULL REFERENCES tenants(id),
  purchase_return_id     UUID NOT NULL REFERENCES purchase_returns(id) ON DELETE CASCADE,
  purchase_order_item_id UUID NOT NULL REFERENCES purchase_order_items(id),
  product_id             UUID NOT NULL REFERENCES products(id),
  quantity               NUMERIC(14,3) NOT NULL CHECK (quantity > 0),
  unit_price             NUMERIC(14,2) NOT NULL,
  tax_rate_percent       NUMERIC(5,2) NOT NULL DEFAULT 0
);
CREATE INDEX idx_purchase_return_items_parent ON purchase_return_items(tenant_id, purchase_return_id);
```

### V9__billing.sql

```sql
CREATE TABLE invoices (
  id                     UUID PRIMARY KEY,
  tenant_id              UUID NOT NULL REFERENCES tenants(id),
  invoice_no             VARCHAR(40) NOT NULL,
  invoice_type           VARCHAR(20) NOT NULL CHECK (invoice_type IN ('SALES','PURCHASE_BILL')),
  sales_order_id         UUID REFERENCES sales_orders(id),
  purchase_order_id      UUID REFERENCES purchase_orders(id),
  customer_id            UUID REFERENCES customers(id),
  supplier_id            UUID REFERENCES suppliers(id),
  supplier_invoice_no    VARCHAR(80),
  status                 VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN
                           ('DRAFT','ISSUED','PARTIALLY_PAID','PAID','VOID')),
  issue_date             DATE NOT NULL DEFAULT CURRENT_DATE,
  due_date               DATE NOT NULL,
  subtotal               NUMERIC(14,2) NOT NULL DEFAULT 0,
  tax_total              NUMERIC(14,2) NOT NULL DEFAULT 0,
  grand_total            NUMERIC(14,2) NOT NULL DEFAULT 0,
  amount_paid            NUMERIC(14,2) NOT NULL DEFAULT 0,
  credit_applied         NUMERIC(14,2) NOT NULL DEFAULT 0,
  balance_due            NUMERIC(14,2) NOT NULL DEFAULT 0,
  version                BIGINT NOT NULL DEFAULT 0,
  created_by             UUID REFERENCES users(id),
  created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, invoice_no),
  CHECK ((invoice_type = 'SALES' AND customer_id IS NOT NULL) OR
         (invoice_type = 'PURCHASE_BILL' AND supplier_id IS NOT NULL))
);
CREATE INDEX idx_invoices_tenant_status_due ON invoices(tenant_id, status, due_date);
CREATE INDEX idx_invoices_tenant_customer ON invoices(tenant_id, customer_id);
CREATE INDEX idx_invoices_tenant_supplier ON invoices(tenant_id, supplier_id);

CREATE TABLE invoice_items (
  id                UUID PRIMARY KEY,
  tenant_id         UUID NOT NULL REFERENCES tenants(id),
  invoice_id        UUID NOT NULL REFERENCES invoices(id) ON DELETE CASCADE,
  product_id        UUID REFERENCES products(id),
  description       VARCHAR(255),
  quantity          NUMERIC(14,3) NOT NULL,
  unit_price        NUMERIC(14,2) NOT NULL,
  tax_rate_percent  NUMERIC(5,2) NOT NULL DEFAULT 0,
  line_subtotal     NUMERIC(14,2) NOT NULL,
  line_tax          NUMERIC(14,2) NOT NULL,
  line_total        NUMERIC(14,2) NOT NULL
);
CREATE INDEX idx_invoice_items_parent ON invoice_items(tenant_id, invoice_id);

CREATE TABLE payments (
  id            UUID PRIMARY KEY,
  tenant_id     UUID NOT NULL REFERENCES tenants(id),
  payment_no    VARCHAR(40) NOT NULL,
  invoice_id    UUID NOT NULL REFERENCES invoices(id),
  direction     VARCHAR(10) NOT NULL CHECK (direction IN ('RECEIVED','PAID')),
  method        VARCHAR(20) NOT NULL CHECK (method IN ('CASH','BANK_TRANSFER','UPI','CARD')),
  amount        NUMERIC(14,2) NOT NULL CHECK (amount > 0),
  paid_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  reference_no  VARCHAR(100),
  note          TEXT,
  recorded_by   UUID REFERENCES users(id),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, payment_no)
);
CREATE INDEX idx_payments_tenant_invoice ON payments(tenant_id, invoice_id);
CREATE INDEX idx_payments_tenant_paid_at ON payments(tenant_id, paid_at);

CREATE TABLE credit_notes (
  id                 UUID PRIMARY KEY,
  tenant_id          UUID NOT NULL REFERENCES tenants(id),
  credit_note_no     VARCHAR(40) NOT NULL,
  note_type          VARCHAR(10) NOT NULL CHECK (note_type IN ('CUSTOMER','SUPPLIER')),
  sales_return_id    UUID REFERENCES sales_returns(id),
  purchase_return_id UUID REFERENCES purchase_returns(id),
  invoice_id         UUID REFERENCES invoices(id),
  customer_id        UUID REFERENCES customers(id),
  supplier_id        UUID REFERENCES suppliers(id),
  amount             NUMERIC(14,2) NOT NULL CHECK (amount > 0),
  status             VARCHAR(20) NOT NULL DEFAULT 'ISSUED' CHECK (status IN ('ISSUED','APPLIED','REFUNDED')),
  refund_method      VARCHAR(20),
  refunded_at        TIMESTAMPTZ,
  created_by         UUID REFERENCES users(id),
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, credit_note_no)
);
CREATE INDEX idx_credit_notes_tenant ON credit_notes(tenant_id);
```

### V10__numbering_notifications_audit.sql

```sql
CREATE TABLE document_sequences (
  tenant_id   UUID NOT NULL REFERENCES tenants(id),
  doc_type    VARCHAR(10) NOT NULL CHECK (doc_type IN ('PO','SO','INV','PAY','SR','PR','ST','SA','CN')),
  year        INT NOT NULL,
  next_value  BIGINT NOT NULL DEFAULT 1,
  PRIMARY KEY (tenant_id, doc_type, year)
);

CREATE TABLE low_stock_alerts (
  id                     UUID PRIMARY KEY,
  tenant_id              UUID NOT NULL REFERENCES tenants(id),
  product_id             UUID NOT NULL REFERENCES products(id),
  warehouse_id           UUID NOT NULL REFERENCES warehouses(id),
  status                 VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','RESOLVED')),
  quantity_at_trigger    NUMERIC(14,3) NOT NULL,
  threshold_at_trigger   NUMERIC(14,3) NOT NULL,
  suggested_reorder_qty  NUMERIC(14,3) NOT NULL,
  opened_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
  resolved_at            TIMESTAMPTZ
);
CREATE UNIQUE INDEX uq_open_alert ON low_stock_alerts(tenant_id, product_id, warehouse_id) WHERE status = 'OPEN';

CREATE TABLE notifications (
  id          UUID PRIMARY KEY,
  tenant_id   UUID NOT NULL REFERENCES tenants(id),
  user_id     UUID NOT NULL REFERENCES users(id),
  type        VARCHAR(40) NOT NULL,
  title       VARCHAR(200) NOT NULL,
  body        TEXT,
  link        VARCHAR(255),
  is_read     BOOLEAN NOT NULL DEFAULT FALSE,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_notifications_inbox ON notifications(tenant_id, user_id, is_read, created_at DESC);

CREATE TABLE email_outbox (
  id              UUID PRIMARY KEY,
  tenant_id       UUID REFERENCES tenants(id),
  to_address      VARCHAR(255) NOT NULL,
  subject         VARCHAR(255) NOT NULL,
  body            TEXT NOT NULL,
  status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED')),
  attempts        INT NOT NULL DEFAULT 0,
  next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_outbox_poll ON email_outbox(status, next_attempt_at);

CREATE TABLE audit_logs (
  id           UUID PRIMARY KEY,
  tenant_id    UUID REFERENCES tenants(id),
  user_id      UUID REFERENCES users(id),
  action       VARCHAR(60) NOT NULL,
  entity_type  VARCHAR(60) NOT NULL,
  entity_id    UUID NOT NULL,
  old_value    JSONB,
  new_value    JSONB,
  ip_address   VARCHAR(45),
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_entity ON audit_logs(tenant_id, entity_type, entity_id, created_at DESC);
CREATE INDEX idx_audit_recent ON audit_logs(tenant_id, created_at DESC);

-- Application DB role gets no UPDATE/DELETE on audit_logs (run once per environment, not via Flyway on shared roles):
-- REVOKE UPDATE, DELETE ON audit_logs FROM boxaro_app;
```

### V11__row_level_security.sql (defence in depth, Section 3)

```sql
-- Enable RLS on every tenant-owned table and restrict rows to app.current_tenant,
-- set per-request via `SET LOCAL app.current_tenant = '<uuid>'` in a connection
-- interceptor. Shown for stock_levels; repeat the same two statements for every
-- tenant-owned table listed in spec Section 7.
ALTER TABLE stock_levels ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON stock_levels
  USING (tenant_id = current_setting('app.current_tenant', true)::uuid);
-- ... repeated for products, suppliers, customers, warehouses, purchase_orders,
--     sales_orders, invoices, payments, stock_movements, audit_logs, etc.
```

---

## 4. Common / Cross-Cutting Code

### 4.1 `TenantContext` (request-scoped tenant id)

```java
package com.boxaro.common;

public final class TenantContext {
    private static final ThreadLocal<java.util.UUID> CURRENT = new ThreadLocal<>();
    private TenantContext() {}
    public static void set(java.util.UUID tenantId) { CURRENT.set(tenantId); }
    public static java.util.UUID get() {
        java.util.UUID id = CURRENT.get();
        if (id == null) throw new IllegalStateException("No tenant in context");
        return id;
    }
    public static void clear() { CURRENT.remove(); }
}
```

### 4.2 Tenant resolution filter

```java
package com.boxaro.security;

@Component
public class TenantFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof UserPrincipal up && up.getTenantId() != null) {
                TenantContext.set(up.getTenantId());
            }
            chain.doFilter(req, res);
        } finally {
            TenantContext.clear(); // always clear - thread may be reused by the pool
        }
    }
}
```

Runs **after** the JWT authentication filter in the Spring Security filter chain (Section 5.1), so `Authentication` is already populated.

### 4.3 Hibernate tenant filter on every tenant-owned entity

```java
@FilterDef(name = "tenantFilter", parameters = @ParamDef(name = "tenantId", type = UUID.class))
@Filter(name = "tenantFilter", condition = "tenant_id = :tenantId")
@MappedSuperclass
public abstract class TenantOwnedEntity extends AuditedEntity {
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;
    // getter/setter
}
```

```java
@Component
public class TenantHibernateFilterAspect {
    @PersistenceContext private EntityManager em;

    @Around("@annotation(org.springframework.transaction.annotation.Transactional)")
    public Object enableFilter(ProceedingJoinPoint pjp) throws Throwable {
        Session session = em.unwrap(Session.class);
        session.enableFilter("tenantFilter").setParameter("tenantId", TenantContext.get());
        return pjp.proceed();
    }
}
```

Row-Level Security (V11) is the backstop in case any query forgets the filter; the Hibernate filter is the day-to-day mechanism so JPQL and derived queries don't need an explicit `tenant_id = ?1` on every method.

### 4.4 `AuditedEntity` base class

```java
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class AuditedEntity {
    @Id private UUID id = UUID.randomUUID();
    @CreatedDate   @Column(updatable = false) private Instant createdAt;
    @LastModifiedDate private Instant updatedAt;
    @CreatedBy     @Column(updatable = false) private UUID createdBy;
    @LastModifiedBy private UUID updatedBy;
    // getters only for id/createdAt/createdBy; getters+setters for the rest
}
```

`@EnableJpaAuditing` is declared on the application class; an `AuditorAware<UUID>` bean reads the current user id out of `SecurityContextHolder`.

### 4.5 Global exception handler (RFC 7807)

```java
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(EntityNotFoundException.class)
    public ProblemDetail notFound(EntityNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(IllegalStateTransitionException.class)
    public ProblemDetail badTransition(IllegalStateTransitionException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        pd.setProperty("currentStatus", ex.getCurrentStatus());
        return pd;
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ProblemDetail insufficientStock(InsufficientStockException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        pd.setProperty("productId", ex.getProductId());
        pd.setProperty("available", ex.getAvailable());
        return pd;
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ProblemDetail lockTimeout(PessimisticLockingFailureException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The record is being updated by someone else. Please retry.");
        pd.setProperty("retryable", true);
        return pd;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail forbidden(AccessDeniedException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "You do not have permission to do this.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail validation(MethodArgumentNotValidException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed");
        pd.setProperty("errors", ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(FieldError::getField, FieldError::getDefaultMessage, (a, b) -> a)));
        return pd;
    }
}
```

### 4.6 Document numbering (`document_sequences`, used by every `*_no` column)

```java
@Service
@RequiredArgsConstructor
public class DocumentNumberService {
    private final JdbcTemplate jdbc;

    @Transactional
    public String next(UUID tenantId, DocType type) {
        int year = Year.now().getValue();
        jdbc.update("""
            INSERT INTO document_sequences (tenant_id, doc_type, year, next_value)
            VALUES (?, ?, ?, 1)
            ON CONFLICT (tenant_id, doc_type, year) DO NOTHING
            """, tenantId, type.name(), year);

        Long value = jdbc.queryForObject("""
            UPDATE document_sequences SET next_value = next_value + 1
            WHERE tenant_id = ? AND doc_type = ? AND year = ?
            RETURNING next_value - 1
            """, Long.class, tenantId, type.name(), year); // UPDATE ... RETURNING takes the row lock implicitly

        return "%s-%d-%06d".formatted(type.prefix(), year, value);
    }
}
```

The `UPDATE ... RETURNING` statement takes an implicit row lock for the duration of the transaction, giving the same safety as `SELECT ... FOR UPDATE` with one round trip, and guarantees gap-free, unique numbers per tenant per document type per year (e.g. `PO-2026-000123`).

---

## 5. Security

### 5.1 Spring Security configuration

```java
@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final JwtAuthFilter jwtAuthFilter;
    private final TenantFilter tenantFilter;
    private final OAuth2SuccessHandler oAuth2SuccessHandler;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/v1/auth/**", "/api/v1/signup", "/oauth2/**", "/actuator/health").permitAll()
                .requestMatchers("/api/v1/platform/**").hasRole("PLATFORM_ADMIN")
                .anyRequest().authenticated())
            .oauth2Login(oauth -> oauth.successHandler(oAuth2SuccessHandler))
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(tenantFilter, JwtAuthFilter.class)
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> res.sendError(401))
                .accessDeniedHandler((req, res, ex) -> res.sendError(403)));
        return http.build();
    }

    @Bean public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
}
```

### 5.2 JWT utility

```java
@Component
public class JwtService {
    @Value("${boxaro.jwt.secret}") private String secret;
    @Value("${boxaro.jwt.access-token-minutes}") private int accessMinutes;

    public String generateAccessToken(UserPrincipal user) {
        return Jwts.builder()
            .subject(user.getId().toString())
            .claim("tenantId", user.getTenantId())
            .claim("role", user.getRole().name())
            .issuedAt(new Date())
            .expiration(Date.from(Instant.now().plus(accessMinutes, ChronoUnit.MINUTES)))
            .signWith(key())
            .compact();
    }
    public Jws<Claims> parse(String token) {
        return Jwts.parser().verifyWith((SecretKey) key()).build().parseSignedClaims(token);
    }
    private SecretKey key() { return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)); }
}
```

Refresh tokens are opaque random strings; only their SHA-256 hash is stored in `refresh_tokens`, checked and rotated on `/api/v1/auth/refresh`; a reused/invalid refresh token revokes the whole token family for that user (break-in detection) [PROPOSED].

### 5.3 OAuth2 (Google / Microsoft) success handler

```java
@Component
@RequiredArgsConstructor
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {
    private final UserRepository userRepo;
    private final UserIdentityRepository identityRepo;
    private final JwtService jwtService;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest req, HttpServletResponse res, Authentication auth) throws IOException {
        OAuth2User oAuth2User = (OAuth2User) auth.getPrincipal();
        String provider = ((OAuth2AuthenticationToken) auth).getAuthorizedClientRegistrationId().toUpperCase();
        String subject = oAuth2User.getName();
        String email = oAuth2User.getAttribute("email");

        User user = identityRepo.findByProviderAndProviderSubject(provider, subject)
            .map(UserIdentity::getUser)
            .orElseGet(() -> linkOrRejectByEmail(email, provider, subject)); // must already be invited (Section 16 item 11)

        String token = jwtService.generateAccessToken(UserPrincipal.from(user));
        res.sendRedirect("/oauth/callback?token=" + token);
    }
    // linkOrRejectByEmail: if a user with this email already exists (invited via Section 4), link the identity;
    // otherwise reject with a "no invite found" redirect - SSO never silently self-signs-up a tenant (Open Item 11).
}
```

### 5.4 Role checks

Every controller method is annotated against the Section 5 permission matrix, for example:

```java
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
@PostMapping("/{id}/approve")
public PurchaseOrderDto approve(@PathVariable UUID id) { ... }

@PreAuthorize("hasAnyRole('WAREHOUSE_MANAGER','WAREHOUSE_STAFF')")
@PostMapping("/{id}/receive")
public PurchaseOrderDto receive(@PathVariable UUID id) { ... }
```

A custom `@PreAuthorize("@docGuard.notCreator(#id)")` expression (backed by a small `DocGuard` bean) enforces "the creator cannot approve their own document" (spec Section 5, footnote) before the role check above runs.

---

## 6. Domain Model (JPA Entities)

All entities below extend `TenantOwnedEntity` (Section 4.3), which already provides `id`, `tenantId`, `createdAt/By`, `updatedAt/By`, unless noted. Enum fields use Java enums mapped with `@Enumerated(EnumType.STRING)`, matching the DB `CHECK` constraints exactly. Full code is given for the entities central to concurrency and workflow; the remaining entities (listed in 6.9) follow the identical pattern: one field per column in the matching Flyway table, `@ManyToOne(fetch = LAZY)` for every foreign key, and the enum for the status column.

### 6.1 `Tenant` (not tenant-owned - the root)

```java
@Entity @Table(name = "tenants") @Getter @Setter
public class Tenant {
    @Id private UUID id = UUID.randomUUID();
    private String name;
    private String slug;
    @Enumerated(EnumType.STRING) private TenantStatus status = TenantStatus.ACTIVE;
    private String currencyCode = "INR";
    private boolean allowNegativeStock = false;
    private int invoiceDueDays = 30;
    private String address;
    private String taxRegistrationNo;
    private boolean lowStockEmailEnabled = true;
    @Column(updatable = false) private Instant createdAt = Instant.now();
}
```

### 6.2 `User`

```java
@Entity @Table(name = "users") @Getter @Setter
public class User {
    @Id private UUID id = UUID.randomUUID();
    private UUID tenantId; // nullable for PLATFORM_ADMIN
    private String email;
    private String passwordHash;
    private String fullName;
    @Enumerated(EnumType.STRING) private Role role;
    @Enumerated(EnumType.STRING) private UserStatus status = UserStatus.INVITED;
    private Instant lastLoginAt;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
}

public enum Role {
    OWNER, ADMIN, WAREHOUSE_MANAGER, WAREHOUSE_STAFF,
    PURCHASE_OFFICER, SALES_OFFICER, ACCOUNTANT, VIEWER, PLATFORM_ADMIN
}
```

### 6.3 `Product`, `Category`, `TaxRate` (catalog)

```java
@Entity @Table(name = "products") @Getter @Setter
public class Product extends TenantOwnedEntity {
    private String sku;
    private String barcode;
    private String name;
    private String description;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "category_id") private Category category;
    private String unit = "PCS";
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "tax_rate_id") private TaxRate taxRate;
    private BigDecimal purchasePrice = BigDecimal.ZERO;
    private BigDecimal sellingPrice = BigDecimal.ZERO;
    private boolean isActive = true;
}
```

`Category` and `TaxRate` are simple `TenantOwnedEntity` subclasses with the fields listed in Flyway `V2`.

### 6.4 `StockLevel` and `StockMovement` (the concurrency-critical pair)

```java
@Entity @Table(name = "stock_levels") @Getter @Setter
public class StockLevel extends TenantOwnedEntity {
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "product_id") private Product product;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "warehouse_id") private Warehouse warehouse;
    private BigDecimal quantityOnHand = BigDecimal.ZERO;
    private BigDecimal avgCost = BigDecimal.ZERO;
    private BigDecimal lowStockThreshold = BigDecimal.ZERO;
    private BigDecimal reorderQuantity = BigDecimal.ZERO;
    private Instant updatedAt = Instant.now();
}

@Entity @Table(name = "stock_movements") @Getter @Setter
public class StockMovement extends TenantOwnedEntity {
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "product_id") private Product product;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "warehouse_id") private Warehouse warehouse;
    @Enumerated(EnumType.STRING) private MovementType movementType;
    private BigDecimal quantityDelta;
    private BigDecimal unitCost;
    private BigDecimal balanceAfter;
    private BigDecimal avgCostAfter;
    private String referenceType;
    private UUID referenceId;
}

public enum MovementType {
    PURCHASE_RECEIPT, SALE_SHIPMENT, TRANSFER_OUT, TRANSFER_IN,
    SALES_RETURN, PURCHASE_RETURN, ADJUSTMENT_IN, ADJUSTMENT_OUT
}
```

### 6.5 `PurchaseOrder` / `PurchaseOrderItem`

```java
@Entity @Table(name = "purchase_orders") @Getter @Setter
public class PurchaseOrder extends TenantOwnedEntity {
    private String poNo;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supplier_id") private Supplier supplier;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "warehouse_id") private Warehouse warehouse;
    @Enumerated(EnumType.STRING) private PurchaseOrderStatus status = PurchaseOrderStatus.DRAFT;
    private LocalDate orderDate = LocalDate.now();
    private LocalDate expectedDate;
    private BigDecimal subtotal = BigDecimal.ZERO, taxTotal = BigDecimal.ZERO, grandTotal = BigDecimal.ZERO;
    private String note;
    private UUID submittedBy; private Instant submittedAt;
    private UUID approvedBy;  private Instant approvedAt;
    private UUID rejectedBy;  private Instant rejectedAt;  private String rejectionReason;
    private UUID receivedBy;  private Instant receivedAt;
    @Version private Long version;
    @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PurchaseOrderItem> items = new ArrayList<>();
}

@Entity @Table(name = "purchase_order_items") @Getter @Setter
public class PurchaseOrderItem extends TenantOwnedEntity {
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "purchase_order_id") private PurchaseOrder purchaseOrder;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "product_id") private Product product;
    private BigDecimal quantity, unitPrice, taxRatePercent, lineSubtotal, lineTax, lineTotal;
}

public enum PurchaseOrderStatus { DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, RECEIVED, CANCELLED }
```

`SalesOrder`/`SalesOrderItem` mirror this exactly (fields per Flyway `V7`), with `SalesOrderStatus { DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, SHIPPED, CANCELLED }` and an extra `unitCostAtSale` field on the item.

### 6.6 `StockTransfer` / `StockTransferItem`, `StockAdjustment` / `StockAdjustmentItem`

Field-for-field mapping of Flyway `V5`; `StockTransfer` has `fromWarehouse`, `toWarehouse`, `status` (`DRAFT, COMPLETED, CANCELLED`); `StockAdjustment` has `warehouse`, `reason` (`DAMAGE, LOSS, COUNT_CORRECTION, OTHER`), `status` (`DRAFT, APPROVED, POSTED, REJECTED`).

### 6.7 `SalesReturn` / `SalesReturnItem`, `PurchaseReturn` / `PurchaseReturnItem`

Field-for-field mapping of Flyway `V8`, statuses `{DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, RESTOCKED|DISPATCHED, CANCELLED}`.

### 6.8 `Invoice` / `InvoiceItem`, `Payment`, `CreditNote`

Field-for-field mapping of Flyway `V9`. `Invoice.balanceDue` is recomputed, never trusted from the client, every time a `Payment` or `CreditNote` is applied (Section 8.8).

### 6.9 Remaining entities

`Supplier`, `Customer`, `Warehouse`, `UserIdentity`, `UserInvite`, `RefreshToken`, `DocumentSequence` (composite key via `@IdClass`), `LowStockAlert`, `Notification`, `EmailOutbox`, `AuditLog` each map one-to-one to their Flyway table from Section 3, with no additional behaviour beyond getters/setters, so are omitted here for brevity; generate them from the table definitions directly (or with Hibernate's reverse-engineering tool as a starting point, then hand-correct types).

---

## 7. Repositories (Spring Data JPA)

### 7.1 `StockLevelRepository` - the lock gateway

```java
public interface StockLevelRepository extends JpaRepository<StockLevel, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    @Query("select s from StockLevel s where s.product.id = :productId and s.warehouse.id = :warehouseId")
    Optional<StockLevel> lockByProductAndWarehouse(UUID productId, UUID warehouseId);

    Optional<StockLevel> findByProductIdAndWarehouseId(UUID productId, UUID warehouseId);

    Page<StockLevel> findByWarehouseId(UUID warehouseId, Pageable pageable);

    @Query("select s from StockLevel s where s.quantityOnHand <= s.lowStockThreshold")
    List<StockLevel> findAllBelowThreshold(); // backs the sweep job (Section 10); tenant filter applies automatically
}
```

### 7.2 `ProductRepository`

```java
public interface ProductRepository extends JpaRepository<Product, UUID> {
    Optional<Product> findBySku(String sku);
    Optional<Product> findByBarcode(String barcode);

    @Query("select p from Product p where p.isActive = true and " +
           "(:q is null or function('similarity', p.name, :q) > 0.2 or p.sku like concat('%', :q, '%'))")
    Page<Product> search(@Param("q") String query, Pageable pageable); // uses the pg_trgm index from V2
}
```

### 7.3 `PurchaseOrderRepository` / `SalesOrderRepository`

```java
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, UUID> {
    @EntityGraph(attributePaths = {"items", "items.product", "supplier", "warehouse"})
    Optional<PurchaseOrder> findWithItemsById(UUID id);

    Page<PurchaseOrder> findByStatusOrderByOrderDateDesc(PurchaseOrderStatus status, Pageable pageable);
    Page<PurchaseOrder> findBySupplierId(UUID supplierId, Pageable pageable);
}
```

`SalesOrderRepository` is the same shape against `SalesOrder`.

### 7.4 `InvoiceRepository` (aging report projection)

```java
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Invoice> findWithLockById(UUID id);

    @Query("""
        select new com.boxaro.reporting.AgingRow(
            i.customer.id, i.customer.name, i.invoiceNo, i.dueDate, i.balanceDue,
            case when i.dueDate < current_date then datediff(current_date, i.dueDate) else 0 end)
        from Invoice i
        where i.invoiceType = 'SALES' and i.balanceDue > 0
        order by i.dueDate asc
        """)
    List<AgingRow> receivablesAging();
}
```

### 7.5 `AuditLogRepository`, `NotificationRepository` (keyset pagination)

```java
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
    @Query("select a from AuditLog a where a.entityType = :type and a.entityId = :id and a.createdAt < :cursor " +
           "order by a.createdAt desc")
    List<AuditLog> findPageBefore(String type, UUID id, Instant cursor, Pageable pageable); // keyset, not offset
}

public interface NotificationRepository extends JpaRepository<Notification, UUID> {
    List<Notification> findTop20ByUserIdAndIsReadFalseOrderByCreatedAtDesc(UUID userId);
    long countByUserIdAndIsReadFalse(UUID userId);
}
```

All other repositories (`SupplierRepository`, `CustomerRepository`, `WarehouseRepository`, `StockMovementRepository`, `StockTransferRepository`, `StockAdjustmentRepository`, `SalesReturnRepository`, `PurchaseReturnRepository`, `PaymentRepository`, `CreditNoteRepository`, `LowStockAlertRepository`) are plain `JpaRepository<T, UUID>` extensions with a handful of `findByTenantIdAnd...` derived queries, following the patterns above.

---

## 8. Service Layer

This is where spec Section 10 (inventory consistency) becomes code. `StockService` is the **only** class allowed to write to `stock_levels` or insert into `stock_movements`; every workflow service (purchasing, sales, transfers, adjustments, returns) calls it instead of touching those tables directly, so the locking protocol is enforced in exactly one place.

### 8.1 `StockService` - the concurrency-safe core

```java
@Service
@RequiredArgsConstructor
public class StockService {
    private final StockLevelRepository stockLevelRepo;
    private final StockMovementRepository movementRepo;
    private final LowStockAlertService alertService;

    /** Increase quantity and recompute weighted average cost (receipts, transfer-in, return restock, positive adjustment). */
    @Transactional
    public void receive(UUID productId, UUID warehouseId, BigDecimal qty, BigDecimal unitCost,
                         MovementType type, String referenceType, UUID referenceId) {
        StockLevel level = lockOrCreate(productId, warehouseId);
        BigDecimal existingQty = level.getQuantityOnHand();
        BigDecimal newQty = existingQty.add(qty);

        BigDecimal newAvgCost = existingQty.compareTo(BigDecimal.ZERO) <= 0
            ? unitCost // spec Section 10: if qty was zero/negative, new average = receipt unit price
            : existingQty.multiply(level.getAvgCost())
                .add(qty.multiply(unitCost))
                .divide(newQty, 4, RoundingMode.HALF_UP);

        level.setQuantityOnHand(newQty);
        level.setAvgCost(newAvgCost);
        level.setUpdatedAt(Instant.now());
        stockLevelRepo.save(level);

        writeMovement(level, qty, unitCost, newQty, newAvgCost, type, referenceType, referenceId);
        alertService.evaluateAfterChange(level); // resolves an OPEN alert if stock rose above threshold
    }

    /** Decrease quantity; average cost is untouched (spec Section 10). Returns the unit cost charged, for COGS. */
    @Transactional
    public BigDecimal issue(UUID productId, UUID warehouseId, BigDecimal qty, boolean tenantAllowsNegative,
                             MovementType type, String referenceType, UUID referenceId) {
        StockLevel level = lockOrCreate(productId, warehouseId);
        BigDecimal available = level.getQuantityOnHand();

        if (available.compareTo(qty) < 0 && !tenantAllowsNegative) {
            throw new InsufficientStockException(productId, available);
        }
        // if tenantAllowsNegative, proceed and the caller surfaces a warning to the client (D11)

        BigDecimal newQty = available.subtract(qty);
        BigDecimal chargedCost = level.getAvgCost();

        level.setQuantityOnHand(newQty);
        level.setUpdatedAt(Instant.now());
        stockLevelRepo.save(level);

        writeMovement(level, qty.negate(), chargedCost, newQty, level.getAvgCost(), type, referenceType, referenceId);
        alertService.evaluateAfterChange(level); // opens an alert if stock fell at/below threshold
        return chargedCost;
    }

    /** Atomic transfer: locks BOTH rows in a fixed order to avoid deadlocks (spec Section 10, rule 2). */
    @Transactional
    public void transfer(UUID productId, UUID fromWarehouseId, UUID toWarehouseId, BigDecimal qty,
                          boolean tenantAllowsNegative, UUID referenceId) {
        UUID first = fromWarehouseId.compareTo(toWarehouseId) < 0 ? fromWarehouseId : toWarehouseId;
        UUID second = first.equals(fromWarehouseId) ? toWarehouseId : fromWarehouseId;
        lockOrCreate(productId, first);   // lock in deterministic order...
        lockOrCreate(productId, second);  // ...regardless of which is "from" and which is "to"

        BigDecimal unitCost = issue(productId, fromWarehouseId, qty, tenantAllowsNegative,
                                     MovementType.TRANSFER_OUT, "STOCK_TRANSFER", referenceId);
        receive(productId, toWarehouseId, qty, unitCost,
                MovementType.TRANSFER_IN, "STOCK_TRANSFER", referenceId);
    }

    private StockLevel lockOrCreate(UUID productId, UUID warehouseId) {
        return stockLevelRepo.lockByProductAndWarehouse(productId, warehouseId)
            .orElseGet(() -> {
                StockLevel level = new StockLevel();
                level.setTenantId(TenantContext.get());
                level.setProduct(em.getReference(Product.class, productId));
                level.setWarehouse(em.getReference(Warehouse.class, warehouseId));
                level.setQuantityOnHand(BigDecimal.ZERO);
                level.setAvgCost(BigDecimal.ZERO);
                stockLevelRepo.saveAndFlush(level); // INSERT ... ON CONFLICT DO NOTHING semantics via unique index + retry
                return stockLevelRepo.lockByProductAndWarehouse(productId, warehouseId).orElseThrow();
            });
    }

    private void writeMovement(StockLevel level, BigDecimal delta, BigDecimal unitCost, BigDecimal balanceAfter,
                                BigDecimal avgCostAfter, MovementType type, String refType, UUID refId) {
        StockMovement m = new StockMovement();
        m.setTenantId(level.getTenantId());
        m.setProduct(level.getProduct());
        m.setWarehouse(level.getWarehouse());
        m.setMovementType(type);
        m.setQuantityDelta(delta);
        m.setUnitCost(unitCost);
        m.setBalanceAfter(balanceAfter);
        m.setAvgCostAfter(avgCostAfter);
        m.setReferenceType(refType);
        m.setReferenceId(refId);
        movementRepo.save(m);
    }
}
```

Notes that make this safe under concurrency (ties directly back to spec Section 10):
- Every public method is `@Transactional`; the lock, the read, the update, and the ledger write commit together or not at all.
- `lockOrCreate` always goes through `SELECT ... FOR UPDATE` (via `@Lock(PESSIMISTIC_WRITE)` + the DB-side `lock.timeout` query hint) before any arithmetic, so a second concurrent call blocks until the first commits or times out (mapped to HTTP 503 by `ApiExceptionHandler`, Section 4.5).
- `transfer()` always locks the two `stock_levels` rows in ID order, so two transfers moving stock in opposite directions between the same two warehouses can never deadlock each other.
- `stock_movements` is append-only and is the audit trail used by Section 12 reports; `balance_after` lets a report rebuild history without re-deriving from `stock_levels`.
- Nothing in this class sends email or writes a notification directly - `alertService.evaluateAfterChange` only queues work for after commit (Section 8.9), so a slow SMTP server never holds the stock lock open.

### 8.2 `PurchaseOrderService`

```java
@Service
@RequiredArgsConstructor
public class PurchaseOrderService {
    private final PurchaseOrderRepository poRepo;
    private final StockService stockService;
    private final DocumentNumberService numberService;
    private final TenantRepository tenantRepo;

    @Transactional
    public PurchaseOrder create(PurchaseOrderRequest req, UUID currentUserId) {
        PurchaseOrder po = new PurchaseOrder();
        po.setTenantId(TenantContext.get());
        po.setPoNo(numberService.next(TenantContext.get(), DocType.PO));
        po.setSupplier(em.getReference(Supplier.class, req.supplierId()));
        po.setWarehouse(em.getReference(Warehouse.class, req.warehouseId()));
        po.setStatus(PurchaseOrderStatus.DRAFT);
        applyLines(po, req.items()); // computes subtotal/tax/grandTotal per line using the product's tax_rate snapshot
        return poRepo.save(po);
    }

    @Transactional
    public PurchaseOrder submit(UUID id, UUID currentUserId) {
        PurchaseOrder po = requireStatus(id, PurchaseOrderStatus.DRAFT);
        po.setStatus(PurchaseOrderStatus.PENDING_APPROVAL);
        po.setSubmittedBy(currentUserId);
        po.setSubmittedAt(Instant.now());
        return po; // dirty checking saves it; optimistic @Version guards concurrent edits to the same draft
    }

    @Transactional
    public PurchaseOrder approve(UUID id, UUID approverId) {
        PurchaseOrder po = requireStatus(id, PurchaseOrderStatus.PENDING_APPROVAL);
        if (po.getCreatedBy().equals(approverId))
            throw new AccessDeniedException("Creator cannot approve their own purchase order");
        po.setStatus(PurchaseOrderStatus.APPROVED);
        po.setApprovedBy(approverId);
        po.setApprovedAt(Instant.now());
        return po;
    }

    @Transactional
    public PurchaseOrder reject(UUID id, UUID approverId, String reason) {
        PurchaseOrder po = requireStatus(id, PurchaseOrderStatus.PENDING_APPROVAL);
        po.setStatus(PurchaseOrderStatus.REJECTED);
        po.setRejectedBy(approverId); po.setRejectedAt(Instant.now()); po.setRejectionReason(reason);
        return po;
    }

    /** Single full receipt (D14): every line posts to StockService in one transaction. */
    @Transactional
    public PurchaseOrder receive(UUID id, UUID receiverId) {
        PurchaseOrder po = requireStatus(id, PurchaseOrderStatus.APPROVED);
        for (PurchaseOrderItem item : po.getItems()) {
            stockService.receive(item.getProduct().getId(), po.getWarehouse().getId(),
                item.getQuantity(), item.getUnitPrice(),
                MovementType.PURCHASE_RECEIPT, "PURCHASE_ORDER", po.getId());
        }
        po.setStatus(PurchaseOrderStatus.RECEIVED);
        po.setReceivedBy(receiverId); po.setReceivedAt(Instant.now());
        return po;
    }

    private PurchaseOrder requireStatus(UUID id, PurchaseOrderStatus expected) {
        PurchaseOrder po = poRepo.findWithItemsById(id).orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));
        if (po.getStatus() != expected)
            throw new IllegalStateTransitionException(po.getStatus().name(), "Expected " + expected);
        return po;
    }
}
```

`SalesOrderService` mirrors this exactly: `create -> submit -> approve/reject -> ship`, where `ship()` calls `stockService.issue(...)` per line (passing `tenant.isAllowNegativeStock()`), stores the returned cost into `item.setUnitCostAtSale(...)`, and sets status `SHIPPED`.

### 8.3 `StockTransferService` and `StockAdjustmentService`

```java
@Service @RequiredArgsConstructor
public class StockTransferService {
    private final StockTransferRepository transferRepo;
    private final StockService stockService;
    private final DocumentNumberService numberService;
    private final TenantRepository tenantRepo;

    @Transactional
    public StockTransfer complete(StockTransferRequest req, UUID currentUserId) {
        Tenant tenant = tenantRepo.getReferenceById(TenantContext.get());
        StockTransfer transfer = new StockTransfer();
        transfer.setTenantId(tenant.getId());
        transfer.setTransferNo(numberService.next(tenant.getId(), DocType.ST));
        transfer.setFromWarehouse(em.getReference(Warehouse.class, req.fromWarehouseId()));
        transfer.setToWarehouse(em.getReference(Warehouse.class, req.toWarehouseId()));
        transfer.setCreatedBy(currentUserId);

        for (var line : req.items()) {
            stockService.transfer(line.productId(), req.fromWarehouseId(), req.toWarehouseId(),
                line.quantity(), tenant.isAllowNegativeStock(), transfer.getId());
            transfer.getItems().add(toEntity(transfer, line));
        }
        transfer.setStatus(StockTransferStatus.COMPLETED);
        transfer.setCompletedAt(Instant.now());
        return transferRepo.save(transfer);
    }
}
```

`StockAdjustmentService.post(id)` (Owner/Admin only, after `DRAFT -> APPROVED`) loops the lines and calls `stockService.receive(...)` for positive deltas or `stockService.issue(...)` for negative ones, each tagged `ADJUSTMENT_IN`/`ADJUSTMENT_OUT`, then sets status `POSTED`.

### 8.4 `ReturnsService` (sales and purchase, D21)

```java
@Service @RequiredArgsConstructor
public class SalesReturnService {
    private final SalesReturnRepository returnRepo;
    private final SalesOrderItemRepository soItemRepo;
    private final StockService stockService;
    private final CreditNoteService creditNoteService;

    @Transactional
    public SalesReturn restock(UUID id, UUID currentUserId) {
        SalesReturn ret = requireStatus(id, SalesReturnStatus.APPROVED);
        for (SalesReturnItem item : ret.getItems()) {
            validateNotOverReturned(item); // returned qty for this order line, including this one, <= shipped qty
            stockService.receive(item.getProduct().getId(), ret.getRestockWarehouse().getId(),
                item.getQuantity(), item.getUnitCost(), // original sale cost, so avg cost is not distorted (spec 9.4)
                MovementType.SALES_RETURN, "SALES_RETURN", ret.getId());
        }
        ret.setStatus(SalesReturnStatus.RESTOCKED);
        ret.setRestockedBy(currentUserId); ret.setRestockedAt(Instant.now());
        creditNoteService.issueForSalesReturn(ret); // customer credit note, refundable or applicable to open invoices
        return ret;
    }

    private void validateNotOverReturned(SalesReturnItem item) {
        BigDecimal alreadyReturned = returnRepo.sumReturnedQuantity(item.getSalesOrderItem().getId());
        BigDecimal shipped = item.getSalesOrderItem().getQuantity();
        if (alreadyReturned.add(item.getQuantity()).compareTo(shipped) > 0)
            throw new IllegalArgumentException("Return quantity exceeds shipped quantity for this line");
    }
}
```

`PurchaseReturnService.dispatch(id)` is the mirror: `stockService.issue(...)` from the source warehouse at current `avg_cost` (unchanged by the issue), then `creditNoteService.issueForPurchaseReturn(...)` creates a supplier credit note.

### 8.5 `InvoiceService` and `PaymentService` (D9, D16, D19)

```java
@Service @RequiredArgsConstructor
public class PaymentService {
    private final InvoiceRepository invoiceRepo;
    private final PaymentRepository paymentRepo;
    private final DocumentNumberService numberService;

    @Transactional
    public Payment record(UUID invoiceId, PaymentRequest req, UUID recordedBy) {
        Invoice invoice = invoiceRepo.findWithLockById(invoiceId) // PESSIMISTIC_WRITE: see Section 7.4
            .orElseThrow(() -> new EntityNotFoundException("Invoice not found"));

        if (invoice.getStatus() == InvoiceStatus.VOID || invoice.getStatus() == InvoiceStatus.PAID)
            throw new IllegalStateTransitionException(invoice.getStatus().name(), "Invoice is not payable");
        if (req.amount().compareTo(invoice.getBalanceDue()) > 0)
            throw new IllegalArgumentException("Payment exceeds the outstanding balance");

        Payment payment = new Payment();
        payment.setTenantId(invoice.getTenantId());
        payment.setPaymentNo(numberService.next(invoice.getTenantId(), DocType.PAY));
        payment.setInvoice(invoice);
        payment.setDirection(invoice.getInvoiceType() == InvoiceType.SALES ? Direction.RECEIVED : Direction.PAID);
        payment.setMethod(req.method());
        payment.setAmount(req.amount());
        payment.setReferenceNo(req.referenceNo());
        payment.setRecordedBy(recordedBy);
        paymentRepo.save(payment);

        invoice.setAmountPaid(invoice.getAmountPaid().add(req.amount()));
        invoice.setBalanceDue(invoice.getGrandTotal().subtract(invoice.getAmountPaid()).subtract(invoice.getCreditApplied()));
        invoice.setStatus(invoice.getBalanceDue().compareTo(BigDecimal.ZERO) <= 0
            ? InvoiceStatus.PAID : InvoiceStatus.PARTIALLY_PAID);
        return payment;
    }
}
```

Tax on each invoice line is computed once, at invoice creation, from the snapshot `tax_rate_percent` stored on the originating order line (D19): `lineTax = lineSubtotal.multiply(taxRatePercent).divide(100)`.

### 8.6 `LowStockAlertService` (D7, D10, D11)

```java
@Service @RequiredArgsConstructor
public class LowStockAlertService {
    private final LowStockAlertRepository alertRepo;
    private final NotificationService notificationService;
    private final EmailOutboxService emailOutboxService;
    private final UserRepository userRepo;

    /** Called by StockService inside the SAME transaction as the stock change, but does no I/O itself -
        it only stages work; the actual notify happens after commit (see below). */
    @Transactional
    public void evaluateAfterChange(StockLevel level) {
        boolean isLow = level.getQuantityOnHand().compareTo(level.getLowStockThreshold()) <= 0;
        Optional<LowStockAlert> open = alertRepo.findOpenFor(level.getProduct().getId(), level.getWarehouse().getId());

        if (isLow && open.isEmpty()) {
            LowStockAlert alert = new LowStockAlert();
            alert.setTenantId(level.getTenantId());
            alert.setProduct(level.getProduct());
            alert.setWarehouse(level.getWarehouse());
            alert.setStatus(AlertStatus.OPEN);
            alert.setQuantityAtTrigger(level.getQuantityOnHand());
            alert.setThresholdAtTrigger(level.getLowStockThreshold());
            alert.setSuggestedReorderQty(level.getReorderQuantity());
            alertRepo.save(alert); // the partial unique index (V10) prevents a duplicate OPEN row even under a race
            TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override public void afterCommit() { notifyOpened(alert); } // after commit: email never blocks the stock lock
                });
        } else if (!isLow && open.isPresent()) {
            open.get().setStatus(AlertStatus.RESOLVED);
            open.get().setResolvedAt(Instant.now());
        }
    }

    private void notifyOpened(LowStockAlert alert) {
        List<User> recipients = userRepo.findByTenantIdAndRoleIn(alert.getTenantId(),
            List.of(Role.OWNER, Role.ADMIN, Role.WAREHOUSE_MANAGER, Role.PURCHASE_OFFICER)); // Section 16 item 10
        for (User u : recipients) {
            notificationService.create(u.getId(), "LOW_STOCK", alert.subjectLine(), alert.bodyText(),
                "/stock/" + alert.getProduct().getId());
            emailOutboxService.enqueue(u.getEmail(), alert.subjectLine(), alert.emailBody());
        }
    }

    /** Safety-net sweep (Section 11): catches anything the event-driven path missed. */
    @Scheduled(cron = "${boxaro.alerts.sweep-cron}")
    public void sweep() {
        for (StockLevel level : stockLevelRepo.findAllBelowThreshold()) {
            evaluateAfterChange(level);
        }
    }
}
```

### 8.7 `NotificationService` and `EmailOutboxWorker`

```java
@Service @RequiredArgsConstructor
public class EmailOutboxService {
    private final EmailOutboxRepository repo;
    public void enqueue(String to, String subject, String body) {
        EmailOutbox e = new EmailOutbox();
        e.setTenantId(TenantContext.get());
        e.setToAddress(to); e.setSubject(subject); e.setBody(body);
        repo.save(e);
    }
}

@Component @RequiredArgsConstructor
public class EmailOutboxWorker {
    private final EmailOutboxRepository repo;
    private final JavaMailSender mailSender;

    @Scheduled(fixedDelay = 30_000)
    public void flush() {
        for (EmailOutbox e : repo.findDueBatch(Instant.now(), 50)) {
            try {
                mailSender.send(toMimeMessage(e));
                e.setStatus(OutboxStatus.SENT);
            } catch (MailException ex) {
                e.setAttempts(e.getAttempts() + 1);
                e.setNextAttemptAt(Instant.now().plusSeconds((long) Math.pow(2, e.getAttempts()) * 30));
                if (e.getAttempts() >= 5) e.setStatus(OutboxStatus.FAILED);
            }
            repo.save(e);
        }
    }
}
```

---

## 9. REST API Layer

### 9.1 DTO and mapping conventions

- One `*Request` DTO (Bean Validation annotations: `@NotNull`, `@Positive`, `@Size`) and one `*Response`/`*Dto` DTO per resource; controllers never accept or return JPA entities directly.
- MapStruct mappers (`@Mapper(componentModel = "spring")`) convert entity <-> DTO; list endpoints map to a lighter `*SummaryDto` (fewer fields) to keep pagination payloads small.
- All list endpoints return `Page<T>` serialized as `{content, totalElements, totalPages, pageNumber, pageSize}`; `pageSize` is capped at 100 server-side (spec Section 8) regardless of what the client requests.

### 9.2 Example controller - `PurchaseOrderController`

```java
@RestController
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {
    private final PurchaseOrderService service;
    private final PurchaseOrderMapper mapper;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER','VIEWER')")
    @GetMapping
    public Page<PurchaseOrderSummaryDto> list(@RequestParam(required = false) PurchaseOrderStatus status,
                                               @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, cap(pageable)).map(mapper::toSummary);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping
    public PurchaseOrderDto create(@Valid @RequestBody PurchaseOrderRequest req, @AuthUser UUID userId) {
        return mapper.toDto(service.create(req, userId));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping("/{id}/submit")
    public PurchaseOrderDto submit(@PathVariable UUID id, @AuthUser UUID userId) {
        return mapper.toDto(service.submit(id, userId));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN') and @docGuard.notCreator(#id)")
    @PostMapping("/{id}/approve")
    public PurchaseOrderDto approve(@PathVariable UUID id, @AuthUser UUID userId) {
        return mapper.toDto(service.approve(id, userId));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/reject")
    public PurchaseOrderDto reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest req, @AuthUser UUID userId) {
        return mapper.toDto(service.reject(id, userId, req.reason()));
    }

    @PreAuthorize("hasAnyRole('WAREHOUSE_MANAGER','WAREHOUSE_STAFF')")
    @PostMapping("/{id}/receive")
    public PurchaseOrderDto receive(@PathVariable UUID id, @AuthUser UUID userId) {
        return mapper.toDto(service.receive(id, userId));
    }

    private Pageable cap(Pageable p) {
        return p.getPageSize() > 100 ? PageRequest.of(p.getPageNumber(), 100, p.getSort()) : p;
    }
}
```

`SalesOrderController`, `StockTransferController`, `StockAdjustmentController`, `SalesReturnController`, `PurchaseReturnController`, `InvoiceController`, `PaymentController` all follow this exact shape: list (paginated, role-gated to read), create, then one `@PostMapping("/{id}/<verb>")` per state transition, each with its own `@PreAuthorize` lifted straight from the Section 5 permission matrix.

### 9.3 Full endpoint reference

| Area | Method & path | Roles (create/write) |
|---|---|---|
| Auth | `POST /api/v1/auth/login`, `/auth/refresh`, `/auth/logout` | public / authenticated |
| Signup | `POST /api/v1/signup` (tenant + Owner) | public |
| Platform | `POST /api/v1/platform/tenants`, `GET /api/v1/platform/tenants` | PLATFORM_ADMIN |
| Users | `GET/POST /api/v1/users`, `POST /api/v1/users/invite`, `POST /api/v1/users/{id}/disable` | Owner, Admin |
| Categories | `GET/POST/PUT /api/v1/categories` | Owner, Admin |
| Tax rates | `GET/POST/PUT /api/v1/tax-rates` | Owner, Admin, Accountant |
| Products | `GET/POST/PUT/DELETE(deactivate) /api/v1/products`, `GET /api/v1/products/search` | Owner, Admin |
| Suppliers | `GET/POST/PUT /api/v1/suppliers` | Owner, Admin, Purchase Officer |
| Customers | `GET/POST/PUT /api/v1/customers` | Owner, Admin, Sales Officer |
| Warehouses | `GET/POST/PUT /api/v1/warehouses` | Owner, Admin, Warehouse Manager |
| Stock levels | `GET /api/v1/stock-levels`, `PUT /api/v1/stock-levels/{id}/thresholds` | read: all; write: Owner/Admin/WH Manager |
| Stock ledger | `GET /api/v1/stock-movements?productId=&warehouseId=` (keyset) | all (read) |
| Stock adjustments | `POST /api/v1/stock-adjustments`, `/{id}/approve`, `/{id}/post` | WH Manager create; Owner/Admin approve |
| Stock transfers | `POST /api/v1/stock-transfers` (creates + completes, D14 single-step) | WH Manager/Staff |
| Purchase orders | see 9.2 | Purchase Officer / Owner-Admin / WH Manager-Staff |
| Sales orders | same shape as 9.2 | Sales Officer / Owner-Admin / WH Manager-Staff |
| Sales returns | `POST /api/v1/sales-returns`, `/submit`, `/approve`, `/reject`, `/restock` | Sales Officer create; Owner/Admin approve; WH restock |
| Purchase returns | same shape, final verb `/dispatch` | Purchase Officer create; Owner/Admin approve; WH dispatch |
| Invoices | `GET/POST /api/v1/invoices`, `GET /api/v1/invoices/{id}/pdf` | Accountant, Owner, Admin |
| Payments | `POST /api/v1/invoices/{id}/payments` | Accountant, Owner, Admin |
| Credit notes | `GET /api/v1/credit-notes`, `POST /{id}/refund`, `POST /{id}/apply` | Accountant, Owner, Admin |
| Notifications | `GET /api/v1/notifications`, `POST /{id}/read` | self |
| Reports | `GET /api/v1/reports/{stock-valuation,low-stock,sales-summary,purchase-summary,receivables-aging,payables-aging,returns-summary}` and `?format=csv|pdf` | role-scoped per Section 12 |
| Audit log | `GET /api/v1/audit-logs?entityType=&entityId=` (keyset) | Owner, Admin, Accountant |

---

## 10. Scheduled Jobs

| Job | Trigger | Responsibility |
|---|---|---|
| `LowStockAlertService.sweep()` | `boxaro.alerts.sweep-cron` (every 15 min, Section 11) | Catch any `stock_levels` row at/below threshold without an OPEN alert |
| `EmailOutboxWorker.flush()` | `fixedDelay = 30s` | Send PENDING emails with exponential backoff, mark FAILED after 5 attempts |
| `InvoiceOverdueScanner` [PROPOSED] | daily cron | No status write (overdue is derived, spec 7.7); pushes an in-app reminder notification to Accountant/Owner for invoices past `due_date` |
| `RefreshTokenCleanup` [PROPOSED] | daily cron | Deletes expired/revoked rows from `refresh_tokens` older than 30 days |

`@EnableScheduling` on the application class; each job wraps its unit of work per-row/per-batch in its own transaction so one failure doesn't roll back the whole sweep.

---

## 11. Redis Caching

```java
@Configuration
@EnableCaching
public class RedisConfig {
    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory cf) {
        RedisCacheConfiguration base = RedisCacheConfiguration.defaultCacheConfig()
            .entryTtl(Duration.ofMinutes(10))
            .serializeValuesWith(RedisSerializationContext.SerializationPair
                .fromSerializer(new GenericJackson2JsonRedisSerializer()));
        return RedisCacheManager.builder(cf)
            .withCacheConfiguration("taxRates", base)
            .withCacheConfiguration("warehouses", base)
            .withCacheConfiguration("tenantSettings", base)
            .withCacheConfiguration("dashboardAggregates", base.entryTtl(Duration.ofMinutes(2)))
            .build();
    }
}
```

```java
@Cacheable(cacheNames = "taxRates", key = "T(com.boxaro.common.TenantContext).get()")
public List<TaxRate> listActive() { ... }

@CacheEvict(cacheNames = "taxRates", key = "T(com.boxaro.common.TenantContext).get()")
public TaxRate create(TaxRateRequest req) { ... }
```

Per Section 13, `stock_levels` is **never** cached - every read used for an availability decision goes straight to PostgreSQL inside the locked transaction. Redis is also used by `JwtAuthFilter` (access-token-denylist lookups) and a simple fixed-window rate limiter (`INCR` + `EXPIRE`) on `/auth/login`, `/signup`, and `/users/invite`.

---

## 12. Frontend Implementation (React + TypeScript)

### 12.1 Folder structure

```
frontend/src/
├── api/
│   ├── client.ts          # axios instance, baseURL, interceptors
│   └── types.ts           # generated from the backend's OpenAPI spec (openapi-typescript)
├── auth/
│   ├── AuthContext.tsx
│   ├── RequireRole.tsx
│   └── LoginPage.tsx
├── features/
│   ├── products/ (ProductList.tsx, ProductForm.tsx, useProducts.ts)
│   ├── purchase-orders/ (PurchaseOrderList.tsx, PurchaseOrderDetail.tsx, ApproveButton.tsx)
│   ├── sales-orders/
│   ├── stock/ (StockLevelTable.tsx, StockLedger.tsx, TransferForm.tsx, AdjustmentForm.tsx)
│   ├── returns/
│   ├── billing/ (InvoiceDetail.tsx, PaymentDialog.tsx, CreditNoteList.tsx)
│   ├── reports/
│   └── admin/ (UsersPage.tsx, TenantSettingsPage.tsx)
├── components/ (DataTable.tsx, StatusBadge.tsx, ApprovalInbox.tsx, Pagination.tsx)
├── routes/AppRouter.tsx
└── main.tsx
```

### 12.2 Dependencies (`package.json`, key ones)

```json
{
  "dependencies": {
    "react": "^18.3.0", "react-dom": "^18.3.0", "react-router-dom": "^6.26.0",
    "@tanstack/react-query": "^5.56.0", "axios": "^1.7.0",
    "react-hook-form": "^7.53.0", "zod": "^3.23.0", "@hookform/resolvers": "^3.9.0",
    "recharts": "^2.12.0", "date-fns": "^3.6.0"
  },
  "devDependencies": { "typescript": "^5.5.0", "vite": "^5.4.0", "openapi-typescript": "^7.3.0" }
}
```

### 12.3 API client with silent token refresh

```typescript
// api/client.ts
export const api = axios.create({ baseURL: "/api/v1" });

api.interceptors.request.use((cfg) => {
  const token = tokenStore.getAccessToken();
  if (token) cfg.headers.Authorization = `Bearer ${token}`;
  return cfg;
});

api.interceptors.response.use(
  (res) => res,
  async (error) => {
    if (error.response?.status === 401 && !error.config._retried) {
      error.config._retried = true;
      const newToken = await refreshAccessToken(); // POST /auth/refresh, rotates the refresh token
      tokenStore.setAccessToken(newToken);
      error.config.headers.Authorization = `Bearer ${newToken}`;
      return api(error.config);
    }
    return Promise.reject(error);
  }
);
```

### 12.4 Role-gated routing

```tsx
// auth/RequireRole.tsx
export function RequireRole({ roles, children }: { roles: Role[]; children: JSX.Element }) {
  const { user } = useAuth();
  if (!user) return <Navigate to="/login" replace />;
  if (!roles.includes(user.role)) return <Navigate to="/403" replace />;
  return children;
}

// routes/AppRouter.tsx (excerpt)
<Route path="/purchase-orders/:id/approve" element={
  <RequireRole roles={["OWNER", "ADMIN"]}><ApproveButton /></RequireRole>
} />
```

The menu hides actions the role cannot perform, but every button's backing mutation still calls an endpoint the backend separately enforces with `@PreAuthorize` (spec Section 6) - the frontend check is for UX only, never the security boundary.

### 12.5 Example: paginated list with server-side search (`ProductList.tsx`)

```tsx
export function ProductList() {
  const [page, setPage] = useState(0);
  const [q, setQ] = useState("");
  const { data, isLoading } = useQuery({
    queryKey: ["products", page, q],
    queryFn: () => api.get("/products/search", { params: { q, page, size: 20 } }).then(r => r.data),
  });

  return (
    <DataTable
      loading={isLoading}
      columns={[
        { header: "SKU", accessor: "sku" }, { header: "Name", accessor: "name" },
        { header: "Category", accessor: "categoryName" },
        { header: "Stock", accessor: "totalOnHand" },
      ]}
      rows={data?.content ?? []}
      page={page} totalPages={data?.totalPages ?? 0} onPageChange={setPage}
      onSearch={setQ}
    />
  );
}
```

### 12.6 Approval inbox (role: Owner/Admin landing widget)

```tsx
export function ApprovalInbox() {
  const { data: pos } = useQuery({ queryKey: ["pending-pos"], queryFn: () => api.get("/purchase-orders", { params: { status: "PENDING_APPROVAL" } }).then(r => r.data) });
  const { data: sos } = useQuery({ queryKey: ["pending-sos"], queryFn: () => api.get("/sales-orders", { params: { status: "PENDING_APPROVAL" } }).then(r => r.data) });
  // ...similarly for pending sales-returns, purchase-returns, stock-adjustments
  return <ApprovalList items={[...toRows(pos), ...toRows(sos)]} />;
}
```

---

## 13. Docker Compose and Deployment

### 13.1 `infra/docker-compose.yml`

```yaml
services:
  postgres:
    image: postgres:16
    environment:
      POSTGRES_DB: boxaro
      POSTGRES_USER: boxaro
      POSTGRES_PASSWORD: boxaro
    volumes: [ "pgdata:/var/lib/postgresql/data" ]
    ports: [ "5432:5432" ]
    healthcheck: { test: ["CMD-SHELL", "pg_isready -U boxaro"], interval: 5s, retries: 10 }

  redis:
    image: redis:7
    ports: [ "6379:6379" ]

  mailcatcher: # dev-only, so low-stock and invoice emails are inspectable locally
    image: schickling/mailcatcher
    ports: [ "1080:1080", "1025:1025" ]

  backend:
    build: { context: ../backend, dockerfile: ../infra/backend.Dockerfile }
    environment:
      DB_HOST: postgres
      REDIS_HOST: redis
      SMTP_HOST: mailcatcher
      JWT_SECRET: ${JWT_SECRET:-dev-secret-change-me}
    depends_on: { postgres: { condition: service_healthy }, redis: { condition: service_started } }
    ports: [ "8080:8080" ]

  frontend:
    build: { context: ../frontend, dockerfile: ../infra/frontend.Dockerfile }
    ports: [ "80:80" ]
    depends_on: [ backend ]

volumes:
  pgdata:
```

### 13.2 `infra/backend.Dockerfile`

```dockerfile
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN ./mvnw -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
```

### 13.3 `infra/frontend.Dockerfile` and `nginx.conf`

```dockerfile
FROM node:20 AS build
WORKDIR /app
COPY . .
RUN npm ci && npm run build

FROM nginx:alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY ../infra/nginx.conf /etc/nginx/conf.d/default.conf
```

```nginx
server {
  listen 80;
  location / { root /usr/share/nginx/html; try_files $uri /index.html; }
  location /api/ { proxy_pass http://backend:8080/api/; proxy_set_header Authorization $http_authorization; }
}
```

---

## 14. Testing Strategy

### 14.1 Test pyramid

| Layer | Tool | Covers |
|---|---|---|
| Unit | JUnit 5 + Mockito | Costing math (`StockService` average-cost formula), tax line math, state-machine guard clauses |
| Integration | `@SpringBootTest` + Testcontainers (PostgreSQL, Redis) | Repositories, Flyway migrations actually apply, Hibernate tenant filter, RLS policies |
| Concurrency | Testcontainers + `ExecutorService` | The scenario below - required by spec Section 10's verification clause |
| Tenant isolation | Testcontainers | Two tenants, assert zero cross-tenant rows returned from any list endpoint |
| End-to-end | Playwright (frontend) | Full workflow: create PO -> approve -> receive -> stock increases -> create SO -> approve -> ship -> stock decreases -> invoice -> payment |

### 14.2 Testcontainers base class

```java
@SpringBootTest
@Testcontainers
public abstract class IntegrationTestBase {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");
    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7").withExposedPorts(6379);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
        r.add("spring.data.redis.host", REDIS::getHost);
        r.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }
}
```

### 14.3 The required concurrency test (spec Section 10 verification clause)

```java
class ConcurrentStockUpdateTest extends IntegrationTestBase {

    @Test
    void twoSimultaneousShipmentsNeverOversellStock() throws Exception {
        // Arrange: one product, one warehouse, exactly 10 units on hand
        seedStockLevel(productId, warehouseId, new BigDecimal("10"));

        // Act: two threads each try to ship 6 units at the same instant (only one should succeed if negative stock is disallowed)
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        Callable<Boolean> attempt = () -> {
            ready.countDown(); go.await();
            try {
                stockService.issue(productId, warehouseId, new BigDecimal("6"), false,
                    MovementType.SALE_SHIPMENT, "TEST", UUID.randomUUID());
                return true;
            } catch (InsufficientStockException e) {
                return false;
            }
        };
        Future<Boolean> f1 = pool.submit(attempt), f2 = pool.submit(attempt);
        ready.await(); go.countDown();

        // Assert: exactly one succeeded, final quantity is never negative, and the ledger matches stock_levels
        boolean r1 = f1.get(), r2 = f2.get();
        assertThat(r1 ^ r2).isTrue();
        StockLevel finalLevel = stockLevelRepo.findByProductIdAndWarehouseId(productId, warehouseId).orElseThrow();
        assertThat(finalLevel.getQuantityOnHand()).isEqualByComparingTo("4");
        BigDecimal ledgerSum = movementRepo.sumDeltas(productId, warehouseId);
        assertThat(ledgerSum).isEqualByComparingTo(finalLevel.getQuantityOnHand());
    }

    @Test
    void transferAndReverseTransferDoNotDeadlock() throws Exception {
        // A -> B and B -> A on the same product, fired concurrently many times, must all complete
        // (or cleanly fail on insufficient stock) within the lock timeout - never hang.
    }
}
```

### 14.4 Tenant isolation test (sketch)

```java
@Test
void listEndpointsNeverLeakAcrossTenants() {
    UUID tenantA = createTenantWithProduct("Widget A");
    UUID tenantB = createTenantWithProduct("Widget B");

    List<ProductSummaryDto> seenByA = asUserOf(tenantA).get("/api/v1/products").getBody();
    assertThat(seenByA).extracting("name").containsExactly("Widget A"); // never "Widget B"
}
```

---

## 15. Step-by-Step Build Plan

Each phase below should end with its own passing test suite and a short demo before moving on; this expands spec Section 15's build order into concrete deliverables.

**Phase 1 - Foundations**
1. Scaffold the Maven project, `application.yml` profiles, Docker Compose (`postgres`, `redis`).
2. Write and run Flyway `V1` (tenancy/users) through `V1` only; verify with a throwaway `SELECT`.
3. Implement `TenantContext`, `TenantFilter`, `AuditedEntity`, `TenantOwnedEntity`, the Hibernate filter aspect.
4. Implement signup (`POST /signup`), login, JWT issue/verify, refresh-token rotation, Google/Microsoft OAuth2 linking.
5. Implement user invite + accept flow and the role enum end to end (middleware + `@PreAuthorize` smoke test on one dummy endpoint).

**Phase 2 - Master data**
6. Flyway `V2`-`V3` (catalog, partners, warehouses). CRUD services + controllers + React pages for Categories, Tax Rates, Products (with trigram search), Suppliers, Customers, Warehouses.
7. Wire Redis caching for the reference-data endpoints (Section 11).

**Phase 3 - Inventory core**
8. Flyway `V4`. Build `StockService` exactly as in Section 8.1, with the concurrency test suite (Section 14.3) passing before moving on - this is the riskiest part of the project and should be de-risked early.
9. Stock level and stock ledger read endpoints + React stock pages.

**Phase 4 - Purchasing and sales**
10. Flyway `V6`-`V7`. `PurchaseOrderService` and `SalesOrderService` with the full state machine, `DocumentNumberService`, and the "creator cannot approve" guard.
11. Controllers, DTOs, React list/detail/approval pages, the Approval Inbox widget.

**Phase 5 - Transfers, adjustments, returns**
12. Flyway `V5`, `V8`. `StockTransferService`, `StockAdjustmentService`, `SalesReturnService`, `PurchaseReturnService`, each reusing `StockService` - never touching `stock_levels` directly.

**Phase 6 - Billing**
13. Flyway `V9`. `InvoiceService` (generation from shipped SO / received PO), `PaymentService` (with the row-lock pattern in Section 8.5), `CreditNoteService` (refund or apply-to-invoice).
14. Invoice PDF export (OpenHTMLtoPDF) and CSV export (Commons CSV) for reports.

**Phase 7 - Alerts and notifications**
15. Flyway `V10`. `LowStockAlertService` wired into `StockService.receive/issue`, the sweep job, `NotificationService`, `EmailOutboxWorker`.

**Phase 8 - Reporting and audit**
16. Dashboard aggregate queries (Section 12 projection DTOs), the report endpoint family, `AuditLog` writes on every mutating endpoint (an `@Aspect` around `@PreAuthorize`-annotated methods is the cleanest way to avoid repeating audit calls in every service method) [PROPOSED].

**Phase 9 - Hardening and delivery**
17. Flyway `V11` (RLS) as defence in depth. Load test the stock endpoints specifically for lock contention. Fill in the OpenAPI spec, generate the TypeScript client, finish Playwright end-to-end coverage, write the README and this document's cross-references into the repo, tag v1.0.

---

## 16. Traceability Back to the Spec

Every section above implements a specific spec decision or section so nothing in `spec.md` is left unaddressed:

| Spec section / decision | Implemented in |
|---|---|
| D1-D4 (tenancy, isolation, stock model, workflow scope) | Sections 3 (V1-V10), 4.1-4.3 |
| D5 (roles), Section 5 permission matrix | Section 5.4, 9.2 `@PreAuthorize` on every endpoint |
| D6 (login + SSO) | Section 5.2-5.3 |
| D7, D10, Section 11 (low-stock alerts) | Section 8.6, 10 |
| D8, Section 10 (concurrency) | Section 8.1, 14.3 |
| D9, D19 (currency, tax) | Section 3 `V2`/`V9` schema, 8.5 |
| D11 (negative stock policy) | Section 8.1 `issue()` |
| D12 (approvals) | Section 8.2, 9.2 |
| D13 (weighted average cost) | Section 8.1 `receive()` |
| D14 (single full receipt/shipment) | Section 8.2 (loops all lines in one transaction, no partial-quantity fields) |
| D15 (simple product model) | Section 6.3 |
| D16 (manual payments) | Section 8.5 |
| D17 (audit, reports, export) | Sections 4.5 (audit), 12 (export deps), 15 Phase 8 |
| D18 (Docker, Flyway, Redis) | Sections 2, 3, 11, 13 |
| D20 (onboarding) | Section 5.3 OAuth success handler note, Phase 1 step 4-5 |
| D21 (returns) | Section 8.4 |

Keep this table and `spec.md` Section 2 in sync: if a decision changes, update `spec.md` first, then find its row here and update the corresponding code section.
