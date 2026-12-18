export function OrderStatusBadge({ status }: { status: string }) {
  const cls =
    status === "APPROVED" || status === "RECEIVED" || status === "SHIPPED"
      ? "badge-success"
      : status === "PENDING_APPROVAL"
      ? "badge-warn"
      : status === "REJECTED"
      ? "badge-danger"
      : "badge-muted";

  return <span className={`badge ${cls}`}>{status.replace(/_/g, " ")}</span>;
}
