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
  created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by             UUID REFERENCES users(id),
  updated_by             UUID REFERENCES users(id),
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
  description       VARCHAR(255) NOT NULL,
  quantity          NUMERIC(14,3) NOT NULL CHECK (quantity > 0),
  unit_price        NUMERIC(14,2) NOT NULL,
  tax_rate_percent  NUMERIC(5,2) NOT NULL DEFAULT 0,
  line_subtotal     NUMERIC(14,2) NOT NULL,
  line_tax          NUMERIC(14,2) NOT NULL,
  line_total        NUMERIC(14,2) NOT NULL,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by        UUID REFERENCES users(id),
  updated_by        UUID REFERENCES users(id)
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
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by    UUID REFERENCES users(id),
  updated_by    UUID REFERENCES users(id),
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
  refund_method      VARCHAR(20) CHECK (refund_method IS NULL OR refund_method IN ('CASH','BANK_TRANSFER','UPI','CARD')),
  refunded_at        TIMESTAMPTZ,
  version            BIGINT NOT NULL DEFAULT 0,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by         UUID REFERENCES users(id),
  updated_by         UUID REFERENCES users(id),
  UNIQUE (tenant_id, credit_note_no)
);
CREATE INDEX idx_credit_notes_tenant ON credit_notes(tenant_id);
