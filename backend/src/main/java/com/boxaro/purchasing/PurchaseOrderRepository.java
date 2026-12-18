package com.boxaro.purchasing;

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

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, UUID> {

    @EntityGraph(attributePaths = {"items", "items.product", "supplier", "warehouse"})
    Optional<PurchaseOrder> findWithItemsByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select po from PurchaseOrder po where po.id = :id and po.tenantId = :tenantId")
    Optional<PurchaseOrder> findWithLockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = {"supplier", "warehouse"})
    @Query("""
            select po from PurchaseOrder po
            where po.tenantId = :tenantId
              and (:hasStatus = false or po.status = :status)
              and (:hasSupplier = false or po.supplier.id = :supplierId)
            order by po.orderDate desc, po.createdAt desc
            """)
    Page<PurchaseOrder> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") PurchaseOrderStatus status,
            @Param("hasSupplier") boolean hasSupplier,
            @Param("supplierId") UUID supplierId,
            Pageable pageable);
}
