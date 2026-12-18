DO $$
DECLARE
  tbl text;
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'boxaro_app') THEN
    CREATE ROLE boxaro_app NOLOGIN NOSUPERUSER NOBYPASSRLS;
  END IF;

  FOREACH tbl IN ARRAY ARRAY[
    'categories',
    'tax_rates',
    'products',
    'suppliers',
    'customers',
    'warehouses',
    'stock_levels',
    'stock_movements',
    'stock_transfers',
    'stock_transfer_items',
    'stock_adjustments',
    'stock_adjustment_items',
    'purchase_orders',
    'purchase_order_items',
    'sales_orders',
    'sales_order_items',
    'sales_returns',
    'sales_return_items',
    'purchase_returns',
    'purchase_return_items',
    'invoices',
    'invoice_items',
    'payments',
    'credit_notes',
    'document_sequences',
    'low_stock_alerts',
    'notifications',
    'audit_logs'
  ]
  LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', tbl);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', tbl);
    EXECUTE format(
      'CREATE POLICY tenant_isolation ON %I ' ||
      'USING (NULLIF(current_setting(''app.current_tenant'', true), '''') IS NULL ' ||
      'OR tenant_id = NULLIF(current_setting(''app.current_tenant'', true), '''')::uuid) ' ||
      'WITH CHECK (NULLIF(current_setting(''app.current_tenant'', true), '''') IS NULL ' ||
      'OR tenant_id = NULLIF(current_setting(''app.current_tenant'', true), '''')::uuid)',
      tbl
    );
  END LOOP;
END $$;

GRANT USAGE ON SCHEMA public TO boxaro_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO boxaro_app;
REVOKE UPDATE, DELETE ON audit_logs FROM boxaro_app;
