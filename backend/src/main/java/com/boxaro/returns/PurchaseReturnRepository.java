package com.boxaro.returns;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseReturnRepository extends JpaRepository<PurchaseReturn, UUID> {

    @EntityGraph(attributePaths = {"items", "items.product", "items.purchaseOrderItem", "purchaseOrder", "supplier", "sourceWarehouse"})
    Optional<PurchaseReturn> findWithItemsByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select pr from PurchaseReturn pr where pr.id = :id and pr.tenantId = :tenantId")
    Optional<PurchaseReturn> findWithLockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = {"purchaseOrder", "supplier", "sourceWarehouse"})
    @Query("""
            select pr from PurchaseReturn pr
            where pr.tenantId = :tenantId
              and (:hasStatus = false or pr.status = :status)
            order by pr.createdAt desc
            """)
    Page<PurchaseReturn> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") PurchaseReturnStatus status,
            Pageable pageable);

    @Query("""
            select coalesce(sum(i.quantity), 0)
            from PurchaseReturnItem i
            where i.tenantId = :tenantId
              and i.purchaseOrderItem.id = :purchaseOrderItemId
              and i.purchaseReturn.status not in ('REJECTED', 'CANCELLED')
              and (:hasExclude = false or i.purchaseReturn.id <> :excludeReturnId)
            """)
    BigDecimal sumActiveReturnedQuantity(
            @Param("tenantId") UUID tenantId,
            @Param("purchaseOrderItemId") UUID purchaseOrderItemId,
            @Param("hasExclude") boolean hasExclude,
            @Param("excludeReturnId") UUID excludeReturnId);
}
