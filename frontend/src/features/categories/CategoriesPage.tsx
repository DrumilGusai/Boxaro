import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type { CategoryDto, CategoryRequest } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";

const schema = z.object({
  name: z.string().trim().min(1, "Name is required").max(150),
  parentId: z.string().optional(),
});

type FormValues = z.infer<typeof schema>;

export function CategoriesPage() {
  const { hasRole } = useAuth();
  const canWrite = hasRole("OWNER", "ADMIN");
  const qc = useQueryClient();
  const [editing, setEditing] = useState<CategoryDto | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const { data: categories = [], isLoading } = useQuery({
    queryKey: ["categories"],
    queryFn: () => api.get<CategoryDto[]>("/categories").then((r) => r.data),
  });

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  const saveMutation = useMutation({
    mutationFn: (payload: CategoryRequest) =>
      editing
        ? api.put<CategoryDto>(`/categories/${editing.id}`, payload).then((r) => r.data)
        : api.post<CategoryDto>("/categories", payload).then((r) => r.data),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["categories"] });
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const openCreate = () => {
    setEditing(null);
    setError(null);
    reset({ name: "", parentId: "" });
    setModalOpen(true);
  };

  const openEdit = (cat: CategoryDto) => {
    setEditing(cat);
    setError(null);
    reset({ name: cat.name, parentId: cat.parentId ?? "" });
    setModalOpen(true);
  };

  const onSubmit = (values: FormValues) => {
    setError(null);
    saveMutation.mutate({
      name: values.name,
      parentId: values.parentId ? values.parentId : null,
    });
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Categories</h1>
          <p className="muted">Organize catalog items into hierarchical categories</p>
        </div>
        {canWrite && (
          <button type="button" className="btn-primary" onClick={openCreate}>
            New Category
          </button>
        )}
      </header>

      <DataTable
        loading={isLoading}
        rows={categories}
        rowKey={(c) => c.id}
        columns={[
          { header: "Name", render: (c) => <strong>{c.name}</strong> },
          { header: "Parent Category", render: (c) => c.parentName ?? "—" },
          ...(canWrite
            ? [
                {
                  header: "Actions",
                  align: "right" as const,
                  render: (c: CategoryDto) => (
                    <button type="button" className="btn-link" onClick={() => openEdit(c)}>
                      Edit
                    </button>
                  ),
                },
              ]
            : []),
        ]}
      />

      <Modal
        open={modalOpen}
        title={editing ? "Edit Category" : "New Category"}
        onClose={() => setModalOpen(false)}
      >
        {error && <div className="alert-error">{error}</div>}
        <form onSubmit={handleSubmit(onSubmit)} className="form-stack">
          <label className="field">
            <span>Name</span>
            <input type="text" {...register("name")} />
            {errors.name && <small className="field-error">{errors.name.message}</small>}
          </label>
          <label className="field">
            <span>Parent Category</span>
            <select {...register("parentId")}>
              <option value="">None (Top level)</option>
              {categories
                .filter((c) => c.id !== editing?.id)
                .map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
            </select>
          </label>
          <div className="modal-actions">
            <button type="button" className="btn-secondary" onClick={() => setModalOpen(false)}>
              Cancel
            </button>
            <button type="submit" className="btn-primary" disabled={isSubmitting || saveMutation.isPending}>
              {saveMutation.isPending ? "Saving..." : "Save"}
            </button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
