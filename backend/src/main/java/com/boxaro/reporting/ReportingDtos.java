package com.boxaro.reporting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ReportingDtos {

    private ReportingDtos() {
    }

    public record DashboardDto(
            String currencyCode,
            BigDecimal totalStockValue,
            long totalSkusInStock,
            long openLowStockAlerts,
            long pendingApprovalsCount,
            BigDecimal salesThisMonth,
            BigDecimal purchasesThisMonth,
            BigDecimal receivablesDue,
            BigDecimal payablesDue,
            long overdueReceivablesCount,
            long overduePayablesCount,
            List<StockByWarehouseRow> stockByWarehouse,
            List<LowStockRow> topLowStockItems
    ) {
    }

    public record StockByWarehouseRow(
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            BigDecimal totalQuantity,
            BigDecimal totalValue
    ) {
    }

    public record StockValuationRow(
            UUID productId,
            String sku,
            String productName,
            String unit,
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            BigDecimal quantityOnHand,
            BigDecimal avgCost,
            BigDecimal totalValue
    ) {
    }

    public record LowStockRow(
            UUID productId,
            String sku,
            String productName,
            String unit,
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            BigDecimal quantityOnHand,
            BigDecimal lowStockThreshold,
            BigDecimal reorderQuantity,
            BigDecimal deficit
    ) {
    }

    public record SalesSummaryRow(
            UUID orderId,
            String soNo,
            LocalDate orderDate,
            String customerName,
            String warehouseName,
            BigDecimal subtotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal,
            BigDecimal cogsTotal,
            BigDecimal grossMargin
    ) {
    }

    public record PurchaseSummaryRow(
            UUID orderId,
            String poNo,
            LocalDate orderDate,
            String supplierName,
            String warehouseName,
            BigDecimal subtotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal
    ) {
    }

    public record AgingRow(
            UUID invoiceId,
            String invoiceNo,
            String partyName,
            LocalDate issueDate,
            LocalDate dueDate,
            BigDecimal grandTotal,
            BigDecimal balanceDue,
            long daysOverdue,
            String bucket
    ) {
    }

    public record ReturnsSummaryRow(
            String returnType,
            UUID returnId,
            String returnNo,
            String partnerName,
            String warehouseName,
            String status,
            BigDecimal amount,
            LocalDate returnDate
    ) {
    }
}
