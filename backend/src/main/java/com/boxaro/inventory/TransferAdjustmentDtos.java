package com.boxaro.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TransferAdjustmentDtos {

    private TransferAdjustmentDtos() {
    }

    // Transfers
    public record TransferItemRequest(
            @NotNull UUID productId,
            @NotNull @DecimalMin("0.001") @Digits(integer = 11, fraction = 3) BigDecimal quantity
    ) {
    }

    public record StockTransferRequest(
            @NotNull UUID fromWarehouseId,
            @NotNull UUID toWarehouseId,
            @Size(max = 2000) String note,
            @NotEmpty List<@Valid TransferItemRequest> items
    ) {
    }

    public record StockTransferItemDto(
            UUID id,
            UUID productId,
            String productSku,
            String productName,
            String productUnit,
            BigDecimal quantity
    ) {
    }

    public record StockTransferSummaryDto(
            UUID id,
            String transferNo,
            UUID fromWarehouseId,
            String fromWarehouseName,
            UUID toWarehouseId,
            String toWarehouseName,
            StockTransferStatus status,
            Instant completedAt,
            Instant createdAt
    ) {
    }

    public record StockTransferDto(
            UUID id,
            String transferNo,
            UUID fromWarehouseId,
            String fromWarehouseCode,
            String fromWarehouseName,
            UUID toWarehouseId,
            String toWarehouseCode,
            String toWarehouseName,
            StockTransferStatus status,
            String note,
            Instant completedAt,
            UUID createdBy,
            Instant createdAt,
            List<StockTransferItemDto> items
    ) {
    }

    // Adjustments
    public record AdjustmentItemRequest(
            @NotNull UUID productId,
            @NotNull @Digits(integer = 11, fraction = 3) BigDecimal quantityDelta
    ) {
    }

    public record StockAdjustmentRequest(
            @NotNull UUID warehouseId,
            @NotNull AdjustmentReason reason,
            @Size(max = 2000) String note,
            @NotEmpty List<@Valid AdjustmentItemRequest> items
    ) {
    }

    public record RejectRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record StockAdjustmentItemDto(
            UUID id,
            UUID productId,
            String productSku,
            String productName,
            String productUnit,
            BigDecimal quantityDelta
    ) {
    }

    public record StockAdjustmentSummaryDto(
            UUID id,
            String adjustmentNo,
            UUID warehouseId,
            String warehouseName,
            AdjustmentReason reason,
            StockAdjustmentStatus status,
            UUID createdBy,
            Instant postedAt,
            Instant createdAt
    ) {
    }

    public record StockAdjustmentDto(
            UUID id,
            String adjustmentNo,
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            AdjustmentReason reason,
            StockAdjustmentStatus status,
            String note,
            UUID approvedBy,
            Instant approvedAt,
            UUID rejectedBy,
            Instant rejectedAt,
            String rejectionReason,
            UUID postedBy,
            Instant postedAt,
            UUID createdBy,
            Instant createdAt,
            List<StockAdjustmentItemDto> items
    ) {
    }
}
