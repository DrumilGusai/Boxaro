package com.boxaro.inventory;

import com.boxaro.catalog.ProductRepository;
import com.boxaro.common.InsufficientStockException;
import com.boxaro.common.TenantContext;
import com.boxaro.warehouse.WarehouseRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Comparator;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockService {

    public record StockKey(UUID productId, UUID warehouseId) implements Comparable<StockKey> {
        private static final Comparator<StockKey> ORDER = Comparator
                .comparing(StockKey::productId)
                .thenComparing(StockKey::warehouseId);

        @Override
        public int compareTo(StockKey other) {
            return ORDER.compare(this, other);
        }
    }

    private final StockLevelRepository stockLevelRepo;
    private final StockMovementRepository movementRepo;
    private final ProductRepository productRepo;
    private final WarehouseRepository warehouseRepo;
    private final ApplicationEventPublisher eventPublisher;

    @PersistenceContext
    private EntityManager em;

    @Value("${boxaro.lock.stock-lock-timeout-seconds:5}")
    private int stockLockTimeoutSeconds;

    /**
     * Increase quantity and recompute weighted average cost.
     */
    @Transactional
    public StockLevel receive(
            UUID productId,
            UUID warehouseId,
            BigDecimal qty,
            BigDecimal unitCost,
            MovementType type,
            String referenceType,
            UUID referenceId) {
        validatePositiveQuantity(qty);
        if (unitCost == null || unitCost.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Unit cost must be >= 0");
        }

        UUID tenantId = TenantContext.get();
        applyLockTimeout();
        StockLevel level = lockOrCreate(tenantId, productId, warehouseId);

        BigDecimal normalizedQty = qty.setScale(3, RoundingMode.HALF_UP);
        BigDecimal normalizedCost = unitCost.setScale(4, RoundingMode.HALF_UP);
        BigDecimal existingQty = level.getQuantityOnHand();
        BigDecimal newQty = existingQty.add(normalizedQty).setScale(3, RoundingMode.HALF_UP);

        BigDecimal newAvgCost = computeWeightedAvgCost(existingQty, level.getAvgCost(), normalizedQty, normalizedCost, newQty);

        level.setQuantityOnHand(newQty);
        level.setAvgCost(newAvgCost);
        StockLevel saved = stockLevelRepo.save(level);

        writeMovement(saved, normalizedQty, normalizedCost, newQty, newAvgCost, type, referenceType, referenceId);
        publishChange(saved);
        return saved;
    }

    /**
     * Decrease quantity; weighted average cost is untouched. Returns the unit cost charged (COGS).
     */
    @Transactional
    public BigDecimal issue(
            UUID productId,
            UUID warehouseId,
            BigDecimal qty,
            boolean tenantAllowsNegative,
            MovementType type,
            String referenceType,
            UUID referenceId) {
        validatePositiveQuantity(qty);

        UUID tenantId = TenantContext.get();
        applyLockTimeout();
        StockLevel level = lockOrCreate(tenantId, productId, warehouseId);

        BigDecimal normalizedQty = qty.setScale(3, RoundingMode.HALF_UP);
        BigDecimal available = level.getQuantityOnHand();

        if (available.compareTo(normalizedQty) < 0 && !tenantAllowsNegative) {
            throw new InsufficientStockException(productId, available);
        }

        BigDecimal newQty = available.subtract(normalizedQty).setScale(3, RoundingMode.HALF_UP);
        BigDecimal chargedCost = level.getAvgCost();

        level.setQuantityOnHand(newQty);
        StockLevel saved = stockLevelRepo.save(level);

        writeMovement(saved, normalizedQty.negate(), chargedCost, newQty, chargedCost, type, referenceType, referenceId);
        publishChange(saved);
        return chargedCost;
    }

    /**
     * Atomic transfer between warehouses: acquires row locks in deterministic order to avoid deadlocks.
     */
    @Transactional
    public void transfer(
            UUID productId,
            UUID fromWarehouseId,
            UUID toWarehouseId,
            BigDecimal qty,
            boolean tenantAllowsNegative,
            UUID referenceId) {
        validatePositiveQuantity(qty);
        if (fromWarehouseId.equals(toWarehouseId)) {
            throw new IllegalArgumentException("Source and destination warehouses must differ");
        }

        UUID tenantId = TenantContext.get();
        applyLockTimeout();

        // Deterministic lock order regardless of transfer direction
        lockAll(tenantId, java.util.List.of(
                new StockKey(productId, fromWarehouseId),
                new StockKey(productId, toWarehouseId)
        ));

        BigDecimal unitCost = issue(
                productId, fromWarehouseId, qty, tenantAllowsNegative,
                MovementType.TRANSFER_OUT, "STOCK_TRANSFER", referenceId);
        receive(
                productId, toWarehouseId, qty, unitCost,
                MovementType.TRANSFER_IN, "STOCK_TRANSFER", referenceId);
    }

    /**
     * Pre-locks a batch of (product, warehouse) stock rows in canonical order for multi-line orders.
     */
    @Transactional
    public void lockAll(UUID tenantId, Collection<StockKey> keys) {
        applyLockTimeout();
        keys.stream()
                .distinct()
                .sorted()
                .forEach(k -> lockOrCreate(tenantId, k.productId(), k.warehouseId()));
    }

    /**
     * Locks an existing stock row with FOR UPDATE or inserts a zero-balance row using
     * PostgreSQL ON CONFLICT DO NOTHING so concurrent first-receipts never abort the transaction.
     */
    @Transactional
    public StockLevel lockOrCreate(UUID tenantId, UUID productId, UUID warehouseId) {
        return stockLevelRepo.lockByTenantAndProductAndWarehouse(tenantId, productId, warehouseId)
                .orElseGet(() -> {
                    validateProductAndWarehouse(tenantId, productId, warehouseId);
                    em.createNativeQuery("""
                            INSERT INTO stock_levels (
                                id, tenant_id, product_id, warehouse_id,
                                quantity_on_hand, avg_cost, low_stock_threshold, reorder_quantity,
                                created_at, updated_at
                            )
                            VALUES (:id, :tenantId, :productId, :warehouseId, 0, 0, 0, 0, now(), now())
                            ON CONFLICT (tenant_id, product_id, warehouse_id) DO NOTHING
                            """)
                            .setParameter("id", UUID.randomUUID())
                            .setParameter("tenantId", tenantId)
                            .setParameter("productId", productId)
                            .setParameter("warehouseId", warehouseId)
                            .executeUpdate();
                    return stockLevelRepo.lockByTenantAndProductAndWarehouse(tenantId, productId, warehouseId)
                            .orElseThrow(() -> new IllegalStateException("Failed to lock created stock level"));
                });
    }

    static BigDecimal computeWeightedAvgCost(
            BigDecimal existingQty,
            BigDecimal existingAvgCost,
            BigDecimal receivedQty,
            BigDecimal unitCost,
            BigDecimal newTotalQty) {
        if (existingQty.compareTo(BigDecimal.ZERO) <= 0 || newTotalQty.compareTo(BigDecimal.ZERO) <= 0) {
            return unitCost.setScale(4, RoundingMode.HALF_UP);
        }
        return existingQty.multiply(existingAvgCost)
                .add(receivedQty.multiply(unitCost))
                .divide(newTotalQty, 4, RoundingMode.HALF_UP);
    }

    private void validateProductAndWarehouse(UUID tenantId, UUID productId, UUID warehouseId) {
        productRepo.findWithDetailsByIdAndTenantId(productId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Product not found"));
        warehouseRepo.findByIdAndTenantId(warehouseId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Warehouse not found"));
    }

    private void validatePositiveQuantity(BigDecimal qty) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }
    }

    private void applyLockTimeout() {
        int timeoutMs = Math.max(100, stockLockTimeoutSeconds * 1000);
        em.createNativeQuery("SET LOCAL lock_timeout = '" + timeoutMs + "ms'").executeUpdate();
    }

    private void writeMovement(
            StockLevel level,
            BigDecimal delta,
            BigDecimal unitCost,
            BigDecimal balanceAfter,
            BigDecimal avgCostAfter,
            MovementType type,
            String refType,
            UUID refId) {
        StockMovement m = new StockMovement();
        m.setTenantId(level.getTenantId());
        m.setProduct(level.getProduct());
        m.setWarehouse(level.getWarehouse());
        m.setMovementType(type);
        m.setQuantityDelta(delta);
        m.setUnitCost(unitCost);
        m.setBalanceAfter(balanceAfter);
        m.setAvgCostAfter(avgCostAfter);
        m.setReferenceType(refType);
        m.setReferenceId(refId);
        movementRepo.save(m);
    }

    private void publishChange(StockLevel level) {
        eventPublisher.publishEvent(new StockChangedEvent(
                level.getTenantId(),
                level.getId(),
                level.getProduct().getId(),
                level.getWarehouse().getId(),
                level.getQuantityOnHand(),
                level.getLowStockThreshold(),
                level.getReorderQuantity()
        ));
    }
}
