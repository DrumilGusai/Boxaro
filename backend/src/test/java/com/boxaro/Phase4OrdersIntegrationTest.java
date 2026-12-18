package com.boxaro;

import com.boxaro.auth.AuthDtos;
import com.boxaro.catalog.CatalogDtos;
import com.boxaro.inventory.InventoryDtos;
import com.boxaro.partner.PartnerDtos;
import com.boxaro.purchasing.PurchaseOrderDtos;
import com.boxaro.purchasing.PurchaseOrderStatus;
import com.boxaro.sales.SalesOrderDtos;
import com.boxaro.sales.SalesOrderStatus;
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
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class Phase4OrdersIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayV5ThroughV7TablesExist() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM document_sequences", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM purchase_orders", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sales_orders", Integer.class)).isNotNull();
    }

    @Test
    void purchaseAndSalesOrderWorkflowsEnforceCreatorGuardTaxAndStockConsistency() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);

        // 1. Signup Owner + invite Admin, Purchase Officer, Sales Officer, Warehouse Manager
        var owner = signup("Orders Co " + suffix, "owner-" + suffix + "@orders.test");
        String adminToken = inviteAndAccept(owner.accessToken(), "admin-" + suffix + "@orders.test", "Admin", Role.ADMIN);
        String poOfficerToken = inviteAndAccept(owner.accessToken(), "po-" + suffix + "@orders.test", "Buyer", Role.PURCHASE_OFFICER);
        String soOfficerToken = inviteAndAccept(owner.accessToken(), "so-" + suffix + "@orders.test", "Seller", Role.SALES_OFFICER);
        String whManagerToken = inviteAndAccept(owner.accessToken(), "wh-" + suffix + "@orders.test", "WH Mgr", Role.WAREHOUSE_MANAGER);

        // 2. Setup tax rate (18%), product, supplier, customer, warehouse
        var taxRate = rest.exchange("/api/v1/tax-rates", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.TaxRateRequest("GST 18%", new BigDecimal("18.00"), true),
                        bearer(owner.accessToken())),
                CatalogDtos.TaxRateDto.class).getBody();
        assertThat(taxRate).isNotNull();

        var product = rest.exchange("/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "ORD-" + suffix, null, "Steel Bolt", null, null, "PCS", taxRate.id(),
                        new BigDecimal("100.00"), new BigDecimal("150.00"), true), bearer(owner.accessToken())),
                CatalogDtos.ProductDto.class).getBody();
        var supplier = rest.exchange("/api/v1/suppliers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.SupplierRequest("SUP-" + suffix, "Steel Corp", null, null, null, null, 30, true),
                        bearer(poOfficerToken)),
                PartnerDtos.SupplierDto.class).getBody();
        var customer = rest.exchange("/api/v1/customers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.CustomerRequest("CUS-" + suffix, "Build Ltd", null, null, null, null, null, 0, true),
                        bearer(soOfficerToken)),
                PartnerDtos.CustomerDto.class).getBody();
        var warehouse = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WH-" + suffix, "Central WH", null, true),
                        bearer(whManagerToken)),
                WarehouseDtos.WarehouseDto.class).getBody();
        assertThat(product).isNotNull();
        assertThat(supplier).isNotNull();
        assertThat(customer).isNotNull();
        assertThat(warehouse).isNotNull();

        // 3. Purchase Officer creates PO for 10 units @ 100.00 (+18% tax = 1180.00), submits
        var poReq = new PurchaseOrderDtos.PurchaseOrderRequest(
                supplier.id(), warehouse.id(), null, null, "Initial restock",
                List.of(new PurchaseOrderDtos.PurchaseOrderItemRequest(product.id(), new BigDecimal("10.000"), new BigDecimal("100.00"))));
        ResponseEntity<PurchaseOrderDtos.PurchaseOrderDto> poCreated = rest.exchange(
                "/api/v1/purchase-orders", HttpMethod.POST,
                new HttpEntity<>(poReq, bearer(poOfficerToken)),
                PurchaseOrderDtos.PurchaseOrderDto.class);
        assertThat(poCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        PurchaseOrderDtos.PurchaseOrderDto po = poCreated.getBody();
        assertThat(po).isNotNull();
        assertThat(po.poNo()).startsWith("PO-");
        assertThat(po.grandTotal()).isEqualByComparingTo("1180.00");

        rest.exchange("/api/v1/purchase-orders/" + po.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(poOfficerToken)), PurchaseOrderDtos.PurchaseOrderDto.class);

        // Admin approves PO -> WH Manager receives PO
        ResponseEntity<PurchaseOrderDtos.PurchaseOrderDto> poApproved = rest.exchange(
                "/api/v1/purchase-orders/" + po.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), PurchaseOrderDtos.PurchaseOrderDto.class);
        assertThat(poApproved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(poApproved.getBody()).isNotNull();
        assertThat(poApproved.getBody().status()).isEqualTo(PurchaseOrderStatus.APPROVED);

        ResponseEntity<PurchaseOrderDtos.PurchaseOrderDto> poReceived = rest.exchange(
                "/api/v1/purchase-orders/" + po.id() + "/receive", HttpMethod.POST,
                new HttpEntity<>(bearer(whManagerToken)), PurchaseOrderDtos.PurchaseOrderDto.class);
        assertThat(poReceived.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(poReceived.getBody()).isNotNull();
        assertThat(poReceived.getBody().status()).isEqualTo(PurchaseOrderStatus.RECEIVED);

        // Verify stock level is 10.000 @ 100.0000
        ResponseEntity<RestPage<InventoryDtos.StockLevelDto>> levels = rest.exchange(
                "/api/v1/stock-levels?productId=" + product.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(owner.accessToken())),
                new ParameterizedTypeReference<>() {});
        assertThat(levels.getBody()).isNotNull();
        assertThat(levels.getBody().content()).hasSize(1);
        assertThat(levels.getBody().content().get(0).quantityOnHand()).isEqualByComparingTo("10.000");

        // 4. Owner creates a PO and tries to self-approve -> 403 Forbidden (creator cannot approve)
        var ownerPo = rest.exchange("/api/v1/purchase-orders", HttpMethod.POST,
                new HttpEntity<>(poReq, bearer(owner.accessToken())),
                PurchaseOrderDtos.PurchaseOrderDto.class).getBody();
        assertThat(ownerPo).isNotNull();
        rest.exchange("/api/v1/purchase-orders/" + ownerPo.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(owner.accessToken())), PurchaseOrderDtos.PurchaseOrderDto.class);

        ResponseEntity<String> selfApproveRes = rest.exchange(
                "/api/v1/purchase-orders/" + ownerPo.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(owner.accessToken())), String.class);
        assertThat(selfApproveRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 5. Reject & edit PO flow
        ResponseEntity<PurchaseOrderDtos.PurchaseOrderDto> rejectedPo = rest.exchange(
                "/api/v1/purchase-orders/" + ownerPo.id() + "/reject", HttpMethod.POST,
                new HttpEntity<>(new PurchaseOrderDtos.RejectRequest("Wrong price"), bearer(adminToken)),
                PurchaseOrderDtos.PurchaseOrderDto.class);
        assertThat(rejectedPo.getBody()).isNotNull();
        assertThat(rejectedPo.getBody().status()).isEqualTo(PurchaseOrderStatus.REJECTED);

        ResponseEntity<PurchaseOrderDtos.PurchaseOrderDto> editedPo = rest.exchange(
                "/api/v1/purchase-orders/" + ownerPo.id(), HttpMethod.PUT,
                new HttpEntity<>(poReq, bearer(owner.accessToken())),
                PurchaseOrderDtos.PurchaseOrderDto.class);
        assertThat(editedPo.getBody()).isNotNull();
        assertThat(editedPo.getBody().status()).isEqualTo(PurchaseOrderStatus.DRAFT);

        // 6. Sales Order: Sales Officer creates SO for 12 units (exceeds 10), submits, Admin approves (gets stockWarning), WH ships -> 422
        var overSo = rest.exchange("/api/v1/sales-orders", HttpMethod.POST,
                new HttpEntity<>(new SalesOrderDtos.SalesOrderRequest(
                        customer.id(), warehouse.id(), null, "Oversized order",
                        List.of(new SalesOrderDtos.SalesOrderItemRequest(product.id(), new BigDecimal("12.000"), new BigDecimal("150.00")))),
                        bearer(soOfficerToken)),
                SalesOrderDtos.SalesOrderDto.class).getBody();
        assertThat(overSo).isNotNull();
        assertThat(overSo.soNo()).startsWith("SO-");

        rest.exchange("/api/v1/sales-orders/" + overSo.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(soOfficerToken)), SalesOrderDtos.SalesOrderDto.class);

        ResponseEntity<SalesOrderDtos.SalesOrderDto> overApproved = rest.exchange(
                "/api/v1/sales-orders/" + overSo.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), SalesOrderDtos.SalesOrderDto.class);
        assertThat(overApproved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(overApproved.getBody()).isNotNull();
        assertThat(overApproved.getBody().stockWarnings()).isNotEmpty();

        ResponseEntity<String> overShipFail = rest.exchange(
                "/api/v1/sales-orders/" + overSo.id() + "/ship", HttpMethod.POST,
                new HttpEntity<>(bearer(whManagerToken)), String.class);
        assertThat(overShipFail.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        // 7. Valid SO for 4 units -> concurrent double-ship race: exactly 1 succeeds (200), 1 gets 409 Conflict!
        var validSo = rest.exchange("/api/v1/sales-orders", HttpMethod.POST,
                new HttpEntity<>(new SalesOrderDtos.SalesOrderRequest(
                        customer.id(), warehouse.id(), null, "Normal order",
                        List.of(new SalesOrderDtos.SalesOrderItemRequest(product.id(), new BigDecimal("4.000"), new BigDecimal("150.00")))),
                        bearer(soOfficerToken)),
                SalesOrderDtos.SalesOrderDto.class).getBody();
        assertThat(validSo).isNotNull();

        rest.exchange("/api/v1/sales-orders/" + validSo.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(soOfficerToken)), SalesOrderDtos.SalesOrderDto.class);
        rest.exchange("/api/v1/sales-orders/" + validSo.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), SalesOrderDtos.SalesOrderDto.class);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Callable<HttpStatus> shipCall = () -> {
            ready.countDown();
            go.await(10, TimeUnit.SECONDS);
            ResponseEntity<String> res = rest.exchange(
                    "/api/v1/sales-orders/" + validSo.id() + "/ship", HttpMethod.POST,
                    new HttpEntity<>(bearer(whManagerToken)), String.class);
            return HttpStatus.valueOf(res.getStatusCode().value());
        };
        Future<HttpStatus> s1 = pool.submit(shipCall);
        Future<HttpStatus> s2 = pool.submit(shipCall);
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        List<HttpStatus> statuses = List.of(s1.get(15, TimeUnit.SECONDS), s2.get(15, TimeUnit.SECONDS));
        pool.shutdown();
        assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);

        // Stock must be 6.000 (deducted once, not twice) and COGS unitCostAtSale == 100.0000
        ResponseEntity<SalesOrderDtos.SalesOrderDto> shippedSo = rest.exchange(
                "/api/v1/sales-orders/" + validSo.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(owner.accessToken())), SalesOrderDtos.SalesOrderDto.class);
        assertThat(shippedSo.getBody()).isNotNull();
        assertThat(shippedSo.getBody().status()).isEqualTo(SalesOrderStatus.SHIPPED);
        assertThat(shippedSo.getBody().items().get(0).unitCostAtSale()).isEqualByComparingTo("100.0000");

        ResponseEntity<RestPage<InventoryDtos.StockLevelDto>> levelsAfter = rest.exchange(
                "/api/v1/stock-levels?productId=" + product.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(owner.accessToken())),
                new ParameterizedTypeReference<>() {});
        assertThat(levelsAfter.getBody()).isNotNull();
        assertThat(levelsAfter.getBody().content().get(0).quantityOnHand()).isEqualByComparingTo("6.000");

        // 8. Cross-tenant isolation returns 404
        var otherTenant = signup("Other Orders " + suffix, "other-" + suffix + "@orders.test");
        ResponseEntity<String> crossTenantPo = rest.exchange(
                "/api/v1/purchase-orders/" + po.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(otherTenant.accessToken())), String.class);
        assertThat(crossTenantPo.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private AuthDtos.AuthResponse signup(String company, String email) {
        AuthDtos.AuthResponse body = rest.postForEntity(
                "/api/v1/signup",
                new AuthDtos.SignupRequest(company, null, "INR", "Owner", email, "StrongPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        assertThat(body).isNotNull();
        return body;
    }

    private String inviteAndAccept(String ownerToken, String email, String name, Role role) {
        var invite = rest.exchange("/api/v1/users/invite", HttpMethod.POST,
                new HttpEntity<>(new UserDtos.InviteUserRequest(email, name, role), bearer(ownerToken)),
                UserDtos.InviteResponse.class).getBody();
        assertThat(invite).isNotNull();
        var auth = rest.postForEntity("/api/v1/users/invites/accept",
                new UserDtos.AcceptInviteRequest(invite.inviteToken(), name, "UserPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        assertThat(auth).isNotNull();
        return auth.accessToken();
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        return h;
    }

    private record RestPage<T>(List<T> content, long totalElements, int totalPages, int number, int size) {
    }
}
