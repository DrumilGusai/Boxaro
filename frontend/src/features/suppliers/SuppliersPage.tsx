import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type { Page, SupplierDto, SupplierRequest } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal, StatusBadge } from "../../components/UiPrimitives";

const schema = z.object({
  code: z.string().trim().min(1, "Code is required").max(40),
  name: z.string().trim().min(1, "Name is required").max(200),
  contactName: z.string().max(150).optional(),
  email: z.string().email("Invalid email").or(z.literal("")).optional(),
  phone: z.string().max(30).optional(),
  address: z.string().max(1000).optional(),
  paymentTermsDays: z.coerce.number().int().min(0).max(365),
  isActive: z.boolean().default(true),
});

type FormValues = z.infer<typeof schema>;

export function SuppliersPage() {
  const { hasRole } = useAuth();
  const canWrite = hasRole("OWNER", "ADMIN", "PURCHASE_OFFICER");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [qInput, setQInput] = useState("");
  const [debouncedQ, setDebouncedQ] = useState("");
  const [includeInactive, setIncludeInactive] = useState(false);

  const [editing, setEditing] = useState<SupplierDto | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const t = setTimeout(() => {
      setDebouncedQ(qInput.trim());
      setPage(0);
    }, 250);
    return () => clearTimeout(t);
  }, [qInput]);

  const { data, isLoading } = useQuery({
    queryKey: ["suppliers", page, debouncedQ, includeInactive],
    queryFn: () =>
      api
        .get<Page<SupplierDto>>("/suppliers", {
          params: { q: debouncedQ || undefined, includeInactive, page, size: 20 },
        })
        .then((r) => r.data),
  });

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  const saveMutation = useMutation({
    mutationFn: (payload: SupplierRequest) =>
      editing
        ? api.put<SupplierDto>(`/suppliers/${editing.id}`, payload).then((r) => r.data)
        : api.post<SupplierDto>("/suppliers", payload).then((r) => r.data),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["suppliers"] });
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const deactivateMutation = useMutation({
    mutationFn: (id: string) => api.delete(`/suppliers/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["suppliers"] }),
  });

  const openCreate = () => {
    setEditing(null);
    setError(null);
    reset({
      code: "",
      name: "",
      contactName: "",
      email: "",
      phone: "",
      address: "",
      paymentTermsDays: 30,
      isActive: true,
    });
    setModalOpen(true);
  };

  const openEdit = (s: SupplierDto) => {
    setEditing(s);
    setError(null);
    reset({
      code: s.code,
      name: s.name,
      contactName: s.contactName ?? "",
      email: s.email ?? "",
      phone: s.phone ?? "",
      address: s.address ?? "",
      paymentTermsDays: s.paymentTermsDays,
      isActive: s.isActive,
    });
    setModalOpen(true);
  };

  const onSubmit = (values: FormValues) => {
    setError(null);
    saveMutation.mutate({
      code: values.code,
      name: values.name,
      contactName: values.contactName?.trim() || null,
      email: values.email?.trim() || null,
      phone: values.phone?.trim() || null,
      address: values.address?.trim() || null,
      paymentTermsDays: values.paymentTermsDays,
      isActive: values.isActive,
    });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Suppliers</h1>
          <p className="muted">Vendors for purchase orders and bills</p>
        </div>
        {canWrite && (
          <button type="button" className="btn-primary" onClick={openCreate}>
            New Supplier
          </button>
        )}
      </header>

      <div className="toolbar">
        <input
          type="search"
          className="search-input"
          placeholder="Search supplier code or name..."
          value={qInput}
          onChange={(e) => setQInput(e.target.value)}
        />
        <label className="checkbox-inline">
          <input
            type="checkbox"
            checked={includeInactive}
            onChange={(e) => {
              setIncludeInactive(e.target.checked);
              setPage(0);
            }}
          />
          <span>Show inactive</span>
        </label>
      </div>

      <DataTable
        loading={isLoading}
        rows={data?.content ?? []}
        rowKey={(s) => s.id}
        columns={[
          { header: "Code", render: (s) => <code>{s.code}</code> },
          { header: "Name", render: (s) => <strong>{s.name}</strong> },
          { header: "Contact", render: (s) => s.contactName ?? "—" },
          { header: "Email", render: (s) => s.email ?? "—" },
          { header: "Phone", render: (s) => s.phone ?? "—" },
          { header: "Terms", align: "right", render: (s) => `${s.paymentTermsDays}d` },
          { header: "Status", render: (s) => <StatusBadge active={s.isActive} /> },
          ...(canWrite
            ? [
                {
                  header: "Actions",
                  align: "right" as const,
                  render: (s: SupplierDto) => (
                    <div className="row-actions">
                      <button type="button" className="btn-link" onClick={() => openEdit(s)}>
                        Edit
                      </button>
                      {s.isActive && (
                        <button
                          type="button"
                          className="btn-link-danger"
                          onClick={() => deactivateMutation.mutate(s.id)}
                        >
                          Deactivate
                        </button>
                      )}
                    </div>
                  ),
                },
              ]
            : []),
        ]}
      />

      <Pagination
        page={data?.number ?? 0}
        totalPages={data?.totalPages ?? 0}
        totalElements={data?.totalElements ?? 0}
        onPageChange={setPage}
      />

      <Modal
        open={modalOpen}
        title={editing ? "Edit Supplier" : "New Supplier"}
        onClose={() => setModalOpen(false)}
      >
        {error && <div className="alert-error">{error}</div>}
        <form onSubmit={handleSubmit(onSubmit)} className="form-stack">
          <div className="form-row">
            <label className="field">
              <span>Code</span>
              <input type="text" {...register("code")} />
              {errors.code && <small className="field-error">{errors.code.message}</small>}
            </label>
            <label className="field">
              <span>Payment Terms (days)</span>
              <input type="number" min="0" max="365" {...register("paymentTermsDays")} />
            </label>
          </div>
          <label className="field">
            <span>Name</span>
            <input type="text" {...register("name")} />
            {errors.name && <small className="field-error">{errors.name.message}</small>}
          </label>
          <div className="form-row">
            <label className="field">
              <span>Contact Name</span>
              <input type="text" {...register("contactName")} />
            </label>
            <label className="field">
              <span>Phone</span>
              <input type="text" {...register("phone")} />
            </label>
          </div>
          <label className="field">
            <span>Email</span>
            <input type="email" {...register("email")} />
            {errors.email && <small className="field-error">{errors.email.message}</small>}
          </label>
          <label className="field">
            <span>Address</span>
            <textarea rows={2} {...register("address")} />
          </label>
          <label className="checkbox-inline">
            <input type="checkbox" {...register("isActive")} />
            <span>Active</span>
          </label>
          <div className="modal-actions">
            <button type="button" className="btn-secondary" onClick={() => setModalOpen(false)}>
              Cancel
            </button>
            <button type="submit" className="btn-primary" disabled={saveMutation.isPending}>
              {saveMutation.isPending ? "Saving..." : "Save"}
            </button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
