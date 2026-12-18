package com.boxaro.reporting;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportingService reportingService;
    private final ReportExportService exportService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','ACCOUNTANT','VIEWER')")
    @GetMapping("/stock-valuation")
    public ResponseEntity<?> stockValuation(
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "json") String format) {
        List<ReportingDtos.StockValuationRow> rows = reportingService.stockValuation(warehouseId);
        return respond(format, "stock-valuation", "Stock Valuation Report",
                "Quantity on hand and weighted average cost by warehouse",
                List.of("SKU", "Product", "Unit", "Warehouse", "Qty on Hand", "Avg Cost", "Total Value"),
                rows.stream().map(r -> List.<Object>of(
                        r.sku(), r.productName(), r.unit(),
                        r.warehouseCode() + " - " + r.warehouseName(),
                        r.quantityOnHand(), r.avgCost(), r.totalValue())).toList(),
                Set.of(4, 5, 6),
                rows);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/low-stock")
    public ResponseEntity<?> lowStock(@RequestParam(defaultValue = "json") String format) {
        List<ReportingDtos.LowStockRow> rows = reportingService.lowStock();
        return respond(format, "low-stock", "Low-Stock Report",
                "Items at or below configured warehouse threshold",
                List.of("SKU", "Product", "Unit", "Warehouse", "On Hand", "Threshold", "Deficit", "Suggested Reorder"),
                rows.stream().map(r -> List.<Object>of(
                        r.sku(), r.productName(), r.unit(),
                        r.warehouseCode() + " - " + r.warehouseName(),
                        r.quantityOnHand(), r.lowStockThreshold(), r.deficit(), r.reorderQuantity())).toList(),
                Set.of(4, 5, 6, 7),
                rows);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/sales-summary")
    public ResponseEntity<?> salesSummary(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "json") String format) {
        List<ReportingDtos.SalesSummaryRow> rows = reportingService.salesSummary(from, to);
        return respond(format, "sales-summary", "Sales & Gross Margin Report",
                periodSubtitle(from, to),
                List.of("SO #", "Date", "Customer", "Warehouse", "Subtotal", "Tax", "Grand Total", "COGS", "Gross Margin"),
                rows.stream().map(r -> List.<Object>of(
                        r.soNo(), r.orderDate(), r.customerName(), r.warehouseName(),
                        r.subtotal(), r.taxTotal(), r.grandTotal(), r.cogsTotal(), r.grossMargin())).toList(),
                Set.of(4, 5, 6, 7, 8),
                rows);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/purchase-summary")
    public ResponseEntity<?> purchaseSummary(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "json") String format) {
        List<ReportingDtos.PurchaseSummaryRow> rows = reportingService.purchaseSummary(from, to);
        return respond(format, "purchase-summary", "Purchase Summary Report",
                periodSubtitle(from, to),
                List.of("PO #", "Date", "Supplier", "Warehouse", "Subtotal", "Tax", "Grand Total"),
                rows.stream().map(r -> List.<Object>of(
                        r.poNo(), r.orderDate(), r.supplierName(), r.warehouseName(),
                        r.subtotal(), r.taxTotal(), r.grandTotal())).toList(),
                Set.of(4, 5, 6),
                rows);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT','VIEWER')")
    @GetMapping("/receivables-aging")
    public ResponseEntity<?> receivablesAging(@RequestParam(defaultValue = "json") String format) {
        List<ReportingDtos.AgingRow> rows = reportingService.aging("SALES");
        return respond(format, "receivables-aging", "Receivables Aging Report",
                "Open customer invoices by due date bucket",
                List.of("Invoice #", "Customer", "Issue Date", "Due Date", "Grand Total", "Balance Due", "Days Overdue", "Bucket"),
                rows.stream().map(r -> List.<Object>of(
                        r.invoiceNo(), r.partyName(), r.issueDate(), r.dueDate(),
                        r.grandTotal(), r.balanceDue(), r.daysOverdue(), r.bucket())).toList(),
                Set.of(4, 5, 6),
                rows);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT','VIEWER')")
    @GetMapping("/payables-aging")
    public ResponseEntity<?> payablesAging(@RequestParam(defaultValue = "json") String format) {
        List<ReportingDtos.AgingRow> rows = reportingService.aging("PURCHASE_BILL");
        return respond(format, "payables-aging", "Payables Aging Report",
                "Open supplier bills by due date bucket",
                List.of("Bill #", "Supplier", "Issue Date", "Due Date", "Grand Total", "Balance Due", "Days Overdue", "Bucket"),
                rows.stream().map(r -> List.<Object>of(
                        r.invoiceNo(), r.partyName(), r.issueDate(), r.dueDate(),
                        r.grandTotal(), r.balanceDue(), r.daysOverdue(), r.bucket())).toList(),
                Set.of(4, 5, 6),
                rows);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/returns-summary")
    public ResponseEntity<?> returnsSummary(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "json") String format) {
        List<ReportingDtos.ReturnsSummaryRow> rows = reportingService.returnsSummary(from, to);
        return respond(format, "returns-summary", "Returns Summary Report",
                periodSubtitle(from, to),
                List.of("Type", "Return #", "Partner", "Warehouse", "Status", "Amount", "Date"),
                rows.stream().map(r -> List.<Object>of(
                        r.returnType(), r.returnNo(), r.partnerName(), r.warehouseName(),
                        r.status(), r.amount(), r.returnDate())).toList(),
                Set.of(5),
                rows);
    }

    private ResponseEntity<?> respond(
            String format,
            String baseFilename,
            String title,
            String subtitle,
            List<String> headers,
            List<List<Object>> exportRows,
            Set<Integer> numericCols,
            Object jsonBody) {
        String fmt = format == null ? "json" : format.trim().toLowerCase(Locale.ROOT);
        if ("csv".equals(fmt)) {
            byte[] bytes = exportService.toCsv(headers, exportRows);
            HttpHeaders h = new HttpHeaders();
            h.setContentType(MediaType.parseMediaType("text/csv"));
            h.setContentDisposition(ContentDisposition.attachment().filename(baseFilename + ".csv").build());
            return ResponseEntity.ok().headers(h).body(bytes);
        }
        if ("pdf".equals(fmt)) {
            byte[] bytes = exportService.toPdf(title, subtitle, headers, exportRows, numericCols);
            HttpHeaders h = new HttpHeaders();
            h.setContentType(MediaType.APPLICATION_PDF);
            h.setContentDisposition(ContentDisposition.attachment().filename(baseFilename + ".pdf").build());
            return ResponseEntity.ok().headers(h).body(bytes);
        }
        return ResponseEntity.ok(jsonBody);
    }

    private String periodSubtitle(LocalDate from, LocalDate to) {
        if (from == null && to == null) return "All dates";
        if (from != null && to != null) return "Period: " + from + " to " + to;
        return from != null ? "From: " + from : "Up to: " + to;
    }
}
