package com.boxaro.notification;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findByTenantIdAndUserIdOrderByCreatedAtDesc(UUID tenantId, UUID userId, Pageable pageable);

    Optional<Notification> findByIdAndTenantIdAndUserId(UUID id, UUID tenantId, UUID userId);

    long countByTenantIdAndUserIdAndReadFalse(UUID tenantId, UUID userId);

    @Modifying
    @Query("update Notification n set n.read = true where n.tenantId = :tenantId and n.userId = :userId and n.read = false")
    int markAllRead(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId);
}
