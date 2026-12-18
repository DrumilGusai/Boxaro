package com.boxaro.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EmailOutboxService {

    private final EmailOutboxRepository repo;

    @Transactional
    public void enqueue(UUID tenantId, String toAddress, String subject, String body) {
        if (toAddress == null || toAddress.isBlank()) {
            return;
        }
        EmailOutbox e = new EmailOutbox();
        e.setTenantId(tenantId);
        e.setToAddress(toAddress.trim());
        e.setSubject(subject);
        e.setBody(body);
        e.setStatus(OutboxStatus.PENDING);
        e.setAttempts(0);
        e.setNextAttemptAt(Instant.now());
        repo.save(e);
    }
}
