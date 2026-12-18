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

public interface SalesReturnRepository extends JpaRepository<SalesReturn, UUID> {

    @EntityGraph(attributePaths = {"items", "items.product", "items.salesOrderItem", "salesOrder", "customer", "restockWarehouse"})
    Optional<SalesReturn> findWithItemsByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select sr from SalesReturn sr where sr.id = :id and sr.tenantId = :tenantId")
    Optional<SalesReturn> findWithLockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = {"salesOrder", "customer", "restockWarehouse"})
    @Query("""
            select sr from SalesReturn sr
            where sr.tenantId = :tenantId
              and (:hasStatus = false or sr.status = :status)
            order by sr.createdAt desc
            """)
    Page<SalesReturn> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") SalesReturnStatus status,
            Pageable pageable);

    @Query("""
            select coalesce(sum(i.quantity), 0)
            from SalesReturnItem i
            where i.tenantId = :tenantId
              and i.salesOrderItem.id = :salesOrderItemId
              and i.salesReturn.status not in ('REJECTED', 'CANCELLED')
              and (:hasExclude = false or i.salesReturn.id <> :excludeReturnId)
            """)
    BigDecimal sumActiveReturnedQuantity(
            @Param("tenantId") UUID tenantId,
            @Param("salesOrderItemId") UUID salesOrderItemId,
            @Param("hasExclude") boolean hasExclude,
            @Param("excludeReturnId") UUID excludeReturnId);
}
