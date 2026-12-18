import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type { TaxRateDto, TaxRateRequest } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable } from "../../components/DataTable";
import { Modal, StatusBadge } from "../../components/UiPrimitives";

const schema = z.object({
  name: z.string().trim().min(1, "Name is required").max(100),
  ratePercent: z.coerce.number().min(0, "Rate must be >= 0").max(100, "Rate must be <= 100"),
  isActive: z.boolean().default(true),
});

type FormValues = z.infer<typeof schema>;

export function TaxRatesPage() {
  const { hasRole } = useAuth();
  const canWrite = hasRole("OWNER", "ADMIN", "ACCOUNTANT");
  const qc = useQueryClient();
  const [includeInactive, setIncludeInactive] = useState(false);
  const [editing, setEditing] = useState<TaxRateDto | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const { data: taxRates = [], isLoading } = useQuery({
    queryKey: ["taxRates", includeInactive],
    queryFn: () =>
      api.get<TaxRateDto[]>("/tax-rates", { params: { includeInactive } }).then((r) => r.data),
  });

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  const saveMutation = useMutation({
    mutationFn: (payload: TaxRateRequest) =>
      editing
        ? api.put<TaxRateDto>(`/tax-rates/${editing.id}`, payload).then((r) => r.data)
        : api.post<TaxRateDto>("/tax-rates", payload).then((r) => r.data),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["taxRates"] });
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const deactivateMutation = useMutation({
    mutationFn: (id: string) => api.delete(`/tax-rates/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["taxRates"] }),
  });

  const openCreate = () => {
    setEditing(null);
    setError(null);
    reset({ name: "", ratePercent: 18, isActive: true });
    setModalOpen(true);
  };

  const openEdit = (tr: TaxRateDto) => {
    setEditing(tr);
    setError(null);
    reset({ name: tr.name, ratePercent: tr.ratePercent, isActive: tr.isActive });
    setModalOpen(true);
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Tax Rates</h1>
          <p className="muted">Simple per-product tax rates applied to order and invoice lines</p>
        </div>
        {canWrite && (
          <button type="button" className="btn-primary" onClick={openCreate}>
            New Tax Rate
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
        rows={taxRates}
        rowKey={(t) => t.id}
        columns={[
          { header: "Name", render: (t) => <strong>{t.name}</strong> },
          { header: "Rate", align: "right", render: (t) => `${Number(t.ratePercent).toFixed(2)}%` },
          { header: "Status", render: (t) => <StatusBadge active={t.isActive} /> },
          ...(canWrite
            ? [
                {
                  header: "Actions",
                  align: "right" as const,
                  render: (t: TaxRateDto) => (
                    <div className="row-actions">
                      <button type="button" className="btn-link" onClick={() => openEdit(t)}>
                        Edit
                      </button>
                      {t.isActive && (
                        <button
                          type="button"
                          className="btn-link-danger"
                          onClick={() => deactivateMutation.mutate(t.id)}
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
        title={editing ? "Edit Tax Rate" : "New Tax Rate"}
        onClose={() => setModalOpen(false)}
      >
        {error && <div className="alert-error">{error}</div>}
        <form onSubmit={handleSubmit((v) => saveMutation.mutate(v))} className="form-stack">
          <label className="field">
            <span>Name</span>
            <input type="text" placeholder="e.g. GST 18%" {...register("name")} />
            {errors.name && <small className="field-error">{errors.name.message}</small>}
          </label>
          <label className="field">
            <span>Rate (%)</span>
            <input type="number" step="0.01" min="0" {...register("ratePercent")} />
            {errors.ratePercent && <small className="field-error">{errors.ratePercent.message}</small>}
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
