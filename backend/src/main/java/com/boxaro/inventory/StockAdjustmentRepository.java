package com.boxaro.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface StockAdjustmentRepository extends JpaRepository<StockAdjustment, UUID> {

    @EntityGraph(attributePaths = {"items", "items.product", "warehouse"})
    Optional<StockAdjustment> findWithItemsByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from StockAdjustment a where a.id = :id and a.tenantId = :tenantId")
    Optional<StockAdjustment> findWithLockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = {"warehouse"})
    @Query("""
            select a from StockAdjustment a
            where a.tenantId = :tenantId
              and (:hasStatus = false or a.status = :status)
            order by a.createdAt desc
            """)
    Page<StockAdjustment> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") StockAdjustmentStatus status,
            Pageable pageable);
}
