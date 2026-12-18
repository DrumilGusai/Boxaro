package com.boxaro;

import com.boxaro.auth.AuthDtos;
import com.boxaro.catalog.CatalogDtos;
import com.boxaro.partner.PartnerDtos;
import com.boxaro.user.Role;
import com.boxaro.user.UserDtos;
import com.boxaro.warehouse.WarehouseDtos;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.redis.core.StringRedisTemplate;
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

class Phase2MasterDataIntegrationTest extends IntegrationTestBase {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Test
    void flywayV2AndV3TablesExist() {
        for (String table : List.of("categories", "tax_rates", "products", "suppliers", "customers", "warehouses")) {
            Integer count = jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
            assertThat(count).isNotNull();
        }
    }

    @Test
    void masterDataCrudTrigramSearchAndRedisCacheWorkEndToEnd() {
        AuthDtos.AuthResponse owner = signup("Master Co", "master@co.test");
        HttpHeaders headers = bearer(owner.accessToken());

        // 1. Categories CRUD + hierarchy + duplicate + cycle check + Redis cache
        var rootCatRes = rest.exchange(
                "/api/v1/categories", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.CategoryRequest("Electronics", null), headers),
                CatalogDtos.CategoryDto.class);
        assertThat(rootCatRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        CatalogDtos.CategoryDto electronics = rootCatRes.getBody();
        assertThat(electronics).isNotNull();

        var childCatRes = rest.exchange(
                "/api/v1/categories", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.CategoryRequest("Cables", electronics.id()), headers),
                CatalogDtos.CategoryDto.class);
        assertThat(childCatRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        CatalogDtos.CategoryDto cables = childCatRes.getBody();
        assertThat(cables).isNotNull();
        assertThat(cables.parentId()).isEqualTo(electronics.id());

        var dupCatRes = rest.exchange(
                "/api/v1/categories", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.CategoryRequest("cables", electronics.id()), headers),
                String.class);
        assertThat(dupCatRes.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        var cycleRes = rest.exchange(
                "/api/v1/categories/" + electronics.id(), HttpMethod.PUT,
                new HttpEntity<>(new CatalogDtos.CategoryRequest("Electronics", cables.id()), headers),
                String.class);
        assertThat(cycleRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Cache population & eviction for categories
        String catCacheKey = "categories::" + owner.user().tenantId();
        redisTemplate.delete(catCacheKey);
        var listCats1 = rest.exchange(
                "/api/v1/categories", HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<List<CatalogDtos.CategoryDto>>() {});
        assertThat(listCats1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listCats1.getBody()).hasSize(2);
        assertThat(redisTemplate.hasKey(catCacheKey)).isTrue();

        var updateCatRes = rest.exchange(
                "/api/v1/categories/" + cables.id(), HttpMethod.PUT,
                new HttpEntity<>(new CatalogDtos.CategoryRequest("USB Cables", electronics.id()), headers),
                CatalogDtos.CategoryDto.class);
        assertThat(updateCatRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(redisTemplate.hasKey(catCacheKey)).isFalse();

        // 2. Tax Rates CRUD + Redis cache
        var taxRes = rest.exchange(
                "/api/v1/tax-rates", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.TaxRateRequest("GST 18%", new BigDecimal("18.00"), true), headers),
                CatalogDtos.TaxRateDto.class);
        assertThat(taxRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        CatalogDtos.TaxRateDto gst18 = taxRes.getBody();
        assertThat(gst18).isNotNull();

        String taxCacheKey = "taxRates::" + owner.user().tenantId();
        var listTax = rest.exchange(
                "/api/v1/tax-rates", HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<List<CatalogDtos.TaxRateDto>>() {});
        assertThat(listTax.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listTax.getBody()).hasSize(1);
        assertThat(redisTemplate.hasKey(taxCacheKey)).isTrue();

        // 3. Products CRUD + trigram search + deactivate
        var prodRes = rest.exchange(
                "/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "SKU-USB-01", "8901234567890", "Braided Thunderbolt Cable",
                        "High-speed 2m cable", cables.id(), "pcs", gst18.id(),
                        new BigDecimal("250.00"), new BigDecimal("499.00"), true), headers),
                CatalogDtos.ProductDto.class);
        assertThat(prodRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        CatalogDtos.ProductDto product = prodRes.getBody();
        assertThat(product).isNotNull();
        assertThat(product.unit()).isEqualTo("PCS");
        assertThat(product.taxRatePercent()).isEqualByComparingTo("18.00");

        // Duplicate SKU -> 409
        var dupProdRes = rest.exchange(
                "/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "SKU-USB-01", null, "Other Cable", null, null, "PCS", null,
                        new BigDecimal("10.00"), new BigDecimal("20.00"), true), headers),
                String.class);
        assertThat(dupProdRes.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Trigram fuzzy search ("Thundrbolt" -> matches "Braided Thunderbolt Cable")
        var fuzzySearchRes = rest.exchange(
                "/api/v1/products/search?q=Thundrbolt", HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<Map<String, Object>>() {});
        assertThat(fuzzySearchRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fuzzySearchRes.getBody()).isNotNull();
        assertThat((Integer) fuzzySearchRes.getBody().get("totalElements")).isEqualTo(1);

        // Filter by categoryId
        var catFilterRes = rest.exchange(
                "/api/v1/products?categoryId=" + cables.id(), HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<Map<String, Object>>() {});
        assertThat(catFilterRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((Integer) catFilterRes.getBody().get("totalElements")).isEqualTo(1);

        // Deactivate hides from default search, visible when includeInactive=true
        var delProdRes = rest.exchange(
                "/api/v1/products/" + product.id(), HttpMethod.DELETE, new HttpEntity<>(headers), Void.class);
        assertThat(delProdRes.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        var afterDeactivate = rest.exchange(
                "/api/v1/products", HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<Map<String, Object>>() {});
        assertThat((Integer) afterDeactivate.getBody().get("totalElements")).isEqualTo(0);

        var withInactive = rest.exchange(
                "/api/v1/products?includeInactive=true", HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<Map<String, Object>>() {});
        assertThat((Integer) withInactive.getBody().get("totalElements")).isEqualTo(1);

        // 4. Suppliers CRUD
        var supRes = rest.exchange(
                "/api/v1/suppliers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.SupplierRequest(
                        "sup-01", "Apex Components", "Raj", "raj@apex.test", "+91-9999999999",
                        "Mumbai", 45, true), headers),
                PartnerDtos.SupplierDto.class);
        assertThat(supRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(supRes.getBody().code()).isEqualTo("SUP-01");

        // 5. Customers CRUD
        var custRes = rest.exchange(
                "/api/v1/customers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.CustomerRequest(
                        "cust-01", "Zenith Retail", "Neha", "neha@zenith.test", "+91-8888888888",
                        "Pune", "Pune", 15, true), headers),
                PartnerDtos.CustomerDto.class);
        assertThat(custRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(custRes.getBody().code()).isEqualTo("CUST-01");

        // 6. Warehouses CRUD + Redis cache
        var whRes = rest.exchange(
                "/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest(
                        "wh-main", "Main Warehouse", "Bhiwandi Hub", true), headers),
                WarehouseDtos.WarehouseDto.class);
        assertThat(whRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        WarehouseDtos.WarehouseDto wh = whRes.getBody();
        assertThat(wh.code()).isEqualTo("WH-MAIN");

        String whCacheKey = "warehouses::" + owner.user().tenantId();
        var listWh = rest.exchange(
                "/api/v1/warehouses", HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<List<WarehouseDtos.WarehouseDto>>() {});
        assertThat(listWh.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listWh.getBody()).hasSize(1);
        assertThat(redisTemplate.hasKey(whCacheKey)).isTrue();

        // Deactivate evicts warehouse cache
        var delWh = rest.exchange(
                "/api/v1/warehouses/" + wh.id(), HttpMethod.DELETE, new HttpEntity<>(headers), Void.class);
        assertThat(delWh.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(redisTemplate.hasKey(whCacheKey)).isFalse();

        var listActiveWh = rest.exchange(
                "/api/v1/warehouses", HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<List<WarehouseDtos.WarehouseDto>>() {});
        assertThat(listActiveWh.getBody()).isEmpty();

        var listAllWh = rest.exchange(
                "/api/v1/warehouses?includeInactive=true", HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<List<WarehouseDtos.WarehouseDto>>() {});
        assertThat(listAllWh.getBody()).hasSize(1);
    }

    @Test
    void roleMatrixAndTenantIsolationAreEnforcedAcrossMasterData() {
        AuthDtos.AuthResponse ownerA = signup("Tenant Alpha", "owner@alpha-p2.test");
        AuthDtos.AuthResponse ownerB = signup("Tenant Beta", "owner@beta-p2.test");

        // Invite specialized roles in Tenant A
        AuthDtos.AuthResponse purchase = inviteAndAccept(ownerA.accessToken(), "po@alpha-p2.test", Role.PURCHASE_OFFICER);
        AuthDtos.AuthResponse sales = inviteAndAccept(ownerA.accessToken(), "so@alpha-p2.test", Role.SALES_OFFICER);
        AuthDtos.AuthResponse accountant = inviteAndAccept(ownerA.accessToken(), "acc@alpha-p2.test", Role.ACCOUNTANT);
        AuthDtos.AuthResponse whManager = inviteAndAccept(ownerA.accessToken(), "whm@alpha-p2.test", Role.WAREHOUSE_MANAGER);
        AuthDtos.AuthResponse whStaff = inviteAndAccept(ownerA.accessToken(), "whs@alpha-p2.test", Role.WAREHOUSE_STAFF);
        AuthDtos.AuthResponse viewer = inviteAndAccept(ownerA.accessToken(), "view@alpha-p2.test", Role.VIEWER);

        // Role-specific write permissions
        var supCreated = rest.exchange("/api/v1/suppliers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.SupplierRequest("S-1", "Sup 1", null, null, null, null, 30, true),
                        bearer(purchase.accessToken())), PartnerDtos.SupplierDto.class);
        assertThat(supCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        var poCannotCreateCust = rest.exchange("/api/v1/customers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.CustomerRequest("C-1", "Cust 1", null, null, null, null, null, 0, true),
                        bearer(purchase.accessToken())), String.class);
        assertThat(poCannotCreateCust.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        var custCreated = rest.exchange("/api/v1/customers", HttpMethod.POST,
                new HttpEntity<>(new PartnerDtos.CustomerRequest("C-1", "Cust 1", null, null, null, null, null, 0, true),
                        bearer(sales.accessToken())), PartnerDtos.CustomerDto.class);
        assertThat(custCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        var taxCreated = rest.exchange("/api/v1/tax-rates", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.TaxRateRequest("VAT 5%", new BigDecimal("5.00"), true),
                        bearer(accountant.accessToken())), CatalogDtos.TaxRateDto.class);
        assertThat(taxCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        var whCreated = rest.exchange("/api/v1/warehouses", HttpMethod.POST,
                new HttpEntity<>(new WarehouseDtos.WarehouseRequest("WH-1", "North Hub", null, true),
                        bearer(whManager.accessToken())), WarehouseDtos.WarehouseDto.class);
        assertThat(whCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // WH Staff can read products/warehouses but not suppliers/customers/tax-rates
        assertThat(rest.exchange("/api/v1/warehouses", HttpMethod.GET,
                new HttpEntity<>(bearer(whStaff.accessToken())), String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rest.exchange("/api/v1/suppliers", HttpMethod.GET,
                new HttpEntity<>(bearer(whStaff.accessToken())), String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(rest.exchange("/api/v1/tax-rates", HttpMethod.GET,
                new HttpEntity<>(bearer(whStaff.accessToken())), String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Viewer can read all, create none
        assertThat(rest.exchange("/api/v1/suppliers", HttpMethod.GET,
                new HttpEntity<>(bearer(viewer.accessToken())), String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rest.exchange("/api/v1/categories", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.CategoryRequest("Forbidden", null), bearer(viewer.accessToken())),
                String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Owner A creates category + product
        var catA = rest.exchange("/api/v1/categories", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.CategoryRequest("Alpha Cat", null), bearer(ownerA.accessToken())),
                CatalogDtos.CategoryDto.class).getBody();
        var prodA = rest.exchange("/api/v1/products", HttpMethod.POST,
                new HttpEntity<>(new CatalogDtos.ProductRequest(
                        "ALPHA-1", null, "Alpha Widget", null, catA.id(), "PCS", taxCreated.getBody().id(),
                        BigDecimal.TEN, BigDecimal.valueOf(25), true), bearer(ownerA.accessToken())),
                CatalogDtos.ProductDto.class).getBody();

        // Tenant B isolation: lists are empty & direct access by ID returns 404
        HttpHeaders headersB = bearer(ownerB.accessToken());
        assertThat(rest.exchange("/api/v1/categories", HttpMethod.GET, new HttpEntity<>(headersB),
                new ParameterizedTypeReference<List<CatalogDtos.CategoryDto>>() {}).getBody()).isEmpty();
        assertThat(rest.exchange("/api/v1/tax-rates", HttpMethod.GET, new HttpEntity<>(headersB),
                new ParameterizedTypeReference<List<CatalogDtos.TaxRateDto>>() {}).getBody()).isEmpty();
        assertThat(rest.exchange("/api/v1/warehouses", HttpMethod.GET, new HttpEntity<>(headersB),
                new ParameterizedTypeReference<List<WarehouseDtos.WarehouseDto>>() {}).getBody()).isEmpty();
        assertThat((Integer) rest.exchange("/api/v1/products", HttpMethod.GET, new HttpEntity<>(headersB),
                new ParameterizedTypeReference<Map<String, Object>>() {}).getBody().get("totalElements")).isEqualTo(0);

        assertThat(rest.exchange("/api/v1/products/" + prodA.id(), HttpMethod.GET,
                new HttpEntity<>(headersB), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/v1/suppliers/" + supCreated.getBody().id(), HttpMethod.GET,
                new HttpEntity<>(headersB), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/v1/customers/" + custCreated.getBody().id(), HttpMethod.GET,
                new HttpEntity<>(headersB), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/v1/warehouses/" + whCreated.getBody().id(), HttpMethod.GET,
                new HttpEntity<>(headersB), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/v1/tax-rates/" + taxCreated.getBody().id(), HttpMethod.GET,
                new HttpEntity<>(headersB), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/v1/categories/" + catA.id(), HttpMethod.GET,
                new HttpEntity<>(headersB), String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private AuthDtos.AuthResponse signup(String company, String email) {
        var req = new AuthDtos.SignupRequest(company, null, "INR", "Owner User", email, "StrongPass123!");
        ResponseEntity<AuthDtos.AuthResponse> res = rest.postForEntity("/api/v1/signup", req, AuthDtos.AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return res.getBody();
    }

    private AuthDtos.AuthResponse inviteAndAccept(String ownerToken, String email, Role role) {
        ResponseEntity<UserDtos.InviteResponse> inviteRes = rest.exchange(
                "/api/v1/users/invite", HttpMethod.POST,
                new HttpEntity<>(new UserDtos.InviteUserRequest(email, role.name(), role), bearer(ownerToken)),
                UserDtos.InviteResponse.class);
        assertThat(inviteRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<AuthDtos.AuthResponse> acceptRes = rest.postForEntity(
                "/api/v1/users/invites/accept",
                new UserDtos.AcceptInviteRequest(inviteRes.getBody().inviteToken(), role.name(), "StrongPass123!"),
                AuthDtos.AuthResponse.class);
        assertThat(acceptRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        return acceptRes.getBody();
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
