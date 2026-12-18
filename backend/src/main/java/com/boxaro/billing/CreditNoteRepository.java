package com.boxaro.billing;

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

public interface CreditNoteRepository extends JpaRepository<CreditNote, UUID> {

    @EntityGraph(attributePaths = {"customer", "supplier", "invoice", "salesReturn", "purchaseReturn"})
    Optional<CreditNote> findWithDetailsByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CreditNote c where c.id = :id and c.tenantId = :tenantId")
    Optional<CreditNote> findWithLockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = {"customer", "supplier", "invoice"})
    @Query("""
            select c from CreditNote c
            where c.tenantId = :tenantId
              and (:hasStatus = false or c.status = :status)
            order by c.createdAt desc
            """)
    Page<CreditNote> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasStatus") boolean hasStatus,
            @Param("status") CreditNoteStatus status,
            Pageable pageable);
}
