package com.boxaro.audit;

import com.boxaro.common.TenantContext;
import com.boxaro.user.User;
import com.boxaro.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final UUID ZERO_UUID = new UUID(0L, 0L);
    private static final Set<String> REDACTED_KEYS = Set.of(
            "password", "passwordHash", "accessToken", "refreshToken", "inviteToken", "token"
    );

    private final AuditLogRepository auditRepo;
    private final UserRepository userRepo;
    private final ObjectMapper objectMapper;

    @Transactional
    public void record(
            UUID tenantId,
            UUID userId,
            String action,
            String entityType,
            UUID entityId,
            Object oldValue,
            Object newValue,
            String ipAddress) {
        try {
            AuditLog entry = new AuditLog();
            entry.setTenantId(tenantId);
            entry.setUserId(userId);
            entry.setAction(truncate(action, 80));
            entry.setEntityType(truncate(entityType, 60));
            entry.setEntityId(entityId != null ? entityId : (tenantId != null ? tenantId : ZERO_UUID));
            entry.setOldValue(toSafeJson(oldValue));
            entry.setNewValue(toSafeJson(newValue));
            entry.setIpAddress(truncate(ipAddress, 45));
            auditRepo.save(entry);
        } catch (Exception ex) {
            log.debug("Failed to write audit log for {} {}: {}", entityType, entityId, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public AuditDtos.AuditLogPageDto list(
            String entityType,
            UUID entityId,
            Instant cursorCreatedAt,
            UUID cursorId,
            int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        boolean hasType = entityType != null && !entityType.isBlank();
        boolean hasEntityId = entityId != null;
        boolean hasCursor = cursorCreatedAt != null && cursorId != null;

        List<AuditLog> rows = auditRepo.findKeyset(
                TenantContext.get(),
                hasType,
                hasType ? entityType.trim().toUpperCase() : "",
                hasEntityId,
                hasEntityId ? entityId : ZERO_UUID,
                hasCursor,
                hasCursor ? cursorCreatedAt : Instant.EPOCH,
                hasCursor ? cursorId : ZERO_UUID,
                PageRequest.of(0, safeLimit + 1));

        boolean hasMore = rows.size() > safeLimit;
        List<AuditLog> pageRows = hasMore ? rows.subList(0, safeLimit) : rows;

        Set<UUID> userIds = pageRows.stream()
                .map(AuditLog::getUserId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, User> users = userIds.isEmpty()
                ? Map.of()
                : userRepo.findAllById(userIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));

        List<AuditDtos.AuditLogDto> items = pageRows.stream().map(row -> {
            User u = row.getUserId() != null ? users.get(row.getUserId()) : null;
            return new AuditDtos.AuditLogDto(
                    row.getId(),
                    row.getUserId(),
                    u != null ? u.getEmail() : null,
                    u != null ? u.getFullName() : null,
                    row.getAction(),
                    row.getEntityType(),
                    row.getEntityId(),
                    row.getOldValue(),
                    row.getNewValue(),
                    row.getIpAddress(),
                    row.getCreatedAt());
        }).toList();

        Instant nextTs = hasMore && !pageRows.isEmpty() ? pageRows.get(pageRows.size() - 1).getCreatedAt() : null;
        UUID nextId = hasMore && !pageRows.isEmpty() ? pageRows.get(pageRows.size() - 1).getId() : null;
        return new AuditDtos.AuditLogPageDto(items, nextTs, nextId, hasMore);
    }

    private String toSafeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            JsonNode tree = objectMapper.valueToTree(value);
            redact(tree);
            return objectMapper.writeValueAsString(tree);
        } catch (Exception ex) {
            return null;
        }
    }

    private void redact(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            ObjectNode obj = (ObjectNode) node;
            for (String key : REDACTED_KEYS) {
                if (obj.has(key)) {
                    obj.put(key, "[REDACTED]");
                }
            }
            obj.elements().forEachRemaining(this::redact);
        } else if (node.isArray()) {
            node.elements().forEachRemaining(this::redact);
        }
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
