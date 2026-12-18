package com.boxaro.inventory;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface StockTransferRepository extends JpaRepository<StockTransfer, UUID> {

    @EntityGraph(attributePaths = {"items", "items.product", "fromWarehouse", "toWarehouse"})
    Optional<StockTransfer> findWithItemsByIdAndTenantId(UUID id, UUID tenantId);

    @EntityGraph(attributePaths = {"fromWarehouse", "toWarehouse"})
    @Query("""
            select t from StockTransfer t
            where t.tenantId = :tenantId
              and (:hasStatus = false or t.status = :status)
            order by t.createdAt desc
            """)
    Page<StockTransfer> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") StockTransferStatus status,
            Pageable pageable);
}
