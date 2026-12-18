package com.boxaro.auth;

import com.boxaro.security.JwtService;
import com.boxaro.security.TokenDenylistService;
import com.boxaro.security.TokenHashUtil;
import com.boxaro.security.UserPrincipal;
import com.boxaro.user.RefreshToken;
import com.boxaro.user.RefreshTokenRepository;
import com.boxaro.user.User;
import com.boxaro.user.UserStatus;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class AuthTokenService {

    private final JwtService jwtService;
    private final RefreshTokenRepository refreshTokenRepo;
    private final TokenDenylistService denylistService;

    @Value("${boxaro.jwt.refresh-token-days:7}")
    private int refreshDays;

    public record TokenPair(String accessToken, String refreshToken, long expiresInSeconds, User user) {
    }

    @Transactional
    public TokenPair issueTokenPair(User user) {
        UserPrincipal principal = UserPrincipal.from(user);
        String accessToken = jwtService.generateAccessToken(principal);
        String rawRefresh = TokenHashUtil.generateOpaqueToken();

        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setTokenHash(TokenHashUtil.sha256Hex(rawRefresh));
        entity.setExpiresAt(Instant.now().plus(refreshDays, ChronoUnit.DAYS));
        refreshTokenRepo.save(entity);

        return new TokenPair(accessToken, rawRefresh, jwtService.accessTokenTtlSeconds(), user);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public TokenPair rotateRefreshToken(String rawRefreshToken) {
        String hash = TokenHashUtil.sha256Hex(rawRefreshToken);
        RefreshToken existing = refreshTokenRepo.findWithUserByTokenHash(hash)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"));

        User user = existing.getUser();
        Instant now = Instant.now();

        if (existing.getRevokedAt() != null) {
            // Reuse of a rotated/revoked refresh token signals theft -> revoke all sessions for this user.
            refreshTokenRepo.revokeAllActiveByUserId(user.getId(), now);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected");
        }
        if (existing.getExpiresAt().isBefore(now) || user.getStatus() != UserStatus.ACTIVE) {
            existing.setRevokedAt(now);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token expired or user inactive");
        }

        existing.setRevokedAt(now);
        return issueTokenPair(user);
    }

    @Transactional
    public void logout(String accessToken, String rawRefreshToken) {
        if (accessToken != null && !accessToken.isBlank()) {
            try {
                Claims claims = jwtService.parse(accessToken).getPayload();
                if (claims.getExpiration() != null) {
                    denylistService.denyAccessToken(claims.getId(), claims.getExpiration().toInstant());
                }
            } catch (JwtException ignored) {
                // Expired or malformed access tokens cannot be reused anyway.
            }
        }
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String hash = TokenHashUtil.sha256Hex(rawRefreshToken);
            refreshTokenRepo.findWithUserByTokenHash(hash)
                    .ifPresent(rt -> {
                        if (rt.getRevokedAt() == null) {
                            rt.setRevokedAt(Instant.now());
                        }
                    });
        }
    }
}
