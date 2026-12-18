import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { format } from "date-fns";
import { api, extractErrorMessage } from "../../api/client";
import type {
  CreateInvoiceRequest,
  InvoiceDto,
  InvoiceStatus,
  InvoiceSummaryDto,
  InvoiceType,
  Page,
  PaymentMethod,
  PaymentRequest,
  PurchaseOrderSummaryDto,
  SalesOrderSummaryDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";
import { OrderStatusBadge } from "../orders/OrderStatusBadge";

const METHODS: PaymentMethod[] = ["BANK_TRANSFER", "UPI", "CARD", "CASH"];
const STATUSES: InvoiceStatus[] = ["DRAFT", "ISSUED", "PARTIALLY_PAID", "PAID", "VOID"];

async function downloadBlob(url: string, filename: string) {
  const res = await api.get<Blob>(url, { responseType: "blob" });
  const href = URL.createObjectURL(res.data);
  const a = document.createElement("a");
  a.href = href;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(href);
}

export function InvoicesPage() {
  const { hasRole } = useAuth();
  const canCreate = hasRole("OWNER", "ADMIN", "ACCOUNTANT", "SALES_OFFICER");
  const canManage = hasRole("OWNER", "ADMIN", "ACCOUNTANT");
  const canExportCsv = hasRole("OWNER", "ADMIN", "ACCOUNTANT", "VIEWER");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [typeFilter, setTypeFilter] = useState<string>("");
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [overdueOnly, setOverdueOnly] = useState(false);

  const [createOpen, setCreateOpen] = useState(false);
  const [createType, setCreateType] = useState<InvoiceType>("SALES");
  const [selectedOrderId, setSelectedOrderId] = useState("");
  const [supplierInvoiceNo, setSupplierInvoiceNo] = useState("");

  const [detail, setDetail] = useState<InvoiceDto | null>(null);
  const [payMethod, setPayMethod] = useState<PaymentMethod>("BANK_TRANSFER");
  const [payAmount, setPayAmount] = useState<number>(0);
  const [payRef, setPayRef] = useState("");
  const [error, setError] = useState<string | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["invoices", page, typeFilter, statusFilter, overdueOnly],
    queryFn: () =>
      api
        .get<Page<InvoiceSummaryDto>>("/invoices", {
          params: {
            invoiceType: typeFilter || undefined,
            status: statusFilter || undefined,
            overdueOnly,
            page,
            size: 20,
          },
        })
        .then((r) => r.data),
  });

  const { data: shippedSos } = useQuery({
    queryKey: ["salesOrders", "SHIPPED"],
    queryFn: () =>
      api.get<Page<SalesOrderSummaryDto>>("/sales-orders", { params: { status: "SHIPPED", size: 50 } }).then((r) => r.data),
    enabled: createOpen && createType === "SALES",
  });

  const { data: receivedPos } = useQuery({
    queryKey: ["purchaseOrders", "RECEIVED"],
    queryFn: () =>
      api
        .get<Page<PurchaseOrderSummaryDto>>("/purchase-orders", { params: { status: "RECEIVED", size: 50 } })
        .then((r) => r.data),
    enabled: createOpen && createType === "PURCHASE_BILL",
  });

  const createMutation = useMutation({
    mutationFn: (payload: CreateInvoiceRequest) =>
      api.post<InvoiceDto>("/invoices", payload).then((r) => r.data),
    onSuccess: (inv) => {
      qc.invalidateQueries({ queryKey: ["invoices"] });
      setCreateOpen(false);
      setDetail(inv);
      setPayAmount(Number(inv.balanceDue));
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const paymentMutation = useMutation({
    mutationFn: ({ invoiceId, payload }: { invoiceId: string; payload: PaymentRequest }) =>
      api.post(`/invoices/${invoiceId}/payments`, payload).then((r) => r.data),
    onSuccess: async (_data, vars) => {
      setError(null);
      qc.invalidateQueries({ queryKey: ["invoices"] });
      const { data: updated } = await api.get<InvoiceDto>(`/invoices/${vars.invoiceId}`);
      setDetail(updated);
      setPayAmount(Number(updated.balanceDue));
      setPayRef("");
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const voidMutation = useMutation({
    mutationFn: (id: string) => api.post<InvoiceDto>(`/invoices/${id}/void`).then((r) => r.data),
    onSuccess: (updated) => {
      setError(null);
      qc.invalidateQueries({ queryKey: ["invoices"] });
      setDetail(updated);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const openDetail = async (id: string) => {
    setError(null);
    const { data: inv } = await api.get<InvoiceDto>(`/invoices/${id}`);
    setDetail(inv);
    setPayAmount(Number(inv.balanceDue));
    setPayRef("");
  };

  const handleCreate = (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!selectedOrderId) {
      setError("Please select an order");
      return;
    }
    createMutation.mutate(
      createType === "SALES"
        ? { invoiceType: "SALES", salesOrderId: selectedOrderId, issueImmediately: true }
        : {
            invoiceType: "PURCHASE_BILL",
            purchaseOrderId: selectedOrderId,
            supplierInvoiceNo: supplierInvoiceNo.trim() || null,
            issueImmediately: true,
          }
    );
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Invoices &amp; Payments</h1>
          <p className="muted">Sales invoices, supplier bills, partial payments, and PDF/CSV exports</p>
        </div>
        <div className="row-actions">
          {canExportCsv && (
            <button
              type="button"
              className="btn-secondary"
              onClick={() => downloadBlob("/invoices/export", "invoices.csv")}
            >
              Export CSV
            </button>
          )}
          {canCreate && (
            <button
              type="button"
              className="btn-primary"
              onClick={() => {
                setCreateType("SALES");
                setSelectedOrderId("");
                setSupplierInvoiceNo("");
                setError(null);
                setCreateOpen(true);
              }}
            >
              New Invoice / Bill
            </button>
          )}
        </div>
      </header>

      <div className="toolbar">
        <select
          value={typeFilter}
          onChange={(e) => {
            setTypeFilter(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All types</option>
          <option value="SALES">Sales Invoices</option>
          <option value="PURCHASE_BILL">Purchase Bills</option>
        </select>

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

        <label className="checkbox-inline">
          <input
            type="checkbox"
            checked={overdueOnly}
            onChange={(e) => {
              setOverdueOnly(e.target.checked);
              setPage(0);
            }}
          />
          <span>Overdue only</span>
        </label>
      </div>

      <DataTable
        loading={isLoading}
        rows={data?.content ?? []}
        rowKey={(i) => i.id}
        emptyMessage="No invoices yet."
        columns={[
          { header: "Invoice #", render: (i) => <code>{i.invoiceNo}</code> },
          { header: "Type", render: (i) => (i.invoiceType === "SALES" ? "Sales" : "Purchase Bill") },
          { header: "Party", render: (i) => <strong>{i.partyName}</strong> },
          { header: "Due Date", render: (i) => (i.overdue ? <strong className="field-error">{i.dueDate} (Overdue)</strong> : i.dueDate) },
          { header: "Total", align: "right", render: (i) => Number(i.grandTotal).toFixed(2) },
          { header: "Balance Due", align: "right", render: (i) => <strong>{Number(i.balanceDue).toFixed(2)}</strong> },
          { header: "Status", render: (i) => <OrderStatusBadge status={i.status} /> },
          {
            header: "Actions",
            align: "right",
            render: (i) => (
              <div className="row-actions">
                <button type="button" className="btn-link" onClick={() => openDetail(i.id)}>
                  View
                </button>
                <button
                  type="button"
                  className="btn-link"
                  onClick={() => downloadBlob(`/invoices/${i.id}/pdf`, `${i.invoiceNo}.pdf`)}
                >
                  PDF
                </button>
              </div>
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

      <Modal open={createOpen} title="Generate Invoice or Supplier Bill" onClose={() => setCreateOpen(false)}>
        <form className="form-grid" onSubmit={handleCreate}>
          {error && <div className="form-error">{error}</div>}
          <label className="field">
            <span>Document Type</span>
            <select
              value={createType}
              onChange={(e) => {
                setCreateType(e.target.value as InvoiceType);
                setSelectedOrderId("");
              }}
            >
              <option value="SALES">Sales Invoice (from Shipped SO)</option>
              {canManage && <option value="PURCHASE_BILL">Purchase Bill (from Received PO)</option>}
            </select>
          </label>
          <label className="field">
            <span>{createType === "SALES" ? "Shipped Sales Order" : "Received Purchase Order"}</span>
            <select value={selectedOrderId} onChange={(e) => setSelectedOrderId(e.target.value)}>
              <option value="">Select order...</option>
              {createType === "SALES"
                ? (shippedSos?.content ?? []).map((o) => (
                    <option key={o.id} value={o.id}>
                      {o.soNo} — {o.customerName} ({Number(o.grandTotal).toFixed(2)})
                    </option>
                  ))
                : (receivedPos?.content ?? []).map((o) => (
                    <option key={o.id} value={o.id}>
                      {o.poNo} — {o.supplierName} ({Number(o.grandTotal).toFixed(2)})
                    </option>
                  ))}
            </select>
          </label>
          {createType === "PURCHASE_BILL" && (
            <label className="field">
              <span>Supplier Invoice #</span>
              <input
                type="text"
                value={supplierInvoiceNo}
                onChange={(e) => setSupplierInvoiceNo(e.target.value)}
                placeholder="Optional supplier ref"
              />
            </label>
          )}
          <div className="modal-actions">
            <button type="button" className="btn-secondary" onClick={() => setCreateOpen(false)}>
              Cancel
            </button>
            <button type="submit" className="btn-primary" disabled={createMutation.isPending}>
              {createMutation.isPending ? "Creating..." : "Create Invoice"}
            </button>
          </div>
        </form>
      </Modal>

      <Modal
        open={Boolean(detail)}
        title={detail ? `Invoice ${detail.invoiceNo}` : ""}
        onClose={() => setDetail(null)}
      >
        {detail && (
          <div className="form-grid">
            {error && <div className="form-error">{error}</div>}
            <div className="order-meta">
              <div>
                <strong>Party:</strong> {detail.customerName ?? detail.supplierName}{" "}
                {detail.soNo ? `(SO: ${detail.soNo})` : detail.poNo ? `(PO: ${detail.poNo})` : ""}
              </div>
              <div>
                <strong>Issue / Due:</strong> {detail.issueDate} / {detail.dueDate}{" "}
                <OrderStatusBadge status={detail.status} />
              </div>
              <div>
                <strong>Grand Total:</strong> {Number(detail.grandTotal).toFixed(2)} |{" "}
                <strong>Paid:</strong> {Number(detail.amountPaid).toFixed(2)} |{" "}
                <strong>Credit:</strong> {Number(detail.creditApplied).toFixed(2)} |{" "}
                <strong>Balance Due:</strong> {Number(detail.balanceDue).toFixed(2)}
              </div>
            </div>

            <DataTable
              rows={detail.items}
              rowKey={(i) => i.id}
              columns={[
                { header: "Item", render: (i) => i.description },
                { header: "Qty", align: "right", render: (i) => Number(i.quantity).toFixed(3) },
                { header: "Price", align: "right", render: (i) => Number(i.unitPrice).toFixed(2) },
                { header: "Tax %", align: "right", render: (i) => Number(i.taxRatePercent).toFixed(2) },
                { header: "Total", align: "right", render: (i) => Number(i.lineTotal).toFixed(2) },
              ]}
            />

            {detail.payments.length > 0 && (
              <div>
                <strong>Payments</strong>
                <DataTable
                  rows={detail.payments}
                  rowKey={(p) => p.id}
                  columns={[
                    { header: "Payment #", render: (p) => <code>{p.paymentNo}</code> },
                    { header: "Date", render: (p) => format(new Date(p.paidAt), "yyyy-MM-dd HH:mm") },
                    { header: "Method", render: (p) => p.method },
                    { header: "Reference", render: (p) => p.referenceNo ?? "—" },
                    { header: "Amount", align: "right", render: (p) => Number(p.amount).toFixed(2) },
                  ]}
                />
              </div>
            )}

            {canManage &&
              (detail.status === "ISSUED" || detail.status === "PARTIALLY_PAID") &&
              detail.balanceDue > 0 && (
                <form
                  className="line-item-row"
                  onSubmit={(e) => {
                    e.preventDefault();
                    paymentMutation.mutate({
                      invoiceId: detail.id,
                      payload: { method: payMethod, amount: payAmount, referenceNo: payRef.trim() || null },
                    });
                  }}
                >
                  <select value={payMethod} onChange={(e) => setPayMethod(e.target.value as PaymentMethod)}>
                    {METHODS.map((m) => (
                      <option key={m} value={m}>
                        {m.replace(/_/g, " ")}
                      </option>
                    ))}
                  </select>
                  <input
                    type="number"
                    step="0.01"
                    min="0.01"
                    max={detail.balanceDue}
                    value={payAmount}
                    onChange={(e) => setPayAmount(Number(e.target.value))}
                  />
                  <input
                    type="text"
                    placeholder="Reference #"
                    value={payRef}
                    onChange={(e) => setPayRef(e.target.value)}
                  />
                  <button type="submit" className="btn-primary" disabled={paymentMutation.isPending}>
                    Record Payment
                  </button>
                </form>
              )}

            <div className="modal-actions">
              <button
                type="button"
                className="btn-secondary"
                onClick={() => downloadBlob(`/invoices/${detail.id}/pdf`, `${detail.invoiceNo}.pdf`)}
              >
                Download PDF
              </button>
              {canManage &&
                (detail.status === "DRAFT" || detail.status === "ISSUED") &&
                detail.amountPaid === 0 &&
                detail.creditApplied === 0 && (
                  <button
                    type="button"
                    className="btn-secondary"
                    onClick={() => voidMutation.mutate(detail.id)}
                  >
                    Void Invoice
                  </button>
                )}
            </div>
          </div>
        )}
      </Modal>
    </section>
  );
}
