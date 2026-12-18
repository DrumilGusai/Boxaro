import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type { CustomerDto, CustomerRequest, Page } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal, StatusBadge } from "../../components/UiPrimitives";

const schema = z.object({
  code: z.string().trim().min(1, "Code is required").max(40),
  name: z.string().trim().min(1, "Name is required").max(200),
  contactName: z.string().max(150).optional(),
  email: z.string().email("Invalid email").or(z.literal("")).optional(),
  phone: z.string().max(30).optional(),
  billingAddress: z.string().max(1000).optional(),
  shippingAddress: z.string().max(1000).optional(),
  paymentTermsDays: z.coerce.number().int().min(0).max(365),
  isActive: z.boolean().default(true),
});

type FormValues = z.infer<typeof schema>;

export function CustomersPage() {
  const { hasRole } = useAuth();
  const canWrite = hasRole("OWNER", "ADMIN", "SALES_OFFICER");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [qInput, setQInput] = useState("");
  const [debouncedQ, setDebouncedQ] = useState("");
  const [includeInactive, setIncludeInactive] = useState(false);

  const [editing, setEditing] = useState<CustomerDto | null>(null);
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
    queryKey: ["customers", page, debouncedQ, includeInactive],
    queryFn: () =>
      api
        .get<Page<CustomerDto>>("/customers", {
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
    mutationFn: (payload: CustomerRequest) =>
      editing
        ? api.put<CustomerDto>(`/customers/${editing.id}`, payload).then((r) => r.data)
        : api.post<CustomerDto>("/customers", payload).then((r) => r.data),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["customers"] });
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const deactivateMutation = useMutation({
    mutationFn: (id: string) => api.delete(`/customers/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["customers"] }),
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
      billingAddress: "",
      shippingAddress: "",
      paymentTermsDays: 0,
      isActive: true,
    });
    setModalOpen(true);
  };

  const openEdit = (c: CustomerDto) => {
    setEditing(c);
    setError(null);
    reset({
      code: c.code,
      name: c.name,
      contactName: c.contactName ?? "",
      email: c.email ?? "",
      phone: c.phone ?? "",
      billingAddress: c.billingAddress ?? "",
      shippingAddress: c.shippingAddress ?? "",
      paymentTermsDays: c.paymentTermsDays,
      isActive: c.isActive,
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
      billingAddress: values.billingAddress?.trim() || null,
      shippingAddress: values.shippingAddress?.trim() || null,
      paymentTermsDays: values.paymentTermsDays,
      isActive: values.isActive,
    });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Customers</h1>
          <p className="muted">Buyers for sales orders, invoices, and credit notes</p>
        </div>
        {canWrite && (
          <button type="button" className="btn-primary" onClick={openCreate}>
            New Customer
          </button>
        )}
      </header>

      <div className="toolbar">
        <input
          type="search"
          className="search-input"
          placeholder="Search customer code or name..."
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
        rowKey={(c) => c.id}
        columns={[
          { header: "Code", render: (c) => <code>{c.code}</code> },
          { header: "Name", render: (c) => <strong>{c.name}</strong> },
          { header: "Contact", render: (c) => c.contactName ?? "—" },
          { header: "Email", render: (c) => c.email ?? "—" },
          { header: "Phone", render: (c) => c.phone ?? "—" },
          { header: "Terms", align: "right", render: (c) => `${c.paymentTermsDays}d` },
          { header: "Status", render: (c) => <StatusBadge active={c.isActive} /> },
          ...(canWrite
            ? [
                {
                  header: "Actions",
                  align: "right" as const,
                  render: (c: CustomerDto) => (
                    <div className="row-actions">
                      <button type="button" className="btn-link" onClick={() => openEdit(c)}>
                        Edit
                      </button>
                      {c.isActive && (
                        <button
                          type="button"
                          className="btn-link-danger"
                          onClick={() => deactivateMutation.mutate(c.id)}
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
        title={editing ? "Edit Customer" : "New Customer"}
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
            <span>Billing Address</span>
            <textarea rows={2} {...register("billingAddress")} />
          </label>
          <label className="field">
            <span>Shipping Address</span>
            <textarea rows={2} {...register("shippingAddress")} />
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
