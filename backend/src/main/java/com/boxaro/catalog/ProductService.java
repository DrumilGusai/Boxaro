package com.boxaro.catalog;

import com.boxaro.common.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepo;
    private final CategoryRepository categoryRepo;
    private final TaxRateRepository taxRateRepo;
    private final CatalogMapper mapper;

    @Transactional(readOnly = true)
    public Page<CatalogDtos.ProductSummaryDto> search(
            String q,
            UUID categoryId,
            boolean includeInactive,
            Pageable pageable) {
        String trimmedQuery = q == null ? "" : q.trim();
        boolean hasQuery = !trimmedQuery.isEmpty();
        boolean hasCategory = categoryId != null;
        return productRepo.search(hasQuery, trimmedQuery, hasCategory, categoryId, includeInactive, pageable)
                .map(mapper::toProductSummaryDto);
    }

    @Transactional(readOnly = true)
    public CatalogDtos.ProductDto get(UUID id) {
        Product product = productRepo.findWithDetailsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Product not found"));
        return mapper.toProductDto(product);
    }

    @Transactional
    public CatalogDtos.ProductDto create(CatalogDtos.ProductRequest req) {
        UUID tenantId = TenantContext.get();
        String sku = req.sku().trim();
        String barcode = normalizeBlank(req.barcode());

        if (productRepo.existsBySku(sku)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Product SKU already exists");
        }
        if (barcode != null && productRepo.existsByBarcode(barcode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Product barcode already exists");
        }

        Product product = new Product();
        product.setTenantId(tenantId);
        applyFields(product, req, sku, barcode, tenantId);
        return mapper.toProductDto(productRepo.save(product));
    }

    @Transactional
    public CatalogDtos.ProductDto update(UUID id, CatalogDtos.ProductRequest req) {
        UUID tenantId = TenantContext.get();
        Product product = productRepo.findWithDetailsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Product not found"));

        String sku = req.sku().trim();
        String barcode = normalizeBlank(req.barcode());
        if (productRepo.existsBySkuAndIdNot(sku, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Product SKU already exists");
        }
        if (barcode != null && productRepo.existsByBarcodeAndIdNot(barcode, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Product barcode already exists");
        }

        applyFields(product, req, sku, barcode, tenantId);
        return mapper.toProductDto(productRepo.save(product));
    }

    @Transactional
    public void deactivate(UUID id) {
        Product product = productRepo.findWithDetailsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Product not found"));
        product.setActive(false);
    }

    private void applyFields(
            Product product,
            CatalogDtos.ProductRequest req,
            String sku,
            String barcode,
            UUID tenantId) {
        Category category = req.categoryId() == null
                ? null
                : categoryRepo.findWithParentByIdAndTenantId(req.categoryId(), tenantId)
                        .orElseThrow(() -> new EntityNotFoundException("Category not found"));
        TaxRate taxRate = req.taxRateId() == null
                ? null
                : taxRateRepo.findByIdAndTenantId(req.taxRateId(), tenantId)
                        .orElseThrow(() -> new EntityNotFoundException("Tax rate not found"));

        product.setSku(sku);
        product.setBarcode(barcode);
        product.setName(req.name().trim());
        product.setDescription(normalizeBlank(req.description()));
        product.setCategory(category);
        product.setUnit(req.unit().trim().toUpperCase());
        product.setTaxRate(taxRate);
        product.setPurchasePrice(req.purchasePrice());
        product.setSellingPrice(req.sellingPrice());
        if (req.isActive() != null) {
            product.setActive(req.isActive());
        }
    }

    private String normalizeBlank(String s) {
        if (s == null) {
            return null;
        }
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
