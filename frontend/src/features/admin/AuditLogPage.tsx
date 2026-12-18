import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "../../api/client";
import type { AuditLogDto, AuditLogPageDto } from "../../api/types";
import { type Column, DataTable } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";

const ENTITY_TYPES = [
  "",
  "PRODUCT",
  "CATEGORY",
  "TAX_RATE",
  "SUPPLIER",
  "CUSTOMER",
  "WAREHOUSE",
  "STOCK_LEVEL",
  "STOCK_TRANSFER",
  "STOCK_ADJUSTMENT",
  "PURCHASE_ORDER",
  "SALES_ORDER",
  "SALES_RETURN",
  "PURCHASE_RETURN",
  "INVOICE",
  "CREDIT_NOTE",
  "USER",
  "TENANT_SETTINGS",
];

export function AuditLogPage() {
  const [entityType, setEntityType] = useState("");
  const [cursor, setCursor] = useState<{ createdAt: string; id: string } | null>(null);
  const [selected, setSelected] = useState<AuditLogDto | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["audit-logs", entityType, cursor],
    queryFn: async () => {
      const params: Record<string, string | number> = { limit: 30 };
      if (entityType) params.entityType = entityType;
      if (cursor) {
        params.cursorCreatedAt = cursor.createdAt;
        params.cursorId = cursor.id;
      }
      const res = await api.get<AuditLogPageDto>("/audit-logs", { params });
      return res.data;
    },
  });

  const columns: Column<AuditLogDto>[] = [
    { header: "When", render: (r) => new Date(r.createdAt).toLocaleString() },
    {
      header: "Actor",
      render: (r) => (
        <div>
          <strong>{r.userName ?? "System"}</strong>
          {r.userEmail && <div className="muted">{r.userEmail}</div>}
        </div>
      ),
    },
    { header: "Action", render: (r) => <code>{r.action}</code> },
    { header: "Entity Type", render: (r) => <span className="badge badge-muted">{r.entityType}</span> },
    { header: "IP", render: (r) => r.ipAddress ?? "—" },
    {
      header: "Details",
      align: "right",
      render: (r) => (
        <button type="button" className="btn-secondary" onClick={() => setSelected(r)}>
          Inspect
        </button>
      ),
    },
  ];

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h1>Audit Log</h1>
          <p className="muted">Immutable trail of mutating API actions across your tenant.</p>
        </div>
      </div>

      <div className="toolbar">
        <select
          value={entityType}
          onChange={(e) => {
            setEntityType(e.target.value);
            setCursor(null);
          }}
        >
          {ENTITY_TYPES.map((t) => (
            <option key={t || "ALL"} value={t}>
              {t ? t.replace(/_/g, " ") : "All Entity Types"}
            </option>
          ))}
        </select>
        {cursor && (
          <button type="button" className="btn-secondary" onClick={() => setCursor(null)}>
            Back to Latest
          </button>
        )}
      </div>

      <DataTable
        columns={columns}
        rows={data?.items ?? []}
        rowKey={(r) => r.id}
        loading={isLoading}
        emptyMessage="No audit events recorded yet."
      />

      {data?.hasMore && data.nextCursorCreatedAt && data.nextCursorId && (
        <div className="pagination">
          <span className="muted">Showing 30 events</span>
          <button
            type="button"
            className="btn-secondary"
            onClick={() =>
              setCursor({ createdAt: data.nextCursorCreatedAt!, id: data.nextCursorId! })
            }
          >
            Older Events →
          </button>
        </div>
      )}

      <Modal open={Boolean(selected)} title={selected?.action ?? "Audit Event"} onClose={() => setSelected(null)}>
        {selected && (
          <div className="form-stack">
            <div><strong>Entity:</strong> {selected.entityType} (<code>{selected.entityId}</code>)</div>
            <div><strong>User:</strong> {selected.userName ?? "System"} ({selected.userEmail ?? "—"})</div>
            <div><strong>Timestamp:</strong> {new Date(selected.createdAt).toLocaleString()}</div>
            {selected.newValue && (
              <pre className="json-preview">{JSON.stringify(JSON.parse(selected.newValue), null, 2)}</pre>
            )}
          </div>
        )}
      </Modal>
    </div>
  );
}
