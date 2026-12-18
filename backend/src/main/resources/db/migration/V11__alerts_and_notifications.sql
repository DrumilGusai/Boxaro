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
  resolved_at            TIMESTAMPTZ,
  created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by             UUID REFERENCES users(id),
  updated_by             UUID REFERENCES users(id)
);
CREATE UNIQUE INDEX uq_open_alert ON low_stock_alerts(tenant_id, product_id, warehouse_id) WHERE status = 'OPEN';
CREATE INDEX idx_alerts_tenant_status ON low_stock_alerts(tenant_id, status, opened_at DESC);

CREATE TABLE notifications (
  id          UUID PRIMARY KEY,
  tenant_id   UUID NOT NULL REFERENCES tenants(id),
  user_id     UUID NOT NULL REFERENCES users(id),
  type        VARCHAR(40) NOT NULL,
  title       VARCHAR(200) NOT NULL,
  body        TEXT,
  link        VARCHAR(255),
  is_read     BOOLEAN NOT NULL DEFAULT FALSE,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by  UUID REFERENCES users(id),
  updated_by  UUID REFERENCES users(id)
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
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_by      UUID REFERENCES users(id),
  updated_by      UUID REFERENCES users(id)
);
CREATE INDEX idx_outbox_poll ON email_outbox(status, next_attempt_at);
