package com.boxaro.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    @Query("select rt from RefreshToken rt join fetch rt.user where rt.tokenHash = :tokenHash")
    Optional<RefreshToken> findWithUserByTokenHash(String tokenHash);

    @Modifying
    @Query("update RefreshToken rt set rt.revokedAt = :now where rt.user.id = :userId and rt.revokedAt is null")
    int revokeAllActiveByUserId(UUID userId, Instant now);

    @Modifying
    @Query("delete from RefreshToken rt where rt.expiresAt < :cutoff or (rt.revokedAt is not null and rt.revokedAt < :cutoff)")
    int deleteExpiredOrOldRevoked(Instant cutoff);
}
