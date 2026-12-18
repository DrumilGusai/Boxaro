package com.boxaro;

import com.boxaro.auth.AuthDtos;
import com.boxaro.billing.BillingDtos;
import com.boxaro.billing.CreditNoteStatus;
import com.boxaro.billing.CreditNoteType;
import com.boxaro.billing.InvoiceStatus;
import com.boxaro.billing.InvoiceType;
import com.boxaro.billing.PaymentDirection;
import com.boxaro.billing.PaymentMethod;
import com.boxaro.catalog.CatalogDtos;
import com.boxaro.partner.PartnerDtos;
import com.boxaro.purchasing.PurchaseOrderDtos;
import com.boxaro.returns.ReturnDtos;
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
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class Phase6BillingIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayV10TablesExist() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM invoices", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM invoice_items", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payments", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM credit_notes", Integer.class)).isNotNull();
    }

    @Test
    void invoicesPaymentsCreditNotesAndExportsWorkEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);

        var owner = signup("Bill Co " + suffix, "owner-" + suffix + "@bill.test");
        String adminToken = inviteAndAccept(owner.accessToken(), "admin-" + suffix + "@bill.test", "Admin", Role.ADMIN);
        String acctToken = inviteAndAccept(owner.accessToken(), "acct-" + suffix + "@bill.test", "Accountant", Role.ACCOUNTANT);
        String poToken = inviteAndAccept(owner.accessToken(), "po-" + suffix + "@bill.test", "Buyer", Role.PURCHASE_OFFICER);
        String soToken = inviteAndAccept(owner.accessToken(), "so-" + suffix + "@bill.test", "Seller", Role.SALES_OFFICER);
        String whToken = inviteAndAccept(owner.accessToken(), "wh-" + suffix + "@bill.test", "WH Mgr", Role.WAREHOUSE_MANAGER);

        var tax = rest.exchange("/api/v1/tax-rates", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.TaxRateRequest("GST 18%", new BigDecimal("18.00"), true),
                        bearer(owner.accessToken())),
                CatalogDtos.TaxRateDto.class).getBody();
        assertThat(tax).isNotNull();

        var product = rest.exchange("/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "BIL-" + suffix, null, "Valve", null, null, "PCS", tax.id(),
                        new BigDecimal("100.00"), new BigDecimal("200.00"), true), bearer(owner.accessToken())),
                CatalogDtos.ProductDto.class).getBody();
        var supplier = rest.exchange("/api/v1/suppliers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.SupplierRequest("SUP-" + suffix, "Valve Supply", null, null, null, null, 30, true),
                        bearer(poToken)),
                PartnerDtos.SupplierDto.class).getBody();
        var customer = rest.exchange("/api/v1/customers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.CustomerRequest("CUS-" + suffix, "Pipe Co", null, null, null, null, null, 15, true),
                        bearer(soToken)),
                PartnerDtos.CustomerDto.class).getBody();
        var wh = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WH-" + suffix, "Main", null, true), bearer(whToken)),
                WarehouseDtos.WarehouseDto.class).getBody();
        assertThat(product).isNotNull();
        assertThat(supplier).isNotNull();
        assertThat(customer).isNotNull();
        assertThat(wh).isNotNull();

        // 1. Seed 10 units via PO -> Receive -> Create Purchase Bill
        var po = rest.exchange("/api/v1/purchase-orders", HttpMethod.POST,
                new HttpEntity<>(new PurchaseOrderDtos.PurchaseOrderRequest(
                        supplier.id(), wh.id(), null, null, null,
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

        ResponseEntity<BillingDtos.InvoiceDto> billRes = rest.exchange("/api/v1/invoices", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.CreateInvoiceRequest(
                        InvoiceType.PURCHASE_BILL, null, po.id(), null, null, "SUP-INV-99",
                        null, null, true, null), bearer(acctToken)),
                BillingDtos.InvoiceDto.class);
        assertThat(billRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(billRes.getBody()).isNotNull();
        assertThat(billRes.getBody().grandTotal()).isEqualByComparingTo("1180.00");

        // 2. Ship two Sales Orders (SO1: 4 units -> 944.00, SO2: 2 units -> 472.00)
        var so1 = createAndShipSo(soToken, adminToken, whToken, customer.id(), wh.id(), product.id(), "4.000", "200.00");
        var so2 = createAndShipSo(soToken, adminToken, whToken, customer.id(), wh.id(), product.id(), "2.000", "200.00");

        // Sales invoice from SO1 (grandTotal = 4 * 200 * 1.18 = 944.00)
        var inv1 = rest.exchange("/api/v1/invoices", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.CreateInvoiceRequest(
                        InvoiceType.SALES, so1.id(), null, null, null, null, null, null, true, null),
                        bearer(acctToken)),
                BillingDtos.InvoiceDto.class).getBody();
        assertThat(inv1).isNotNull();
        assertThat(inv1.grandTotal()).isEqualByComparingTo("944.00");
        assertThat(inv1.balanceDue()).isEqualByComparingTo("944.00");

        // Partial payment 500.00 via UPI
        var p1 = rest.exchange("/api/v1/invoices/" + inv1.id() + "/payments", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.PaymentRequest(PaymentMethod.UPI, new BigDecimal("500.00"), "UPI-123", null),
                        bearer(acctToken)),
                BillingDtos.PaymentDto.class);
        assertThat(p1.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(p1.getBody()).isNotNull();
        assertThat(p1.getBody().direction()).isEqualTo(PaymentDirection.RECEIVED);

        // Overpayment > remaining 444.00 fails (400)
        assertThat(rest.exchange("/api/v1/invoices/" + inv1.id() + "/payments", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.PaymentRequest(PaymentMethod.CASH, new BigDecimal("500.00"), null, null),
                        bearer(acctToken)),
                String.class).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Concurrent final payment race on remaining 444.00 -> 1 succeeds (201), 1 rejected (409)
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Callable<HttpStatus> payFinal = () -> {
            ready.countDown();
            go.await(10, TimeUnit.SECONDS);
            ResponseEntity<String> r = rest.exchange("/api/v1/invoices/" + inv1.id() + "/payments", HttpMethod.POST,
                    new HttpEntity<>(new BillingDtos.PaymentRequest(PaymentMethod.BANK_TRANSFER, new BigDecimal("444.00"), "NEFT-1", null),
                            bearer(acctToken)),
                    String.class);
            return HttpStatus.valueOf(r.getStatusCode().value());
        };
        Future<HttpStatus> f1 = pool.submit(payFinal);
        Future<HttpStatus> f2 = pool.submit(payFinal);
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        List<HttpStatus> payStatuses = List.of(f1.get(15, TimeUnit.SECONDS), f2.get(15, TimeUnit.SECONDS));
        pool.shutdown();
        assertThat(payStatuses).containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);

        var inv1Paid = rest.exchange("/api/v1/invoices/" + inv1.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(acctToken)), BillingDtos.InvoiceDto.class).getBody();
        assertThat(inv1Paid).isNotNull();
        assertThat(inv1Paid.status()).isEqualTo(InvoiceStatus.PAID);
        assertThat(inv1Paid.balanceDue()).isEqualByComparingTo("0.00");

        // Voiding a paid invoice is rejected (409)
        assertThat(rest.exchange("/api/v1/invoices/" + inv1.id() + "/void", HttpMethod.POST,
                new HttpEntity<>(bearer(acctToken)), String.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // 3. Sales Return on SO1 (1 unit -> 236.00) -> Restock auto-issues CUSTOMER CreditNote -> Apply to SO2 invoice (472.00 -> 236.00 due)
        var sr = rest.exchange("/api/v1/sales-returns", HttpMethod.POST,
                new HttpEntity<>(new ReturnDtos.SalesReturnRequest(
                        so1.id(), wh.id(), "Returned 1 unit",
                        List.of(new ReturnDtos.SalesReturnItemRequest(so1.items().get(0).id(), new BigDecimal("1.000")))),
                        bearer(soToken)),
                ReturnDtos.SalesReturnDto.class).getBody();
        assertThat(sr).isNotNull();
        rest.exchange("/api/v1/sales-returns/" + sr.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(soToken)), ReturnDtos.SalesReturnDto.class);
        rest.exchange("/api/v1/sales-returns/" + sr.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), ReturnDtos.SalesReturnDto.class);
        rest.exchange("/api/v1/sales-returns/" + sr.id() + "/restock", HttpMethod.POST,
                new HttpEntity<>(bearer(whToken)), ReturnDtos.SalesReturnDto.class);

        ResponseEntity<RestPage<BillingDtos.CreditNoteDto>> cnPage = rest.exchange("/api/v1/credit-notes", HttpMethod.GET,
                new HttpEntity<>(bearer(acctToken)),
                new ParameterizedTypeReference<>() {});
        assertThat(cnPage.getBody()).isNotNull();
        assertThat(cnPage.getBody().content()).hasSize(1);
        BillingDtos.CreditNoteDto cn = cnPage.getBody().content().get(0);
        assertThat(cn.noteType()).isEqualTo(CreditNoteType.CUSTOMER);
        assertThat(cn.status()).isEqualTo(CreditNoteStatus.ISSUED);
        assertThat(cn.amount()).isEqualByComparingTo("236.00");

        var inv2 = rest.exchange("/api/v1/invoices", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.CreateInvoiceRequest(
                        InvoiceType.SALES, so2.id(), null, null, null, null, null, null, true, null),
                        bearer(acctToken)),
                BillingDtos.InvoiceDto.class).getBody();
        assertThat(inv2).isNotNull();
        assertThat(inv2.balanceDue()).isEqualByComparingTo("472.00");

        var appliedCn = rest.exchange("/api/v1/credit-notes/" + cn.id() + "/apply", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.ApplyCreditNoteRequest(inv2.id()), bearer(acctToken)),
                BillingDtos.CreditNoteDto.class).getBody();
        assertThat(appliedCn).isNotNull();
        assertThat(appliedCn.status()).isEqualTo(CreditNoteStatus.APPLIED);

        var inv2After = rest.exchange("/api/v1/invoices/" + inv2.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(acctToken)), BillingDtos.InvoiceDto.class).getBody();
        assertThat(inv2After).isNotNull();
        assertThat(inv2After.status()).isEqualTo(InvoiceStatus.PARTIALLY_PAID);
        assertThat(inv2After.creditApplied()).isEqualByComparingTo("236.00");
        assertThat(inv2After.balanceDue()).isEqualByComparingTo("236.00");

        // 4. PDF & CSV Exports
        ResponseEntity<byte[]> invPdf = rest.exchange("/api/v1/invoices/" + inv1.id() + "/pdf", HttpMethod.GET,
                new HttpEntity<>(bearer(acctToken)), byte[].class);
        assertThat(invPdf.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new String(invPdf.getBody(), 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");

        ResponseEntity<byte[]> cnPdf = rest.exchange("/api/v1/credit-notes/" + cn.id() + "/pdf", HttpMethod.GET,
                new HttpEntity<>(bearer(acctToken)), byte[].class);
        assertThat(cnPdf.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new String(cnPdf.getBody(), 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");

        ResponseEntity<String> csvRes = rest.exchange("/api/v1/invoices/export", HttpMethod.GET,
                new HttpEntity<>(bearer(acctToken)), String.class);
        assertThat(csvRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csvRes.getBody()).contains(inv1.invoiceNo(), inv2.invoiceNo());

        // 5. Cross-tenant 404 isolation
        var other = signup("Other Bill " + suffix, "other-" + suffix + "@bill.test");
        assertThat(rest.exchange("/api/v1/invoices/" + inv1.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(other.accessToken())), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/v1/credit-notes/" + cn.id(), HttpMethod.GET,
                new HttpEntity<>(bearer(other.accessToken())), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private SalesOrderDtos.SalesOrderDto createAndShipSo(
            String soToken, String adminToken, String whToken,
            UUID customerId, UUID warehouseId, UUID productId, String qty, String price) {
        var so = rest.exchange("/api/v1/sales-orders", HttpMethod.POST,
                new HttpEntity<>(new SalesOrderDtos.SalesOrderRequest(
                        customerId, warehouseId, null, null,
                        List.of(new SalesOrderDtos.SalesOrderItemRequest(productId, new BigDecimal(qty), new BigDecimal(price)))),
                        bearer(soToken)),
                SalesOrderDtos.SalesOrderDto.class).getBody();
        assertThat(so).isNotNull();
        rest.exchange("/api/v1/sales-orders/" + so.id() + "/submit", HttpMethod.POST,
                new HttpEntity<>(bearer(soToken)), SalesOrderDtos.SalesOrderDto.class);
        rest.exchange("/api/v1/sales-orders/" + so.id() + "/approve", HttpMethod.POST,
                new HttpEntity<>(bearer(adminToken)), SalesOrderDtos.SalesOrderDto.class);
        var shipped = rest.exchange("/api/v1/sales-orders/" + so.id() + "/ship", HttpMethod.POST,
                new HttpEntity<>(bearer(whToken)), SalesOrderDtos.SalesOrderDto.class).getBody();
        assertThat(shipped).isNotNull();
        return shipped;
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
