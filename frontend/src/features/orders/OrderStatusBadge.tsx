export function OrderStatusBadge({ status }: { status: string }) {
  const cls =
    status === "APPROVED" ||
    status === "RECEIVED" ||
    status === "SHIPPED" ||
    status === "COMPLETED" ||
    status === "POSTED" ||
    status === "RESTOCKED" ||
    status === "DISPATCHED" ||
    status === "PAID" ||
    status === "APPLIED" ||
    status === "REFUNDED"
      ? "badge-success"
      : status === "PENDING_APPROVAL" || status === "PARTIALLY_PAID" || status === "ISSUED"
      ? "badge-warn"
      : status === "REJECTED" || status === "VOID"
      ? "badge-danger"
      : "badge-muted";

  return <span className={`badge ${cls}`}>{status.replace(/_/g, " ")}</span>;
}
