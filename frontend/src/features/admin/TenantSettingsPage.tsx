import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type { TenantSettingsDto, UpdateTenantSettingsRequest } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";

const settingsSchema = z.object({
  name: z.string().min(2, "Company name is required").max(200),
  currencyCode: z.string().regex(/^[A-Za-z]{3}$/, "Use a 3-letter currency code (e.g. INR, USD)"),
  allowNegativeStock: z.boolean(),
  invoiceDueDays: z.coerce.number().int().min(0).max(365),
  address: z.string().max(1000).optional(),
  taxRegistrationNo: z.string().max(50).optional(),
  lowStockEmailEnabled: z.boolean(),
});

type SettingsForm = z.infer<typeof settingsSchema>;

export function TenantSettingsPage() {
  const { hasRole } = useAuth();
  const isOwner = hasRole("OWNER");
  const qc = useQueryClient();
  const [savedMsg, setSavedMsg] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const { data, isLoading } = useQuery({
    queryKey: ["tenant-settings"],
    queryFn: async () => (await api.get<TenantSettingsDto>("/tenant/settings")).data,
  });

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<SettingsForm>({ resolver: zodResolver(settingsSchema) });

  useEffect(() => {
    if (data) {
      reset({
        name: data.name,
        currencyCode: data.currencyCode,
        allowNegativeStock: data.allowNegativeStock,
        invoiceDueDays: data.invoiceDueDays,
        address: data.address ?? "",
        taxRegistrationNo: data.taxRegistrationNo ?? "",
        lowStockEmailEnabled: data.lowStockEmailEnabled,
      });
    }
  }, [data, reset]);

  const saveMutation = useMutation({
    mutationFn: async (payload: UpdateTenantSettingsRequest) => {
      const res = await api.put<TenantSettingsDto>("/tenant/settings", payload);
      return res.data;
    },
    onSuccess: (updated) => {
      setError(null);
      setSavedMsg("Settings saved.");
      qc.setQueryData(["tenant-settings"], updated);
      qc.invalidateQueries({ queryKey: ["dashboard"] });
    },
    onError: (err) => {
      setSavedMsg(null);
      setError(extractErrorMessage(err));
    },
  });

  const onSubmit = async (values: SettingsForm) => {
    await saveMutation.mutateAsync({
      ...values,
      currencyCode: values.currencyCode.toUpperCase(),
      address: values.address || null,
      taxRegistrationNo: values.taxRegistrationNo || null,
    });
  };

  if (isLoading || !data) {
    return <div className="page-loading">Loading company settings...</div>;
  }

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h1>Company Settings</h1>
          <p className="muted">
            Slug: <code>{data.slug}</code> · Status: <strong>{data.status}</strong>
            {!isOwner && " (read-only: only Owner can update settings)"}
          </p>
        </div>
      </div>

      {savedMsg && <div className="badge-success" style={{ padding: "10px 14px", borderRadius: 8 }}>{savedMsg}</div>}
      {error && <div className="alert-error">{error}</div>}

      <div className="card" style={{ maxWidth: 640 }}>
        <form onSubmit={handleSubmit(onSubmit)} className="form-stack">
          <div className="form-row">
            <label className="field">
              <span>Company Name</span>
              <input type="text" disabled={!isOwner} {...register("name")} />
              {errors.name && <small className="field-error">{errors.name.message}</small>}
            </label>
            <label className="field">
              <span>Currency Code</span>
              <input type="text" maxLength={3} disabled={!isOwner} {...register("currencyCode")} />
              {errors.currencyCode && <small className="field-error">{errors.currencyCode.message}</small>}
            </label>
          </div>

          <div className="form-row">
            <label className="field">
              <span>Default Invoice Due Days</span>
              <input type="number" disabled={!isOwner} {...register("invoiceDueDays")} />
              {errors.invoiceDueDays && <small className="field-error">{errors.invoiceDueDays.message}</small>}
            </label>
            <label className="field">
              <span>Tax Registration No (GSTIN / VAT)</span>
              <input type="text" disabled={!isOwner} {...register("taxRegistrationNo")} />
            </label>
          </div>

          <label className="field">
            <span>Business Address</span>
            <textarea rows={3} disabled={!isOwner} {...register("address")} />
          </label>

          <label className="checkbox-inline">
            <input type="checkbox" disabled={!isOwner} {...register("allowNegativeStock")} />
            <span>Allow negative stock on sales shipments and transfers</span>
          </label>

          <label className="checkbox-inline">
            <input type="checkbox" disabled={!isOwner} {...register("lowStockEmailEnabled")} />
            <span>Send email notifications on low-stock alerts</span>
          </label>

          {isOwner && (
            <div className="modal-actions">
              <button type="submit" className="btn-primary" disabled={isSubmitting}>
                {isSubmitting ? "Saving..." : "Save Settings"}
              </button>
            </div>
          )}
        </form>
      </div>
    </div>
  );
}
