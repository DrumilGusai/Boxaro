CREATE TABLE document_sequences (
  tenant_id   UUID NOT NULL REFERENCES tenants(id),
  doc_type    VARCHAR(10) NOT NULL CHECK (doc_type IN ('PO','SO','INV','PAY','SR','PR','ST','SA','CN')),
  year        INT NOT NULL,
  next_value  BIGINT NOT NULL DEFAULT 1,
  PRIMARY KEY (tenant_id, doc_type, year)
);
