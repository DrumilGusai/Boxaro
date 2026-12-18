import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { format } from "date-fns";
import { api } from "../../api/client";
import type {
  MovementType,
  Page,
  ProductSummaryDto,
  StockMovementDto,
  StockMovementPageDto,
  WarehouseDto,
} from "../../api/types";
import { DataTable } from "../../components/DataTable";

const MOVEMENT_TYPES: MovementType[] = [
  "PURCHASE_RECEIPT",
  "SALE_SHIPMENT",
  "TRANSFER_OUT",
  "TRANSFER_IN",
  "SALES_RETURN",
  "PURCHASE_RETURN",
  "ADJUSTMENT_IN",
  "ADJUSTMENT_OUT",
];

export function StockLedgerPage() {
  const [productId, setProductId] = useState("");
  const [warehouseId, setWarehouseId] = useState("");
  const [movementType, setMovementType] = useState<string>("");

  const [cursor, setCursor] = useState<{ createdAt: string; id: string } | null>(null);
  const [accumulated, setAccumulated] = useState<StockMovementDto[]>([]);

  const { data: warehouses = [] } = useQuery({
    queryKey: ["warehouses", false],
    queryFn: () => api.get<WarehouseDto[]>("/warehouses").then((r) => r.data),
  });

  const { data: productsPage } = useQuery({
    queryKey: ["products", "dropdown"],
    queryFn: () =>
      api.get<Page<ProductSummaryDto>>("/products/search", { params: { size: 100 } }).then((r) => r.data),
  });

  const { data, isFetching } = useQuery({
    queryKey: ["stockMovements", productId, warehouseId, movementType, cursor?.createdAt, cursor?.id],
    queryFn: () =>
      api
        .get<StockMovementPageDto>("/stock-movements", {
          params: {
            productId: productId || undefined,
            warehouseId: warehouseId || undefined,
            movementType: movementType || undefined,
            cursorCreatedAt: cursor?.createdAt,
            cursorId: cursor?.id,
            limit: 30,
          },
        })
        .then((r) => r.data),
  });

  useEffect(() => {
    if (!data) return;
    if (!cursor) {
      setAccumulated(data.items);
    } else {
      setAccumulated((prev) => {
        const seen = new Set(prev.map((m) => m.id));
        return [...prev, ...data.items.filter((m) => !seen.has(m.id))];
      });
    }
  }, [data, cursor]);

  const resetFilters = (next: () => void) => {
    setCursor(null);
    setAccumulated([]);
    next();
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Stock Ledger</h1>
          <p className="muted">
            Immutable movement audit trail with keyset pagination ordered newest first
          </p>
        </div>
        <button
          type="button"
          className="btn-secondary"
          onClick={() => {
            setCursor(null);
            setAccumulated([]);
          }}
        >
          Refresh
        </button>
      </header>

      <div className="toolbar">
        <select
          value={warehouseId}
          onChange={(e) => resetFilters(() => setWarehouseId(e.target.value))}
        >
          <option value="">All warehouses</option>
          {warehouses.map((w) => (
            <option key={w.id} value={w.id}>
              {w.code} — {w.name}
            </option>
          ))}
        </select>

        <select
          value={productId}
          onChange={(e) => resetFilters(() => setProductId(e.target.value))}
        >
          <option value="">All products</option>
          {(productsPage?.content ?? []).map((p) => (
            <option key={p.id} value={p.id}>
              {p.sku} — {p.name}
            </option>
          ))}
        </select>

        <select
          value={movementType}
          onChange={(e) => resetFilters(() => setMovementType(e.target.value))}
        >
          <option value="">All movement types</option>
          {MOVEMENT_TYPES.map((t) => (
            <option key={t} value={t}>
              {t.replace(/_/g, " ")}
            </option>
          ))}
        </select>
      </div>

      <DataTable
        loading={isFetching && accumulated.length === 0}
        rows={accumulated}
        rowKey={(m) => m.id}
        emptyMessage="No stock movements recorded yet."
        columns={[
          {
            header: "Time",
            render: (m) => format(new Date(m.createdAt), "yyyy-MM-dd HH:mm:ss"),
          },
          {
            header: "Product",
            render: (m) => (
              <span>
                <code>{m.productSku}</code> {m.productName}
              </span>
            ),
          },
          {
            header: "Warehouse",
            render: (m) => <code>{m.warehouseCode}</code>,
          },
          {
            header: "Type",
            render: (m) => (
              <span className={`badge ${m.quantityDelta >= 0 ? "badge-success" : "badge-warn"}`}>
                {m.movementType.replace(/_/g, " ")}
              </span>
            ),
          },
          {
            header: "Delta",
            align: "right",
            render: (m) => (
              <strong>
                {m.quantityDelta > 0 ? `+${Number(m.quantityDelta).toFixed(3)}` : Number(m.quantityDelta).toFixed(3)}
              </strong>
            ),
          },
          {
            header: "Unit Cost",
            align: "right",
            render: (m) => Number(m.unitCost).toFixed(4),
          },
          {
            header: "Balance After",
            align: "right",
            render: (m) => Number(m.balanceAfter).toFixed(3),
          },
          {
            header: "Avg Cost After",
            align: "right",
            render: (m) => Number(m.avgCostAfter).toFixed(4),
          },
          {
            header: "Reference",
            render: (m) => (
              <span className="muted">
                {m.referenceType} #{m.referenceId.slice(0, 8)}
              </span>
            ),
          },
        ]}
      />

      {data?.hasMore && data.nextCursorCreatedAt && data.nextCursorId && (
        <div className="pagination">
          <span className="muted">Showing {accumulated.length} movements</span>
          <button
            type="button"
            className="btn-secondary"
            disabled={isFetching}
            onClick={() =>
              setCursor({
                createdAt: data.nextCursorCreatedAt!,
                id: data.nextCursorId!,
              })
            }
          >
            {isFetching ? "Loading..." : "Load older movements"}
          </button>
        </div>
      )}
    </section>
  );
}
