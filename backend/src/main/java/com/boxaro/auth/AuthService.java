package com.boxaro.auth;

import com.boxaro.security.RateLimitService;
import com.boxaro.tenant.Tenant;
import com.boxaro.tenant.TenantRepository;
import com.boxaro.tenant.TenantStatus;
import com.boxaro.user.Role;
import com.boxaro.user.User;
import com.boxaro.user.UserRepository;
import com.boxaro.user.UserStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final TenantRepository tenantRepo;
    private final UserRepository userRepo;
    private final PasswordEncoder passwordEncoder;
    private final AuthTokenService authTokenService;
    private final RateLimitService rateLimitService;

    @Value("${boxaro.rate-limit.signup-max:10}")
    private int signupRateLimit;

    @Value("${boxaro.rate-limit.login-max:10}")
    private int loginRateLimit;

    @Transactional
    public AuthDtos.AuthResponse signup(AuthDtos.SignupRequest req, String clientIp) {
        rateLimitService.checkLimit("signup", clientIp, signupRateLimit, Duration.ofMinutes(15));

        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        String slug = toSlug(req.companySlug() != null && !req.companySlug().isBlank()
                ? req.companySlug()
                : req.companyName());

        if (tenantRepo.existsBySlug(slug)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Company slug is already taken");
        }
        if (userRepo.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        Tenant tenant = new Tenant();
        tenant.setName(req.companyName().trim());
        tenant.setSlug(slug);
        tenant.setCurrencyCode(req.currencyCode() != null && !req.currencyCode().isBlank()
                ? req.currencyCode().trim().toUpperCase(Locale.ROOT)
                : "INR");
        tenant.setStatus(TenantStatus.ACTIVE);
        tenantRepo.save(tenant);

        User owner = new User();
        owner.setTenantId(tenant.getId());
        owner.setEmail(normalizedEmail);
        owner.setPasswordHash(passwordEncoder.encode(req.password()));
        owner.setFullName(req.fullName().trim());
        owner.setRole(Role.OWNER);
        owner.setStatus(UserStatus.ACTIVE);
        owner.setLastLoginAt(Instant.now());
        userRepo.save(owner);

        return toAuthResponse(authTokenService.issueTokenPair(owner));
    }

    @Transactional
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest req, String clientIp) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        rateLimitService.checkLimit("login", clientIp + ":" + normalizedEmail, loginRateLimit, Duration.ofMinutes(5));

        User user = userRepo.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (user.getPasswordHash() == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "User account is not active");
        }
        if (user.getTenantId() != null) {
            Tenant tenant = tenantRepo.findById(user.getTenantId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Tenant not found"));
            if (tenant.getStatus() != TenantStatus.ACTIVE) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tenant is suspended");
            }
        }

        user.setLastLoginAt(Instant.now());
        return toAuthResponse(authTokenService.issueTokenPair(user));
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthDtos.AuthResponse refresh(AuthDtos.RefreshRequest req) {
        return toAuthResponse(authTokenService.rotateRefreshToken(req.refreshToken()));
    }

    @Transactional
    public void logout(String accessToken, String refreshToken) {
        authTokenService.logout(accessToken, refreshToken);
    }

    private AuthDtos.AuthResponse toAuthResponse(AuthTokenService.TokenPair pair) {
        User u = pair.user();
        return new AuthDtos.AuthResponse(
                pair.accessToken(),
                pair.refreshToken(),
                pair.expiresInSeconds(),
                new AuthDtos.UserInfo(u.getId(), u.getTenantId(), u.getEmail(), u.getFullName(), u.getRole())
        );
    }

    private String toSlug(String input) {
        String cleaned = input.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (cleaned.isBlank()) {
            throw new IllegalArgumentException("Company slug cannot be empty");
        }
        return cleaned;
    }
}
