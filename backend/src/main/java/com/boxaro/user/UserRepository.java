package com.boxaro.user;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Page<User> findByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);

    Optional<User> findByIdAndTenantId(UUID id, UUID tenantId);

    List<User> findByTenantIdAndRoleIn(UUID tenantId, Collection<Role> roles);

    List<User> findByTenantIdAndRoleInAndStatus(UUID tenantId, Collection<Role> roles, UserStatus status);
}
