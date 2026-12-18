package com.boxaro;

import com.boxaro.auth.AuthDtos;
import com.boxaro.catalog.CatalogDtos;
import com.boxaro.common.InsufficientStockException;
import com.boxaro.common.TenantContext;
import com.boxaro.inventory.InventoryDtos;
import com.boxaro.inventory.MovementType;
import com.boxaro.inventory.StockLevel;
import com.boxaro.inventory.StockLevelRepository;
import com.boxaro.inventory.StockMovementRepository;
import com.boxaro.inventory.StockService;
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

class Phase3InventoryIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StockService stockService;

    @Autowired
    private StockLevelRepository stockLevelRepo;

    @Autowired
    private StockMovementRepository movementRepo;

    @Test
    void flywayV4TablesExist() {
        Integer levels = jdbc.queryForObject("SELECT count(*) FROM stock_levels", Integer.class);
        Integer movements = jdbc.queryForObject("SELECT count(*) FROM stock_movements", Integer.class);
        assertThat(levels).isNotNull();
        assertThat(movements).isNotNull();
    }

    @Test
    void twoSimultaneousShipmentsNeverOversellStock() throws Exception {
        Fixture f = createFixture("race-ship");
        runInTenant(f.tenantId(), () -> {
            stockService.receive(f.productId(), f.warehouseAId(),
                    new BigDecimal("10.000"), new BigDecimal("25.0000"),
                    MovementType.PURCHASE_RECEIPT, "SEED", UUID.randomUUID());
            return null;
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        Callable<Boolean> attempt = () -> {
            ready.countDown();
            go.await(10, TimeUnit.SECONDS);
            try {
                return runInTenant(f.tenantId(), () -> {
                    stockService.issue(f.productId(), f.warehouseAId(),
                            new BigDecimal("6.000"), false,
                            MovementType.SALE_SHIPMENT, "TEST_SO", UUID.randomUUID());
                    return true;
                });
            } catch (InsufficientStockException ex) {
                return false;
            }
        };

        Future<Boolean> f1 = pool.submit(attempt);
        Future<Boolean> f2 = pool.submit(attempt);
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        boolean r1 = f1.get(15, TimeUnit.SECONDS);
        boolean r2 = f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(r1 ^ r2).isTrue();
        StockLevel level = stockLevelRepo.findByTenantIdAndProductIdAndWarehouseId(
                f.tenantId(), f.productId(), f.warehouseAId()).orElseThrow();
        assertThat(level.getQuantityOnHand()).isEqualByComparingTo("4.000");
        assertThat(movementRepo.sumDeltas(f.tenantId(), f.productId(), f.warehouseAId()))
                .isEqualByComparingTo("4.000");
    }

    @Test
    void concurrentFirstReceiptsNeverFailOrLoseUpdates() throws Exception {
        Fixture f = createFixture("race-first-receipt");
        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);

        List<Future<Void>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await(10, TimeUnit.SECONDS);
                return runInTenant(f.tenantId(), () -> {
                    stockService.receive(f.productId(), f.warehouseAId(),
                            new BigDecimal("3.000"), new BigDecimal("20.0000"),
                            MovementType.PURCHASE_RECEIPT, "SEED_PO", UUID.randomUUID());
                    return null;
                });
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        for (Future<Void> future : futures) {
            future.get(20, TimeUnit.SECONDS);
        }
        pool.shutdown();

        StockLevel level = stockLevelRepo.findByTenantIdAndProductIdAndWarehouseId(
                f.tenantId(), f.productId(), f.warehouseAId()).orElseThrow();
        assertThat(level.getQuantityOnHand()).isEqualByComparingTo("15.000");
        assertThat(level.getAvgCost()).isEqualByComparingTo("20.0000");
        assertThat(movementRepo.sumDeltas(f.tenantId(), f.productId(), f.warehouseAId()))
                .isEqualByComparingTo("15.000");
    }

    @Test
    void transferAndReverseTransferDoNotDeadlock() throws Exception {
        Fixture f = createFixture("race-transfer");
        runInTenant(f.tenantId(), () -> {
            stockService.receive(f.productId(), f.warehouseAId(),
                    new BigDecimal("50.000"), new BigDecimal("10.0000"),
                    MovementType.PURCHASE_RECEIPT, "SEED", UUID.randomUUID());
            stockService.receive(f.productId(), f.warehouseBId(),
                    new BigDecimal("50.000"), new BigDecimal("10.0000"),
                    MovementType.PURCHASE_RECEIPT, "SEED", UUID.randomUUID());
            return null;
        });

        int pairs = 6;
        ExecutorService pool = Executors.newFixedThreadPool(pairs * 2);
        CountDownLatch ready = new CountDownLatch(pairs * 2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        for (int i = 0; i < pairs; i++) {
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await(10, TimeUnit.SECONDS);
                return runInTenant(f.tenantId(), () -> {
                    stockService.transfer(f.productId(), f.warehouseAId(), f.warehouseBId(),
                            new BigDecimal("2.000"), false, UUID.randomUUID());
                    return true;
                });
            }));
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await(10, TimeUnit.SECONDS);
                return runInTenant(f.tenantId(), () -> {
                    stockService.transfer(f.productId(), f.warehouseBId(), f.warehouseAId(),
                            new BigDecimal("2.000"), false, UUID.randomUUID());
                    return true;
                });
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        for (Future<Boolean> r : results) {
            assertThat(r.get(20, TimeUnit.SECONDS)).isTrue();
        }
        pool.shutdown();

        StockLevel a = stockLevelRepo.findByTenantIdAndProductIdAndWarehouseId(
                f.tenantId(), f.productId(), f.warehouseAId()).orElseThrow();
        StockLevel b = stockLevelRepo.findByTenantIdAndProductIdAndWarehouseId(
                f.tenantId(), f.productId(), f.warehouseBId()).orElseThrow();

        assertThat(a.getQuantityOnHand().add(b.getQuantityOnHand())).isEqualByComparingTo("100.000");
        assertThat(movementRepo.sumDeltas(f.tenantId(), f.productId(), f.warehouseAId()))
                .isEqualByComparingTo(a.getQuantityOnHand());
        assertThat(movementRepo.sumDeltas(f.tenantId(), f.productId(), f.warehouseBId()))
                .isEqualByComparingTo(b.getQuantityOnHand());
    }

    @Test
    void stockLevelsThresholdsAndKeysetLedgerWorkWithRbacAndIsolation() {
        Fixture f = createFixture("api-inv");
        runInTenant(f.tenantId(), () -> {
            stockService.receive(f.productId(), f.warehouseAId(),
                    new BigDecimal("5.000"), new BigDecimal("40.0000"),
                    MovementType.PURCHASE_RECEIPT, "PO_TEST", UUID.randomUUID());
            stockService.issue(f.productId(), f.warehouseAId(),
                    new BigDecimal("2.000"), false,
                    MovementType.SALE_SHIPMENT, "SO_TEST", UUID.randomUUID());
            return null;
        });

        // Owner updates thresholds via upsert
        ResponseEntity<InventoryDtos.StockLevelDto> thresholdRes = rest.exchange(
                "/api/v1/stock-levels/thresholds", HttpMethod.PUT,
                new HttpEntity<>(
                        new InventoryDtos.UpsertThresholdsRequest(
                                f.productId(), f.warehouseAId(),
                                new BigDecimal("4.000"), new BigDecimal("10.000")),
                        bearer(f.ownerToken())),
                InventoryDtos.StockLevelDto.class);
        assertThat(thresholdRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(thresholdRes.getBody()).isNotNull();
        assertThat(thresholdRes.getBody().lowStock()).isTrue();

        // Warehouse staff cannot update thresholds (403)
        var invite = rest.exchange("/api/v1/users/invite", HttpMethod.POST,
                new HttpEntity<>(new UserDtos.InviteUserRequest("staff-" + f.suffix() + "@box.test", "Staff", Role.WAREHOUSE_STAFF),
                        bearer(f.ownerToken())),
                UserDtos.InviteResponse.class).getBody();
        assertThat(invite).isNotNull();
        var staffAuth = rest.postForEntity("/api/v1/users/invites/accept",
                new UserDtos.AcceptInviteRequest(invite.inviteToken(), "Staff", "StaffPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        assertThat(staffAuth).isNotNull();

        ResponseEntity<String> staffForbidden = rest.exchange(
                "/api/v1/stock-levels/" + thresholdRes.getBody().id() + "/thresholds", HttpMethod.PUT,
                new HttpEntity<>(
                        new InventoryDtos.UpdateThresholdsRequest(new BigDecimal("1.000"), new BigDecimal("5.000")),
                        bearer(staffAuth.accessToken())),
                String.class);
        assertThat(staffForbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Keyset pagination over movements with limit=1
        ResponseEntity<InventoryDtos.StockMovementPageDto> page1 = rest.exchange(
                "/api/v1/stock-movements?limit=1&productId=" + f.productId(), HttpMethod.GET,
                new HttpEntity<>(bearer(f.ownerToken())),
                InventoryDtos.StockMovementPageDto.class);
        assertThat(page1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page1.getBody()).isNotNull();
        assertThat(page1.getBody().items()).hasSize(1);
        assertThat(page1.getBody().hasMore()).isTrue();

        ResponseEntity<InventoryDtos.StockMovementPageDto> page2 = rest.exchange(
                "/api/v1/stock-movements?limit=1&productId=" + f.productId()
                        + "&cursorCreatedAt=" + page1.getBody().nextCursorCreatedAt()
                        + "&cursorId=" + page1.getBody().nextCursorId(),
                HttpMethod.GET,
                new HttpEntity<>(bearer(f.ownerToken())),
                InventoryDtos.StockMovementPageDto.class);
        assertThat(page2.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page2.getBody()).isNotNull();
        assertThat(page2.getBody().items()).hasSize(1);
        assertThat(page2.getBody().items().get(0).id()).isNotEqualTo(page1.getBody().items().get(0).id());

        // Second tenant sees 0 stock levels and gets 404 when trying to mutate tenant 1's stock level
        var otherOwner = rest.postForEntity("/api/v1/signup",
                new AuthDtos.SignupRequest("Other Co " + f.suffix(), null, "INR", "Other",
                        "other-" + f.suffix() + "@box.test", "StrongPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        assertThat(otherOwner).isNotNull();

        ResponseEntity<String> otherForbidden404 = rest.exchange(
                "/api/v1/stock-levels/" + thresholdRes.getBody().id() + "/thresholds", HttpMethod.PUT,
                new HttpEntity<>(
                        new InventoryDtos.UpdateThresholdsRequest(new BigDecimal("1.000"), new BigDecimal("5.000")),
                        bearer(otherOwner.accessToken())),
                String.class);
        assertThat(otherForbidden404.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<RestPage<InventoryDtos.StockLevelDto>> otherLevels = rest.exchange(
                "/api/v1/stock-levels?lowStockOnly=true", HttpMethod.GET,
                new HttpEntity<>(bearer(otherOwner.accessToken())),
                new ParameterizedTypeReference<>() {});
        assertThat(otherLevels.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherLevels.getBody()).isNotNull();
        assertThat(otherLevels.getBody().content()).isEmpty();
    }

    private Fixture createFixture(String tag) {
        String suffix = tag + "-" + UUID.randomUUID().toString().substring(0, 6);
        var owner = rest.postForEntity("/api/v1/signup",
                new AuthDtos.SignupRequest("Inv Co " + suffix, null, "INR", "Owner",
                        "owner-" + suffix + "@box.test", "StrongPass123!"),
                AuthDtos.AuthResponse.class).getBody();
        assertThat(owner).isNotNull();

        var product = rest.exchange("/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "SKU-" + suffix, null, "Widget " + suffix, null, null, "PCS", null,
                        new BigDecimal("10.00"), new BigDecimal("20.00"), true), bearer(owner.accessToken())),
                CatalogDtos.ProductDto.class).getBody();
        assertThat(product).isNotNull();

        var whA = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WHA-" + suffix, "Main WH", null, true),
                        bearer(owner.accessToken())),
                WarehouseDtos.WarehouseDto.class).getBody();
        var whB = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WHB-" + suffix, "East WH", null, true),
                        bearer(owner.accessToken())),
                WarehouseDtos.WarehouseDto.class).getBody();
        assertThat(whA).isNotNull();
        assertThat(whB).isNotNull();

        return new Fixture(suffix, owner.user().tenantId(), owner.accessToken(), product.id(), whA.id(), whB.id());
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

    private record Fixture(
            String suffix,
            UUID tenantId,
            String ownerToken,
            UUID productId,
            UUID warehouseAId,
            UUID warehouseBId) {
    }

    private record RestPage<T>(List<T> content, long totalElements, int totalPages, int number, int size) {
    }
}
