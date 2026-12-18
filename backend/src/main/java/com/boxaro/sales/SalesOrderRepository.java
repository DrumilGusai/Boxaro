package com.boxaro.sales;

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

public interface SalesOrderRepository extends JpaRepository<SalesOrder, UUID> {

    @EntityGraph(attributePaths = {"items", "items.product", "customer", "warehouse"})
    Optional<SalesOrder> findWithItemsByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select so from SalesOrder so where so.id = :id and so.tenantId = :tenantId")
    Optional<SalesOrder> findWithLockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = {"customer", "warehouse"})
    @Query("""
            select so from SalesOrder so
            where so.tenantId = :tenantId
              and (:hasStatus = false or so.status = :status)
              and (:hasCustomer = false or so.customer.id = :customerId)
            order by so.orderDate desc, so.createdAt desc
            """)
    Page<SalesOrder> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") SalesOrderStatus status,
            @Param("hasCustomer") boolean hasCustomer,
            @Param("customerId") UUID customerId,
            Pageable pageable);
}
