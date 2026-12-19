package com.boxaro.user;

import com.boxaro.auth.AuthDtos;
import com.boxaro.auth.AuthTokenService;
import com.boxaro.common.TenantContext;
import com.boxaro.notification.EmailOutboxService;
import com.boxaro.security.RateLimitService;
import com.boxaro.security.TokenHashUtil;
import com.boxaro.security.UserPrincipal;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepo;
    private final UserInviteRepository inviteRepo;
    private final RefreshTokenRepository refreshTokenRepo;
    private final PasswordEncoder passwordEncoder;
    private final AuthTokenService authTokenService;
    private final RateLimitService rateLimitService;
    private final EmailOutboxService emailOutboxService;

    @Value("${boxaro.rate-limit.invite-max:30}")
    private int inviteRateLimit;

    @Value("${boxaro.frontend.base-url:http://localhost}")
    private String frontendBaseUrl = "http://localhost";

    @Transactional(readOnly = true)
    public Page<UserDtos.UserSummaryDto> listTenantUsers(Pageable pageable) {
        return userRepo.findByTenantIdOrderByCreatedAtDesc(TenantContext.get(), pageable)
                .map(this::toSummary);
    }

    @Transactional
    public UserDtos.InviteResponse invite(UserDtos.InviteUserRequest req, UserPrincipal actor) {
        UUID tenantId = TenantContext.get();
        rateLimitService.checkLimit("invite", tenantId.toString(), inviteRateLimit, Duration.ofHours(1));

        if (req.role() == Role.PLATFORM_ADMIN) {
            throw new AccessDeniedException("Cannot invite a PLATFORM_ADMIN inside a tenant");
        }
        if (actor.getRole() == Role.ADMIN && req.role() == Role.OWNER) {
            throw new AccessDeniedException("Admin cannot invite an Owner");
        }

        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepo.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        User invitedUser = new User();
        invitedUser.setTenantId(tenantId);
        invitedUser.setEmail(normalizedEmail);
        invitedUser.setFullName(req.fullName().trim());
        invitedUser.setRole(req.role());
        invitedUser.setStatus(UserStatus.INVITED);
        userRepo.save(invitedUser);

        String rawToken = TokenHashUtil.generateOpaqueToken();
        UserInvite invite = new UserInvite();
        invite.setTenantId(tenantId);
        invite.setEmail(normalizedEmail);
        invite.setRole(req.role());
        invite.setTokenHash(TokenHashUtil.sha256Hex(rawToken));
        invite.setExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS));
        invite.setInvitedBy(actor.getId());
        inviteRepo.save(invite);

        String baseUrl = frontendBaseUrl.endsWith("/")
                ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1)
                : frontendBaseUrl;
        String inviteLink = "%s/accept-invite?token=%s".formatted(baseUrl, rawToken);

        emailOutboxService.enqueue(
                tenantId,
                normalizedEmail,
                "You're invited to Boxaro",
                "Hi %s,\n\nYou have been invited to join Boxaro as %s.\nOpen this link to activate your account:\n%s\n\nInvite token: %s\nThis invite expires in 7 days."
                        .formatted(invitedUser.getFullName(), req.role().name(), inviteLink, rawToken));

        return new UserDtos.InviteResponse(
                invite.getId(),
                invitedUser.getId(),
                invitedUser.getEmail(),
                invitedUser.getRole(),
                invite.getExpiresAt(),
                rawToken
        );
    }

    @Transactional
    public AuthDtos.AuthResponse acceptInvite(UserDtos.AcceptInviteRequest req) {
        String hash = TokenHashUtil.sha256Hex(req.token());
        UserInvite invite = inviteRepo.findByTokenHash(hash)
                .orElseThrow(() -> new EntityNotFoundException("Invite not found"));

        Instant now = Instant.now();
        if (invite.getAcceptedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invite has already been accepted");
        }
        if (invite.getExpiresAt().isBefore(now)) {
            throw new ResponseStatusException(HttpStatus.GONE, "Invite has expired");
        }

        User user = userRepo.findByEmailIgnoreCase(invite.getEmail())
                .orElseThrow(() -> new EntityNotFoundException("Invited user not found"));
        if (!invite.getTenantId().equals(user.getTenantId())) {
            throw new EntityNotFoundException("Invite not found");
        }

        user.setFullName(req.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setStatus(UserStatus.ACTIVE);
        user.setLastLoginAt(now);
        invite.setAcceptedAt(now);

        AuthTokenService.TokenPair pair = authTokenService.issueTokenPair(user);
        return new AuthDtos.AuthResponse(
                pair.accessToken(),
                pair.refreshToken(),
                pair.expiresInSeconds(),
                new AuthDtos.UserInfo(user.getId(), user.getTenantId(), user.getEmail(), user.getFullName(), user.getRole())
        );
    }

    @Transactional
    public UserDtos.UserSummaryDto disable(UUID userId, UserPrincipal actor) {
        UUID tenantId = TenantContext.get();
        User target = userRepo.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("User not found"));

        if (target.getId().equals(actor.getId())) {
            throw new IllegalArgumentException("You cannot disable your own account");
        }
        if (actor.getRole() == Role.ADMIN && target.getRole() == Role.OWNER) {
            throw new AccessDeniedException("Admin cannot disable an Owner");
        }

        target.setStatus(UserStatus.DISABLED);
        refreshTokenRepo.revokeAllActiveByUserId(target.getId(), Instant.now());
        return toSummary(target);
    }

    private UserDtos.UserSummaryDto toSummary(User u) {
        return new UserDtos.UserSummaryDto(
                u.getId(),
                u.getEmail(),
                u.getFullName(),
                u.getRole(),
                u.getStatus(),
                u.getLastLoginAt(),
                u.getCreatedAt()
        );
    }
}
