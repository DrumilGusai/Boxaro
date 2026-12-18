import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type {
  CategoryDto,
  Page,
  ProductDto,
  ProductRequest,
  ProductSummaryDto,
  TaxRateDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal, StatusBadge } from "../../components/UiPrimitives";

const schema = z.object({
  sku: z.string().trim().min(1, "SKU is required").max(80),
  barcode: z.string().max(80).optional(),
  name: z.string().trim().min(1, "Name is required").max(200),
  description: z.string().max(2000).optional(),
  categoryId: z.string().optional(),
  unit: z.string().trim().min(1, "Unit is required").max(20),
  taxRateId: z.string().optional(),
  purchasePrice: z.coerce.number().min(0, "Must be >= 0"),
  sellingPrice: z.coerce.number().min(0, "Must be >= 0"),
  isActive: z.boolean().default(true),
});

type FormValues = z.infer<typeof schema>;

export function ProductsPage() {
  const { hasRole } = useAuth();
  const canWrite = hasRole("OWNER", "ADMIN");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [qInput, setQInput] = useState("");
  const [debouncedQ, setDebouncedQ] = useState("");
  const [categoryId, setCategoryId] = useState("");
  const [includeInactive, setIncludeInactive] = useState(false);

  const [editingId, setEditingId] = useState<string | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const t = setTimeout(() => {
      setDebouncedQ(qInput.trim());
      setPage(0);
    }, 250);
    return () => clearTimeout(t);
  }, [qInput]);

  const { data: categories = [] } = useQuery({
    queryKey: ["categories"],
    queryFn: () => api.get<CategoryDto[]>("/categories").then((r) => r.data),
  });

  const { data: taxRates = [] } = useQuery({
    queryKey: ["taxRates", false],
    queryFn: () => api.get<TaxRateDto[]>("/tax-rates").then((r) => r.data),
  });

  const { data, isLoading } = useQuery({
    queryKey: ["products", page, debouncedQ, categoryId, includeInactive],
    queryFn: () =>
      api
        .get<Page<ProductSummaryDto>>("/products/search", {
          params: {
            q: debouncedQ || undefined,
            categoryId: categoryId || undefined,
            includeInactive,
            page,
            size: 20,
          },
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
    mutationFn: (payload: ProductRequest) =>
      editingId
        ? api.put<ProductDto>(`/products/${editingId}`, payload).then((r) => r.data)
        : api.post<ProductDto>("/products", payload).then((r) => r.data),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["products"] });
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const deactivateMutation = useMutation({
    mutationFn: (id: string) => api.delete(`/products/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["products"] }),
  });

  const openCreate = () => {
    setEditingId(null);
    setError(null);
    reset({
      sku: "",
      barcode: "",
      name: "",
      description: "",
      categoryId: "",
      unit: "PCS",
      taxRateId: "",
      purchasePrice: 0,
      sellingPrice: 0,
      isActive: true,
    });
    setModalOpen(true);
  };

  const openEdit = async (id: string) => {
    setError(null);
    const { data: prod } = await api.get<ProductDto>(`/products/${id}`);
    setEditingId(id);
    reset({
      sku: prod.sku,
      barcode: prod.barcode ?? "",
      name: prod.name,
      description: prod.description ?? "",
      categoryId: prod.categoryId ?? "",
      unit: prod.unit,
      taxRateId: prod.taxRateId ?? "",
      purchasePrice: prod.purchasePrice,
      sellingPrice: prod.sellingPrice,
      isActive: prod.isActive,
    });
    setModalOpen(true);
  };

  const onSubmit = (values: FormValues) => {
    setError(null);
    saveMutation.mutate({
      sku: values.sku,
      barcode: values.barcode?.trim() || null,
      name: values.name,
      description: values.description?.trim() || null,
      categoryId: values.categoryId || null,
      unit: values.unit.toUpperCase(),
      taxRateId: values.taxRateId || null,
      purchasePrice: values.purchasePrice,
      sellingPrice: values.sellingPrice,
      isActive: values.isActive,
    });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Products</h1>
          <p className="muted">Catalog items with fuzzy trigram search by name, SKU, or barcode</p>
        </div>
        {canWrite && (
          <button type="button" className="btn-primary" onClick={openCreate}>
            New Product
          </button>
        )}
      </header>

      <div className="toolbar">
        <input
          type="search"
          className="search-input"
          placeholder="Search name, SKU, or barcode..."
          value={qInput}
          onChange={(e) => setQInput(e.target.value)}
        />
        <select
          value={categoryId}
          onChange={(e) => {
            setCategoryId(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All categories</option>
          {categories.map((c) => (
            <option key={c.id} value={c.id}>
              {c.name}
            </option>
          ))}
        </select>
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
        rowKey={(p) => p.id}
        columns={[
          { header: "SKU", render: (p) => <code>{p.sku}</code> },
          { header: "Name", render: (p) => <strong>{p.name}</strong> },
          { header: "Category", render: (p) => p.categoryName ?? "—" },
          { header: "Unit", render: (p) => p.unit },
          {
            header: "Purchase",
            align: "right",
            render: (p) => Number(p.purchasePrice).toFixed(2),
          },
          {
            header: "Selling",
            align: "right",
            render: (p) => Number(p.sellingPrice).toFixed(2),
          },
          { header: "Status", render: (p) => <StatusBadge active={p.isActive} /> },
          ...(canWrite
            ? [
                {
                  header: "Actions",
                  align: "right" as const,
                  render: (p: ProductSummaryDto) => (
                    <div className="row-actions">
                      <button type="button" className="btn-link" onClick={() => openEdit(p.id)}>
                        Edit
                      </button>
                      {p.isActive && (
                        <button
                          type="button"
                          className="btn-link-danger"
                          onClick={() => deactivateMutation.mutate(p.id)}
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
        title={editingId ? "Edit Product" : "New Product"}
        onClose={() => setModalOpen(false)}
      >
        {error && <div className="alert-error">{error}</div>}
        <form onSubmit={handleSubmit(onSubmit)} className="form-stack">
          <div className="form-row">
            <label className="field">
              <span>SKU</span>
              <input type="text" {...register("sku")} />
              {errors.sku && <small className="field-error">{errors.sku.message}</small>}
            </label>
            <label className="field">
              <span>Barcode</span>
              <input type="text" {...register("barcode")} />
            </label>
          </div>
          <label className="field">
            <span>Name</span>
            <input type="text" {...register("name")} />
            {errors.name && <small className="field-error">{errors.name.message}</small>}
          </label>
          <label className="field">
            <span>Description</span>
            <textarea rows={2} {...register("description")} />
          </label>
          <div className="form-row">
            <label className="field">
              <span>Category</span>
              <select {...register("categoryId")}>
                <option value="">Uncategorized</option>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>Unit</span>
              <input type="text" placeholder="PCS" {...register("unit")} />
              {errors.unit && <small className="field-error">{errors.unit.message}</small>}
            </label>
          </div>
          <div className="form-row">
            <label className="field">
              <span>Tax Rate</span>
              <select {...register("taxRateId")}>
                <option value="">None</option>
                {taxRates.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.name} ({Number(t.ratePercent).toFixed(2)}%)
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>Purchase Price</span>
              <input type="number" step="0.01" min="0" {...register("purchasePrice")} />
            </label>
            <label className="field">
              <span>Selling Price</span>
              <input type="number" step="0.01" min="0" {...register("sellingPrice")} />
            </label>
          </div>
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
