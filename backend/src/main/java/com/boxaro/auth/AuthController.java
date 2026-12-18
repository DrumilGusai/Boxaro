package com.boxaro.auth;

import com.boxaro.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthDtos.AuthResponse signup(
            @Valid @RequestBody AuthDtos.SignupRequest req,
            HttpServletRequest httpReq) {
        return authService.signup(req, httpReq.getRemoteAddr());
    }

    @PostMapping("/auth/login")
    public AuthDtos.AuthResponse login(
            @Valid @RequestBody AuthDtos.LoginRequest req,
            HttpServletRequest httpReq) {
        return authService.login(req, httpReq.getRemoteAddr());
    }

    @PostMapping("/auth/refresh")
    public AuthDtos.AuthResponse refresh(@Valid @RequestBody AuthDtos.RefreshRequest req) {
        return authService.refresh(req);
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader,
            @RequestBody(required = false) AuthDtos.LogoutRequest req) {
        String accessToken = (authHeader != null && authHeader.startsWith("Bearer "))
                ? authHeader.substring(7).trim()
                : null;
        String refreshToken = req != null ? req.refreshToken() : null;
        authService.logout(accessToken, refreshToken);
    }

    @GetMapping("/auth/me")
    public AuthDtos.UserInfo me(@AuthenticationPrincipal UserPrincipal principal) {
        return new AuthDtos.UserInfo(
                principal.getId(),
                principal.getTenantId(),
                principal.getEmail(),
                principal.getFullName(),
                principal.getRole()
        );
    }
}
