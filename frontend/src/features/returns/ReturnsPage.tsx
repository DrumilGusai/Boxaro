import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type {
  Page,
  PurchaseOrderDto,
  PurchaseOrderSummaryDto,
  PurchaseReturnRequest,
  PurchaseReturnSummaryDto,
  SalesOrderDto,
  SalesOrderSummaryDto,
  SalesReturnRequest,
  SalesReturnSummaryDto,
  WarehouseDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";
import { OrderStatusBadge } from "../orders/OrderStatusBadge";

export function ReturnsPage() {
  const { user, hasRole } = useAuth();
  const canCreateSalesReturn = hasRole("OWNER", "ADMIN", "SALES_OFFICER");
  const canCreatePurchaseReturn = hasRole("OWNER", "ADMIN", "PURCHASE_OFFICER");
  const canApprove = hasRole("OWNER", "ADMIN");
  const canExecuteWarehouse = hasRole("OWNER", "ADMIN", "WAREHOUSE_MANAGER", "WAREHOUSE_STAFF");
  const qc = useQueryClient();

  const [tab, setTab] = useState<"sales" | "purchase">("sales");
  const [page, setPage] = useState(0);
  const [modalOpen, setModalOpen] = useState(false);
  const [selectedOrderId, setSelectedOrderId] = useState("");
  const [warehouseId, setWarehouseId] = useState("");
  const [reason, setReason] = useState("");
  const [lineQtys, setLineQtys] = useState<Record<string, number>>({});
  const [selectedSo, setSelectedSo] = useState<SalesOrderDto | null>(null);
  const [selectedPo, setSelectedPo] = useState<PurchaseOrderDto | null>(null);
  const [error, setError] = useState<string | null>(null);

  const { data: salesReturns, isLoading: loadingSr } = useQuery({
    queryKey: ["salesReturns", page],
    queryFn: () =>
      api.get<Page<SalesReturnSummaryDto>>("/sales-returns", { params: { page, size: 20 } }).then((r) => r.data),
    enabled: tab === "sales",
  });

  const { data: purchaseReturns, isLoading: loadingPr } = useQuery({
    queryKey: ["purchaseReturns", page],
    queryFn: () =>
      api
        .get<Page<PurchaseReturnSummaryDto>>("/purchase-returns", { params: { page, size: 20 } })
        .then((r) => r.data),
    enabled: tab === "purchase",
  });

  const { data: warehouses = [] } = useQuery({
    queryKey: ["warehouses", false],
    queryFn: () => api.get<WarehouseDto[]>("/warehouses").then((r) => r.data),
  });

  const { data: shippedSos } = useQuery({
    queryKey: ["salesOrders", "SHIPPED"],
    queryFn: () =>
      api.get<Page<SalesOrderSummaryDto>>("/sales-orders", { params: { status: "SHIPPED", size: 50 } }).then((r) => r.data),
    enabled: modalOpen && tab === "sales",
  });

  const { data: receivedPos } = useQuery({
    queryKey: ["purchaseOrders", "RECEIVED"],
    queryFn: () =>
      api
        .get<Page<PurchaseOrderSummaryDto>>("/purchase-orders", { params: { status: "RECEIVED", size: 50 } })
        .then((r) => r.data),
    enabled: modalOpen && tab === "purchase",
  });

  const invalidateAll = () => {
    qc.invalidateQueries({ queryKey: ["salesReturns"] });
    qc.invalidateQueries({ queryKey: ["purchaseReturns"] });
    qc.invalidateQueries({ queryKey: ["stockLevels"] });
    qc.invalidateQueries({ queryKey: ["stockMovements"] });
    qc.invalidateQueries({ queryKey: ["pending-srs"] });
    qc.invalidateQueries({ queryKey: ["pending-prs"] });
  };

  const createSrMutation = useMutation({
    mutationFn: (payload: SalesReturnRequest) => api.post("/sales-returns", payload),
    onSuccess: () => {
      invalidateAll();
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const createPrMutation = useMutation({
    mutationFn: (payload: PurchaseReturnRequest) => api.post("/purchase-returns", payload),
    onSuccess: () => {
      invalidateAll();
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const transitionMutation = useMutation({
    mutationFn: ({ kind, id, action, body }: { kind: "sales" | "purchase"; id: string; action: string; body?: unknown }) =>
      api.post(`/${kind}-returns/${id}/${action}`, body),
    onSuccess: () => {
      setError(null);
      invalidateAll();
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const pickOrder = async (orderId: string) => {
    setSelectedOrderId(orderId);
    setLineQtys({});
    if (!orderId) {
      setSelectedSo(null);
      setSelectedPo(null);
      return;
    }
    if (tab === "sales") {
      const { data: so } = await api.get<SalesOrderDto>(`/sales-orders/${orderId}`);
      setSelectedSo(so);
      setWarehouseId(so.warehouseId);
    } else {
      const { data: po } = await api.get<PurchaseOrderDto>(`/purchase-orders/${orderId}`);
      setSelectedPo(po);
      setWarehouseId(po.warehouseId);
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!selectedOrderId || !warehouseId) {
      setError("Order and warehouse are required");
      return;
    }
    const items = Object.entries(lineQtys)
      .filter(([, qty]) => qty > 0)
      .map(([itemId, quantity]) => ({ itemId, quantity }));
    if (items.length === 0) {
      setError("Enter quantity > 0 for at least one line");
      return;
    }
    if (tab === "sales") {
      createSrMutation.mutate({
        salesOrderId: selectedOrderId,
        restockWarehouseId: warehouseId,
        reason: reason.trim() || null,
        items: items.map((i) => ({ salesOrderItemId: i.itemId, quantity: i.quantity })),
      });
    } else {
      createPrMutation.mutate({
        purchaseOrderId: selectedOrderId,
        sourceWarehouseId: warehouseId,
        reason: reason.trim() || null,
        items: items.map((i) => ({ purchaseOrderItemId: i.itemId, quantity: i.quantity })),
      });
    }
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Returns</h1>
          <p className="muted">Customer sales returns (restock) and supplier purchase returns (dispatch)</p>
        </div>
        {((tab === "sales" && canCreateSalesReturn) || (tab === "purchase" && canCreatePurchaseReturn)) && (
          <button
            type="button"
            className="btn-primary"
            onClick={() => {
              setSelectedOrderId("");
              setSelectedSo(null);
              setSelectedPo(null);
              setWarehouseId("");
              setReason("");
              setLineQtys({});
              setError(null);
              setModalOpen(true);
            }}
          >
            {tab === "sales" ? "New Sales Return" : "New Purchase Return"}
          </button>
        )}
      </header>

      <div className="toolbar">
        <button
          type="button"
          className={tab === "sales" ? "btn-primary" : "btn-secondary"}
          onClick={() => {
            setTab("sales");
            setPage(0);
          }}
        >
          Sales Returns
        </button>
        <button
          type="button"
          className={tab === "purchase" ? "btn-primary" : "btn-secondary"}
          onClick={() => {
            setTab("purchase");
            setPage(0);
          }}
        >
          Purchase Returns
        </button>
      </div>

      {error && !modalOpen && <div className="form-error">{error}</div>}

      {tab === "sales" ? (
        <>
          <DataTable
            loading={loadingSr}
            rows={salesReturns?.content ?? []}
            rowKey={(r) => r.id}
            emptyMessage="No sales returns yet."
            columns={[
              { header: "Return #", render: (r) => <code>{r.returnNo}</code> },
              { header: "Sales Order", render: (r) => <code>{r.soNo}</code> },
              { header: "Customer", render: (r) => r.customerName },
              { header: "Restock WH", render: (r) => r.restockWarehouseName },
              { header: "Refund Total", align: "right", render: (r) => Number(r.refundTotal).toFixed(2) },
              { header: "Status", render: (r) => <OrderStatusBadge status={r.status} /> },
              {
                header: "Actions",
                align: "right",
                render: (r) => (
                  <div className="row-actions">
                    {r.status === "DRAFT" && canCreateSalesReturn && (
                      <button
                        type="button"
                        className="btn-link"
                        onClick={() => transitionMutation.mutate({ kind: "sales", id: r.id, action: "submit" })}
                      >
                        Submit
                      </button>
                    )}
                    {r.status === "PENDING_APPROVAL" && canApprove && (
                      <button
                        type="button"
                        className="btn-link"
                        disabled={r.createdBy === user?.id}
                        onClick={() => transitionMutation.mutate({ kind: "sales", id: r.id, action: "approve" })}
                      >
                        Approve
                      </button>
                    )}
                    {r.status === "APPROVED" && canExecuteWarehouse && (
                      <button
                        type="button"
                        className="btn-link"
                        onClick={() => transitionMutation.mutate({ kind: "sales", id: r.id, action: "restock" })}
                      >
                        Restock
                      </button>
                    )}
                  </div>
                ),
              },
            ]}
          />
          <Pagination
            page={salesReturns?.number ?? 0}
            totalPages={salesReturns?.totalPages ?? 0}
            totalElements={salesReturns?.totalElements ?? 0}
            onPageChange={setPage}
          />
        </>
      ) : (
        <>
          <DataTable
            loading={loadingPr}
            rows={purchaseReturns?.content ?? []}
            rowKey={(r) => r.id}
            emptyMessage="No purchase returns yet."
            columns={[
              { header: "Return #", render: (r) => <code>{r.returnNo}</code> },
              { header: "Purchase Order", render: (r) => <code>{r.poNo}</code> },
              { header: "Supplier", render: (r) => r.supplierName },
              { header: "Source WH", render: (r) => r.sourceWarehouseName },
              { header: "Credit Total", align: "right", render: (r) => Number(r.creditTotal).toFixed(2) },
              { header: "Status", render: (r) => <OrderStatusBadge status={r.status} /> },
              {
                header: "Actions",
                align: "right",
                render: (r) => (
                  <div className="row-actions">
                    {r.status === "DRAFT" && canCreatePurchaseReturn && (
                      <button
                        type="button"
                        className="btn-link"
                        onClick={() => transitionMutation.mutate({ kind: "purchase", id: r.id, action: "submit" })}
                      >
                        Submit
                      </button>
                    )}
                    {r.status === "PENDING_APPROVAL" && canApprove && (
                      <button
                        type="button"
                        className="btn-link"
                        disabled={r.createdBy === user?.id}
                        onClick={() => transitionMutation.mutate({ kind: "purchase", id: r.id, action: "approve" })}
                      >
                        Approve
                      </button>
                    )}
                    {r.status === "APPROVED" && canExecuteWarehouse && (
                      <button
                        type="button"
                        className="btn-link"
                        onClick={() => transitionMutation.mutate({ kind: "purchase", id: r.id, action: "dispatch" })}
                      >
                        Dispatch
                      </button>
                    )}
                  </div>
                ),
              },
            ]}
          />
          <Pagination
            page={purchaseReturns?.number ?? 0}
            totalPages={purchaseReturns?.totalPages ?? 0}
            totalElements={purchaseReturns?.totalElements ?? 0}
            onPageChange={setPage}
          />
        </>
      )}

      <Modal
        open={modalOpen}
        title={tab === "sales" ? "New Sales Return" : "New Purchase Return"}
        onClose={() => setModalOpen(false)}
      >
        <form className="form-grid" onSubmit={handleSubmit}>
          {error && <div className="form-error">{error}</div>}
          <label className="field">
            <span>{tab === "sales" ? "Shipped Sales Order" : "Received Purchase Order"}</span>
            <select value={selectedOrderId} onChange={(e) => pickOrder(e.target.value)}>
              <option value="">Select order...</option>
              {tab === "sales"
                ? (shippedSos?.content ?? []).map((o) => (
                    <option key={o.id} value={o.id}>
                      {o.soNo} — {o.customerName}
                    </option>
                  ))
                : (receivedPos?.content ?? []).map((o) => (
                    <option key={o.id} value={o.id}>
                      {o.poNo} — {o.supplierName}
                    </option>
                  ))}
            </select>
          </label>
          <label className="field">
            <span>{tab === "sales" ? "Restock Warehouse" : "Source Warehouse"}</span>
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
            <input type="text" value={reason} onChange={(e) => setReason(e.target.value)} />
          </label>

          {tab === "sales" && selectedSo && (
            <div className="line-items-block">
              <strong>Order Lines (enter return qty)</strong>
              {selectedSo.items.map((item) => (
                <div key={item.id} className="line-item-row">
                  <span>
                    <code>{item.productSku}</code> {item.productName} (shipped: {item.quantity})
                  </span>
                  <input
                    type="number"
                    step="0.001"
                    min="0"
                    max={item.quantity}
                    value={lineQtys[item.id] ?? 0}
                    onChange={(e) =>
                      setLineQtys((prev) => ({ ...prev, [item.id]: Number(e.target.value) }))
                    }
                  />
                </div>
              ))}
            </div>
          )}

          {tab === "purchase" && selectedPo && (
            <div className="line-items-block">
              <strong>Order Lines (enter return qty)</strong>
              {selectedPo.items.map((item) => (
                <div key={item.id} className="line-item-row">
                  <span>
                    <code>{item.productSku}</code> {item.productName} (received: {item.quantity})
                  </span>
                  <input
                    type="number"
                    step="0.001"
                    min="0"
                    max={item.quantity}
                    value={lineQtys[item.id] ?? 0}
                    onChange={(e) =>
                      setLineQtys((prev) => ({ ...prev, [item.id]: Number(e.target.value) }))
                    }
                  />
                </div>
              ))}
            </div>
          )}

          <div className="modal-actions">
            <button type="button" className="btn-secondary" onClick={() => setModalOpen(false)}>
              Cancel
            </button>
            <button type="submit" className="btn-primary">
              Create Return Draft
            </button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
