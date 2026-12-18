import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type {
  OrderItemRequest,
  Page,
  ProductSummaryDto,
  PurchaseOrderDto,
  PurchaseOrderRequest,
  PurchaseOrderStatus,
  PurchaseOrderSummaryDto,
  SupplierDto,
  WarehouseDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";
import { OrderStatusBadge } from "./OrderStatusBadge";

const STATUSES: PurchaseOrderStatus[] = [
  "DRAFT",
  "PENDING_APPROVAL",
  "APPROVED",
  "REJECTED",
  "RECEIVED",
  "CANCELLED",
];

export function PurchaseOrdersPage() {
  const { user, hasRole } = useAuth();
  const canAuthor = hasRole("OWNER", "ADMIN", "PURCHASE_OFFICER");
  const canApprove = hasRole("OWNER", "ADMIN");
  const canReceive = hasRole("OWNER", "ADMIN", "WAREHOUSE_MANAGER", "WAREHOUSE_STAFF");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [error, setError] = useState<string | null>(null);

  const [formOpen, setFormOpen] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [supplierId, setSupplierId] = useState("");
  const [warehouseId, setWarehouseId] = useState("");
  const [expectedDate, setExpectedDate] = useState("");
  const [note, setNote] = useState("");
  const [items, setItems] = useState<OrderItemRequest[]>([{ productId: "", quantity: 1, unitPrice: 0 }]);

  const [detailOrder, setDetailOrder] = useState<PurchaseOrderDto | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [rejectingId, setRejectingId] = useState<string | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["purchaseOrders", page, statusFilter],
    queryFn: () =>
      api
        .get<Page<PurchaseOrderSummaryDto>>("/purchase-orders", {
          params: { status: statusFilter || undefined, page, size: 20 },
        })
        .then((r) => r.data),
  });

  const { data: suppliersPage } = useQuery({
    queryKey: ["suppliers", "dropdown"],
    queryFn: () => api.get<Page<SupplierDto>>("/suppliers", { params: { size: 100 } }).then((r) => r.data),
    enabled: canAuthor,
  });

  const { data: warehouses = [] } = useQuery({
    queryKey: ["warehouses", false],
    queryFn: () => api.get<WarehouseDto[]>("/warehouses").then((r) => r.data),
    enabled: canAuthor,
  });

  const { data: productsPage } = useQuery({
    queryKey: ["products", "dropdown"],
    queryFn: () =>
      api.get<Page<ProductSummaryDto>>("/products/search", { params: { size: 100 } }).then((r) => r.data),
    enabled: canAuthor,
  });

  const invalidateAll = () => {
    qc.invalidateQueries({ queryKey: ["purchaseOrders"] });
    qc.invalidateQueries({ queryKey: ["stockLevels"] });
    qc.invalidateQueries({ queryKey: ["stockMovements"] });
    qc.invalidateQueries({ queryKey: ["pending-pos"] });
  };

  const saveMutation = useMutation({
    mutationFn: (payload: PurchaseOrderRequest) =>
      editingId
        ? api.put<PurchaseOrderDto>(`/purchase-orders/${editingId}`, payload).then((r) => r.data)
        : api.post<PurchaseOrderDto>("/purchase-orders", payload).then((r) => r.data),
    onSuccess: (saved) => {
      invalidateAll();
      setFormOpen(false);
      setDetailOrder(saved);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const transitionMutation = useMutation({
    mutationFn: ({ id, action, body }: { id: string; action: string; body?: unknown }) =>
      api.post<PurchaseOrderDto>(`/purchase-orders/${id}/${action}`, body).then((r) => r.data),
    onSuccess: (updated) => {
      invalidateAll();
      setDetailOrder(updated);
      setRejectingId(null);
      setRejectReason("");
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const openCreate = () => {
    setEditingId(null);
    setSupplierId("");
    setWarehouseId("");
    setExpectedDate("");
    setNote("");
    setItems([{ productId: "", quantity: 1, unitPrice: 0 }]);
    setError(null);
    setFormOpen(true);
  };

  const openEdit = (po: PurchaseOrderDto) => {
    setEditingId(po.id);
    setSupplierId(po.supplierId);
    setWarehouseId(po.warehouseId);
    setExpectedDate(po.expectedDate ?? "");
    setNote(po.note ?? "");
    setItems(
      po.items.map((i) => ({
        productId: i.productId,
        quantity: i.quantity,
        unitPrice: i.unitPrice,
      }))
    );
    setDetailOrder(null);
    setError(null);
    setFormOpen(true);
  };

  const openDetail = async (id: string) => {
    setError(null);
    const { data: po } = await api.get<PurchaseOrderDto>(`/purchase-orders/${id}`);
    setDetailOrder(po);
  };

  const handleProductPick = (idx: number, prodId: string) => {
    const prod = (productsPage?.content ?? []).find((p) => p.id === prodId);
    setItems((prev) =>
      prev.map((row, i) =>
        i === idx
          ? { ...row, productId: prodId, unitPrice: prod ? Number(prod.purchasePrice) : row.unitPrice }
          : row
      )
    );
  };

  const submitForm = (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!supplierId || !warehouseId) {
      setError("Supplier and warehouse are required");
      return;
    }
    const validItems = items.filter((i) => i.productId && i.quantity > 0);
    if (validItems.length === 0) {
      setError("Add at least one product line with quantity > 0");
      return;
    }
    saveMutation.mutate({
      supplierId,
      warehouseId,
      expectedDate: expectedDate || null,
      note: note.trim() || null,
      items: validItems,
    });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Purchase Orders</h1>
          <p className="muted">Create supplier POs, submit for approval, and receive stock into warehouses</p>
        </div>
        {canAuthor && (
          <button type="button" className="btn-primary" onClick={openCreate}>
            New Purchase Order
          </button>
        )}
      </header>

      <div className="toolbar">
        <select
          value={statusFilter}
          onChange={(e) => {
            setStatusFilter(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All statuses</option>
          {STATUSES.map((s) => (
            <option key={s} value={s}>
              {s.replace(/_/g, " ")}
            </option>
          ))}
        </select>
      </div>

      <DataTable
        loading={isLoading}
        rows={data?.content ?? []}
        rowKey={(po) => po.id}
        emptyMessage="No purchase orders yet."
        columns={[
          { header: "PO #", render: (po) => <code>{po.poNo}</code> },
          { header: "Supplier", render: (po) => <strong>{po.supplierName}</strong> },
          { header: "Warehouse", render: (po) => po.warehouseName },
          { header: "Order Date", render: (po) => po.orderDate },
          {
            header: "Grand Total",
            align: "right",
            render: (po) => Number(po.grandTotal).toFixed(2),
          },
          { header: "Status", render: (po) => <OrderStatusBadge status={po.status} /> },
          {
            header: "Actions",
            align: "right",
            render: (po) => (
              <button type="button" className="btn-link" onClick={() => openDetail(po.id)}>
                View
              </button>
            ),
          },
        ]}
      />

      <Pagination
        page={data?.number ?? 0}
        totalPages={data?.totalPages ?? 0}
        totalElements={data?.totalElements ?? 0}
        onPageChange={setPage}
      />

      <Modal
        open={formOpen}
        title={editingId ? "Edit Purchase Order" : "New Purchase Order"}
        onClose={() => setFormOpen(false)}
      >
        <form className="form-grid" onSubmit={submitForm}>
          {error && <div className="form-error">{error}</div>}
          <label className="field">
            <span>Supplier</span>
            <select value={supplierId} onChange={(e) => setSupplierId(e.target.value)}>
              <option value="">Select supplier...</option>
              {(suppliersPage?.content ?? []).map((s) => (
                <option key={s.id} value={s.id}>
                  {s.code} — {s.name}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>Receiving Warehouse</span>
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
            <span>Expected Date</span>
            <input type="date" value={expectedDate} onChange={(e) => setExpectedDate(e.target.value)} />
          </label>
          <label className="field">
            <span>Note</span>
            <input type="text" value={note} onChange={(e) => setNote(e.target.value)} />
          </label>

          <div className="line-items-block">
            <div className="line-items-header">
              <strong>Line Items</strong>
              <button
                type="button"
                className="btn-secondary"
                onClick={() => setItems((prev) => [...prev, { productId: "", quantity: 1, unitPrice: 0 }])}
              >
                + Add Line
              </button>
            </div>
            {items.map((line, idx) => (
              <div key={idx} className="line-item-row">
                <select value={line.productId} onChange={(e) => handleProductPick(idx, e.target.value)}>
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
                  placeholder="Qty"
                  value={line.quantity}
                  onChange={(e) =>
                    setItems((prev) =>
                      prev.map((r, i) => (i === idx ? { ...r, quantity: Number(e.target.value) } : r))
                    )
                  }
                />
                <input
                  type="number"
                  step="0.01"
                  min="0"
                  placeholder="Unit Price"
                  value={line.unitPrice}
                  onChange={(e) =>
                    setItems((prev) =>
                      prev.map((r, i) => (i === idx ? { ...r, unitPrice: Number(e.target.value) } : r))
                    )
                  }
                />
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
            <button type="button" className="btn-secondary" onClick={() => setFormOpen(false)}>
              Cancel
            </button>
            <button type="submit" className="btn-primary" disabled={saveMutation.isPending}>
              {saveMutation.isPending ? "Saving..." : "Save Draft"}
            </button>
          </div>
        </form>
      </Modal>

      <Modal
        open={Boolean(detailOrder)}
        title={detailOrder ? `Purchase Order ${detailOrder.poNo}` : ""}
        onClose={() => setDetailOrder(null)}
      >
        {detailOrder && (
          <div className="form-grid">
            {error && <div className="form-error">{error}</div>}
            <div className="order-meta">
              <div>
                <strong>Supplier:</strong> {detailOrder.supplierName} ({detailOrder.supplierCode})
              </div>
              <div>
                <strong>Warehouse:</strong> {detailOrder.warehouseName}
              </div>
              <div>
                <strong>Status:</strong> <OrderStatusBadge status={detailOrder.status} />
              </div>
              <div>
                <strong>Totals:</strong> Subtotal {Number(detailOrder.subtotal).toFixed(2)} + Tax{" "}
                {Number(detailOrder.taxTotal).toFixed(2)} ={" "}
                <strong>{Number(detailOrder.grandTotal).toFixed(2)}</strong>
              </div>
              {detailOrder.rejectionReason && (
                <div className="form-error">Rejection reason: {detailOrder.rejectionReason}</div>
              )}
            </div>

            <DataTable
              rows={detailOrder.items}
              rowKey={(i) => i.id}
              columns={[
                { header: "Product", render: (i) => `${i.productSku} — ${i.productName}` },
                { header: "Qty", align: "right", render: (i) => `${Number(i.quantity).toFixed(3)} ${i.productUnit}` },
                { header: "Price", align: "right", render: (i) => Number(i.unitPrice).toFixed(2) },
                { header: "Tax %", align: "right", render: (i) => Number(i.taxRatePercent).toFixed(2) },
                { header: "Line Total", align: "right", render: (i) => Number(i.lineTotal).toFixed(2) },
              ]}
            />

            <div className="modal-actions">
              {(detailOrder.status === "DRAFT" || detailOrder.status === "REJECTED") && canAuthor && (
                <button type="button" className="btn-secondary" onClick={() => openEdit(detailOrder)}>
                  Edit
                </button>
              )}
              {detailOrder.status === "DRAFT" && canAuthor && (
                <button
                  type="button"
                  className="btn-primary"
                  onClick={() => transitionMutation.mutate({ id: detailOrder.id, action: "submit" })}
                >
                  Submit for Approval
                </button>
              )}
              {detailOrder.status === "PENDING_APPROVAL" && canApprove && (
                <>
                  <button
                    type="button"
                    className="btn-primary"
                    disabled={detailOrder.createdBy === user?.id}
                    title={detailOrder.createdBy === user?.id ? "Creator cannot approve own order" : undefined}
                    onClick={() => transitionMutation.mutate({ id: detailOrder.id, action: "approve" })}
                  >
                    Approve
                  </button>
                  <button
                    type="button"
                    className="btn-secondary"
                    onClick={() => setRejectingId(detailOrder.id)}
                  >
                    Reject
                  </button>
                </>
              )}
              {detailOrder.status === "APPROVED" && canReceive && (
                <button
                  type="button"
                  className="btn-primary"
                  onClick={() => transitionMutation.mutate({ id: detailOrder.id, action: "receive" })}
                >
                  Receive Goods
                </button>
              )}
              {(detailOrder.status === "DRAFT" || detailOrder.status === "APPROVED") && canAuthor && (
                <button
                  type="button"
                  className="btn-secondary"
                  onClick={() => transitionMutation.mutate({ id: detailOrder.id, action: "cancel" })}
                >
                  Cancel PO
                </button>
              )}
            </div>

            {rejectingId === detailOrder.id && (
              <div className="form-grid">
                <input
                  type="text"
                  placeholder="Enter rejection reason..."
                  value={rejectReason}
                  onChange={(e) => setRejectReason(e.target.value)}
                />
                <div className="modal-actions">
                  <button type="button" className="btn-secondary" onClick={() => setRejectingId(null)}>
                    Cancel
                  </button>
                  <button
                    type="button"
                    className="btn-primary"
                    disabled={!rejectReason.trim()}
                    onClick={() =>
                      transitionMutation.mutate({
                        id: detailOrder.id,
                        action: "reject",
                        body: { reason: rejectReason },
                      })
                    }
                  >
                    Confirm Reject
                  </button>
                </div>
              </div>
            )}
          </div>
        )}
      </Modal>
    </section>
  );
}
