package com.boxaro;

import com.boxaro.alert.AlertDtos;
import com.boxaro.alert.AlertStatus;
import com.boxaro.auth.AuthDtos;
import com.boxaro.catalog.CatalogDtos;
import com.boxaro.common.TenantContext;
import com.boxaro.inventory.InventoryDtos;
import com.boxaro.inventory.MovementType;
import com.boxaro.inventory.StockService;
import com.boxaro.notification.NotificationDtos;
import com.boxaro.user.Role;
import com.boxaro.user.UserDtos;
import com.boxaro.warehouse.WarehouseDtos;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class Phase7AlertsIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StockService stockService;

    @Test
    void flywayV11TablesExist() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM low_stock_alerts", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox", Integer.class)).isNotNull();
    }

    @Test
    void lowStockAlertLifecycleNotificationsOutboxAndTenantIsolationWorkEndToEnd() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String ownerEmail = "owner-" + suffix + "@alert.test";
        String buyerEmail = "buyer-" + suffix + "@alert.test";
        String viewerEmail = "viewer-" + suffix + "@alert.test";

        var owner = signup("Alert Co " + suffix, ownerEmail);
        String buyerToken = inviteAndAccept(owner.accessToken(), buyerEmail, "Buyer", Role.PURCHASE_OFFICER);
        String viewerToken = inviteAndAccept(owner.accessToken(), viewerEmail, "Viewer", Role.VIEWER);

        // Invites enqueue emails in email_outbox
        Integer inviteOutboxCount = jdbc.queryForObject(
                "SELECT count(*) FROM email_outbox WHERE tenant_id = ? AND to_address IN (?, ?)",
                Integer.class, owner.user().tenantId(), buyerEmail, viewerEmail);
        assertThat(inviteOutboxCount).isEqualTo(2);

        var product = rest.exchange("/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "ALT-" + suffix, null, "Cotton Yarn", null, null, "PCS", null,
                        new BigDecimal("50.00"), new BigDecimal("80.00"), true), bearer(owner.accessToken())),
                CatalogDtos.ProductDto.class).getBody();
        var wh = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WHA-" + suffix, "Main", null, true),
                        bearer(owner.accessToken())),
                WarehouseDtos.WarehouseDto.class).getBody();
        assertThat(product).isNotNull();
        assertThat(wh).isNotNull();

        // Seed 10 units and threshold 5 (10 > 5 -> no open alert yet)
        runInTenant(owner.user().tenantId(), () -> {
            stockService.receive(product.id(), wh.id(), new BigDecimal("10.000"),
                    new BigDecimal("50.0000"), MovementType.PURCHASE_RECEIPT, "SEED", UUID.randomUUID());
            return null;
        });

        ResponseEntity<InventoryDtos.StockLevelDto> thresholdRes = rest.exchange(
                "/api/v1/stock-levels/thresholds", HttpMethod.PUT,
                new HttpEntity<>(new InventoryDtos.UpsertThresholdsRequest(
                        product.id(), wh.id(), new BigDecimal("5.000"), new BigDecimal("12.000")),
                        bearer(owner.accessToken())),
                InventoryDtos.StockLevelDto.class);
        assertThat(thresholdRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listAlerts(owner.accessToken(), AlertStatus.OPEN)).isEmpty();

        // Issue 6 units -> balance drops to 4 <= 5 -> opens alert + notifies recipient roles + queues emails
        runInTenant(owner.user().tenantId(), () -> {
            stockService.issue(product.id(), wh.id(), new BigDecimal("6.000"), false,
                    MovementType.SALE_SHIPMENT, "SO_TEST", UUID.randomUUID());
            return null;
        });

        List<AlertDtos.LowStockAlertDto> openAlerts = listAlerts(owner.accessToken(), AlertStatus.OPEN);
        assertThat(openAlerts).hasSize(1);
        assertThat(openAlerts.get(0).productId()).isEqualTo(product.id());
        assertThat(openAlerts.get(0).warehouseId()).isEqualTo(wh.id());
        assertThat(openAlerts.get(0).quantityAtTrigger()).isEqualByComparingTo("4.000");
        assertThat(openAlerts.get(0).thresholdAtTrigger()).isEqualByComparingTo("5.000");
        assertThat(openAlerts.get(0).suggestedReorderQty()).isEqualByComparingTo("12.000");

        NotificationDtos.NotificationInboxDto ownerInbox = getInbox(owner.accessToken());
        assertThat(ownerInbox.unreadCount()).isEqualTo(1);
        assertThat(ownerInbox.items()).hasSize(1);
        assertThat(ownerInbox.items().get(0).type()).isEqualTo("LOW_STOCK");

        NotificationDtos.NotificationInboxDto buyerInbox = getInbox(buyerToken);
        assertThat(buyerInbox.unreadCount()).isEqualTo(1);
        assertThat(buyerInbox.items()).hasSize(1);

        // VIEWER is not an alert recipient role
        NotificationDtos.NotificationInboxDto viewerInbox = getInbox(viewerToken);
        assertThat(viewerInbox.unreadCount()).isZero();
        assertThat(viewerInbox.items()).isEmpty();

        Integer alertEmailCount = jdbc.queryForObject(
                "SELECT count(*) FROM email_outbox WHERE tenant_id = ? AND subject LIKE 'Low stock:%'",
                Integer.class, owner.user().tenantId());
        assertThat(alertEmailCount).isEqualTo(2);

        // Issuing another unit + manual sweep must NOT duplicate the OPEN alert
        runInTenant(owner.user().tenantId(), () -> {
            stockService.issue(product.id(), wh.id(), new BigDecimal("1.000"), false,
                    MovementType.SALE_SHIPMENT, "SO_TEST_2", UUID.randomUUID());
            return null;
        });
        ResponseEntity<Map<String, Integer>> sweepRes = rest.exchange(
                "/api/v1/alerts/sweep", HttpMethod.POST,
                new HttpEntity<>(bearer(owner.accessToken())),
                new ParameterizedTypeReference<>() {});
        assertThat(sweepRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(sweepRes.getBody()).containsEntry("evaluated", 1);
        assertThat(listAlerts(owner.accessToken(), AlertStatus.OPEN)).hasSize(1);
        assertThat(getInbox(owner.accessToken()).unreadCount()).isEqualTo(1);

        // Mark single notification read for owner and read-all for buyer
        UUID ownerNotifId = ownerInbox.items().get(0).id();
        ResponseEntity<NotificationDtos.NotificationDto> readRes = rest.exchange(
                "/api/v1/notifications/" + ownerNotifId + "/read", HttpMethod.POST,
                new HttpEntity<>(bearer(owner.accessToken())),
                NotificationDtos.NotificationDto.class);
        assertThat(readRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readRes.getBody()).isNotNull();
        assertThat(readRes.getBody().read()).isTrue();
        assertThat(getInbox(owner.accessToken()).unreadCount()).isZero();

        ResponseEntity<Void> readAllRes = rest.exchange(
                "/api/v1/notifications/read-all", HttpMethod.POST,
                new HttpEntity<>(bearer(buyerToken)),
                Void.class);
        assertThat(readAllRes.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(getInbox(buyerToken).unreadCount()).isZero();

        // Cross-tenant isolation: another tenant sees 0 alerts and gets 404 marking tenant A's notification
        var otherOwner = signup("Other Alert Co " + suffix, "other-" + suffix + "@alert.test");
        assertThat(listAlerts(otherOwner.accessToken(), null)).isEmpty();
        ResponseEntity<String> crossTenantRead = rest.exchange(
                "/api/v1/notifications/" + ownerNotifId + "/read", HttpMethod.POST,
                new HttpEntity<>(bearer(otherOwner.accessToken())),
                String.class);
        assertThat(crossTenantRead.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Replenish stock above threshold (3 + 10 = 13 > 5) -> alert resolves automatically
        runInTenant(owner.user().tenantId(), () -> {
            stockService.receive(product.id(), wh.id(), new BigDecimal("10.000"),
                    new BigDecimal("50.0000"), MovementType.PURCHASE_RECEIPT, "PO_REPLENISH", UUID.randomUUID());
            return null;
        });
        assertThat(listAlerts(owner.accessToken(), AlertStatus.OPEN)).isEmpty();
        List<AlertDtos.LowStockAlertDto> resolvedAlerts = listAlerts(owner.accessToken(), AlertStatus.RESOLVED);
        assertThat(resolvedAlerts).hasSize(1);
        assertThat(resolvedAlerts.get(0).resolvedAt()).isNotNull();
    }

    private List<AlertDtos.LowStockAlertDto> listAlerts(String token, AlertStatus status) {
        String url = status == null ? "/api/v1/alerts" : "/api/v1/alerts?status=" + status.name();
        ResponseEntity<RestPage<AlertDtos.LowStockAlertDto>> res = rest.exchange(
                url, HttpMethod.GET, new HttpEntity<>(bearer(token)),
                new ParameterizedTypeReference<>() {});
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        return res.getBody().content();
    }

    private NotificationDtos.NotificationInboxDto getInbox(String token) {
        ResponseEntity<NotificationDtos.NotificationInboxDto> res = rest.exchange(
                "/api/v1/notifications", HttpMethod.GET, new HttpEntity<>(bearer(token)),
                NotificationDtos.NotificationInboxDto.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        return res.getBody();
    }

    private AuthDtos.AuthResponse signup(String company, String email) {
        ResponseEntity<AuthDtos.AuthResponse> res = rest.postForEntity("/api/v1/signup",
                new AuthDtos.SignupRequest(company, null, "INR", "Owner", email, "StrongPass123!"),
                AuthDtos.AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(res.getBody()).isNotNull();
        return res.getBody();
    }

    private String inviteAndAccept(String ownerToken, String email, String fullName, Role role) {
        var inv = rest.exchange("/api/v1/users/invite", HttpMethod.POST,
                new HttpEntity<>(new UserDtos.InviteUserRequest(email, fullName, role), bearer(ownerToken)),
                UserDtos.InviteResponse.class).getBody();
        assertThat(inv).isNotNull();
        var auth = rest.postForEntity("/api/v1/users/invites/accept",
                new UserDtos.AcceptInviteRequest(inv.inviteToken(), fullName, "UserPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        assertThat(auth).isNotNull();
        return auth.accessToken();
    }

    private <T> T runInTenant(UUID tenantId, java.util.function.Supplier<T> fn) {
        TenantContext.set(tenantId);
        try {
            return fn.get();
        } finally {
            TenantContext.clear();
        }
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        return h;
    }

    private record RestPage<T>(List<T> content, long totalElements, int totalPages, int number, int size) {
    }
}
