import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, extractErrorMessage } from "../../api/client";
import type {
  Page,
  ProductSummaryDto,
  StockLevelDto,
  UpdateThresholdsRequest,
  UpsertThresholdsRequest,
  WarehouseDto,
} from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { DataTable, Pagination } from "../../components/DataTable";
import { Modal } from "../../components/UiPrimitives";

const thresholdSchema = z.object({
  productId: z.string().optional(),
  warehouseId: z.string().optional(),
  lowStockThreshold: z.coerce.number().min(0, "Must be >= 0"),
  reorderQuantity: z.coerce.number().min(0, "Must be >= 0"),
});

type FormValues = z.infer<typeof thresholdSchema>;

export function StockLevelsPage() {
  const { hasRole } = useAuth();
  const canEditThresholds = hasRole("OWNER", "ADMIN", "WAREHOUSE_MANAGER");
  const qc = useQueryClient();

  const [page, setPage] = useState(0);
  const [warehouseId, setWarehouseId] = useState("");
  const [lowStockOnly, setLowStockOnly] = useState(false);
  const [qInput, setQInput] = useState("");
  const [debouncedQ, setDebouncedQ] = useState("");

  const [editingRow, setEditingRow] = useState<StockLevelDto | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const t = setTimeout(() => {
      setDebouncedQ(qInput.trim());
      setPage(0);
    }, 250);
    return () => clearTimeout(t);
  }, [qInput]);

  const { data: warehouses = [] } = useQuery({
    queryKey: ["warehouses", false],
    queryFn: () => api.get<WarehouseDto[]>("/warehouses").then((r) => r.data),
  });

  const { data: productsPage } = useQuery({
    queryKey: ["products", "dropdown"],
    queryFn: () =>
      api.get<Page<ProductSummaryDto>>("/products/search", { params: { size: 100 } }).then((r) => r.data),
    enabled: canEditThresholds,
  });

  const { data, isLoading } = useQuery({
    queryKey: ["stockLevels", page, warehouseId, lowStockOnly, debouncedQ],
    queryFn: () =>
      api
        .get<Page<StockLevelDto>>("/stock-levels", {
          params: {
            warehouseId: warehouseId || undefined,
            lowStockOnly,
            q: debouncedQ || undefined,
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
  } = useForm<FormValues>({ resolver: zodResolver(thresholdSchema) });

  const saveMutation = useMutation({
    mutationFn: (values: FormValues) => {
      if (editingRow) {
        const payload: UpdateThresholdsRequest = {
          lowStockThreshold: values.lowStockThreshold,
          reorderQuantity: values.reorderQuantity,
        };
        return api.put<StockLevelDto>(`/stock-levels/${editingRow.id}/thresholds`, payload).then((r) => r.data);
      }
      if (!values.productId || !values.warehouseId) {
        return Promise.reject(new Error("Please select both a product and a warehouse"));
      }
      const payload: UpsertThresholdsRequest = {
        productId: values.productId,
        warehouseId: values.warehouseId,
        lowStockThreshold: values.lowStockThreshold,
        reorderQuantity: values.reorderQuantity,
      };
      return api.put<StockLevelDto>("/stock-levels/thresholds", payload).then((r) => r.data);
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["stockLevels"] });
      setModalOpen(false);
    },
    onError: (err) => setError(extractErrorMessage(err)),
  });

  const openUpsert = () => {
    setEditingRow(null);
    setError(null);
    reset({
      productId: "",
      warehouseId: warehouseId || "",
      lowStockThreshold: 0,
      reorderQuantity: 0,
    });
    setModalOpen(true);
  };

  const openEdit = (row: StockLevelDto) => {
    setEditingRow(row);
    setError(null);
    reset({
      productId: row.productId,
      warehouseId: row.warehouseId,
      lowStockThreshold: row.lowStockThreshold,
      reorderQuantity: row.reorderQuantity,
    });
    setModalOpen(true);
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Stock Levels</h1>
          <p className="muted">
            Real-time per-warehouse quantities, weighted average cost, and replenishment thresholds
          </p>
        </div>
        {canEditThresholds && (
          <button type="button" className="btn-primary" onClick={openUpsert}>
            Set Threshold
          </button>
        )}
      </header>

      <div className="toolbar">
        <input
          type="search"
          className="search-input"
          placeholder="Search product name or SKU..."
          value={qInput}
          onChange={(e) => setQInput(e.target.value)}
        />
        <select
          value={warehouseId}
          onChange={(e) => {
            setWarehouseId(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All warehouses</option>
          {warehouses.map((w) => (
            <option key={w.id} value={w.id}>
              {w.code} — {w.name}
            </option>
          ))}
        </select>
        <label className="checkbox-inline">
          <input
            type="checkbox"
            checked={lowStockOnly}
            onChange={(e) => {
              setLowStockOnly(e.target.checked);
              setPage(0);
            }}
          />
          <span>Low stock only</span>
        </label>
      </div>

      <DataTable
        loading={isLoading}
        rows={data?.content ?? []}
        rowKey={(s) => s.id}
        emptyMessage="No stock records yet. Receive a purchase order or set thresholds to initialize a row."
        columns={[
          { header: "SKU", render: (s) => <code>{s.productSku}</code> },
          { header: "Product", render: (s) => <strong>{s.productName}</strong> },
          {
            header: "Warehouse",
            render: (s) => (
              <span>
                <code>{s.warehouseCode}</code> {s.warehouseName}
              </span>
            ),
          },
          {
            header: "On Hand",
            align: "right",
            render: (s) => (
              <strong>
                {Number(s.quantityOnHand).toFixed(3)} {s.productUnit}
              </strong>
            ),
          },
          {
            header: "Avg Cost",
            align: "right",
            render: (s) => Number(s.avgCost).toFixed(4),
          },
          {
            header: "Threshold",
            align: "right",
            render: (s) => Number(s.lowStockThreshold).toFixed(3),
          },
          {
            header: "Reorder Qty",
            align: "right",
            render: (s) => Number(s.reorderQuantity).toFixed(3),
          },
          {
            header: "Status",
            render: (s) => (
              <span className={`badge ${s.lowStock ? "badge-warn" : "badge-success"}`}>
                {s.lowStock ? "Low Stock" : "Healthy"}
              </span>
            ),
          },
          ...(canEditThresholds
            ? [
                {
                  header: "Actions",
                  align: "right" as const,
                  render: (s: StockLevelDto) => (
                    <button type="button" className="btn-link" onClick={() => openEdit(s)}>
                      Thresholds
                    </button>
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
        title={
          editingRow
            ? `Thresholds — ${editingRow.productSku} (${editingRow.warehouseCode})`
            : "Configure Stock Thresholds"
        }
        onClose={() => setModalOpen(false)}
      >
        <form className="form-grid" onSubmit={handleSubmit((v) => saveMutation.mutate(v))}>
          {error && <div className="form-error">{error}</div>}

          {!editingRow && (
            <>
              <label className="field">
                <span>Product</span>
                <select {...register("productId")}>
                  <option value="">Select product...</option>
                  {(productsPage?.content ?? []).map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.sku} — {p.name}
                    </option>
                  ))}
                </select>
              </label>

              <label className="field">
                <span>Warehouse</span>
                <select {...register("warehouseId")}>
                  <option value="">Select warehouse...</option>
                  {warehouses.map((w) => (
                    <option key={w.id} value={w.id}>
                      {w.code} — {w.name}
                    </option>
                  ))}
                </select>
              </label>
            </>
          )}

          <label className="field">
            <span>Low-Stock Threshold</span>
            <input type="number" step="0.001" {...register("lowStockThreshold")} />
            {errors.lowStockThreshold && (
              <span className="field-error">{errors.lowStockThreshold.message}</span>
            )}
          </label>

          <label className="field">
            <span>Suggested Reorder Quantity</span>
            <input type="number" step="0.001" {...register("reorderQuantity")} />
            {errors.reorderQuantity && (
              <span className="field-error">{errors.reorderQuantity.message}</span>
            )}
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
