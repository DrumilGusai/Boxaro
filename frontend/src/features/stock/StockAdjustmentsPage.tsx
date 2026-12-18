import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { format } from "date-fns";
import { api, extractErrorMessage } from "../../api/client";
import type {
  AdjustmentReason,
  Page,
  ProductSummaryDto,
  StockAdjustmentRequest,
  StockAdjustmentSummaryDto,
  WarehouseDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";
import { OrderStatusBadge } from "../orders/OrderStatusBadge";

const REASONS: AdjustmentReason[] = ["DAMAGE", "LOSS", "COUNT_CORRECTION", "OTHER"];

export function StockAdjustmentsPage() {
  const { user, hasRole } = useAuth();
  const canCreate = hasRole("OWNER", "ADMIN", "WAREHOUSE_MANAGER");
  const canApproveAndPost = hasRole("OWNER", "ADMIN");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [modalOpen, setModalOpen] = useState(false);
  const [warehouseId, setWarehouseId] = useState("");
  const [reason, setReason] = useState<AdjustmentReason>("COUNT_CORRECTION");
  const [note, setNote] = useState("");
  const [items, setItems] = useState<{ productId: string; quantityDelta: number }[]>([
    { productId: "", quantityDelta: -1 },
  ]);
  const [error, setError] = useState<string | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["stockAdjustments", page],
    queryFn: () =>
      api
        .get<Page<StockAdjustmentSummaryDto>>("/stock-adjustments", { params: { page, size: 20 } })
        .then((r) => r.data),
  });

  const { data: warehouses = [] } = useQuery({
    queryKey: ["warehouses", false],
    queryFn: () => api.get<WarehouseDto[]>("/warehouses").then((r) => r.data),
    enabled: canCreate,
  });

  const { data: productsPage } = useQuery({
    queryKey: ["products", "dropdown"],
    queryFn: () =>
      api.get<Page<ProductSummaryDto>>("/products/search", { params: { size: 100 } }).then((r) => r.data),
    enabled: canCreate,
  });

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ["stockAdjustments"] });
    qc.invalidateQueries({ queryKey: ["stockLevels"] });
    qc.invalidateQueries({ queryKey: ["stockMovements"] });
    qc.invalidateQueries({ queryKey: ["pending-adjustments"] });
  };

  const createMutation = useMutation({
    mutationFn: (payload: StockAdjustmentRequest) =>
      api.post("/stock-adjustments", payload).then((r) => r.data),
    onSuccess: () => {
      invalidate();
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const actionMutation = useMutation({
    mutationFn: ({ id, action, body }: { id: string; action: string; body?: unknown }) =>
      api.post(`/stock-adjustments/${id}/${action}`, body).then((r) => r.data),
    onSuccess: () => {
      setError(null);
      invalidate();
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!warehouseId) {
      setError("Warehouse is required");
      return;
    }
    const validItems = items.filter((i) => i.productId && i.quantityDelta !== 0);
    if (validItems.length === 0) {
      setError("Add at least one line with non-zero quantity delta");
      return;
    }
    createMutation.mutate({ warehouseId, reason, note: note.trim() || null, items: validItems });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Stock Adjustments</h1>
          <p className="muted">Record damage, loss, or count corrections with Owner/Admin approval and posting</p>
        </div>
        {canCreate && (
          <button
            type="button"
            className="btn-primary"
            onClick={() => {
              setWarehouseId("");
              setReason("COUNT_CORRECTION");
              setNote("");
              setItems([{ productId: "", quantityDelta: -1 }]);
              setError(null);
              setModalOpen(true);
            }}
          >
            New Adjustment
          </button>
        )}
      </header>

      {error && !modalOpen && <div className="form-error">{error}</div>}

      <DataTable
        loading={isLoading}
        rows={data?.content ?? []}
        rowKey={(a) => a.id}
        emptyMessage="No stock adjustments yet."
        columns={[
          { header: "Adjustment #", render: (a) => <code>{a.adjustmentNo}</code> },
          { header: "Warehouse", render: (a) => a.warehouseName },
          { header: "Reason", render: (a) => a.reason.replace(/_/g, " ") },
          {
            header: "Created",
            render: (a) => format(new Date(a.createdAt), "yyyy-MM-dd HH:mm"),
          },
          { header: "Status", render: (a) => <OrderStatusBadge status={a.status} /> },
          ...(canApproveAndPost
            ? [
                {
                  header: "Actions",
                  align: "right" as const,
                  render: (a: StockAdjustmentSummaryDto) => (
                    <div className="row-actions">
                      {a.status === "DRAFT" && (
                        <>
                          <button
                            type="button"
                            className="btn-link"
                            disabled={a.createdBy === user?.id}
                            onClick={() => actionMutation.mutate({ id: a.id, action: "approve" })}
                          >
                            Approve
                          </button>
                          <button
                            type="button"
                            className="btn-link-danger"
                            onClick={() => {
                              const r = window.prompt("Rejection reason:");
                              if (r?.trim()) {
                                actionMutation.mutate({ id: a.id, action: "reject", body: { reason: r.trim() } });
                              }
                            }}
                          >
                            Reject
                          </button>
                        </>
                      )}
                      {a.status === "APPROVED" && (
                        <button
                          type="button"
                          className="btn-link"
                          onClick={() => actionMutation.mutate({ id: a.id, action: "post" })}
                        >
                          Post to Ledger
                        </button>
                      )}
                    </div>
                  ),
                },
              ]
            : []),
        ]}
      />

      <Pagination
        page={data?.number ?? 0}
        totalPages={data?.totalPages ?? 0}
        totalElements={data?.totalElements ?? 0}
        onPageChange={setPage}
      />

      <Modal open={modalOpen} title="New Stock Adjustment" onClose={() => setModalOpen(false)}>
        <form className="form-grid" onSubmit={handleSubmit}>
          {error && <div className="form-error">{error}</div>}
          <label className="field">
            <span>Warehouse</span>
            <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
              <option value="">Select warehouse...</option>
              {warehouses.map((w) => (
                <option key={w.id} value={w.id}>
                  {w.code} — {w.name}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>Reason</span>
            <select value={reason} onChange={(e) => setReason(e.target.value as AdjustmentReason)}>
              {REASONS.map((r) => (
                <option key={r} value={r}>
                  {r.replace(/_/g, " ")}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>Note</span>
            <input type="text" value={note} onChange={(e) => setNote(e.target.value)} />
          </label>

          <div className="line-items-block">
            <div className="line-items-header">
              <strong>Signed Quantity Deltas (+/-)</strong>
              <button
                type="button"
                className="btn-secondary"
                onClick={() => setItems((prev) => [...prev, { productId: "", quantityDelta: -1 }])}
              >
                + Add Line
              </button>
            </div>
            {items.map((line, idx) => (
              <div key={idx} className="line-item-row">
                <select
                  value={line.productId}
                  onChange={(e) =>
                    setItems((prev) =>
                      prev.map((r, i) => (i === idx ? { ...r, productId: e.target.value } : r))
                    )
                  }
                >
                  <option value="">Product...</option>
                  {(productsPage?.content ?? []).map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.sku} — {p.name}
                    </option>
                  ))}
                </select>
                <input
                  type="number"
                  step="0.001"
                  value={line.quantityDelta}
                  onChange={(e) =>
                    setItems((prev) =>
                      prev.map((r, i) => (i === idx ? { ...r, quantityDelta: Number(e.target.value) } : r))
                    )
                  }
                />
                <span />
                {items.length > 1 && (
                  <button
                    type="button"
                    className="btn-link-danger"
                    onClick={() => setItems((prev) => prev.filter((_, i) => i !== idx))}
                  >
                    Remove
                  </button>
                )}
              </div>
            ))}
          </div>

          <div className="modal-actions">
            <button type="button" className="btn-secondary" onClick={() => setModalOpen(false)}>
              Cancel
            </button>
            <button type="submit" className="btn-primary" disabled={createMutation.isPending}>
              {createMutation.isPending ? "Saving..." : "Create Draft"}
            </button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
