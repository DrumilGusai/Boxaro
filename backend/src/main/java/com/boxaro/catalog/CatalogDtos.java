package com.boxaro.catalog;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class CatalogDtos {

    private CatalogDtos() {
    }

    // Categories
    public record CategoryRequest(
            @NotBlank @Size(max = 150) String name,
            UUID parentId
    ) {
    }

    public record CategoryDto(
            UUID id,
            String name,
            UUID parentId,
            String parentName,
            Instant createdAt
    ) {
    }

    // Tax Rates
    public record TaxRateRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 3, fraction = 2) BigDecimal ratePercent,
            Boolean isActive
    ) {
    }

    public record TaxRateDto(
            UUID id,
            String name,
            BigDecimal ratePercent,
            boolean isActive,
            Instant createdAt
    ) {
    }

    // Products
    public record ProductRequest(
            @NotBlank @Size(max = 80) String sku,
            @Size(max = 80) String barcode,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 2000) String description,
            UUID categoryId,
            @NotBlank @Size(max = 20) String unit,
            UUID taxRateId,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal purchasePrice,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal sellingPrice,
            Boolean isActive
    ) {
    }

    public record ProductDto(
            UUID id,
            String sku,
            String barcode,
            String name,
            String description,
            UUID categoryId,
            String categoryName,
            String unit,
            UUID taxRateId,
            String taxRateName,
            BigDecimal taxRatePercent,
            BigDecimal purchasePrice,
            BigDecimal sellingPrice,
            boolean isActive,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record ProductSummaryDto(
            UUID id,
            String sku,
            String barcode,
            String name,
            String categoryName,
            String unit,
            BigDecimal purchasePrice,
            BigDecimal sellingPrice,
            boolean isActive
    ) {
    }
}
