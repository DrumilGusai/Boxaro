package com.boxaro.inventory;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface StockMovementRepository extends JpaRepository<StockMovement, UUID> {

    @EntityGraph(attributePaths = {"product", "warehouse"})
    @Query("""
            select m from StockMovement m
            where m.tenantId = :tenantId
              and (:hasProduct = false or m.product.id = :productId)
              and (:hasWarehouse = false or m.warehouse.id = :warehouseId)
              and (:hasType = false or m.movementType = :movementType)
              and (
                    :hasCursor = false
                    or m.createdAt < :cursorCreatedAt
                    or (m.createdAt = :cursorCreatedAt and m.id < :cursorId)
                  )
            order by m.createdAt desc, m.id desc
            """)
    List<StockMovement> findLedgerPage(
            @Param("tenantId") UUID tenantId,
            @Param("hasProduct") boolean hasProduct,
            @Param("productId") UUID productId,
            @Param("hasWarehouse") boolean hasWarehouse,
            @Param("warehouseId") UUID warehouseId,
            @Param("hasType") boolean hasType,
            @Param("movementType") MovementType movementType,
            @Param("hasCursor") boolean hasCursor,
            @Param("cursorCreatedAt") Instant cursorCreatedAt,
            @Param("cursorId") UUID cursorId,
            Pageable pageable);

    @Query("""
            select coalesce(sum(m.quantityDelta), 0)
            from StockMovement m
            where m.tenantId = :tenantId and m.product.id = :productId and m.warehouse.id = :warehouseId
            """)
    BigDecimal sumDeltas(
            @Param("tenantId") UUID tenantId,
            @Param("productId") UUID productId,
            @Param("warehouseId") UUID warehouseId);
}
