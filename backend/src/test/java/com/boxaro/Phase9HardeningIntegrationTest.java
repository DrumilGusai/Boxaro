package com.boxaro;

import com.boxaro.auth.AuthDtos;
import com.boxaro.auth.RefreshTokenCleanup;
import com.boxaro.billing.BillingDtos;
import com.boxaro.billing.InvoiceOverdueScanner;
import com.boxaro.billing.InvoiceType;
import com.boxaro.catalog.CatalogDtos;
import com.boxaro.common.InsufficientStockException;
import com.boxaro.common.TenantContext;
import com.boxaro.inventory.MovementType;
import com.boxaro.inventory.StockLevel;
import com.boxaro.inventory.StockLevelRepository;
import com.boxaro.inventory.StockMovementRepository;
import com.boxaro.inventory.StockService;
import com.boxaro.notification.NotificationDtos;
import com.boxaro.partner.PartnerDtos;
import com.boxaro.warehouse.WarehouseDtos;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Phase9HardeningIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate txTemplate;

    @Autowired
    private StockService stockService;

    @Autowired
    private StockLevelRepository stockLevelRepo;

    @Autowired
    private StockMovementRepository movementRepo;

    @Autowired
    private InvoiceOverdueScanner invoiceOverdueScanner;

    @Autowired
    private RefreshTokenCleanup refreshTokenCleanup;

    @Test
    void flywayV13RowLevelSecurityEnforcedAtDatabaseLayer() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        var ownerA = signup("RLS Co A " + suffix, "rlsa-" + suffix + "@rls.test");
        var ownerB = signup("RLS Co B " + suffix, "rlsb-" + suffix + "@rls.test");

        var prodA = createProduct(ownerA.accessToken(), "RLSA-" + suffix);
        var whA = createWarehouse(ownerA.accessToken(), "WHA-" + suffix);
        var prodB = createProduct(ownerB.accessToken(), "RLSB-" + suffix);
        var whB = createWarehouse(ownerB.accessToken(), "WHB-" + suffix);

        runInTenant(ownerA.user().tenantId(), () -> {
            stockService.receive(prodA.id(), whA.id(), new BigDecimal("10.000"),
                    new BigDecimal("10.0000"), MovementType.PURCHASE_RECEIPT, "SEED_A", UUID.randomUUID());
            return null;
        });
        runInTenant(ownerB.user().tenantId(), () -> {
            stockService.receive(prodB.id(), whB.id(), new BigDecimal("20.000"),
                    new BigDecimal("15.0000"), MovementType.PURCHASE_RECEIPT, "SEED_B", UUID.randomUUID());
            return null;
        });

        // Raw unfiltered SELECT under non-superuser boxaro_app scoped to Tenant A returns ONLY Tenant A's rows
        txTemplate.executeWithoutResult(status -> {
            jdbc.execute("SET LOCAL ROLE boxaro_app");
            jdbc.queryForObject("SELECT set_config('app.current_tenant', ?, true)",
                    String.class, ownerA.user().tenantId().toString());

            Integer stockRows = jdbc.queryForObject("SELECT COUNT(*) FROM stock_levels", Integer.class);
            Integer productRows = jdbc.queryForObject("SELECT COUNT(*) FROM products", Integer.class);
            assertThat(stockRows).isEqualTo(1);
            assertThat(productRows).isEqualTo(1);

            UUID seenProductId = jdbc.queryForObject("SELECT product_id FROM stock_levels", UUID.class);
            assertThat(seenProductId).isEqualTo(prodA.id());
        });

        // Cross-tenant INSERT with app.current_tenant set to Tenant A is blocked by RLS WITH CHECK
        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            jdbc.execute("SET LOCAL ROLE boxaro_app");
            jdbc.queryForObject("SELECT set_config('app.current_tenant', ?, true)",
                    String.class, ownerA.user().tenantId().toString());
            jdbc.update("""
                    INSERT INTO categories (id, tenant_id, name, created_at, updated_at)
                    VALUES (?, ?, 'Forbidden Cross-Tenant', now(), now())
                    """, UUID.randomUUID(), ownerB.user().tenantId());
        })).isInstanceOf(Exception.class);

        // Append-only audit_logs: boxaro_app cannot DELETE
        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            jdbc.execute("SET LOCAL ROLE boxaro_app");
            jdbc.update("DELETE FROM audit_logs");
        })).isInstanceOf(Exception.class);
    }

    @Test
    void highConcurrencyLockContentionStressTestNeverDeadlocksOrCorruptsStock() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        var owner = signup("Stress Co " + suffix, "stress-" + suffix + "@lock.test");
        UUID tenantId = owner.user().tenantId();
        var prod = createProduct(owner.accessToken(), "STR-" + suffix);
        var whA = createWarehouse(owner.accessToken(), "SA-" + suffix);
        var whB = createWarehouse(owner.accessToken(), "SB-" + suffix);

        runInTenant(tenantId, () -> {
            stockService.receive(prod.id(), whA.id(), new BigDecimal("40.000"),
                    new BigDecimal("10.0000"), MovementType.PURCHASE_RECEIPT, "SEED", UUID.randomUUID());
            stockService.receive(prod.id(), whB.id(), new BigDecimal("40.000"),
                    new BigDecimal("10.0000"), MovementType.PURCHASE_RECEIPT, "SEED", UUID.randomUUID());
            return null;
        });

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();

        for (int t = 0; t < threads; t++) {
            final int workerIdx = t;
            Callable<Void> task = () -> {
                ready.countDown();
                go.await(10, TimeUnit.SECONDS);
                for (int round = 0; round < 3; round++) {
                    final int r = round;
                    runInTenant(tenantId, () -> {
                        try {
                            if (workerIdx < 4) {
                                stockService.issue(prod.id(), whA.id(), new BigDecimal("3.000"), false,
                                        MovementType.SALE_SHIPMENT, "STRESS_OUT", UUID.randomUUID());
                            } else if (workerIdx < 6) {
                                stockService.receive(prod.id(), whA.id(), new BigDecimal("2.000"),
                                        new BigDecimal("12.0000"), MovementType.PURCHASE_RECEIPT, "STRESS_IN", UUID.randomUUID());
                            } else if ((workerIdx + r) % 2 == 0) {
                                stockService.transfer(prod.id(), whA.id(), whB.id(), new BigDecimal("2.000"),
                                        false, UUID.randomUUID());
                            } else {
                                stockService.transfer(prod.id(), whB.id(), whA.id(), new BigDecimal("2.000"),
                                        false, UUID.randomUUID());
                            }
                        } catch (InsufficientStockException ignored) {
                            // Allowed when concurrent deductions exhaust stock cleanly
                        }
                        return null;
                    });
                }
                return null;
            };
            futures.add(pool.submit(task));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        for (Future<Void> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        runInTenant(tenantId, () -> {
            StockLevel levelA = stockLevelRepo.findByTenantIdAndProductIdAndWarehouseId(tenantId, prod.id(), whA.id()).orElseThrow();
            StockLevel levelB = stockLevelRepo.findByTenantIdAndProductIdAndWarehouseId(tenantId, prod.id(), whB.id()).orElseThrow();
            assertThat(levelA.getQuantityOnHand()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
            assertThat(levelB.getQuantityOnHand()).isGreaterThanOrEqualTo(BigDecimal.ZERO);

            BigDecimal ledgerA = movementRepo.sumDeltas(tenantId, prod.id(), whA.id());
            BigDecimal ledgerB = movementRepo.sumDeltas(tenantId, prod.id(), whB.id());
            assertThat(levelA.getQuantityOnHand()).isEqualByComparingTo(ledgerA);
            assertThat(levelB.getQuantityOnHand()).isEqualByComparingTo(ledgerB);
            return null;
        });
    }

    @Test
    void scheduledMaintenanceJobsOpenApiDocsAndExplainPlanWork() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        var owner = signup("Hard Co " + suffix, "hard-" + suffix + "@ops.test");
        var customer = rest.exchange("/api/v1/customers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.CustomerRequest("CUS-" + suffix, "Late Pay Co",
                        null, null, null, null, null, 15, true), bearer(owner.accessToken())),
                PartnerDtos.CustomerDto.class).getBody();
        assertThat(customer).isNotNull();

        // Create & immediately issue an invoice whose due date is in the past
        var inv = rest.exchange("/api/v1/invoices", HttpMethod.POST,
                new HttpEntity<>(new BillingDtos.CreateInvoiceRequest(
                        InvoiceType.SALES, null, null, customer.id(), null, null,
                        LocalDate.now().minusDays(10), LocalDate.now().minusDays(3), true,
                        List.of(new BillingDtos.ManualInvoiceItemRequest(
                                null, "Consulting", new BigDecimal("1.000"),
                                new BigDecimal("500.00"), new BigDecimal("0.00")))),
                        bearer(owner.accessToken())),
                BillingDtos.InvoiceDto.class).getBody();
        assertThat(inv).isNotNull();

        int firstRun = invoiceOverdueScanner.scanOverdueInvoices();
        assertThat(firstRun).isGreaterThanOrEqualTo(1);
        int secondRun = invoiceOverdueScanner.scanOverdueInvoices();
        assertThat(secondRun).isZero();

        NotificationDtos.NotificationInboxDto inbox = rest.exchange(
                "/api/v1/notifications", HttpMethod.GET, new HttpEntity<>(bearer(owner.accessToken())),
                NotificationDtos.NotificationInboxDto.class).getBody();
        assertThat(inbox).isNotNull();
        assertThat(inbox.items()).anySatisfy(n -> {
            assertThat(n.type()).isEqualTo("INVOICE_OVERDUE");
            assertThat(n.title()).contains(inv.invoiceNo());
        });

        // Expired refresh token cleanup
        UUID staleTokenId = UUID.randomUUID();
        Instant staleTs = Instant.now().minus(45, ChronoUnit.DAYS);
        jdbc.update("""
                INSERT INTO refresh_tokens (id, user_id, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, ?, ?)
                """, staleTokenId, owner.user().id(), "stale-" + staleTokenId,
                Timestamp.from(staleTs), Timestamp.from(staleTs));
        assertThat(refreshTokenCleanup.purgeOldTokens()).isGreaterThanOrEqualTo(1);
        Integer remaining = jdbc.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE id = ?", Integer.class, staleTokenId);
        assertThat(remaining).isZero();

        // OpenAPI spec reachable without auth and contains security scheme
        ResponseEntity<String> openApi = rest.getForEntity("/v3/api-docs", String.class);
        assertThat(openApi.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(openApi.getBody())
                .contains("Boxaro Inventory & Order Management API")
                .contains("bearerAuth");

        // EXPLAIN query plan verification on keyset stock_movements index
        List<String> plan = jdbc.queryForList("""
                EXPLAIN SELECT id, created_at FROM stock_movements
                WHERE tenant_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 20
                """, String.class, owner.user().tenantId());
        assertThat(plan).isNotEmpty();
    }

    private AuthDtos.AuthResponse signup(String company, String email) {
        ResponseEntity<AuthDtos.AuthResponse> res = rest.postForEntity("/api/v1/signup",
                new AuthDtos.SignupRequest(company, null, "INR", "Owner", email, "StrongPass123!"),
                AuthDtos.AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return res.getBody();
    }

    private CatalogDtos.ProductDto createProduct(String token, String sku) {
        return rest.exchange("/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        sku, null, "Item " + sku, null, null, "PCS", null,
                        new BigDecimal("10.00"), new BigDecimal("20.00"), true), bearer(token)),
                CatalogDtos.ProductDto.class).getBody();
    }

    private WarehouseDtos.WarehouseDto createWarehouse(String token, String code) {
        return rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest(code, "WH " + code, null, true), bearer(token)),
                WarehouseDtos.WarehouseDto.class).getBody();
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
}
