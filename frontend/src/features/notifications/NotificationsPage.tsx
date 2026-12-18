import { useState } from "react";
import { Link } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractErrorMessage } from "../../api/client";
import type { NotificationInboxDto } from "../../api/types";

export function NotificationsPage() {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["notifications"],
    queryFn: async () => {
      const res = await api.get<NotificationInboxDto>("/notifications", { params: { limit: 50 } });
      return res.data;
    },
  });

  const markReadMutation = useMutation({
    mutationFn: async (id: string) => {
      await api.post(`/notifications/${id}/read`);
    },
    onSuccess: () => {
      setError(null);
      qc.invalidateQueries({ queryKey: ["notifications"] });
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const markAllMutation = useMutation({
    mutationFn: async () => {
      await api.post("/notifications/read-all");
    },
    onSuccess: () => {
      setError(null);
      qc.invalidateQueries({ queryKey: ["notifications"] });
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const unreadCount = data?.unreadCount ?? 0;
  const items = data?.items ?? [];

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h1>Notifications</h1>
          <p className="muted">
            {unreadCount} unread notification{unreadCount === 1 ? "" : "s"}
          </p>
        </div>
        <button
          type="button"
          className="btn-secondary"
          disabled={unreadCount === 0 || markAllMutation.isPending}
          onClick={() => markAllMutation.mutate()}
        >
          {markAllMutation.isPending ? "Marking..." : "Mark all read"}
        </button>
      </div>

      {error && <div className="alert-error">{error}</div>}

      {isLoading ? (
        <div className="card">Loading notifications...</div>
      ) : items.length === 0 ? (
        <div className="card muted">No notifications yet.</div>
      ) : (
        <div className="form-stack">
          {items.map((item) => (
            <div
              key={item.id}
              className="card"
              style={{
                borderLeft: item.read ? undefined : "4px solid var(--primary, #2563eb)",
                display: "flex",
                justifyContent: "space-between",
                alignItems: "flex-start",
                gap: 16,
              }}
            >
              <div>
                <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 4 }}>
                  <span className={`badge ${item.read ? "badge-muted" : "badge-warn"}`}>
                    {item.type}
                  </span>
                  <strong>{item.title}</strong>
                  <span className="muted" style={{ fontSize: 12 }}>
                    {new Date(item.createdAt).toLocaleString()}
                  </span>
                </div>
                <p style={{ margin: "4px 0 0" }}>{item.body}</p>
              </div>
              <div className="table-actions">
                {item.link && (
                  <Link to={item.link} className="btn-secondary">
                    Open
                  </Link>
                )}
                {!item.read && (
                  <button
                    type="button"
                    className="btn-primary"
                    disabled={markReadMutation.isPending}
                    onClick={() => markReadMutation.mutate(item.id)}
                  >
                    Mark read
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
