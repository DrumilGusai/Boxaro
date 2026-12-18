package com.boxaro;

import com.boxaro.audit.AuditDtos;
import com.boxaro.auth.AuthDtos;
import com.boxaro.billing.BillingDtos;
import com.boxaro.billing.InvoiceType;
import com.boxaro.billing.PaymentMethod;
import com.boxaro.catalog.CatalogDtos;
import com.boxaro.inventory.InventoryDtos;
import com.boxaro.partner.PartnerDtos;
import com.boxaro.purchasing.PurchaseOrderDtos;
import com.boxaro.reporting.ReportingDtos;
import com.boxaro.sales.SalesOrderDtos;
import com.boxaro.tenant.TenantDtos;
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
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class Phase8ReportingAuditIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayV12AuditLogsTableExists() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Integer.class)).isNotNull();
    }

    @Test
    void dashboardReportsCsvPdfExportsAuditLogsAndTenantIsolationWorkEndToEnd() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        var owner = signup("Rep Co " + suffix, "owner-" + suffix + "@rep.test");
        String adminToken = inviteAndAccept(owner.accessToken(), "admin-" + suffix + "@rep.test", "Admin", Role.ADMIN);
        String acctToken = inviteAndAccept(owner.accessToken(), "acct-" + suffix + "@rep.test", "Acct", Role.ACCOUNTANT);
        String viewerToken = inviteAndAccept(owner.accessToken(), "viewer-" + suffix + "@rep.test", "Viewer", Role.VIEWER);

        var tax = rest.exchange("/api/v1/tax-rates", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.TaxRateRequest("GST 10%", new BigDecimal("10.00"), true),
                        bearer(owner.accessToken())),
                CatalogDtos.TaxRateDto.class).getBody();
        var product = rest.exchange("/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "REP-" + suffix, null, "Linen Shirt", null, null, "PCS", tax.id(),
                        new BigDecimal("100.00"), new BigDecimal("180.00"), true), bearer(owner.accessToken())),
                CatalogDtos.ProductDto.class).getBody();
        var supplier = rest.exchange("/api/v1/suppliers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.SupplierRequest("SUP-" + suffix, "Mill Co", null, null, null, null, 30, true),
                        bearer(owner.accessToken())),
                PartnerDtos.SupplierDto.class).getBody();
        var customer = rest.exchange("/api/v1/customers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.CustomerRequest("CUS-" + suffix, "Retail Co", null, null, null, null, null, 15, true),
                        bearer(owner.accessToken())),
                PartnerDtos.CustomerDto.class).getBody();
        var wh = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WH-" + suffix, "Main", null, true),
                        bearer(owner.accessToken())),
                WarehouseDtos.WarehouseDto.class).getBody();
        assertThat(product).isNotNull();
        assertThat(supplier).isNotNull();
        assertThat(customer).isNotNull();
        assertThat(wh).isNotNull();

        // PO: 10 units @ 100.00 + 10% tax = 1100.00
        var po = rest.exchange("/api/v1/purchase-orders", HttpMethod.POST,
                new HttpEntity<>(new PurchaseOrderDtos.PurchaseOrderRequest(
                        supplier.id(), wh.id(), LocalDate.now(), null, null,
                        List.of(new PurchaseOrderDtos.PurchaseOrderItemRequest(product.id(), new BigDecimal("10.000"), new BigDecimal("100.00")))),
                        bearer(owner.accessToken())),
                PurchaseOrderDtos.PurchaseOrderDto.class).getBody();
        assertThat(po).isNotNull();
        rest.exchange("/api/v1/purchase-orders/" + po.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(owner.accessToken())), PurchaseOrderDtos.PurchaseOrderDto.class);
        rest.exchange("/api/v1/purchase-orders/" + po.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), PurchaseOrderDtos.PurchaseOrderDto.class);
        rest.exchange("/api/v1/purchase-orders/" + po.id() + "/receive", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), PurchaseOrderDtos.PurchaseOrderDto.class);

        // Set threshold 5 -> 10 > 5, then ship 6 -> 4 <= 5 (triggers low-stock report row)
        rest.exchange("/api/v1/stock-levels/thresholds", HttpMethod.PUT,
                new HttpEntity<>(new InventoryDtos.UpsertThresholdsRequest(
                        product.id(), wh.id(), new BigDecimal("5.000"), new BigDecimal("15.000")),
                        bearer(owner.accessToken())),
                InventoryDtos.StockLevelDto.class);

        // SO: 6 units @ 180.00 + 10% tax -> subtotal 1080.00, tax 108.00, grand 1188.00, cogs 600.00, margin 480.00
        var so = rest.exchange("/api/v1/sales-orders", HttpMethod.POST,
                new HttpEntity<>(new SalesOrderDtos.SalesOrderRequest(
                        customer.id(), wh.id(), LocalDate.now(), null,
                        List.of(new SalesOrderDtos.SalesOrderItemRequest(product.id(), new BigDecimal("6.000"), new BigDecimal("180.00")))),
                        bearer(owner.accessToken())),
                SalesOrderDtos.SalesOrderDto.class).getBody();
        assertThat(so).isNotNull();
        rest.exchange("/api/v1/sales-orders/" + so.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(owner.accessToken())), SalesOrderDtos.SalesOrderDto.class);
        rest.exchange("/api/v1/sales-orders/" + so.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), SalesOrderDtos.SalesOrderDto.class);
        rest.exchange("/api/v1/sales-orders/" + so.id() + "/ship", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), SalesOrderDtos.SalesOrderDto.class);

        // Sales invoice issued with partial payment 500.00 -> receivablesDue 688.00
        var inv = rest.exchange("/api/v1/invoices", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.CreateInvoiceRequest(
                        InvoiceType.SALES, so.id(), null, null, null, null, null, null, false, null), bearer(acctToken)),
                BillingDtos.InvoiceDto.class).getBody();
        assertThat(inv).isNotNull();
        rest.exchange("/api/v1/invoices/" + inv.id() + "/issue", HttpMethod.POST,
                new HttpEntity<>(bearer(acctToken)), BillingDtos.InvoiceDto.class);
        rest.exchange("/api/v1/invoices/" + inv.id() + "/payments", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.PaymentRequest(PaymentMethod.UPI, new BigDecimal("500.00"), "UPI-1", null),
                        bearer(acctToken)),
                BillingDtos.PaymentDto.class);

        // Dashboard
        ResponseEntity<ReportingDtos.DashboardDto> dashRes = rest.exchange(
                "/api/v1/dashboard", HttpMethod.GET, new HttpEntity<>(bearer(owner.accessToken())),
                ReportingDtos.DashboardDto.class);
        assertThat(dashRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        ReportingDtos.DashboardDto dash = dashRes.getBody();
        assertThat(dash).isNotNull();
        assertThat(dash.totalStockValue()).isEqualByComparingTo("400.00");
        assertThat(dash.salesThisMonth()).isEqualByComparingTo("1188.00");
        assertThat(dash.purchasesThisMonth()).isEqualByComparingTo("1100.00");
        assertThat(dash.receivablesDue()).isEqualByComparingTo("688.00");

        // JSON reports
        ResponseEntity<List<ReportingDtos.SalesSummaryRow>> salesRep = rest.exchange(
                "/api/v1/reports/sales-summary", HttpMethod.GET, new HttpEntity<>(bearer(acctToken)),
                new ParameterizedTypeReference<>() {});
        assertThat(salesRep.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(salesRep.getBody()).hasSize(1);
        assertThat(salesRep.getBody().get(0).cogsTotal()).isEqualByComparingTo("600.00");
        assertThat(salesRep.getBody().get(0).grossMargin()).isEqualByComparingTo("480.00");

        ResponseEntity<List<ReportingDtos.StockValuationRow>> valRep = rest.exchange(
                "/api/v1/reports/stock-valuation", HttpMethod.GET, new HttpEntity<>(bearer(owner.accessToken())),
                new ParameterizedTypeReference<>() {});
        assertThat(valRep.getBody()).hasSize(1);
        assertThat(valRep.getBody().get(0).totalValue()).isEqualByComparingTo("400.00");

        ResponseEntity<List<ReportingDtos.AgingRow>> arRep = rest.exchange(
                "/api/v1/reports/receivables-aging", HttpMethod.GET, new HttpEntity<>(bearer(acctToken)),
                new ParameterizedTypeReference<>() {});
        assertThat(arRep.getBody()).hasSize(1);
        assertThat(arRep.getBody().get(0).balanceDue()).isEqualByComparingTo("688.00");
        assertThat(arRep.getBody().get(0).bucket()).isEqualTo("CURRENT");

        // CSV & PDF exports
        ResponseEntity<byte[]> csvRes = rest.exchange(
                "/api/v1/reports/stock-valuation?format=csv", HttpMethod.GET,
                new HttpEntity<>(bearer(owner.accessToken())), byte[].class);
        assertThat(csvRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new String(csvRes.getBody(), StandardCharsets.UTF_8))
                .contains("SKU,Product,Unit,Warehouse,Qty on Hand,Avg Cost,Total Value")
                .contains("REP-" + suffix);

        ResponseEntity<byte[]> pdfRes = rest.exchange(
                "/api/v1/reports/sales-summary?format=pdf", HttpMethod.GET,
                new HttpEntity<>(bearer(acctToken)), byte[].class);
        assertThat(pdfRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new String(pdfRes.getBody(), 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");

        // Tenant settings: ADMIN cannot PUT (403), OWNER can PUT (200)
        var settingsUpdate = new TenantDtos.UpdateTenantSettingsRequest(
                "Rep Co " + suffix, "USD", true, 45, "Mumbai", "27ABCDE1234F1Z5", false);
        ResponseEntity<String> adminSettingsForbidden = rest.exchange(
                "/api/v1/tenant/settings", HttpMethod.PUT,
                new HttpEntity<>(settingsUpdate, bearer(adminToken)), String.class);
        assertThat(adminSettingsForbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<TenantDtos.TenantSettingsDto> ownerSettingsOk = rest.exchange(
                "/api/v1/tenant/settings", HttpMethod.PUT,
                new HttpEntity<>(settingsUpdate, bearer(owner.accessToken())), TenantDtos.TenantSettingsDto.class);
        assertThat(ownerSettingsOk.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ownerSettingsOk.getBody().allowNegativeStock()).isTrue();
        assertThat(ownerSettingsOk.getBody().currencyCode()).isEqualTo("USD");

        // Audit logs: VIEWER forbidden (403), ACCOUNTANT/OWNER allowed (200) + keyset pagination
        ResponseEntity<String> viewerAuditForbidden = rest.exchange(
                "/api/v1/audit-logs", HttpMethod.GET, new HttpEntity<>(bearer(viewerToken)), String.class);
        assertThat(viewerAuditForbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<AuditDtos.AuditLogPageDto> auditPage1 = rest.exchange(
                "/api/v1/audit-logs?limit=2", HttpMethod.GET, new HttpEntity<>(bearer(acctToken)),
                AuditDtos.AuditLogPageDto.class);
        assertThat(auditPage1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(auditPage1.getBody().items()).hasSize(2);
        assertThat(auditPage1.getBody().hasMore()).isTrue();

        ResponseEntity<AuditDtos.AuditLogPageDto> auditPage2 = rest.exchange(
                "/api/v1/audit-logs?limit=2&cursorCreatedAt=" + auditPage1.getBody().nextCursorCreatedAt()
                        + "&cursorId=" + auditPage1.getBody().nextCursorId(),
                HttpMethod.GET, new HttpEntity<>(bearer(acctToken)), AuditDtos.AuditLogPageDto.class);
        assertThat(auditPage2.getBody().items()).hasSize(2);
        assertThat(auditPage2.getBody().items().get(0).id())
                .isNotEqualTo(auditPage1.getBody().items().get(0).id());

        // Cross-tenant isolation
        var otherOwner = signup("Other Rep Co " + suffix, "other-" + suffix + "@rep.test");
        ReportingDtos.DashboardDto otherDash = rest.exchange(
                "/api/v1/dashboard", HttpMethod.GET, new HttpEntity<>(bearer(otherOwner.accessToken())),
                ReportingDtos.DashboardDto.class).getBody();
        assertThat(otherDash.totalStockValue()).isEqualByComparingTo("0");
        assertThat(rest.exchange("/api/v1/audit-logs", HttpMethod.GET,
                new HttpEntity<>(bearer(otherOwner.accessToken())), AuditDtos.AuditLogPageDto.class)
                .getBody().items()).isEmpty();
    }

    private AuthDtos.AuthResponse signup(String company, String email) {
        ResponseEntity<AuthDtos.AuthResponse> res = rest.postForEntity("/api/v1/signup",
                new AuthDtos.SignupRequest(company, null, "INR", "Owner", email, "StrongPass123!"),
                AuthDtos.AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return res.getBody();
    }

    private String inviteAndAccept(String ownerToken, String email, String fullName, Role role) {
        var inv = rest.exchange("/api/v1/users/invite", HttpMethod.POST,
                new HttpEntity<>(new UserDtos.InviteUserRequest(email, fullName, role), bearer(ownerToken)),
                UserDtos.InviteResponse.class).getBody();
        var auth = rest.postForEntity("/api/v1/users/invites/accept",
                new UserDtos.AcceptInviteRequest(inv.inviteToken(), fullName, "UserPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        return auth.accessToken();
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        return h;
    }
}
