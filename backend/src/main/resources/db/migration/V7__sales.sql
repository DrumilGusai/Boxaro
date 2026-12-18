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
  submitted_by      UUID REFERENCES users(id),
  submitted_at      TIMESTAMPTZ,
  approved_by       UUID REFERENCES users(id),
  approved_at       TIMESTAMPTZ,
  rejected_by       UUID REFERENCES users(id),
  rejected_at       TIMESTAMPTZ,
  rejection_reason  TEXT,
  shipped_by        UUID REFERENCES users(id),
  shipped_at        TIMESTAMPTZ,
  version           BIGINT NOT NULL DEFAULT 0,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by        UUID REFERENCES users(id),
  updated_by        UUID REFERENCES users(id),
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
  line_total        NUMERIC(14,2) NOT NULL,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by        UUID REFERENCES users(id),
  updated_by        UUID REFERENCES users(id)
);
CREATE INDEX idx_so_items_parent ON sales_order_items(tenant_id, sales_order_id);
CREATE INDEX idx_so_items_product ON sales_order_items(tenant_id, product_id);
