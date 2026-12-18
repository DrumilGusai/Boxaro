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
  submitted_by          UUID REFERENCES users(id),
  submitted_at          TIMESTAMPTZ,
  approved_by           UUID REFERENCES users(id),
  approved_at           TIMESTAMPTZ,
  rejected_by           UUID REFERENCES users(id),
  rejected_at           TIMESTAMPTZ,
  rejection_reason      TEXT,
  restocked_by          UUID REFERENCES users(id),
  restocked_at          TIMESTAMPTZ,
  version               BIGINT NOT NULL DEFAULT 0,
  created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by            UUID REFERENCES users(id),
  updated_by            UUID REFERENCES users(id),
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
  unit_cost             NUMERIC(14,4) NOT NULL,
  line_subtotal         NUMERIC(14,2) NOT NULL DEFAULT 0,
  line_tax              NUMERIC(14,2) NOT NULL DEFAULT 0,
  line_total            NUMERIC(14,2) NOT NULL DEFAULT 0,
  created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by            UUID REFERENCES users(id),
  updated_by            UUID REFERENCES users(id)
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
  submitted_by          UUID REFERENCES users(id),
  submitted_at          TIMESTAMPTZ,
  approved_by           UUID REFERENCES users(id),
  approved_at           TIMESTAMPTZ,
  rejected_by           UUID REFERENCES users(id),
  rejected_at           TIMESTAMPTZ,
  rejection_reason      TEXT,
  dispatched_by         UUID REFERENCES users(id),
  dispatched_at         TIMESTAMPTZ,
  version               BIGINT NOT NULL DEFAULT 0,
  created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by            UUID REFERENCES users(id),
  updated_by            UUID REFERENCES users(id),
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
  tax_rate_percent       NUMERIC(5,2) NOT NULL DEFAULT 0,
  line_subtotal          NUMERIC(14,2) NOT NULL DEFAULT 0,
  line_tax               NUMERIC(14,2) NOT NULL DEFAULT 0,
  line_total             NUMERIC(14,2) NOT NULL DEFAULT 0,
  created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by             UUID REFERENCES users(id),
  updated_by             UUID REFERENCES users(id)
);
CREATE INDEX idx_purchase_return_items_parent ON purchase_return_items(tenant_id, purchase_return_id);
