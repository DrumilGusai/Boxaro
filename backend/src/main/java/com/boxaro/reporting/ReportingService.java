package com.boxaro.reporting;

import com.boxaro.common.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReportingService {

    private final JdbcTemplate jdbc;

    @Cacheable(cacheNames = "dashboardAggregates", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional(readOnly = true)
    public ReportingDtos.DashboardDto getDashboard() {
        UUID tenantId = TenantContext.get();
        String currencyCode = jdbc.queryForObject(
                "SELECT currency_code FROM tenants WHERE id = ?",
                String.class,
                tenantId);

        BigDecimal totalStockValue = nonNull(jdbc.queryForObject(
                "SELECT COALESCE(SUM(quantity_on_hand * avg_cost), 0) FROM stock_levels WHERE tenant_id = ?",
                BigDecimal.class,
                tenantId));

        long totalSkusInStock = nonNull(jdbc.queryForObject(
                "SELECT COUNT(DISTINCT product_id) FROM stock_levels WHERE tenant_id = ? AND quantity_on_hand > 0",
                Long.class,
                tenantId));

        long openAlerts = nonNull(jdbc.queryForObject(
                "SELECT COUNT(*) FROM low_stock_alerts WHERE tenant_id = ? AND status = 'OPEN'",
                Long.class,
                tenantId));

        long pendingApprovals = nonNull(jdbc.queryForObject("""
                SELECT
                  (SELECT COUNT(*) FROM purchase_orders WHERE tenant_id = ? AND status = 'PENDING_APPROVAL') +
                  (SELECT COUNT(*) FROM sales_orders WHERE tenant_id = ? AND status = 'PENDING_APPROVAL') +
                  (SELECT COUNT(*) FROM sales_returns WHERE tenant_id = ? AND status = 'PENDING_APPROVAL') +
                  (SELECT COUNT(*) FROM purchase_returns WHERE tenant_id = ? AND status = 'PENDING_APPROVAL') +
                  (SELECT COUNT(*) FROM stock_adjustments WHERE tenant_id = ? AND status = 'DRAFT')
                """, Long.class, tenantId, tenantId, tenantId, tenantId, tenantId));

        LocalDate monthStart = LocalDate.now().withDayOfMonth(1);
        BigDecimal salesThisMonth = nonNull(jdbc.queryForObject(
                "SELECT COALESCE(SUM(grand_total), 0) FROM sales_orders WHERE tenant_id = ? AND status = 'SHIPPED' AND order_date >= ?",
                BigDecimal.class,
                tenantId,
                Date.valueOf(monthStart)));

        BigDecimal purchasesThisMonth = nonNull(jdbc.queryForObject(
                "SELECT COALESCE(SUM(grand_total), 0) FROM purchase_orders WHERE tenant_id = ? AND status = 'RECEIVED' AND order_date >= ?",
                BigDecimal.class,
                tenantId,
                Date.valueOf(monthStart)));

        BigDecimal receivablesDue = nonNull(jdbc.queryForObject(
                "SELECT COALESCE(SUM(balance_due), 0) FROM invoices WHERE tenant_id = ? AND invoice_type = 'SALES' AND status IN ('ISSUED','PARTIALLY_PAID')",
                BigDecimal.class,
                tenantId));

        BigDecimal payablesDue = nonNull(jdbc.queryForObject(
                "SELECT COALESCE(SUM(balance_due), 0) FROM invoices WHERE tenant_id = ? AND invoice_type = 'PURCHASE_BILL' AND status IN ('ISSUED','PARTIALLY_PAID')",
                BigDecimal.class,
                tenantId));

        LocalDate today = LocalDate.now();
        long overdueReceivables = nonNull(jdbc.queryForObject(
                "SELECT COUNT(*) FROM invoices WHERE tenant_id = ? AND invoice_type = 'SALES' AND status IN ('ISSUED','PARTIALLY_PAID') AND balance_due > 0 AND due_date < ?",
                Long.class,
                tenantId,
                Date.valueOf(today)));

        long overduePayables = nonNull(jdbc.queryForObject(
                "SELECT COUNT(*) FROM invoices WHERE tenant_id = ? AND invoice_type = 'PURCHASE_BILL' AND status IN ('ISSUED','PARTIALLY_PAID') AND balance_due > 0 AND due_date < ?",
                Long.class,
                tenantId,
                Date.valueOf(today)));

        List<ReportingDtos.StockByWarehouseRow> stockByWarehouse = jdbc.query("""
                SELECT w.id, w.code, w.name,
                       COALESCE(SUM(sl.quantity_on_hand), 0) AS total_qty,
                       COALESCE(SUM(sl.quantity_on_hand * sl.avg_cost), 0) AS total_val
                FROM warehouses w
                LEFT JOIN stock_levels sl ON sl.warehouse_id = w.id AND sl.tenant_id = w.tenant_id
                WHERE w.tenant_id = ? AND w.is_active = TRUE
                GROUP BY w.id, w.code, w.name
                ORDER BY total_val DESC, w.name ASC
                """, (rs, i) -> new ReportingDtos.StockByWarehouseRow(
                UUID.fromString(rs.getString("id")),
                rs.getString("code"),
                rs.getString("name"),
                rs.getBigDecimal("total_qty"),
                rs.getBigDecimal("total_val")), tenantId);

        List<ReportingDtos.LowStockRow> lowStock = lowStock(5);

        return new ReportingDtos.DashboardDto(
                currencyCode != null ? currencyCode : "INR",
                totalStockValue,
                totalSkusInStock,
                openAlerts,
                pendingApprovals,
                salesThisMonth,
                purchasesThisMonth,
                receivablesDue,
                payablesDue,
                overdueReceivables,
                overduePayables,
                stockByWarehouse,
                lowStock);
    }

    @Transactional(readOnly = true)
    public List<ReportingDtos.StockValuationRow> stockValuation(UUID warehouseId) {
        UUID tenantId = TenantContext.get();
        StringBuilder sql = new StringBuilder("""
                SELECT p.id AS product_id, p.sku, p.name AS product_name, p.unit,
                       w.id AS warehouse_id, w.code AS warehouse_code, w.name AS warehouse_name,
                       sl.quantity_on_hand, sl.avg_cost,
                       ROUND(sl.quantity_on_hand * sl.avg_cost, 2) AS total_value
                FROM stock_levels sl
                JOIN products p ON p.id = sl.product_id
                JOIN warehouses w ON w.id = sl.warehouse_id
                WHERE sl.tenant_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(tenantId);
        if (warehouseId != null) {
            sql.append(" AND sl.warehouse_id = ?");
            params.add(warehouseId);
        }
        sql.append(" ORDER BY total_value DESC, p.sku ASC");

        return jdbc.query(sql.toString(), (rs, i) -> new ReportingDtos.StockValuationRow(
                UUID.fromString(rs.getString("product_id")),
                rs.getString("sku"),
                rs.getString("product_name"),
                rs.getString("unit"),
                UUID.fromString(rs.getString("warehouse_id")),
                rs.getString("warehouse_code"),
                rs.getString("warehouse_name"),
                rs.getBigDecimal("quantity_on_hand"),
                rs.getBigDecimal("avg_cost"),
                rs.getBigDecimal("total_value")), params.toArray());
    }

    @Transactional(readOnly = true)
    public List<ReportingDtos.LowStockRow> lowStock() {
        return lowStock(500);
    }

    private List<ReportingDtos.LowStockRow> lowStock(int limit) {
        UUID tenantId = TenantContext.get();
        return jdbc.query("""
                SELECT p.id AS product_id, p.sku, p.name AS product_name, p.unit,
                       w.id AS warehouse_id, w.code AS warehouse_code, w.name AS warehouse_name,
                       sl.quantity_on_hand, sl.low_stock_threshold, sl.reorder_quantity,
                       (sl.low_stock_threshold - sl.quantity_on_hand) AS deficit
                FROM stock_levels sl
                JOIN products p ON p.id = sl.product_id
                JOIN warehouses w ON w.id = sl.warehouse_id
                WHERE sl.tenant_id = ?
                  AND sl.quantity_on_hand <= sl.low_stock_threshold
                ORDER BY deficit DESC, p.sku ASC
                LIMIT ?
                """, (rs, i) -> new ReportingDtos.LowStockRow(
                UUID.fromString(rs.getString("product_id")),
                rs.getString("sku"),
                rs.getString("product_name"),
                rs.getString("unit"),
                UUID.fromString(rs.getString("warehouse_id")),
                rs.getString("warehouse_code"),
                rs.getString("warehouse_name"),
                rs.getBigDecimal("quantity_on_hand"),
                rs.getBigDecimal("low_stock_threshold"),
                rs.getBigDecimal("reorder_quantity"),
                rs.getBigDecimal("deficit")), tenantId, limit);
    }

    @Transactional(readOnly = true)
    public List<ReportingDtos.SalesSummaryRow> salesSummary(LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.get();
        StringBuilder sql = new StringBuilder("""
                SELECT so.id, so.so_no, so.order_date, c.name AS customer_name, w.name AS warehouse_name,
                       so.subtotal, so.tax_total, so.grand_total,
                       COALESCE(SUM(soi.quantity * COALESCE(soi.unit_cost_at_sale, 0)), 0) AS cogs_total
                FROM sales_orders so
                JOIN customers c ON c.id = so.customer_id
                JOIN warehouses w ON w.id = so.warehouse_id
                LEFT JOIN sales_order_items soi ON soi.sales_order_id = so.id AND soi.tenant_id = so.tenant_id
                WHERE so.tenant_id = ? AND so.status = 'SHIPPED'
                """);
        List<Object> params = new ArrayList<>();
        params.add(tenantId);
        if (from != null) {
            sql.append(" AND so.order_date >= ?");
            params.add(Date.valueOf(from));
        }
        if (to != null) {
            sql.append(" AND so.order_date <= ?");
            params.add(Date.valueOf(to));
        }
        sql.append(" GROUP BY so.id, so.so_no, so.order_date, c.name, w.name, so.subtotal, so.tax_total, so.grand_total");
        sql.append(" ORDER BY so.order_date DESC, so.so_no DESC LIMIT 500");

        return jdbc.query(sql.toString(), (rs, i) -> {
            BigDecimal subtotal = rs.getBigDecimal("subtotal");
            BigDecimal cogs = rs.getBigDecimal("cogs_total");
            return new ReportingDtos.SalesSummaryRow(
                    UUID.fromString(rs.getString("id")),
                    rs.getString("so_no"),
                    rs.getDate("order_date").toLocalDate(),
                    rs.getString("customer_name"),
                    rs.getString("warehouse_name"),
                    subtotal,
                    rs.getBigDecimal("tax_total"),
                    rs.getBigDecimal("grand_total"),
                    cogs,
                    subtotal.subtract(cogs));
        }, params.toArray());
    }

    @Transactional(readOnly = true)
    public List<ReportingDtos.PurchaseSummaryRow> purchaseSummary(LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.get();
        StringBuilder sql = new StringBuilder("""
                SELECT po.id, po.po_no, po.order_date, s.name AS supplier_name, w.name AS warehouse_name,
                       po.subtotal, po.tax_total, po.grand_total
                FROM purchase_orders po
                JOIN suppliers s ON s.id = po.supplier_id
                JOIN warehouses w ON w.id = po.warehouse_id
                WHERE po.tenant_id = ? AND po.status = 'RECEIVED'
                """);
        List<Object> params = new ArrayList<>();
        params.add(tenantId);
        if (from != null) {
            sql.append(" AND po.order_date >= ?");
            params.add(Date.valueOf(from));
        }
        if (to != null) {
            sql.append(" AND po.order_date <= ?");
            params.add(Date.valueOf(to));
        }
        sql.append(" ORDER BY po.order_date DESC, po.po_no DESC LIMIT 500");

        return jdbc.query(sql.toString(), (rs, i) -> new ReportingDtos.PurchaseSummaryRow(
                UUID.fromString(rs.getString("id")),
                rs.getString("po_no"),
                rs.getDate("order_date").toLocalDate(),
                rs.getString("supplier_name"),
                rs.getString("warehouse_name"),
                rs.getBigDecimal("subtotal"),
                rs.getBigDecimal("tax_total"),
                rs.getBigDecimal("grand_total")), params.toArray());
    }

    @Transactional(readOnly = true)
    public List<ReportingDtos.AgingRow> aging(String invoiceType) {
        UUID tenantId = TenantContext.get();
        LocalDate today = LocalDate.now();
        String partyJoin = "SALES".equals(invoiceType)
                ? "JOIN customers p ON p.id = inv.customer_id"
                : "JOIN suppliers p ON p.id = inv.supplier_id";

        return jdbc.query("""
                SELECT inv.id, inv.invoice_no, p.name AS party_name,
                       inv.issue_date, inv.due_date, inv.grand_total, inv.balance_due
                FROM invoices inv
                """ + partyJoin + "\n" + """
                WHERE inv.tenant_id = ?
                  AND inv.invoice_type = ?
                  AND inv.status IN ('ISSUED', 'PARTIALLY_PAID')
                  AND inv.balance_due > 0
                ORDER BY inv.due_date ASC, inv.invoice_no ASC
                LIMIT 500
                """, (rs, i) -> {
            LocalDate due = rs.getDate("due_date").toLocalDate();
            long daysOverdue = Math.max(0L, ChronoUnit.DAYS.between(due, today));
            return new ReportingDtos.AgingRow(
                    UUID.fromString(rs.getString("id")),
                    rs.getString("invoice_no"),
                    rs.getString("party_name"),
                    rs.getDate("issue_date").toLocalDate(),
                    due,
                    rs.getBigDecimal("grand_total"),
                    rs.getBigDecimal("balance_due"),
                    daysOverdue,
                    agingBucket(daysOverdue));
        }, tenantId, invoiceType);
    }

    @Transactional(readOnly = true)
    public List<ReportingDtos.ReturnsSummaryRow> returnsSummary(LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.get();
        StringBuilder sql = new StringBuilder("""
                SELECT return_type, return_id, return_no, partner_name, warehouse_name, status, amount, return_date
                FROM (
                  SELECT 'SALES_RETURN' AS return_type, sr.id AS return_id, sr.return_no,
                         c.name AS partner_name, w.name AS warehouse_name, sr.status,
                         sr.refund_total AS amount, sr.created_at::date AS return_date
                  FROM sales_returns sr
                  JOIN customers c ON c.id = sr.customer_id
                  JOIN warehouses w ON w.id = sr.restock_warehouse_id
                  WHERE sr.tenant_id = ?
                  UNION ALL
                  SELECT 'PURCHASE_RETURN' AS return_type, pr.id AS return_id, pr.return_no,
                         s.name AS partner_name, w.name AS warehouse_name, pr.status,
                         pr.credit_total AS amount, pr.created_at::date AS return_date
                  FROM purchase_returns pr
                  JOIN suppliers s ON s.id = pr.supplier_id
                  JOIN warehouses w ON w.id = pr.source_warehouse_id
                  WHERE pr.tenant_id = ?
                ) combined
                WHERE 1=1
                """);
        List<Object> params = new ArrayList<>();
        params.add(tenantId);
        params.add(tenantId);
        if (from != null) {
            sql.append(" AND return_date >= ?");
            params.add(Date.valueOf(from));
        }
        if (to != null) {
            sql.append(" AND return_date <= ?");
            params.add(Date.valueOf(to));
        }
        sql.append(" ORDER BY return_date DESC, return_no DESC LIMIT 500");

        return jdbc.query(sql.toString(), (rs, i) -> new ReportingDtos.ReturnsSummaryRow(
                rs.getString("return_type"),
                UUID.fromString(rs.getString("return_id")),
                rs.getString("return_no"),
                rs.getString("partner_name"),
                rs.getString("warehouse_name"),
                rs.getString("status"),
                rs.getBigDecimal("amount"),
                rs.getDate("return_date").toLocalDate()), params.toArray());
    }

    private String agingBucket(long daysOverdue) {
        if (daysOverdue == 0) return "CURRENT";
        if (daysOverdue <= 30) return "1-30";
        if (daysOverdue <= 60) return "31-60";
        if (daysOverdue <= 90) return "61-90";
        return "90+";
    }

    private BigDecimal nonNull(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private long nonNull(Long v) {
        return v != null ? v : 0L;
    }
}
