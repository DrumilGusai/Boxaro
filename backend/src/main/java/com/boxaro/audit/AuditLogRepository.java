package com.boxaro.audit;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    @Query("""
            select a from AuditLog a
            where a.tenantId = :tenantId
              and (:hasEntityType = false or a.entityType = :entityType)
              and (:hasEntityId = false or a.entityId = :entityId)
              and (:hasCursor = false or a.createdAt < :cursorCreatedAt
                   or (a.createdAt = :cursorCreatedAt and a.id < :cursorId))
            order by a.createdAt desc, a.id desc
            """)
    List<AuditLog> findKeyset(
            @Param("tenantId") UUID tenantId,
            @Param("hasEntityType") boolean hasEntityType,
            @Param("entityType") String entityType,
            @Param("hasEntityId") boolean hasEntityId,
            @Param("entityId") UUID entityId,
            @Param("hasCursor") boolean hasCursor,
            @Param("cursorCreatedAt") Instant cursorCreatedAt,
            @Param("cursorId") UUID cursorId,
            Pageable pageable);
}
