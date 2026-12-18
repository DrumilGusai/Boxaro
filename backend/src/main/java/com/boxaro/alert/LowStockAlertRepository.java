package com.boxaro.alert;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface LowStockAlertRepository extends JpaRepository<LowStockAlert, UUID> {

    @EntityGraph(attributePaths = {"product", "warehouse"})
    Optional<LowStockAlert> findByTenantIdAndProductIdAndWarehouseIdAndStatus(
            UUID tenantId, UUID productId, UUID warehouseId, AlertStatus status);

    @EntityGraph(attributePaths = {"product", "warehouse"})
    @Query("""
            select a from LowStockAlert a
            where a.tenantId = :tenantId
              and (:hasStatus = false or a.status = :status)
            order by a.openedAt desc
            """)
    Page<LowStockAlert> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") AlertStatus status,
            Pageable pageable);
}
