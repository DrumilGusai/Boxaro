package com.boxaro.notification;

import com.boxaro.common.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository repo;

    @Transactional
    public void create(UUID tenantId, UUID userId, String type, String title, String body, String link) {
        Notification n = new Notification();
        n.setTenantId(tenantId);
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title);
        n.setBody(body);
        n.setLink(link);
        n.setRead(false);
        repo.save(n);
    }

    @Transactional(readOnly = true)
    public NotificationDtos.NotificationInboxDto inbox(UUID userId, int limit) {
        UUID tenantId = TenantContext.get();
        int capped = Math.min(Math.max(limit, 1), 100);
        long unread = repo.countByTenantIdAndUserIdAndReadFalse(tenantId, userId);
        List<NotificationDtos.NotificationDto> items = repo
                .findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId, PageRequest.of(0, capped))
                .stream()
                .map(this::toDto)
                .toList();
        return new NotificationDtos.NotificationInboxDto(unread, items);
    }

    @Transactional
    public NotificationDtos.NotificationDto markRead(UUID id, UUID userId) {
        Notification n = repo.findByIdAndTenantIdAndUserId(id, TenantContext.get(), userId)
                .orElseThrow(() -> new EntityNotFoundException("Notification not found"));
        n.setRead(true);
        return toDto(n);
    }

    @Transactional
    public void markAllRead(UUID userId) {
        repo.markAllRead(TenantContext.get(), userId);
    }

    private NotificationDtos.NotificationDto toDto(Notification n) {
        return new NotificationDtos.NotificationDto(
                n.getId(),
                n.getType(),
                n.getTitle(),
                n.getBody(),
                n.getLink(),
                n.isRead(),
                n.getCreatedAt()
        );
    }
}
