package com.boxaro.billing;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    @EntityGraph(attributePaths = {"items", "items.product", "customer", "supplier", "salesOrder", "purchaseOrder"})
    Optional<Invoice> findWithItemsByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id and i.tenantId = :tenantId")
    Optional<Invoice> findWithLockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    boolean existsByTenantIdAndSalesOrderIdAndStatusNot(UUID tenantId, UUID salesOrderId, InvoiceStatus status);

    boolean existsByTenantIdAndPurchaseOrderIdAndStatusNot(UUID tenantId, UUID purchaseOrderId, InvoiceStatus status);

    @EntityGraph(attributePaths = {"customer", "supplier"})
    @Query("""
            select i from Invoice i
            where i.tenantId = :tenantId
              and (:hasType = false or i.invoiceType = :invoiceType)
              and (:hasStatus = false or i.status = :status)
              and (:overdueOnly = false or (i.dueDate < :today and i.balanceDue > 0 and i.status not in ('PAID', 'VOID')))
            order by i.issueDate desc, i.createdAt desc
            """)
    Page<Invoice> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasType") boolean hasType,
            @Param("invoiceType") InvoiceType invoiceType,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") InvoiceStatus status,
            @Param("overdueOnly") boolean overdueOnly,
            @Param("today") LocalDate today,
            Pageable pageable);
}
