import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type { WarehouseDto, WarehouseRequest } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable } from "../../components/DataTable";
import { Modal, StatusBadge } from "../../components/UiPrimitives";

const schema = z.object({
  code: z.string().trim().min(1, "Code is required").max(40),
  name: z.string().trim().min(1, "Name is required").max(150),
  address: z.string().max(1000).optional(),
  isActive: z.boolean().default(true),
});

type FormValues = z.infer<typeof schema>;

export function WarehousesPage() {
  const { hasRole } = useAuth();
  const canWrite = hasRole("OWNER", "ADMIN", "WAREHOUSE_MANAGER");
  const qc = useQueryClient();

  const [includeInactive, setIncludeInactive] = useState(false);
  const [editing, setEditing] = useState<WarehouseDto | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const { data: warehouses = [], isLoading } = useQuery({
    queryKey: ["warehouses", includeInactive],
    queryFn: () =>
      api.get<WarehouseDto[]>("/warehouses", { params: { includeInactive } }).then((r) => r.data),
  });

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  const saveMutation = useMutation({
    mutationFn: (payload: WarehouseRequest) =>
      editing
        ? api.put<WarehouseDto>(`/warehouses/${editing.id}`, payload).then((r) => r.data)
        : api.post<WarehouseDto>("/warehouses", payload).then((r) => r.data),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["warehouses"] });
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const deactivateMutation = useMutation({
    mutationFn: (id: string) => api.delete(`/warehouses/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["warehouses"] }),
  });

  const openCreate = () => {
    setEditing(null);
    setError(null);
    reset({ code: "", name: "", address: "", isActive: true });
    setModalOpen(true);
  };

  const openEdit = (w: WarehouseDto) => {
    setEditing(w);
    setError(null);
    reset({ code: w.code, name: w.name, address: w.address ?? "", isActive: w.isActive });
    setModalOpen(true);
  };

  const onSubmit = (values: FormValues) => {
    setError(null);
    saveMutation.mutate({
      code: values.code,
      name: values.name,
      address: values.address?.trim() || null,
      isActive: values.isActive,
    });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Warehouses</h1>
          <p className="muted">Physical stock locations for receipts, shipments, and transfers</p>
        </div>
        {canWrite && (
          <button type="button" className="btn-primary" onClick={openCreate}>
            New Warehouse
          </button>
        )}
      </header>

      <div className="toolbar">
        <label className="checkbox-inline">
          <input
            type="checkbox"
            checked={includeInactive}
            onChange={(e) => setIncludeInactive(e.target.checked)}
          />
          <span>Show inactive</span>
        </label>
      </div>

      <DataTable
        loading={isLoading}
        rows={warehouses}
        rowKey={(w) => w.id}
        columns={[
          { header: "Code", render: (w) => <code>{w.code}</code> },
          { header: "Name", render: (w) => <strong>{w.name}</strong> },
          { header: "Address", render: (w) => w.address ?? "—" },
          { header: "Status", render: (w) => <StatusBadge active={w.isActive} /> },
          ...(canWrite
            ? [
                {
                  header: "Actions",
                  align: "right" as const,
                  render: (w: WarehouseDto) => (
                    <div className="row-actions">
                      <button type="button" className="btn-link" onClick={() => openEdit(w)}>
                        Edit
                      </button>
                      {w.isActive && (
                        <button
                          type="button"
                          className="btn-link-danger"
                          onClick={() => deactivateMutation.mutate(w.id)}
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

      <Modal
        open={modalOpen}
        title={editing ? "Edit Warehouse" : "New Warehouse"}
        onClose={() => setModalOpen(false)}
      >
        {error && <div className="alert-error">{error}</div>}
        <form onSubmit={handleSubmit(onSubmit)} className="form-stack">
          <label className="field">
            <span>Code</span>
            <input type="text" placeholder="WH-MAIN" {...register("code")} />
            {errors.code && <small className="field-error">{errors.code.message}</small>}
          </label>
          <label className="field">
            <span>Name</span>
            <input type="text" {...register("name")} />
            {errors.name && <small className="field-error">{errors.name.message}</small>}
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
