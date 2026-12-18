CREATE TABLE audit_logs (
  id           UUID PRIMARY KEY,
  tenant_id    UUID REFERENCES tenants(id),
  user_id      UUID REFERENCES users(id),
  action       VARCHAR(80) NOT NULL,
  entity_type  VARCHAR(60) NOT NULL,
  entity_id    UUID NOT NULL,
  old_value    JSONB,
  new_value    JSONB,
  ip_address   VARCHAR(45),
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_entity ON audit_logs(tenant_id, entity_type, entity_id, created_at DESC, id DESC);
CREATE INDEX idx_audit_recent ON audit_logs(tenant_id, created_at DESC, id DESC);
