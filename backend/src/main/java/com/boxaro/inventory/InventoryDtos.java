package com.boxaro.inventory;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class InventoryDtos {

    private InventoryDtos() {
    }

    public record StockLevelDto(
            UUID id,
            UUID productId,
            String productSku,
            String productName,
            String productUnit,
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            BigDecimal quantityOnHand,
            BigDecimal avgCost,
            BigDecimal lowStockThreshold,
            BigDecimal reorderQuantity,
            boolean lowStock,
            Instant updatedAt
    ) {
    }

    public record UpdateThresholdsRequest(
            @NotNull @DecimalMin("0.000") @Digits(integer = 11, fraction = 3) BigDecimal lowStockThreshold,
            @NotNull @DecimalMin("0.000") @Digits(integer = 11, fraction = 3) BigDecimal reorderQuantity
    ) {
    }

    public record UpsertThresholdsRequest(
            @NotNull UUID productId,
            @NotNull UUID warehouseId,
            @NotNull @DecimalMin("0.000") @Digits(integer = 11, fraction = 3) BigDecimal lowStockThreshold,
            @NotNull @DecimalMin("0.000") @Digits(integer = 11, fraction = 3) BigDecimal reorderQuantity
    ) {
    }

    public record StockMovementDto(
            UUID id,
            UUID productId,
            String productSku,
            String productName,
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            MovementType movementType,
            BigDecimal quantityDelta,
            BigDecimal unitCost,
            BigDecimal balanceAfter,
            BigDecimal avgCostAfter,
            String referenceType,
            UUID referenceId,
            Instant createdAt
    ) {
    }

    public record StockMovementPageDto(
            List<StockMovementDto> items,
            Instant nextCursorCreatedAt,
            UUID nextCursorId,
            boolean hasMore
    ) {
    }
}
