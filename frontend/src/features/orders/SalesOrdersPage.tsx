import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type {
  CustomerDto,
  OrderItemRequest,
  Page,
  ProductSummaryDto,
  SalesOrderDto,
  SalesOrderRequest,
  SalesOrderStatus,
  SalesOrderSummaryDto,
  WarehouseDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";
import { OrderStatusBadge } from "./OrderStatusBadge";

const STATUSES: SalesOrderStatus[] = [
  "DRAFT",
  "PENDING_APPROVAL",
  "APPROVED",
  "REJECTED",
  "SHIPPED",
  "CANCELLED",
];

export function SalesOrdersPage() {
  const { user, hasRole } = useAuth();
  const canAuthor = hasRole("OWNER", "ADMIN", "SALES_OFFICER");
  const canApprove = hasRole("OWNER", "ADMIN");
  const canShip = hasRole("OWNER", "ADMIN", "WAREHOUSE_MANAGER", "WAREHOUSE_STAFF");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [error, setError] = useState<string | null>(null);

  const [formOpen, setFormOpen] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [customerId, setCustomerId] = useState("");
  const [warehouseId, setWarehouseId] = useState("");
  const [note, setNote] = useState("");
  const [items, setItems] = useState<OrderItemRequest[]>([{ productId: "", quantity: 1, unitPrice: 0 }]);

  const [detailOrder, setDetailOrder] = useState<SalesOrderDto | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [rejectingId, setRejectingId] = useState<string | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["salesOrders", page, statusFilter],
    queryFn: () =>
      api
        .get<Page<SalesOrderSummaryDto>>("/sales-orders", {
          params: { status: statusFilter || undefined, page, size: 20 },
        })
        .then((r) => r.data),
  });

  const { data: customersPage } = useQuery({
    queryKey: ["customers", "dropdown"],
    queryFn: () => api.get<Page<CustomerDto>>("/customers", { params: { size: 100 } }).then((r) => r.data),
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
    qc.invalidateQueries({ queryKey: ["salesOrders"] });
    qc.invalidateQueries({ queryKey: ["stockLevels"] });
    qc.invalidateQueries({ queryKey: ["stockMovements"] });
    qc.invalidateQueries({ queryKey: ["pending-sos"] });
  };

  const saveMutation = useMutation({
    mutationFn: (payload: SalesOrderRequest) =>
      editingId
        ? api.put<SalesOrderDto>(`/sales-orders/${editingId}`, payload).then((r) => r.data)
        : api.post<SalesOrderDto>("/sales-orders", payload).then((r) => r.data),
    onSuccess: (saved) => {
      invalidateAll();
      setFormOpen(false);
      setDetailOrder(saved);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const transitionMutation = useMutation({
    mutationFn: ({ id, action, body }: { id: string; action: string; body?: unknown }) =>
      api.post<SalesOrderDto>(`/sales-orders/${id}/${action}`, body).then((r) => r.data),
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
    setCustomerId("");
    setWarehouseId("");
    setNote("");
    setItems([{ productId: "", quantity: 1, unitPrice: 0 }]);
    setError(null);
    setFormOpen(true);
  };

  const openEdit = (so: SalesOrderDto) => {
    setEditingId(so.id);
    setCustomerId(so.customerId);
    setWarehouseId(so.warehouseId);
    setNote(so.note ?? "");
    setItems(
      so.items.map((i) => ({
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
    const { data: so } = await api.get<SalesOrderDto>(`/sales-orders/${id}`);
    setDetailOrder(so);
  };

  const handleProductPick = (idx: number, prodId: string) => {
    const prod = (productsPage?.content ?? []).find((p) => p.id === prodId);
    setItems((prev) =>
      prev.map((row, i) =>
        i === idx
          ? { ...row, productId: prodId, unitPrice: prod ? Number(prod.sellingPrice) : row.unitPrice }
          : row
      )
    );
  };

  const submitForm = (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!customerId || !warehouseId) {
      setError("Customer and warehouse are required");
      return;
    }
    const validItems = items.filter((i) => i.productId && i.quantity > 0);
    if (validItems.length === 0) {
      setError("Add at least one product line with quantity > 0");
      return;
    }
    saveMutation.mutate({
      customerId,
      warehouseId,
      note: note.trim() || null,
      items: validItems,
    });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Sales Orders</h1>
          <p className="muted">Create customer orders, approve with stock checks, and ship from warehouses</p>
        </div>
        {canAuthor && (
          <button type="button" className="btn-primary" onClick={openCreate}>
            New Sales Order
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
        rowKey={(so) => so.id}
        emptyMessage="No sales orders yet."
        columns={[
          { header: "SO #", render: (so) => <code>{so.soNo}</code> },
          { header: "Customer", render: (so) => <strong>{so.customerName}</strong> },
          { header: "Warehouse", render: (so) => so.warehouseName },
          { header: "Order Date", render: (so) => so.orderDate },
          {
            header: "Grand Total",
            align: "right",
            render: (so) => Number(so.grandTotal).toFixed(2),
          },
          { header: "Status", render: (so) => <OrderStatusBadge status={so.status} /> },
          {
            header: "Actions",
            align: "right",
            render: (so) => (
              <button type="button" className="btn-link" onClick={() => openDetail(so.id)}>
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
        title={editingId ? "Edit Sales Order" : "New Sales Order"}
        onClose={() => setFormOpen(false)}
      >
        <form className="form-grid" onSubmit={submitForm}>
          {error && <div className="form-error">{error}</div>}
          <label className="field">
            <span>Customer</span>
            <select value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
              <option value="">Select customer...</option>
              {(customersPage?.content ?? []).map((c) => (
                <option key={c.id} value={c.id}>
                  {c.code} — {c.name}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>Shipping Warehouse</span>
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
        title={detailOrder ? `Sales Order ${detailOrder.soNo}` : ""}
        onClose={() => setDetailOrder(null)}
      >
        {detailOrder && (
          <div className="form-grid">
            {error && <div className="form-error">{error}</div>}
            {detailOrder.stockWarnings.length > 0 && (
              <div className="form-warn">
                <strong>Stock warnings:</strong> {detailOrder.stockWarnings.join(" | ")}
              </div>
            )}
            <div className="order-meta">
              <div>
                <strong>Customer:</strong> {detailOrder.customerName} ({detailOrder.customerCode})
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
                {
                  header: "COGS",
                  align: "right",
                  render: (i) => (i.unitCostAtSale != null ? Number(i.unitCostAtSale).toFixed(4) : "—"),
                },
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
              {detailOrder.status === "APPROVED" && canShip && (
                <button
                  type="button"
                  className="btn-primary"
                  onClick={() => transitionMutation.mutate({ id: detailOrder.id, action: "ship" })}
                >
                  Ship Order
                </button>
              )}
              {(detailOrder.status === "DRAFT" || detailOrder.status === "APPROVED") && canAuthor && (
                <button
                  type="button"
                  className="btn-secondary"
                  onClick={() => transitionMutation.mutate({ id: detailOrder.id, action: "cancel" })}
                >
                  Cancel SO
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
