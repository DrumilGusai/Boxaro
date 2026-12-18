import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type { Page, PurchaseOrderSummaryDto, SalesOrderSummaryDto } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable } from "../../components/DataTable";
import { OrderStatusBadge } from "./OrderStatusBadge";

interface PendingRow {
  kind: "PO" | "SO";
  id: string;
  docNo: string;
  partnerName: string;
  warehouseName: string;
  orderDate: string;
  grandTotal: number;
  createdBy: string;
  status: string;
}

export function ApprovalInboxPage() {
  const { user } = useAuth();
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);

  const { data: pos, isLoading: loadingPos } = useQuery({
    queryKey: ["pending-pos"],
    queryFn: () =>
      api
        .get<Page<PurchaseOrderSummaryDto>>("/purchase-orders", {
          params: { status: "PENDING_APPROVAL", size: 50 },
        })
        .then((r) => r.data),
  });

  const { data: sos, isLoading: loadingSos } = useQuery({
    queryKey: ["pending-sos"],
    queryFn: () =>
      api
        .get<Page<SalesOrderSummaryDto>>("/sales-orders", {
          params: { status: "PENDING_APPROVAL", size: 50 },
        })
        .then((r) => r.data),
  });

  const approveMutation = useMutation({
    mutationFn: (row: PendingRow) => {
      const base = row.kind === "PO" ? "/purchase-orders" : "/sales-orders";
      return api.post(`${base}/${row.id}/approve`);
    },
    onSuccess: () => {
      setError(null);
      qc.invalidateQueries({ queryKey: ["pending-pos"] });
      qc.invalidateQueries({ queryKey: ["pending-sos"] });
      qc.invalidateQueries({ queryKey: ["purchaseOrders"] });
      qc.invalidateQueries({ queryKey: ["salesOrders"] });
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const rejectMutation = useMutation({
    mutationFn: (row: PendingRow) => {
      const reason = window.prompt(`Reason for rejecting ${row.docNo}:`);
      if (!reason || !reason.trim()) {
        return Promise.reject(new Error("Rejection cancelled"));
      }
      const base = row.kind === "PO" ? "/purchase-orders" : "/sales-orders";
      return api.post(`${base}/${row.id}/reject`, { reason: reason.trim() });
    },
    onSuccess: () => {
      setError(null);
      qc.invalidateQueries({ queryKey: ["pending-pos"] });
      qc.invalidateQueries({ queryKey: ["pending-sos"] });
      qc.invalidateQueries({ queryKey: ["purchaseOrders"] });
      qc.invalidateQueries({ queryKey: ["salesOrders"] });
    },
    onError: (err) => {
      const msg = extractErrorMessage(err);
      if (msg !== "Rejection cancelled") setError(msg);
    },
  });

  const rows: PendingRow[] = [
    ...(pos?.content ?? []).map((p) => ({
      kind: "PO" as const,
      id: p.id,
      docNo: p.poNo,
      partnerName: p.supplierName,
      warehouseName: p.warehouseName,
      orderDate: p.orderDate,
      grandTotal: p.grandTotal,
      createdBy: p.createdBy,
      status: p.status,
    })),
    ...(sos?.content ?? []).map((s) => ({
      kind: "SO" as const,
      id: s.id,
      docNo: s.soNo,
      partnerName: s.customerName,
      warehouseName: s.warehouseName,
      orderDate: s.orderDate,
      grandTotal: s.grandTotal,
      createdBy: s.createdBy,
      status: s.status,
    })),
  ];

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Approval Inbox</h1>
          <p className="muted">Pending Purchase Orders and Sales Orders awaiting Owner/Admin review</p>
        </div>
      </header>

      {error && <div className="form-error">{error}</div>}

      <DataTable
        loading={loadingPos || loadingSos}
        rows={rows}
        rowKey={(r) => `${r.kind}-${r.id}`}
        emptyMessage="No documents waiting for approval."
        columns={[
          { header: "Type", render: (r) => <strong>{r.kind}</strong> },
          { header: "Document #", render: (r) => <code>{r.docNo}</code> },
          { header: "Partner", render: (r) => r.partnerName },
          { header: "Warehouse", render: (r) => r.warehouseName },
          { header: "Date", render: (r) => r.orderDate },
          { header: "Total", align: "right", render: (r) => Number(r.grandTotal).toFixed(2) },
          { header: "Status", render: (r) => <OrderStatusBadge status={r.status} /> },
          {
            header: "Decision",
            align: "right",
            render: (r) => {
              const isCreator = r.createdBy === user?.id;
              return (
                <div className="row-actions">
                  <button
                    type="button"
                    className="btn-link"
                    disabled={isCreator || approveMutation.isPending}
                    title={isCreator ? "Creator cannot approve own document" : undefined}
                    onClick={() => approveMutation.mutate(r)}
                  >
                    Approve
                  </button>
                  <button
                    type="button"
                    className="btn-link-danger"
                    disabled={rejectMutation.isPending}
                    onClick={() => rejectMutation.mutate(r)}
                  >
                    Reject
                  </button>
                </div>
              );
            },
          },
        ]}
      />
    </section>
  );
}
