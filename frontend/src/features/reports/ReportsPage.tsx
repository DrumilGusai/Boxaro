import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type {
  AgingRow,
  LowStockRow,
  Page,
  PurchaseSummaryRow,
  ReturnsSummaryRow,
  Role,
  SalesSummaryRow,
  StockValuationRow,
  WarehouseDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { type Column, DataTable } from "../../components/DataTable";

type ReportKey =
  | "stock-valuation"
  | "low-stock"
  | "sales-summary"
  | "purchase-summary"
  | "receivables-aging"
  | "payables-aging"
  | "returns-summary";

interface ReportMeta {
  key: ReportKey;
  label: string;
  roles: Role[];
  hasDates?: boolean;
  hasWarehouse?: boolean;
}

const REPORT_DEFS: ReportMeta[] = [
  { key: "stock-valuation", label: "Stock Valuation", roles: ["OWNER", "ADMIN", "WAREHOUSE_MANAGER", "WAREHOUSE_STAFF", "ACCOUNTANT", "VIEWER"], hasWarehouse: true },
  { key: "low-stock", label: "Low Stock", roles: ["OWNER", "ADMIN", "WAREHOUSE_MANAGER", "WAREHOUSE_STAFF", "PURCHASE_OFFICER", "ACCOUNTANT", "VIEWER"] },
  { key: "sales-summary", label: "Sales & Margin", roles: ["OWNER", "ADMIN", "SALES_OFFICER", "ACCOUNTANT", "VIEWER"], hasDates: true },
  { key: "purchase-summary", label: "Purchase Summary", roles: ["OWNER", "ADMIN", "PURCHASE_OFFICER", "ACCOUNTANT", "VIEWER"], hasDates: true },
  { key: "receivables-aging", label: "Receivables Aging", roles: ["OWNER", "ADMIN", "ACCOUNTANT", "VIEWER"] },
  { key: "payables-aging", label: "Payables Aging", roles: ["OWNER", "ADMIN", "ACCOUNTANT", "VIEWER"] },
  { key: "returns-summary", label: "Returns Summary", roles: ["OWNER", "ADMIN", "PURCHASE_OFFICER", "SALES_OFFICER", "ACCOUNTANT", "VIEWER"], hasDates: true },
];

export function ReportsPage() {
  const { hasRole } = useAuth();
  const availableReports = useMemo(
    () => REPORT_DEFS.filter((r) => hasRole(...r.roles)),
    [hasRole]
  );

  const [reportKey, setReportKey] = useState<ReportKey>(availableReports[0]?.key ?? "low-stock");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [warehouseId, setWarehouseId] = useState("");
  const [exportError, setExportError] = useState<string | null>(null);

  const activeDef = availableReports.find((r) => r.key === reportKey) ?? availableReports[0];

  const { data: warehouses } = useQuery({
    queryKey: ["warehouses-all"],
    queryFn: async () => (await api.get<Page<WarehouseDto>>("/warehouses", { params: { size: 100 } })).data.content,
    enabled: Boolean(activeDef?.hasWarehouse),
  });

  const buildParams = () => {
    const p: Record<string, string> = {};
    if (activeDef?.hasDates) {
      if (from) p.from = from;
      if (to) p.to = to;
    }
    if (activeDef?.hasWarehouse && warehouseId) {
      p.warehouseId = warehouseId;
    }
    return p;
  };

  const { data: rows = [], isLoading } = useQuery({
    queryKey: ["report", activeDef?.key, from, to, warehouseId],
    queryFn: async () => {
      const res = await api.get<unknown[]>(`/reports/${activeDef.key}`, { params: buildParams() });
      return res.data;
    },
    enabled: Boolean(activeDef),
  });

  const downloadExport = async (format: "csv" | "pdf") => {
    if (!activeDef) return;
    setExportError(null);
    try {
      const res = await api.get<Blob>(`/reports/${activeDef.key}`, {
        params: { ...buildParams(), format },
        responseType: "blob",
      });
      const url = URL.createObjectURL(res.data);
      const a = document.createElement("a");
      a.href = url;
      a.download = `${activeDef.key}.${format}`;
      a.click();
      URL.revokeObjectURL(url);
    } catch (err) {
      setExportError(extractErrorMessage(err));
    }
  };

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h1>Reports &amp; Exports</h1>
          <p className="muted">Role-scoped operational and financial reports with CSV &amp; PDF exports.</p>
        </div>
        <div className="table-actions">
          <button type="button" className="btn-secondary" onClick={() => downloadExport("csv")}>
            Export CSV
          </button>
          <button type="button" className="btn-primary" onClick={() => downloadExport("pdf")}>
            Export PDF
          </button>
        </div>
      </div>

      {exportError && <div className="alert-error">{exportError}</div>}

      <div className="toolbar">
        <select value={activeDef?.key} onChange={(e) => setReportKey(e.target.value as ReportKey)}>
          {availableReports.map((r) => (
            <option key={r.key} value={r.key}>{r.label}</option>
          ))}
        </select>

        {activeDef?.hasWarehouse && (
          <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">All Warehouses</option>
            {(warehouses ?? []).map((w) => (
              <option key={w.id} value={w.id}>{w.code} - {w.name}</option>
            ))}
          </select>
        )}

        {activeDef?.hasDates && (
          <>
            <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} aria-label="From date" />
            <input type="date" value={to} onChange={(e) => setTo(e.target.value)} aria-label="To date" />
          </>
        )}
      </div>

      {activeDef?.key === "stock-valuation" && (
        <DataTable
          loading={isLoading}
          rows={rows as StockValuationRow[]}
          rowKey={(r) => `${r.productId}-${r.warehouseId}`}
          columns={[
            { header: "SKU", render: (r) => <code>{r.sku}</code> },
            { header: "Product", render: (r) => r.productName },
            { header: "Warehouse", render: (r) => `${r.warehouseCode} - ${r.warehouseName}` },
            { header: "Qty on Hand", align: "right", render: (r) => `${r.quantityOnHand} ${r.unit}` },
            { header: "Avg Cost", align: "right", render: (r) => r.avgCost },
            { header: "Total Value", align: "right", render: (r) => <strong>{r.totalValue}</strong> },
          ] as Column<StockValuationRow>[]}
        />
      )}

      {activeDef?.key === "low-stock" && (
        <DataTable
          loading={isLoading}
          rows={rows as LowStockRow[]}
          rowKey={(r) => `${r.productId}-${r.warehouseId}`}
          columns={[
            { header: "SKU", render: (r) => <code>{r.sku}</code> },
            { header: "Product", render: (r) => r.productName },
            { header: "Warehouse", render: (r) => `${r.warehouseCode} - ${r.warehouseName}` },
            { header: "On Hand", align: "right", render: (r) => `${r.quantityOnHand} ${r.unit}` },
            { header: "Threshold", align: "right", render: (r) => r.lowStockThreshold },
            { header: "Deficit", align: "right", render: (r) => r.deficit },
            { header: "Suggested Reorder", align: "right", render: (r) => r.reorderQuantity },
          ] as Column<LowStockRow>[]}
        />
      )}

      {activeDef?.key === "sales-summary" && (
        <DataTable
          loading={isLoading}
          rows={rows as SalesSummaryRow[]}
          rowKey={(r) => r.orderId}
          columns={[
            { header: "SO #", render: (r) => <code>{r.soNo}</code> },
            { header: "Date", render: (r) => r.orderDate },
            { header: "Customer", render: (r) => r.customerName },
            { header: "Warehouse", render: (r) => r.warehouseName },
            { header: "Subtotal", align: "right", render: (r) => r.subtotal },
            { header: "Tax", align: "right", render: (r) => r.taxTotal },
            { header: "Total", align: "right", render: (r) => r.grandTotal },
            { header: "COGS", align: "right", render: (r) => r.cogsTotal },
            { header: "Gross Margin", align: "right", render: (r) => <strong>{r.grossMargin}</strong> },
          ] as Column<SalesSummaryRow>[]}
        />
      )}

      {activeDef?.key === "purchase-summary" && (
        <DataTable
          loading={isLoading}
          rows={rows as PurchaseSummaryRow[]}
          rowKey={(r) => r.orderId}
          columns={[
            { header: "PO #", render: (r) => <code>{r.poNo}</code> },
            { header: "Date", render: (r) => r.orderDate },
            { header: "Supplier", render: (r) => r.supplierName },
            { header: "Warehouse", render: (r) => r.warehouseName },
            { header: "Subtotal", align: "right", render: (r) => r.subtotal },
            { header: "Tax", align: "right", render: (r) => r.taxTotal },
            { header: "Grand Total", align: "right", render: (r) => <strong>{r.grandTotal}</strong> },
          ] as Column<PurchaseSummaryRow>[]}
        />
      )}

      {(activeDef?.key === "receivables-aging" || activeDef?.key === "payables-aging") && (
        <DataTable
          loading={isLoading}
          rows={rows as AgingRow[]}
          rowKey={(r) => r.invoiceId}
          columns={[
            { header: "Document #", render: (r) => <code>{r.invoiceNo}</code> },
            { header: "Party", render: (r) => r.partyName },
            { header: "Issue Date", render: (r) => r.issueDate },
            { header: "Due Date", render: (r) => r.dueDate },
            { header: "Grand Total", align: "right", render: (r) => r.grandTotal },
            { header: "Balance Due", align: "right", render: (r) => <strong>{r.balanceDue}</strong> },
            { header: "Days Overdue", align: "right", render: (r) => r.daysOverdue },
            { header: "Bucket", render: (r) => <span className={`badge ${r.daysOverdue > 0 ? "badge-danger" : "badge-success"}`}>{r.bucket}</span> },
          ] as Column<AgingRow>[]}
        />
      )}

      {activeDef?.key === "returns-summary" && (
        <DataTable
          loading={isLoading}
          rows={rows as ReturnsSummaryRow[]}
          rowKey={(r) => `${r.returnType}-${r.returnId}`}
          columns={[
            { header: "Type", render: (r) => r.returnType.replace(/_/g, " ") },
            { header: "Return #", render: (r) => <code>{r.returnNo}</code> },
            { header: "Partner", render: (r) => r.partnerName },
            { header: "Warehouse", render: (r) => r.warehouseName },
            { header: "Status", render: (r) => <span className="badge badge-muted">{r.status}</span> },
            { header: "Amount", align: "right", render: (r) => r.amount },
            { header: "Date", render: (r) => r.returnDate },
          ] as Column<ReturnsSummaryRow>[]}
        />
      )}
    </div>
  );
}
