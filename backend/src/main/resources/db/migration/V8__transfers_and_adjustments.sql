CREATE TABLE stock_transfers (
  id                 UUID PRIMARY KEY,
  tenant_id          UUID NOT NULL REFERENCES tenants(id),
  transfer_no        VARCHAR(40) NOT NULL,
  from_warehouse_id  UUID NOT NULL REFERENCES warehouses(id),
  to_warehouse_id    UUID NOT NULL REFERENCES warehouses(id),
  status             VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','COMPLETED','CANCELLED')),
  note               TEXT,
  completed_at       TIMESTAMPTZ,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by         UUID REFERENCES users(id),
  updated_by         UUID REFERENCES users(id),
  CHECK (from_warehouse_id <> to_warehouse_id),
  UNIQUE (tenant_id, transfer_no)
);
CREATE INDEX idx_transfers_tenant_status ON stock_transfers(tenant_id, status);

CREATE TABLE stock_transfer_items (
  id            UUID PRIMARY KEY,
  tenant_id     UUID NOT NULL REFERENCES tenants(id),
  transfer_id   UUID NOT NULL REFERENCES stock_transfers(id) ON DELETE CASCADE,
  product_id    UUID NOT NULL REFERENCES products(id),
  quantity      NUMERIC(14,3) NOT NULL CHECK (quantity > 0),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by    UUID REFERENCES users(id),
  updated_by    UUID REFERENCES users(id)
);
CREATE INDEX idx_transfer_items_parent ON stock_transfer_items(tenant_id, transfer_id);

CREATE TABLE stock_adjustments (
  id                UUID PRIMARY KEY,
  tenant_id         UUID NOT NULL REFERENCES tenants(id),
  adjustment_no     VARCHAR(40) NOT NULL,
  warehouse_id      UUID NOT NULL REFERENCES warehouses(id),
  reason            VARCHAR(20) NOT NULL CHECK (reason IN ('DAMAGE','LOSS','COUNT_CORRECTION','OTHER')),
  status            VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','APPROVED','POSTED','REJECTED')),
  note              TEXT,
  submitted_by      UUID REFERENCES users(id),
  submitted_at      TIMESTAMPTZ,
  approved_by       UUID REFERENCES users(id),
  approved_at       TIMESTAMPTZ,
  rejected_by       UUID REFERENCES users(id),
  rejected_at       TIMESTAMPTZ,
  rejection_reason  TEXT,
  posted_by         UUID REFERENCES users(id),
  posted_at         TIMESTAMPTZ,
  version           BIGINT NOT NULL DEFAULT 0,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by        UUID REFERENCES users(id),
  updated_by        UUID REFERENCES users(id),
  UNIQUE (tenant_id, adjustment_no)
);
CREATE INDEX idx_adjustments_tenant_status ON stock_adjustments(tenant_id, status);

CREATE TABLE stock_adjustment_items (
  id              UUID PRIMARY KEY,
  tenant_id       UUID NOT NULL REFERENCES tenants(id),
  adjustment_id   UUID NOT NULL REFERENCES stock_adjustments(id) ON DELETE CASCADE,
  product_id      UUID NOT NULL REFERENCES products(id),
  quantity_delta  NUMERIC(14,3) NOT NULL CHECK (quantity_delta <> 0),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by      UUID REFERENCES users(id),
  updated_by      UUID REFERENCES users(id)
);
CREATE INDEX idx_adjustment_items_parent ON stock_adjustment_items(tenant_id, adjustment_id);
