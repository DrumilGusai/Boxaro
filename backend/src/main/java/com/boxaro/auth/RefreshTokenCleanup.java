package com.boxaro.auth;

import com.boxaro.user.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenCleanup {

    private final RefreshTokenRepository repo;

    @Scheduled(cron = "${boxaro.auth.cleanup-cron:0 30 2 * * *}")
    @Transactional
    public int purgeOldTokens() {
        Instant cutoff = Instant.now().minus(30, ChronoUnit.DAYS);
        int deleted = repo.deleteExpiredOrOldRevoked(cutoff);
        if (deleted > 0) {
            log.info("Purged {} expired/revoked refresh token(s)", deleted);
        }
        return deleted;
    }
}
