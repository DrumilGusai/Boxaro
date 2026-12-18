import { useState } from "react";
import { Link } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type { AlertStatus, LowStockAlertDto, Page } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { type Column, DataTable, Pagination } from "../../components/DataTable";

export function AlertsPage() {
  const { hasRole } = useAuth();
  const qc = useQueryClient();
  const [status, setStatus] = useState<AlertStatus | "ALL">("OPEN");
  const [page, setPage] = useState(0);
  const [banner, setBanner] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const canSweep = hasRole("OWNER", "ADMIN", "WAREHOUSE_MANAGER");

  const { data, isLoading } = useQuery({
    queryKey: ["alerts", status, page],
    queryFn: async () => {
      const params: Record<string, string | number> = { page, size: 20 };
      if (status !== "ALL") params.status = status;
      const res = await api.get<Page<LowStockAlertDto>>("/alerts", { params });
      return res.data;
    },
  });

  const sweepMutation = useMutation({
    mutationFn: async () => {
      const res = await api.post<{ evaluated: number }>("/alerts/sweep");
      return res.data;
    },
    onSuccess: (res) => {
      setError(null);
      setBanner(`Sweep completed: ${res.evaluated} low-stock row(s) evaluated.`);
      qc.invalidateQueries({ queryKey: ["alerts"] });
      qc.invalidateQueries({ queryKey: ["notifications"] });
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const columns: Column<LowStockAlertDto>[] = [
    {
      header: "Product",
      render: (r) => (
        <div>
          <strong>{r.productName}</strong>
          <div className="muted">{r.productSku}</div>
        </div>
      ),
    },
    {
      header: "Warehouse",
      render: (r) => (
        <div>
          {r.warehouseName}
          <div className="muted">{r.warehouseCode}</div>
        </div>
      ),
    },
    {
      header: "Qty at Trigger",
      align: "right",
      render: (r) => `${r.quantityAtTrigger} ${r.productUnit}`,
    },
    {
      header: "Threshold",
      align: "right",
      render: (r) => `${r.thresholdAtTrigger} ${r.productUnit}`,
    },
    {
      header: "Suggested Reorder",
      align: "right",
      render: (r) => `${r.suggestedReorderQty} ${r.productUnit}`,
    },
    {
      header: "Status",
      render: (r) => (
        <span className={`badge ${r.status === "OPEN" ? "badge-danger" : "badge-success"}`}>
          {r.status}
        </span>
      ),
    },
    {
      header: "Opened",
      render: (r) => new Date(r.openedAt).toLocaleString(),
    },
    {
      header: "Actions",
      align: "right",
      render: (r) =>
        r.status === "OPEN" ? (
          <Link to="/purchase-orders" className="btn-secondary">
            Create PO
          </Link>
        ) : (
          <span className="muted">
            {r.resolvedAt ? `Resolved ${new Date(r.resolvedAt).toLocaleDateString()}` : "Resolved"}
          </span>
        ),
    },
  ];

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h1>Low-Stock Alerts</h1>
          <p className="muted">
            Automatically opened when stock drops at or below threshold and resolved on replenishment.
          </p>
        </div>
        {canSweep && (
          <button
            type="button"
            className="btn-primary"
            disabled={sweepMutation.isPending}
            onClick={() => sweepMutation.mutate()}
          >
            {sweepMutation.isPending ? "Sweeping..." : "Run Alert Sweep"}
          </button>
        )}
      </div>

      {banner && <div className="badge-success" style={{ padding: "10px 14px", borderRadius: 8, marginBottom: 12 }}>{banner}</div>}
      {error && <div className="alert-error">{error}</div>}

      <div className="toolbar">
        <select
          className="input-select"
          value={status}
          onChange={(e) => {
            setStatus(e.target.value as AlertStatus | "ALL");
            setPage(0);
          }}
        >
          <option value="OPEN">Open Alerts</option>
          <option value="RESOLVED">Resolved Alerts</option>
          <option value="ALL">All Alerts</option>
        </select>
      </div>

      <DataTable
        columns={columns}
        rows={data?.content ?? []}
        rowKey={(r) => r.id}
        loading={isLoading}
        emptyMessage="No low-stock alerts matching this filter."
      />

      {data && (
        <Pagination
          page={data.number}
          totalPages={data.totalPages}
          totalElements={data.totalElements}
          onPageChange={setPage}
        />
      )}
    </div>
  );
}
