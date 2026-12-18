package com.boxaro.purchasing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PurchaseOrderDtos {

    private PurchaseOrderDtos() {
    }

    public record PurchaseOrderItemRequest(
            @NotNull UUID productId,
            @NotNull @DecimalMin("0.001") @Digits(integer = 11, fraction = 3) BigDecimal quantity,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal unitPrice
    ) {
    }

    public record PurchaseOrderRequest(
            @NotNull UUID supplierId,
            @NotNull UUID warehouseId,
            LocalDate orderDate,
            LocalDate expectedDate,
            @Size(max = 2000) String note,
            @NotEmpty List<@Valid PurchaseOrderItemRequest> items
    ) {
    }

    public record RejectRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record PurchaseOrderItemDto(
            UUID id,
            UUID productId,
            String productSku,
            String productName,
            String productUnit,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal taxRatePercent,
            BigDecimal lineSubtotal,
            BigDecimal lineTax,
            BigDecimal lineTotal
    ) {
    }

    public record PurchaseOrderSummaryDto(
            UUID id,
            String poNo,
            UUID supplierId,
            String supplierName,
            UUID warehouseId,
            String warehouseName,
            PurchaseOrderStatus status,
            LocalDate orderDate,
            LocalDate expectedDate,
            BigDecimal subtotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal,
            UUID createdBy,
            Instant createdAt
    ) {
    }

    public record PurchaseOrderDto(
            UUID id,
            String poNo,
            UUID supplierId,
            String supplierCode,
            String supplierName,
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            PurchaseOrderStatus status,
            LocalDate orderDate,
            LocalDate expectedDate,
            BigDecimal subtotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal,
            String note,
            UUID submittedBy,
            Instant submittedAt,
            UUID approvedBy,
            Instant approvedAt,
            UUID rejectedBy,
            Instant rejectedAt,
            String rejectionReason,
            UUID receivedBy,
            Instant receivedAt,
            Long version,
            UUID createdBy,
            Instant createdAt,
            List<PurchaseOrderItemDto> items
    ) {
    }
}
