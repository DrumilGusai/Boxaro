import { Link } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { api } from "../../api/client";
import type { DashboardDto } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";

export function DashboardPage() {
  const { hasRole } = useAuth();
  const { data, isLoading } = useQuery({
    queryKey: ["dashboard"],
    queryFn: async () => {
      const res = await api.get<DashboardDto>("/dashboard");
      return res.data;
    },
  });

  if (isLoading || !data) {
    return <div className="page-loading">Loading dashboard...</div>;
  }

  const fmtMoney = (n: number) => `${data.currencyCode} ${Number(n).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
  const maxWhValue = Math.max(1, ...data.stockByWarehouse.map((w) => Number(w.totalValue)));

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h1>Dashboard</h1>
          <p className="muted">Live overview of stock valuation, orders, receivables, and alerts.</p>
        </div>
        <Link to="/reports" className="btn-secondary">
          Open Reports
        </Link>
      </div>

      <div className="kpi-grid">
        <div className="card">
          <div className="muted">Inventory Value</div>
          <div className="kpi-value">{fmtMoney(data.totalStockValue)}</div>
          <div className="muted">{data.totalSkusInStock} SKU(s) in stock</div>
        </div>
        <div className="card">
          <div className="muted">Sales This Month</div>
          <div className="kpi-value">{fmtMoney(data.salesThisMonth)}</div>
          <Link to="/sales-orders" className="btn-link">View sales orders</Link>
        </div>
        <div className="card">
          <div className="muted">Purchases This Month</div>
          <div className="kpi-value">{fmtMoney(data.purchasesThisMonth)}</div>
          <Link to="/purchase-orders" className="btn-link">View purchase orders</Link>
        </div>
        <div className="card">
          <div className="muted">Open Low-Stock Alerts</div>
          <div className="kpi-value">{data.openLowStockAlerts}</div>
          <Link to="/alerts" className="btn-link">Review alerts</Link>
        </div>
        {hasRole("OWNER", "ADMIN") && (
          <div className="card">
            <div className="muted">Pending Approvals</div>
            <div className="kpi-value">{data.pendingApprovalsCount}</div>
            <Link to="/approvals" className="btn-link">Open approval inbox</Link>
          </div>
        )}
        <div className="card">
          <div className="muted">Receivables Due</div>
          <div className="kpi-value">{fmtMoney(data.receivablesDue)}</div>
          <div className="muted">{data.overdueReceivablesCount} overdue invoice(s)</div>
        </div>
        <div className="card">
          <div className="muted">Payables Due</div>
          <div className="kpi-value">{fmtMoney(data.payablesDue)}</div>
          <div className="muted">{data.overduePayablesCount} overdue bill(s)</div>
        </div>
      </div>

      <div className="dashboard-split">
        <div className="card">
          <h2 style={{ marginTop: 0, fontSize: "1.05rem" }}>Stock Value by Warehouse</h2>
          {data.stockByWarehouse.length === 0 ? (
            <p className="muted">No active warehouses yet.</p>
          ) : (
            <div className="form-stack">
              {data.stockByWarehouse.map((w) => {
                const pct = Math.min(100, Math.round((Number(w.totalValue) / maxWhValue) * 100));
                return (
                  <div key={w.warehouseId}>
                    <div style={{ display: "flex", justifyContent: "space-between", fontSize: "0.9rem" }}>
                      <strong>{w.warehouseName} ({w.warehouseCode})</strong>
                      <span>{fmtMoney(w.totalValue)}</span>
                    </div>
                    <div className="bar-track">
                      <div className="bar-fill" style={{ width: `${pct}%` }} />
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>

        <div className="card">
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
            <h2 style={{ margin: 0, fontSize: "1.05rem" }}>Top Low-Stock Items</h2>
            <Link to="/alerts" className="btn-link">All alerts</Link>
          </div>
          {data.topLowStockItems.length === 0 ? (
            <p className="muted">All stocked items are above threshold.</p>
          ) : (
            <div className="form-stack">
              {data.topLowStockItems.map((item) => (
                <div key={`${item.productId}-${item.warehouseId}`} className="low-stock-item">
                  <div>
                    <strong>{item.productName}</strong>
                    <div className="muted">{item.sku} · {item.warehouseCode}</div>
                  </div>
                  <div style={{ textAlign: "right" }}>
                    <span className="badge badge-danger">
                      {item.quantityOnHand} / {item.lowStockThreshold} {item.unit}
                    </span>
                    <div className="muted" style={{ fontSize: "0.78rem" }}>
                      Reorder {item.reorderQuantity}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
