package com.boxaro.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationDto(
            UUID id,
            String type,
            String title,
            String body,
            String link,
            boolean read,
            Instant createdAt
    ) {
    }

    public record NotificationInboxDto(
            long unreadCount,
            List<NotificationDto> items
    ) {
    }
}
