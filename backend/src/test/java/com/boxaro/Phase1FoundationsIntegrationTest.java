package com.boxaro;

import com.boxaro.auth.AuthDtos;
import com.boxaro.user.Role;
import com.boxaro.user.UserDtos;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class Phase1FoundationsIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayV1AppliedAndDatabaseIsQueryable() {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM tenants", Integer.class);
        assertThat(count).isNotNull();
    }

    @Test
    void signupLoginRefreshLogoutAndInviteRoleEnforcementWorkEndToEnd() {
        // 1. Self-signup creates tenant + OWNER
        var signupReq = new AuthDtos.SignupRequest(
                "Acme Warehousing", null, "INR", "Alice Owner", "alice@acme.test", "StrongPass123!");
        ResponseEntity<AuthDtos.AuthResponse> signupRes =
                rest.postForEntity("/api/v1/signup", signupReq, AuthDtos.AuthResponse.class);

        assertThat(signupRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        AuthDtos.AuthResponse ownerAuth = signupRes.getBody();
        assertThat(ownerAuth).isNotNull();
        assertThat(ownerAuth.user().role()).isEqualTo(Role.OWNER);

        // 2. OWNER can list users (@PreAuthorize passes)
        ResponseEntity<String> usersRes = rest.exchange(
                "/api/v1/users", HttpMethod.GET,
                new HttpEntity<>(bearer(ownerAuth.accessToken())), String.class);
        assertThat(usersRes.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 3. OWNER invites a VIEWER
        var inviteReq = new UserDtos.InviteUserRequest("bob@acme.test", "Bob Viewer", Role.VIEWER);
        ResponseEntity<UserDtos.InviteResponse> inviteRes = rest.exchange(
                "/api/v1/users/invite", HttpMethod.POST,
                new HttpEntity<>(inviteReq, bearer(ownerAuth.accessToken())),
                UserDtos.InviteResponse.class);

        assertThat(inviteRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UserDtos.InviteResponse invite = inviteRes.getBody();
        assertThat(invite).isNotNull();

        // 4. VIEWER accepts invite -> receives active tokens
        var acceptReq = new UserDtos.AcceptInviteRequest(invite.inviteToken(), "Bob Viewer", "ViewerPass123!");
        ResponseEntity<AuthDtos.AuthResponse> acceptRes =
                rest.postForEntity("/api/v1/users/invites/accept", acceptReq, AuthDtos.AuthResponse.class);
        assertThat(acceptRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        AuthDtos.AuthResponse viewerAuth = acceptRes.getBody();
        assertThat(viewerAuth).isNotNull();
        assertThat(viewerAuth.user().role()).isEqualTo(Role.VIEWER);

        // 5. VIEWER is blocked (403) from OWNER/ADMIN user list
        ResponseEntity<String> forbiddenRes = rest.exchange(
                "/api/v1/users", HttpMethod.GET,
                new HttpEntity<>(bearer(viewerAuth.accessToken())), String.class);
        assertThat(forbiddenRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 6. Refresh-token rotation + reuse detection
        ResponseEntity<AuthDtos.AuthResponse> rotatedRes = rest.postForEntity(
                "/api/v1/auth/refresh",
                new AuthDtos.RefreshRequest(viewerAuth.refreshToken()),
                AuthDtos.AuthResponse.class);
        assertThat(rotatedRes.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> reuseRes = rest.postForEntity(
                "/api/v1/auth/refresh",
                new AuthDtos.RefreshRequest(viewerAuth.refreshToken()),
                String.class);
        assertThat(reuseRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Break-in detection must have persisted revocation of the active rotated token too
        AuthDtos.AuthResponse rotatedBody = rotatedRes.getBody();
        assertThat(rotatedBody).isNotNull();
        ResponseEntity<String> revokedChainRes = rest.postForEntity(
                "/api/v1/auth/refresh",
                new AuthDtos.RefreshRequest(rotatedBody.refreshToken()),
                String.class);
        assertThat(revokedChainRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // 7. Logout denylists the access token in Redis
        ResponseEntity<Void> logoutRes = rest.exchange(
                "/api/v1/auth/logout", HttpMethod.POST,
                new HttpEntity<>(new AuthDtos.LogoutRequest(null), bearer(ownerAuth.accessToken())),
                Void.class);
        assertThat(logoutRes.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<String> afterLogoutRes = rest.exchange(
                "/api/v1/auth/me", HttpMethod.GET,
                new HttpEntity<>(bearer(ownerAuth.accessToken())), String.class);
        assertThat(afterLogoutRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void crossTenantDisableReturns404() {
        var tenantA = rest.postForEntity("/api/v1/signup",
                new AuthDtos.SignupRequest("Alpha Co", null, "INR", "Owner A", "a@alpha.test", "StrongPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        var tenantB = rest.postForEntity("/api/v1/signup",
                new AuthDtos.SignupRequest("Beta Co", null, "INR", "Owner B", "b@beta.test", "StrongPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        assertThat(tenantA).isNotNull();
        assertThat(tenantB).isNotNull();

        UUID tenantBOwnerId = tenantB.user().id();
        ResponseEntity<String> crossTenantRes = rest.exchange(
                "/api/v1/users/" + tenantBOwnerId + "/disable", HttpMethod.POST,
                new HttpEntity<>(bearer(tenantA.accessToken())), String.class);
        assertThat(crossTenantRes.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
