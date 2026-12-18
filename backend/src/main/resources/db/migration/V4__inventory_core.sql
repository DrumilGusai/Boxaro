CREATE TABLE stock_levels (
  id                    UUID PRIMARY KEY,
  tenant_id             UUID NOT NULL REFERENCES tenants(id),
  product_id            UUID NOT NULL REFERENCES products(id),
  warehouse_id          UUID NOT NULL REFERENCES warehouses(id),
  quantity_on_hand      NUMERIC(14,3) NOT NULL DEFAULT 0,
  avg_cost              NUMERIC(14,4) NOT NULL DEFAULT 0,
  low_stock_threshold   NUMERIC(14,3) NOT NULL DEFAULT 0,
  reorder_quantity      NUMERIC(14,3) NOT NULL DEFAULT 0,
  created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by            UUID REFERENCES users(id),
  updated_by            UUID REFERENCES users(id),
  UNIQUE (tenant_id, product_id, warehouse_id)
);
CREATE INDEX idx_stock_levels_tenant_wh ON stock_levels(tenant_id, warehouse_id);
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
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by      UUID REFERENCES users(id),
  updated_by      UUID REFERENCES users(id)
);
CREATE INDEX idx_movements_tenant_prod_wh_time ON stock_movements(tenant_id, product_id, warehouse_id, created_at DESC, id DESC);
CREATE INDEX idx_movements_tenant_time ON stock_movements(tenant_id, created_at DESC, id DESC);
CREATE INDEX idx_movements_reference ON stock_movements(tenant_id, reference_type, reference_id);
