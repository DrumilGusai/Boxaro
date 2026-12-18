import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type {
  Page,
  PurchaseOrderSummaryDto,
  PurchaseReturnSummaryDto,
  SalesOrderSummaryDto,
  SalesReturnSummaryDto,
  StockAdjustmentSummaryDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable } from "../../components/DataTable";
import { OrderStatusBadge } from "./OrderStatusBadge";

interface PendingRow {
  kind: "PO" | "SO" | "SR" | "PR" | "SA";
  id: string;
  docNo: string;
  partnerOrReason: string;
  warehouseName: string;
  date: string;
  amountLabel: string;
  createdBy: string;
  status: string;
}

export function ApprovalInboxPage() {
  const { user } = useAuth();
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);

  const { data: pos, isLoading: l1 } = useQuery({
    queryKey: ["pending-pos"],
    queryFn: () =>
      api.get<Page<PurchaseOrderSummaryDto>>("/purchase-orders", { params: { status: "PENDING_APPROVAL", size: 50 } }).then((r) => r.data),
  });
  const { data: sos, isLoading: l2 } = useQuery({
    queryKey: ["pending-sos"],
    queryFn: () =>
      api.get<Page<SalesOrderSummaryDto>>("/sales-orders", { params: { status: "PENDING_APPROVAL", size: 50 } }).then((r) => r.data),
  });
  const { data: srs, isLoading: l3 } = useQuery({
    queryKey: ["pending-srs"],
    queryFn: () =>
      api.get<Page<SalesReturnSummaryDto>>("/sales-returns", { params: { status: "PENDING_APPROVAL", size: 50 } }).then((r) => r.data),
  });
  const { data: prs, isLoading: l4 } = useQuery({
    queryKey: ["pending-prs"],
    queryFn: () =>
      api.get<Page<PurchaseReturnSummaryDto>>("/purchase-returns", { params: { status: "PENDING_APPROVAL", size: 50 } }).then((r) => r.data),
  });
  const { data: sas, isLoading: l5 } = useQuery({
    queryKey: ["pending-adjustments"],
    queryFn: () =>
      api.get<Page<StockAdjustmentSummaryDto>>("/stock-adjustments", { params: { status: "DRAFT", size: 50 } }).then((r) => r.data),
  });

  const endpointBase = (kind: PendingRow["kind"]) => {
    switch (kind) {
      case "PO":
        return "/purchase-orders";
      case "SO":
        return "/sales-orders";
      case "SR":
        return "/sales-returns";
      case "PR":
        return "/purchase-returns";
      case "SA":
        return "/stock-adjustments";
    }
  };

  const invalidateAll = () => {
    qc.invalidateQueries({ queryKey: ["pending-pos"] });
    qc.invalidateQueries({ queryKey: ["pending-sos"] });
    qc.invalidateQueries({ queryKey: ["pending-srs"] });
    qc.invalidateQueries({ queryKey: ["pending-prs"] });
    qc.invalidateQueries({ queryKey: ["pending-adjustments"] });
    qc.invalidateQueries({ queryKey: ["purchaseOrders"] });
    qc.invalidateQueries({ queryKey: ["salesOrders"] });
    qc.invalidateQueries({ queryKey: ["salesReturns"] });
    qc.invalidateQueries({ queryKey: ["purchaseReturns"] });
    qc.invalidateQueries({ queryKey: ["stockAdjustments"] });
  };

  const approveMutation = useMutation({
    mutationFn: (row: PendingRow) => api.post(`${endpointBase(row.kind)}/${row.id}/approve`),
    onSuccess: () => {
      setError(null);
      invalidateAll();
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const rejectMutation = useMutation({
    mutationFn: (row: PendingRow) => {
      const reason = window.prompt(`Reason for rejecting ${row.docNo}:`);
      if (!reason || !reason.trim()) {
        return Promise.reject(new Error("Rejection cancelled"));
      }
      return api.post(`${endpointBase(row.kind)}/${row.id}/reject`, { reason: reason.trim() });
    },
    onSuccess: () => {
      setError(null);
      invalidateAll();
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
      partnerOrReason: p.supplierName,
      warehouseName: p.warehouseName,
      date: p.orderDate,
      amountLabel: Number(p.grandTotal).toFixed(2),
      createdBy: p.createdBy,
      status: p.status,
    })),
    ...(sos?.content ?? []).map((s) => ({
      kind: "SO" as const,
      id: s.id,
      docNo: s.soNo,
      partnerOrReason: s.customerName,
      warehouseName: s.warehouseName,
      date: s.orderDate,
      amountLabel: Number(s.grandTotal).toFixed(2),
      createdBy: s.createdBy,
      status: s.status,
    })),
    ...(srs?.content ?? []).map((r) => ({
      kind: "SR" as const,
      id: r.id,
      docNo: r.returnNo,
      partnerOrReason: `${r.customerName} (${r.soNo})`,
      warehouseName: r.restockWarehouseName,
      date: r.createdAt.slice(0, 10),
      amountLabel: Number(r.refundTotal).toFixed(2),
      createdBy: r.createdBy,
      status: r.status,
    })),
    ...(prs?.content ?? []).map((r) => ({
      kind: "PR" as const,
      id: r.id,
      docNo: r.returnNo,
      partnerOrReason: `${r.supplierName} (${r.poNo})`,
      warehouseName: r.sourceWarehouseName,
      date: r.createdAt.slice(0, 10),
      amountLabel: Number(r.creditTotal).toFixed(2),
      createdBy: r.createdBy,
      status: r.status,
    })),
    ...(sas?.content ?? []).map((a) => ({
      kind: "SA" as const,
      id: a.id,
      docNo: a.adjustmentNo,
      partnerOrReason: a.reason.replace(/_/g, " "),
      warehouseName: a.warehouseName,
      date: a.createdAt.slice(0, 10),
      amountLabel: "—",
      createdBy: a.createdBy,
      status: a.status,
    })),
  ];

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Approval Inbox</h1>
          <p className="muted">Pending POs, SOs, Returns, and Stock Adjustments awaiting Owner/Admin review</p>
        </div>
      </header>

      {error && <div className="form-error">{error}</div>}

      <DataTable
        loading={l1 || l2 || l3 || l4 || l5}
        rows={rows}
        rowKey={(r) => `${r.kind}-${r.id}`}
        emptyMessage="No documents waiting for approval."
        columns={[
          { header: "Type", render: (r) => <strong>{r.kind}</strong> },
          { header: "Document #", render: (r) => <code>{r.docNo}</code> },
          { header: "Partner / Reason", render: (r) => r.partnerOrReason },
          { header: "Warehouse", render: (r) => r.warehouseName },
          { header: "Date", render: (r) => r.date },
          { header: "Total", align: "right", render: (r) => r.amountLabel },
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
