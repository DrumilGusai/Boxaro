CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE tenants (
  id                      UUID PRIMARY KEY,
  name                    VARCHAR(200) NOT NULL,
  slug                    VARCHAR(100) NOT NULL UNIQUE,
  status                  VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                            CHECK (status IN ('ACTIVE','SUSPENDED')),
  currency_code           VARCHAR(3)   NOT NULL DEFAULT 'INR',
  allow_negative_stock    BOOLEAN      NOT NULL DEFAULT FALSE,
  invoice_due_days        INT          NOT NULL DEFAULT 30,
  address                 TEXT,
  tax_registration_no     VARCHAR(50),
  low_stock_email_enabled BOOLEAN      NOT NULL DEFAULT TRUE,
  created_at              TIMESTAMPTZ  NOT NULL DEFAULT now()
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
