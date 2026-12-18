package com.boxaro.security;

import com.boxaro.auth.AuthTokenService;
import com.boxaro.tenant.Tenant;
import com.boxaro.tenant.TenantRepository;
import com.boxaro.tenant.TenantStatus;
import com.boxaro.user.OAuthProvider;
import com.boxaro.user.User;
import com.boxaro.user.UserIdentity;
import com.boxaro.user.UserIdentityRepository;
import com.boxaro.user.UserInviteRepository;
import com.boxaro.user.UserRepository;
import com.boxaro.user.UserStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.time.Instant;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final UserRepository userRepo;
    private final UserIdentityRepository identityRepo;
    private final UserInviteRepository inviteRepo;
    private final TenantRepository tenantRepo;
    private final AuthTokenService authTokenService;

    @Value("${boxaro.oauth2.redirect-uri:/oauth/callback}")
    private String redirectUri;

    @Override
    @Transactional
    public void onAuthenticationSuccess(HttpServletRequest req, HttpServletResponse res, Authentication auth)
            throws IOException {
        OAuth2AuthenticationToken oauthToken = (OAuth2AuthenticationToken) auth;
        OAuth2User oAuth2User = oauthToken.getPrincipal();
        OAuthProvider provider = OAuthProvider.valueOf(
                oauthToken.getAuthorizedClientRegistrationId().toUpperCase());
        String subject = oAuth2User.getName();
        String email = oAuth2User.getAttribute("email");

        Optional<User> resolved = resolveAndLinkUser(provider, subject, email);
        if (resolved.isEmpty()) {
            String target = UriComponentsBuilder.fromUriString(redirectUri)
                    .queryParam("error", "invite_required")
                    .build()
                    .toUriString();
            res.sendRedirect(target);
            return;
        }

        User user = resolved.get();
        if (user.getStatus() == UserStatus.DISABLED || !isTenantActive(user)) {
            String target = UriComponentsBuilder.fromUriString(redirectUri)
                    .queryParam("error", "account_disabled")
                    .build()
                    .toUriString();
            res.sendRedirect(target);
            return;
        }

        user.setLastLoginAt(Instant.now());
        AuthTokenService.TokenPair pair = authTokenService.issueTokenPair(user);

        String target = UriComponentsBuilder.fromUriString(redirectUri)
                .queryParam("token", pair.accessToken())
                .queryParam("refreshToken", pair.refreshToken())
                .build()
                .toUriString();
        res.sendRedirect(target);
    }

    private Optional<User> resolveAndLinkUser(OAuthProvider provider, String subject, String email) {
        Optional<User> byIdentity = identityRepo
                .findWithUserByProviderAndProviderSubject(provider, subject)
                .map(UserIdentity::getUser);
        if (byIdentity.isPresent()) {
            return byIdentity;
        }
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }

        // Open Item 11: SSO links only to an existing or invited user; it never silently creates a tenant.
        return userRepo.findByEmailIgnoreCase(email).map(user -> {
            if (user.getStatus() == UserStatus.DISABLED) {
                return user;
            }
            if (user.getStatus() == UserStatus.INVITED) {
                user.setStatus(UserStatus.ACTIVE);
                inviteRepo.findByEmailIgnoreCaseAndAcceptedAtIsNull(email)
                        .forEach(inv -> inv.setAcceptedAt(Instant.now()));
            }
            UserIdentity identity = new UserIdentity();
            identity.setUser(user);
            identity.setProvider(provider);
            identity.setProviderSubject(subject);
            identityRepo.save(identity);
            return user;
        });
    }

    private boolean isTenantActive(User user) {
        if (user.getTenantId() == null) {
            return true;
        }
        return tenantRepo.findById(user.getTenantId())
                .map(Tenant::getStatus)
                .map(s -> s == TenantStatus.ACTIVE)
                .orElse(false);
    }
}
