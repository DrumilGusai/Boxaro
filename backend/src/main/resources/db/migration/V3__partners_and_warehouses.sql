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
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by           UUID REFERENCES users(id),
  updated_by           UUID REFERENCES users(id),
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
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by           UUID REFERENCES users(id),
  updated_by           UUID REFERENCES users(id),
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
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by  UUID REFERENCES users(id),
  updated_by  UUID REFERENCES users(id),
  UNIQUE (tenant_id, code)
);
CREATE INDEX idx_warehouses_tenant ON warehouses(tenant_id);
