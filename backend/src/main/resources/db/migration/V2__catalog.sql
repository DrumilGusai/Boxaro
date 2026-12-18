CREATE TABLE categories (
  id         UUID PRIMARY KEY,
  tenant_id  UUID NOT NULL REFERENCES tenants(id),
  name       VARCHAR(150) NOT NULL,
  parent_id  UUID REFERENCES categories(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by UUID REFERENCES users(id),
  updated_by UUID REFERENCES users(id),
  UNIQUE NULLS NOT DISTINCT (tenant_id, name, parent_id)
);
CREATE INDEX idx_categories_tenant ON categories(tenant_id);

CREATE TABLE tax_rates (
  id            UUID PRIMARY KEY,
  tenant_id     UUID NOT NULL REFERENCES tenants(id),
  name          VARCHAR(100) NOT NULL,
  rate_percent  NUMERIC(5,2) NOT NULL CHECK (rate_percent >= 0),
  is_active     BOOLEAN NOT NULL DEFAULT TRUE,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by    UUID REFERENCES users(id),
  updated_by    UUID REFERENCES users(id)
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
  created_by      UUID REFERENCES users(id),
  updated_by      UUID REFERENCES users(id),
  UNIQUE (tenant_id, sku)
);
CREATE UNIQUE INDEX uq_products_tenant_barcode ON products(tenant_id, barcode) WHERE barcode IS NOT NULL;
CREATE INDEX idx_products_tenant_category ON products(tenant_id, category_id);
CREATE INDEX idx_products_name_trgm ON products USING GIN (name gin_trgm_ops);
