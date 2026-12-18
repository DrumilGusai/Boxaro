import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type {
  CreditNoteDto,
  InvoiceSummaryDto,
  Page,
  PaymentMethod,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";
import { OrderStatusBadge } from "../orders/OrderStatusBadge";

const METHODS: PaymentMethod[] = ["BANK_TRANSFER", "UPI", "CARD", "CASH"];

async function downloadCreditNotePdf(id: string, no: string) {
  const res = await api.get<Blob>(`/credit-notes/${id}/pdf`, { responseType: "blob" });
  const href = URL.createObjectURL(res.data);
  const a = document.createElement("a");
  a.href = href;
  a.download = `${no}.pdf`;
  a.click();
  URL.revokeObjectURL(href);
}

export function CreditNotesPage() {
  const { hasRole } = useAuth();
  const canManage = hasRole("OWNER", "ADMIN", "ACCOUNTANT");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [applyTarget, setApplyTarget] = useState<CreditNoteDto | null>(null);
  const [invoiceId, setInvoiceId] = useState("");
  const [refundTarget, setRefundTarget] = useState<CreditNoteDto | null>(null);
  const [refundMethod, setRefundMethod] = useState<PaymentMethod>("BANK_TRANSFER");
  const [error, setError] = useState<string | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["creditNotes", page],
    queryFn: () =>
      api.get<Page<CreditNoteDto>>("/credit-notes", { params: { page, size: 20 } }).then((r) => r.data),
  });

  const { data: openInvoices } = useQuery({
    queryKey: ["invoices", "open-for-credit", applyTarget?.noteType],
    queryFn: () =>
      api
        .get<Page<InvoiceSummaryDto>>("/invoices", {
          params: {
            invoiceType: applyTarget?.noteType === "CUSTOMER" ? "SALES" : "PURCHASE_BILL",
            size: 100,
          },
        })
        .then((r) => r.data),
    enabled: Boolean(applyTarget),
  });

  const applyMutation = useMutation({
    mutationFn: ({ id, targetInvoiceId }: { id: string; targetInvoiceId: string }) =>
      api.post(`/credit-notes/${id}/apply`, { invoiceId: targetInvoiceId }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["creditNotes"] });
      qc.invalidateQueries({ queryKey: ["invoices"] });
      setApplyTarget(null);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const refundMutation = useMutation({
    mutationFn: ({ id, method }: { id: string; method: PaymentMethod }) =>
      api.post(`/credit-notes/${id}/refund`, { refundMethod: method }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["creditNotes"] });
      setRefundTarget(null);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Credit Notes</h1>
          <p className="muted">Customer &amp; supplier credits generated from approved returns</p>
        </div>
      </header>

      <DataTable
        loading={isLoading}
        rows={data?.content ?? []}
        rowKey={(c) => c.id}
        emptyMessage="No credit notes yet."
        columns={[
          { header: "Credit Note #", render: (c) => <code>{c.creditNoteNo}</code> },
          { header: "Type", render: (c) => c.noteType },
          { header: "Party", render: (c) => c.customerName ?? c.supplierName ?? "—" },
          { header: "Amount", align: "right", render: (c) => Number(c.amount).toFixed(2) },
          { header: "Applied Invoice", render: (c) => (c.invoiceNo ? <code>{c.invoiceNo}</code> : "—") },
          { header: "Status", render: (c) => <OrderStatusBadge status={c.status} /> },
          {
            header: "Actions",
            align: "right",
            render: (c) => (
              <div className="row-actions">
                {canManage && c.status === "ISSUED" && (
                  <>
                    <button
                      type="button"
                      className="btn-link"
                      onClick={() => {
                        setError(null);
                        setInvoiceId("");
                        setApplyTarget(c);
                      }}
                    >
                      Apply
                    </button>
                    <button
                      type="button"
                      className="btn-link"
                      onClick={() => {
                        setError(null);
                        setRefundTarget(c);
                      }}
                    >
                      Refund
                    </button>
                  </>
                )}
                <button
                  type="button"
                  className="btn-link"
                  onClick={() => downloadCreditNotePdf(c.id, c.creditNoteNo)}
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

      <Modal
        open={Boolean(applyTarget)}
        title={applyTarget ? `Apply ${applyTarget.creditNoteNo} (${Number(applyTarget.amount).toFixed(2)})` : ""}
        onClose={() => setApplyTarget(null)}
      >
        <form
          className="form-grid"
          onSubmit={(e) => {
            e.preventDefault();
            if (!applyTarget || !invoiceId) return;
            applyMutation.mutate({ id: applyTarget.id, targetInvoiceId: invoiceId });
          }}
        >
          {error && <div className="form-error">{error}</div>}
          <label className="field">
            <span>Target Invoice</span>
            <select value={invoiceId} onChange={(e) => setInvoiceId(e.target.value)}>
              <option value="">Select invoice...</option>
              {(openInvoices?.content ?? [])
                .filter((i) => i.status === "ISSUED" || i.status === "PARTIALLY_PAID")
                .map((i) => (
                  <option key={i.id} value={i.id}>
                    {i.invoiceNo} — {i.partyName} (Due: {Number(i.balanceDue).toFixed(2)})
                  </option>
                ))}
            </select>
          </label>
          <div className="modal-actions">
            <button type="button" className="btn-secondary" onClick={() => setApplyTarget(null)}>
              Cancel
            </button>
            <button type="submit" className="btn-primary" disabled={!invoiceId || applyMutation.isPending}>
              Apply Credit
            </button>
          </div>
        </form>
      </Modal>

      <Modal
        open={Boolean(refundTarget)}
        title={refundTarget ? `Refund ${refundTarget.creditNoteNo}` : ""}
        onClose={() => setRefundTarget(null)}
      >
        <form
          className="form-grid"
          onSubmit={(e) => {
            e.preventDefault();
            if (!refundTarget) return;
            refundMutation.mutate({ id: refundTarget.id, method: refundMethod });
          }}
        >
          {error && <div className="form-error">{error}</div>}
          <label className="field">
            <span>Refund Method</span>
            <select value={refundMethod} onChange={(e) => setRefundMethod(e.target.value as PaymentMethod)}>
              {METHODS.map((m) => (
                <option key={m} value={m}>
                  {m.replace(/_/g, " ")}
                </option>
              ))}
            </select>
          </label>
          <div className="modal-actions">
            <button type="button" className="btn-secondary" onClick={() => setRefundTarget(null)}>
              Cancel
            </button>
            <button type="submit" className="btn-primary" disabled={refundMutation.isPending}>
              Confirm Refund
            </button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
