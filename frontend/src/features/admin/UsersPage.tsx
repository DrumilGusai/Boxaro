import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type {
  InviteResponse,
  InviteUserRequest,
  Page,
  Role,
  UserSummaryDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { type Column, DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";

const INVITABLE_ROLES: Role[] = [
  "ADMIN",
  "WAREHOUSE_MANAGER",
  "WAREHOUSE_STAFF",
  "PURCHASE_OFFICER",
  "SALES_OFFICER",
  "ACCOUNTANT",
  "VIEWER",
];

const inviteSchema = z.object({
  fullName: z.string().min(2, "Full name is required").max(200),
  email: z.string().email("Enter a valid work email").max(255),
  role: z.enum([
    "OWNER",
    "ADMIN",
    "WAREHOUSE_MANAGER",
    "WAREHOUSE_STAFF",
    "PURCHASE_OFFICER",
    "SALES_OFFICER",
    "ACCOUNTANT",
    "VIEWER",
  ]),
});

type InviteForm = z.infer<typeof inviteSchema>;

export function UsersPage() {
  const { user: currentUser } = useAuth();
  const qc = useQueryClient();
  const [page, setPage] = useState(0);
  const [modalOpen, setModalOpen] = useState(false);
  const [inviteResult, setInviteResult] = useState<InviteResponse | null>(null);
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const roleChoices: Role[] =
    currentUser?.role === "OWNER" ? ["OWNER", ...INVITABLE_ROLES] : INVITABLE_ROLES;

  const { data, isLoading } = useQuery({
    queryKey: ["users", page],
    queryFn: async () => {
      const res = await api.get<Page<UserSummaryDto>>("/users", { params: { page, size: 20 } });
      return res.data;
    },
  });

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<InviteForm>({
    resolver: zodResolver(inviteSchema),
    defaultValues: { role: "WAREHOUSE_MANAGER" },
  });

  const inviteMutation = useMutation({
    mutationFn: async (payload: InviteUserRequest) => {
      const res = await api.post<InviteResponse>("/users/invite", payload);
      return res.data;
    },
    onSuccess: (res) => {
      setError(null);
      setInviteResult(res);
      setCopied(false);
      qc.invalidateQueries({ queryKey: ["users"] });
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const disableMutation = useMutation({
    mutationFn: async (userId: string) => {
      const res = await api.post<UserSummaryDto>(`/users/${userId}/disable`);
      return res.data;
    },
    onSuccess: () => {
      setError(null);
      qc.invalidateQueries({ queryKey: ["users"] });
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const openInviteModal = () => {
    setError(null);
    setInviteResult(null);
    setCopied(false);
    reset({ fullName: "", email: "", role: "WAREHOUSE_MANAGER" });
    setModalOpen(true);
  };

  const onSubmitInvite = async (values: InviteForm) => {
    await inviteMutation.mutateAsync(values);
  };

  const inviteLink = inviteResult
    ? `${window.location.origin}/accept-invite?token=${encodeURIComponent(inviteResult.inviteToken)}`
    : "";

  const copyLink = async () => {
    if (!inviteLink) return;
    await navigator.clipboard.writeText(inviteLink);
    setCopied(true);
  };

  const columns: Column<UserSummaryDto>[] = [
    {
      header: "User",
      render: (u) => (
        <div>
          <strong>{u.fullName}</strong>
          <div className="muted">{u.email}</div>
        </div>
      ),
    },
    {
      header: "Role",
      render: (u) => u.role.replace(/_/g, " "),
    },
    {
      header: "Status",
      render: (u) => (
        <span
          className={`badge ${
            u.status === "ACTIVE"
              ? "badge-success"
              : u.status === "INVITED"
              ? "badge-warn"
              : "badge-muted"
          }`}
        >
          {u.status}
        </span>
      ),
    },
    {
      header: "Last Login",
      render: (u) => (u.lastLoginAt ? new Date(u.lastLoginAt).toLocaleString() : "Never"),
    },
    {
      header: "Actions",
      align: "right",
      render: (u) =>
        u.id === currentUser?.id ? (
          <span className="muted">You</span>
        ) : u.status !== "DISABLED" ? (
          <button
            type="button"
            className="btn-secondary"
            disabled={disableMutation.isPending}
            onClick={() => disableMutation.mutate(u.id)}
          >
            Disable
          </button>
        ) : (
          <span className="muted">Disabled</span>
        ),
    },
  ];

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h1>Team &amp; Users</h1>
          <p className="muted">Invite teammates with role-based permissions inside your company.</p>
        </div>
        <button type="button" className="btn-primary" onClick={openInviteModal}>
          Invite User
        </button>
      </div>

      {error && !modalOpen && <div className="alert-error">{error}</div>}

      <DataTable
        columns={columns}
        rows={data?.content ?? []}
        rowKey={(u) => u.id}
        loading={isLoading}
        emptyMessage="No users found."
      />

      {data && (
        <Pagination
          page={data.number}
          totalPages={data.totalPages}
          totalElements={data.totalElements}
          onPageChange={setPage}
        />
      )}

      <Modal open={modalOpen} title="Invite Teammate" onClose={() => setModalOpen(false)}>
        {error && <div className="alert-error">{error}</div>}
        {inviteResult ? (
          <div className="form-stack">
            <p>
              Invite created for <strong>{inviteResult.email}</strong> ({inviteResult.role.replace(/_/g, " ")}).
              An email has also been queued to MailCatcher.
            </p>
            <label className="field">
              <span>Activation Link (open in a private/incognito window to test)</span>
              <input type="text" readOnly value={inviteLink} />
            </label>
            <div className="table-actions">
              <button type="button" className="btn-primary" onClick={copyLink}>
                {copied ? "Copied!" : "Copy Link"}
              </button>
              <button type="button" className="btn-secondary" onClick={() => setModalOpen(false)}>
                Done
              </button>
            </div>
          </div>
        ) : (
          <form onSubmit={handleSubmit(onSubmitInvite)} className="form-stack">
            <label className="field">
              <span>Full Name</span>
              <input type="text" {...register("fullName")} />
              {errors.fullName && <small className="field-error">{errors.fullName.message}</small>}
            </label>
            <label className="field">
              <span>Email</span>
              <input type="email" {...register("email")} />
              {errors.email && <small className="field-error">{errors.email.message}</small>}
            </label>
            <label className="field">
              <span>Role</span>
              <select {...register("role")}>
                {roleChoices.map((r) => (
                  <option key={r} value={r}>
                    {r.replace(/_/g, " ")}
                  </option>
                ))}
              </select>
            </label>
            <div className="table-actions">
              <button type="submit" className="btn-primary" disabled={isSubmitting}>
                {isSubmitting ? "Sending invite..." : "Send Invite"}
              </button>
              <button type="button" className="btn-secondary" onClick={() => setModalOpen(false)}>
                Cancel
              </button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}
