package com.boxaro.audit;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AuditDtos {

    private AuditDtos() {
    }

    public record AuditLogDto(
            UUID id,
            UUID userId,
            String userEmail,
            String userName,
            String action,
            String entityType,
            UUID entityId,
            String oldValue,
            String newValue,
            String ipAddress,
            Instant createdAt
    ) {
    }

    public record AuditLogPageDto(
            List<AuditLogDto> items,
            Instant nextCursorCreatedAt,
            UUID nextCursorId,
            boolean hasMore
    ) {
    }
}
