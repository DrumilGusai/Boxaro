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
  submitted_by      UUID REFERENCES users(id),
  submitted_at      TIMESTAMPTZ,
  approved_by       UUID REFERENCES users(id),
  approved_at       TIMESTAMPTZ,
  rejected_by       UUID REFERENCES users(id),
  rejected_at       TIMESTAMPTZ,
  rejection_reason  TEXT,
  received_by       UUID REFERENCES users(id),
  received_at       TIMESTAMPTZ,
  version           BIGINT NOT NULL DEFAULT 0,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by        UUID REFERENCES users(id),
  updated_by        UUID REFERENCES users(id),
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
  line_total         NUMERIC(14,2) NOT NULL,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by         UUID REFERENCES users(id),
  updated_by         UUID REFERENCES users(id)
);
CREATE INDEX idx_po_items_parent ON purchase_order_items(tenant_id, purchase_order_id);
CREATE INDEX idx_po_items_product ON purchase_order_items(tenant_id, product_id);
