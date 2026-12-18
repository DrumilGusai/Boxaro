import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { format } from "date-fns";
import { api, extractErrorMessage } from "../../api/client";
import type {
  Page,
  ProductSummaryDto,
  StockTransferRequest,
  StockTransferSummaryDto,
  WarehouseDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";
import { OrderStatusBadge } from "../orders/OrderStatusBadge";

export function StockTransfersPage() {
  const { hasRole } = useAuth();
  const canTransfer = hasRole("OWNER", "ADMIN", "WAREHOUSE_MANAGER", "WAREHOUSE_STAFF");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [modalOpen, setModalOpen] = useState(false);
  const [fromWarehouseId, setFromWarehouseId] = useState("");
  const [toWarehouseId, setToWarehouseId] = useState("");
  const [note, setNote] = useState("");
  const [items, setItems] = useState<{ productId: string; quantity: number }[]>([
    { productId: "", quantity: 1 },
  ]);
  const [error, setError] = useState<string | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["stockTransfers", page],
    queryFn: () =>
      api
        .get<Page<StockTransferSummaryDto>>("/stock-transfers", { params: { page, size: 20 } })
        .then((r) => r.data),
  });

  const { data: warehouses = [] } = useQuery({
    queryKey: ["warehouses", false],
    queryFn: () => api.get<WarehouseDto[]>("/warehouses").then((r) => r.data),
    enabled: canTransfer,
  });

  const { data: productsPage } = useQuery({
    queryKey: ["products", "dropdown"],
    queryFn: () =>
      api.get<Page<ProductSummaryDto>>("/products/search", { params: { size: 100 } }).then((r) => r.data),
    enabled: canTransfer,
  });

  const createMutation = useMutation({
    mutationFn: (payload: StockTransferRequest) =>
      api.post("/stock-transfers", payload).then((r) => r.data),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["stockTransfers"] });
      qc.invalidateQueries({ queryKey: ["stockLevels"] });
      qc.invalidateQueries({ queryKey: ["stockMovements"] });
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const openModal = () => {
    setFromWarehouseId("");
    setToWarehouseId("");
    setNote("");
    setItems([{ productId: "", quantity: 1 }]);
    setError(null);
    setModalOpen(true);
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!fromWarehouseId || !toWarehouseId) {
      setError("Select both source and destination warehouses");
      return;
    }
    if (fromWarehouseId === toWarehouseId) {
      setError("Source and destination warehouses must differ");
      return;
    }
    const validItems = items.filter((i) => i.productId && i.quantity > 0);
    if (validItems.length === 0) {
      setError("Add at least one product line with quantity > 0");
      return;
    }
    createMutation.mutate({
      fromWarehouseId,
      toWarehouseId,
      note: note.trim() || null,
      items: validItems,
    });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Stock Transfers</h1>
          <p className="muted">Atomic warehouse-to-warehouse transfers with deadlock-safe row locking</p>
        </div>
        {canTransfer && (
          <button type="button" className="btn-primary" onClick={openModal}>
            New Transfer
          </button>
        )}
      </header>

      <DataTable
        loading={isLoading}
        rows={data?.content ?? []}
        rowKey={(t) => t.id}
        emptyMessage="No stock transfers yet."
        columns={[
          { header: "Transfer #", render: (t) => <code>{t.transferNo}</code> },
          { header: "From", render: (t) => t.fromWarehouseName },
          { header: "To", render: (t) => t.toWarehouseName },
          {
            header: "Completed",
            render: (t) => (t.completedAt ? format(new Date(t.completedAt), "yyyy-MM-dd HH:mm") : "—"),
          },
          { header: "Status", render: (t) => <OrderStatusBadge status={t.status} /> },
        ]}
      />

      <Pagination
        page={data?.number ?? 0}
        totalPages={data?.totalPages ?? 0}
        totalElements={data?.totalElements ?? 0}
        onPageChange={setPage}
      />

      <Modal open={modalOpen} title="New Stock Transfer" onClose={() => setModalOpen(false)}>
        <form className="form-grid" onSubmit={handleSubmit}>
          {error && <div className="form-error">{error}</div>}
          <label className="field">
            <span>From Warehouse</span>
            <select value={fromWarehouseId} onChange={(e) => setFromWarehouseId(e.target.value)}>
              <option value="">Select source...</option>
              {warehouses.map((w) => (
                <option key={w.id} value={w.id}>
                  {w.code} — {w.name}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>To Warehouse</span>
            <select value={toWarehouseId} onChange={(e) => setToWarehouseId(e.target.value)}>
              <option value="">Select destination...</option>
              {warehouses.map((w) => (
                <option key={w.id} value={w.id}>
                  {w.code} — {w.name}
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
              <strong>Items</strong>
              <button
                type="button"
                className="btn-secondary"
                onClick={() => setItems((prev) => [...prev, { productId: "", quantity: 1 }])}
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
                  min="0.001"
                  value={line.quantity}
                  onChange={(e) =>
                    setItems((prev) =>
                      prev.map((r, i) => (i === idx ? { ...r, quantity: Number(e.target.value) } : r))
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
              {createMutation.isPending ? "Transferring..." : "Complete Transfer"}
            </button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
