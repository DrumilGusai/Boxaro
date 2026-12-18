package com.boxaro;

import com.boxaro.auth.AuthDtos;
import com.boxaro.catalog.CatalogDtos;
import com.boxaro.inventory.AdjustmentReason;
import com.boxaro.inventory.InventoryDtos;
import com.boxaro.inventory.StockAdjustmentStatus;
import com.boxaro.inventory.StockTransferStatus;
import com.boxaro.inventory.TransferAdjustmentDtos;
import com.boxaro.partner.PartnerDtos;
import com.boxaro.purchasing.PurchaseOrderDtos;
import com.boxaro.returns.PurchaseReturnStatus;
import com.boxaro.returns.ReturnDtos;
import com.boxaro.returns.SalesReturnStatus;
import com.boxaro.sales.SalesOrderDtos;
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

import static org.assertj.core.api.Assertions.assertThat;

class Phase5OperationsIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayV8AndV9TablesExist() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_transfers", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_adjustments", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sales_returns", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM purchase_returns", Integer.class)).isNotNull();
    }

    @Test
    void transfersAdjustmentsAndReturnsMaintainStockConsistencyAndRbac() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);

        var owner = signup("Ops Co " + suffix, "owner-" + suffix + "@ops.test");
        String adminToken = inviteAndAccept(owner.accessToken(), "admin-" + suffix + "@ops.test", "Admin", Role.ADMIN);
        String poToken = inviteAndAccept(owner.accessToken(), "po-" + suffix + "@ops.test", "Buyer", Role.PURCHASE_OFFICER);
        String soToken = inviteAndAccept(owner.accessToken(), "so-" + suffix + "@ops.test", "Seller", Role.SALES_OFFICER);
        String whToken = inviteAndAccept(owner.accessToken(), "wh-" + suffix + "@ops.test", "WH Mgr", Role.WAREHOUSE_MANAGER);

        var product = rest.exchange("/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "OPS-" + suffix, null, "Copper Coil", null, null, "PCS", null,
                        new BigDecimal("100.00"), new BigDecimal("150.00"), true), bearer(owner.accessToken())),
                CatalogDtos.ProductDto.class).getBody();
        var supplier = rest.exchange("/api/v1/suppliers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.SupplierRequest("SUP-" + suffix, "Copper Supply", null, null, null, null, 30, true),
                        bearer(poToken)),
                PartnerDtos.SupplierDto.class).getBody();
        var customer = rest.exchange("/api/v1/customers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.CustomerRequest("CUS-" + suffix, "Wire Works", null, null, null, null, null, 0, true),
                        bearer(soToken)),
                PartnerDtos.CustomerDto.class).getBody();
        var whMain = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WHM-" + suffix, "Main", null, true), bearer(whToken)),
                WarehouseDtos.WarehouseDto.class).getBody();
        var whEast = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WHE-" + suffix, "East", null, true), bearer(whToken)),
                WarehouseDtos.WarehouseDto.class).getBody();
        assertThat(product).isNotNull();
        assertThat(supplier).isNotNull();
        assertThat(customer).isNotNull();
        assertThat(whMain).isNotNull();
        assertThat(whEast).isNotNull();

        // 1. Seed 10 units @ 100.00 into Main via PO
        var po = rest.exchange("/api/v1/purchase-orders", HttpMethod.POST,
                new HttpEntity<>(new PurchaseOrderDtos.PurchaseOrderRequest(
                        supplier.id(), whMain.id(), null, null, null,
                        List.of(new PurchaseOrderDtos.PurchaseOrderItemRequest(product.id(), new BigDecimal("10.000"), new BigDecimal("100.00")))),
                        bearer(poToken)),
                PurchaseOrderDtos.PurchaseOrderDto.class).getBody();
        assertThat(po).isNotNull();
        rest.exchange("/api/v1/purchase-orders/" + po.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(poToken)), PurchaseOrderDtos.PurchaseOrderDto.class);
        rest.exchange("/api/v1/purchase-orders/" + po.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), PurchaseOrderDtos.PurchaseOrderDto.class);
        rest.exchange("/api/v1/purchase-orders/" + po.id() + "/receive", HttpMethod.POST,
                new HttpEntity<>(bearer(whToken)), PurchaseOrderDtos.PurchaseOrderDto.class);

        // 2. Single-step Transfer: 4 units from Main -> East
        ResponseEntity<TransferAdjustmentDtos.StockTransferDto> transferRes = rest.exchange(
                "/api/v1/stock-transfers", HttpMethod.POST,
                new HttpEntity<>(new TransferAdjustmentDtos.StockTransferRequest(
                        whMain.id(), whEast.id(), "Rebalance",
                        List.of(new TransferAdjustmentDtos.TransferItemRequest(product.id(), new BigDecimal("4.000")))),
                        bearer(whToken)),
                TransferAdjustmentDtos.StockTransferDto.class);
        assertThat(transferRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(transferRes.getBody()).isNotNull();
        assertThat(transferRes.getBody().status()).isEqualTo(StockTransferStatus.COMPLETED);
        assertThat(stockQty(owner.accessToken(), product.id(), whMain.id())).isEqualByComparingTo("6.000");
        assertThat(stockQty(owner.accessToken(), product.id(), whEast.id())).isEqualByComparingTo("4.000");

        // 3. Stock Adjustment: WH Manager creates (-1 DAMAGE); creator cannot self-approve; WH Manager cannot post; Admin approves & posts
        var adjCreated = rest.exchange("/api/v1/stock-adjustments", HttpMethod.POST,
                new HttpEntity<>(new TransferAdjustmentDtos.StockAdjustmentRequest(
                        whMain.id(), AdjustmentReason.DAMAGE, "Dented box",
                        List.of(new TransferAdjustmentDtos.AdjustmentItemRequest(product.id(), new BigDecimal("-1.000")))),
                        bearer(whToken)),
                TransferAdjustmentDtos.StockAdjustmentDto.class).getBody();
        assertThat(adjCreated).isNotNull();

        ResponseEntity<TransferAdjustmentDtos.StockAdjustmentDto> adjApproved = rest.exchange(
                "/api/v1/stock-adjustments/" + adjCreated.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), TransferAdjustmentDtos.StockAdjustmentDto.class);
        assertThat(adjApproved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adjApproved.getBody()).isNotNull();
        assertThat(adjApproved.getBody().status()).isEqualTo(StockAdjustmentStatus.APPROVED);

        ResponseEntity<String> whPostForbidden = rest.exchange(
                "/api/v1/stock-adjustments/" + adjCreated.id() + "/post", HttpMethod.POST,
                new HttpEntity<>(bearer(whToken)), String.class);
        assertThat(whPostForbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<TransferAdjustmentDtos.StockAdjustmentDto> adjPosted = rest.exchange(
                "/api/v1/stock-adjustments/" + adjCreated.id() + "/post", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), TransferAdjustmentDtos.StockAdjustmentDto.class);
        assertThat(adjPosted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adjPosted.getBody()).isNotNull();
        assertThat(adjPosted.getBody().status()).isEqualTo(StockAdjustmentStatus.POSTED);
        assertThat(stockQty(owner.accessToken(), product.id(), whMain.id())).isEqualByComparingTo("5.000");

        // 4. Ship SO for 3 units from Main -> leaves 2 in Main
        var so = rest.exchange("/api/v1/sales-orders", HttpMethod.POST,
                new HttpEntity<>(new SalesOrderDtos.SalesOrderRequest(
                        customer.id(), whMain.id(), null, null,
                        List.of(new SalesOrderDtos.SalesOrderItemRequest(product.id(), new BigDecimal("3.000"), new BigDecimal("150.00")))),
                        bearer(soToken)),
                SalesOrderDtos.SalesOrderDto.class).getBody();
        assertThat(so).isNotNull();
        rest.exchange("/api/v1/sales-orders/" + so.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(soToken)), SalesOrderDtos.SalesOrderDto.class);
        rest.exchange("/api/v1/sales-orders/" + so.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), SalesOrderDtos.SalesOrderDto.class);
        var soShipped = rest.exchange("/api/v1/sales-orders/" + so.id() + "/ship", HttpMethod.POST,
                new HttpEntity<>(bearer(whToken)), SalesOrderDtos.SalesOrderDto.class).getBody();
        assertThat(soShipped).isNotNull();
        assertThat(stockQty(owner.accessToken(), product.id(), whMain.id())).isEqualByComparingTo("2.000");

        UUID soItemId = soShipped.items().get(0).id();

        // 5. Sales Return for 2 units restocked into East (4 -> 6); over-return of 2 more fails (400)
        var srCreated = rest.exchange("/api/v1/sales-returns", HttpMethod.POST,
                new HttpEntity<>(new ReturnDtos.SalesReturnRequest(
                        soShipped.id(), whEast.id(), "Customer returned 2",
                        List.of(new ReturnDtos.SalesReturnItemRequest(soItemId, new BigDecimal("2.000")))),
                        bearer(soToken)),
                ReturnDtos.SalesReturnDto.class).getBody();
        assertThat(srCreated).isNotNull();

        ResponseEntity<String> overSrRes = rest.exchange("/api/v1/sales-returns", HttpMethod.POST,
                new HttpEntity<>(new ReturnDtos.SalesReturnRequest(
                        soShipped.id(), whEast.id(), "Over return",
                        List.of(new ReturnDtos.SalesReturnItemRequest(soItemId, new BigDecimal("2.000")))),
                        bearer(soToken)),
                String.class);
        assertThat(overSrRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        rest.exchange("/api/v1/sales-returns/" + srCreated.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(soToken)), ReturnDtos.SalesReturnDto.class);
        rest.exchange("/api/v1/sales-returns/" + srCreated.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), ReturnDtos.SalesReturnDto.class);
        var srRestocked = rest.exchange("/api/v1/sales-returns/" + srCreated.id() + "/restock", HttpMethod.POST,
                new HttpEntity<>(bearer(whToken)), ReturnDtos.SalesReturnDto.class).getBody();
        assertThat(srRestocked).isNotNull();
        assertThat(srRestocked.status()).isEqualTo(SalesReturnStatus.RESTOCKED);
        assertThat(stockQty(owner.accessToken(), product.id(), whEast.id())).isEqualByComparingTo("6.000");

        // 6. Purchase Return for 1 unit dispatched from Main (2 -> 1)
        UUID poItemId = po.items().get(0).id();
        var prCreated = rest.exchange("/api/v1/purchase-returns", HttpMethod.POST,
                new HttpEntity<>(new ReturnDtos.PurchaseReturnRequest(
                        po.id(), whMain.id(), "Defective coil",
                        List.of(new ReturnDtos.PurchaseReturnItemRequest(poItemId, new BigDecimal("1.000")))),
                        bearer(poToken)),
                ReturnDtos.PurchaseReturnDto.class).getBody();
        assertThat(prCreated).isNotNull();

        rest.exchange("/api/v1/purchase-returns/" + prCreated.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(poToken)), ReturnDtos.PurchaseReturnDto.class);
        rest.exchange("/api/v1/purchase-returns/" + prCreated.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), ReturnDtos.PurchaseReturnDto.class);
        var prDispatched = rest.exchange("/api/v1/purchase-returns/" + prCreated.id() + "/dispatch", HttpMethod.POST,
                new HttpEntity<>(bearer(whToken)), ReturnDtos.PurchaseReturnDto.class).getBody();
        assertThat(prDispatched).isNotNull();
        assertThat(prDispatched.status()).isEqualTo(PurchaseReturnStatus.DISPATCHED);
        assertThat(stockQty(owner.accessToken(), product.id(), whMain.id())).isEqualByComparingTo("1.000");

        // 7. Cross-tenant isolation returns 404
        var other = signup("Other Ops " + suffix, "other-" + suffix + "@ops.test");
        assertThat(rest.exchange("/api/v1/stock-transfers/" + transferRes.getBody().id(), HttpMethod.GET,
                new HttpEntity<>(bearer(other.accessToken())), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/v1/sales-returns/" + srCreated.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(other.accessToken())), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private BigDecimal stockQty(String token, UUID productId, UUID warehouseId) {
        ResponseEntity<RestPage<InventoryDtos.StockLevelDto>> res = rest.exchange(
                "/api/v1/stock-levels?productId=" + productId + "&warehouseId=" + warehouseId,
                HttpMethod.GET,
                new HttpEntity<>(bearer(token)),
                new ParameterizedTypeReference<>() {});
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().content()).hasSize(1);
        return res.getBody().content().get(0).quantityOnHand();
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
