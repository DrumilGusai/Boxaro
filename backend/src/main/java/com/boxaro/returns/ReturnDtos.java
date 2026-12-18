package com.boxaro.returns;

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

public final class ReturnDtos {

    private ReturnDtos() {
    }

    public record SalesReturnItemRequest(
            @NotNull UUID salesOrderItemId,
            @NotNull @DecimalMin("0.001") @Digits(integer = 11, fraction = 3) BigDecimal quantity
    ) {
    }

    public record SalesReturnRequest(
            @NotNull UUID salesOrderId,
            @NotNull UUID restockWarehouseId,
            @Size(max = 1000) String reason,
            @NotEmpty List<@Valid SalesReturnItemRequest> items
    ) {
    }

    public record PurchaseReturnItemRequest(
            @NotNull UUID purchaseOrderItemId,
            @NotNull @DecimalMin("0.001") @Digits(integer = 11, fraction = 3) BigDecimal quantity
    ) {
    }

    public record PurchaseReturnRequest(
            @NotNull UUID purchaseOrderId,
            @NotNull UUID sourceWarehouseId,
            @Size(max = 1000) String reason,
            @NotEmpty List<@Valid PurchaseReturnItemRequest> items
    ) {
    }

    public record RejectRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record SalesReturnItemDto(
            UUID id,
            UUID salesOrderItemId,
            UUID productId,
            String productSku,
            String productName,
            String productUnit,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal taxRatePercent,
            BigDecimal unitCost,
            BigDecimal lineSubtotal,
            BigDecimal lineTax,
            BigDecimal lineTotal
    ) {
    }

    public record SalesReturnSummaryDto(
            UUID id,
            String returnNo,
            UUID salesOrderId,
            String soNo,
            UUID customerId,
            String customerName,
            UUID restockWarehouseId,
            String restockWarehouseName,
            SalesReturnStatus status,
            BigDecimal refundTotal,
            UUID createdBy,
            Instant createdAt
    ) {
    }

    public record SalesReturnDto(
            UUID id,
            String returnNo,
            UUID salesOrderId,
            String soNo,
            UUID customerId,
            String customerName,
            UUID restockWarehouseId,
            String restockWarehouseName,
            SalesReturnStatus status,
            String reason,
            BigDecimal refundTotal,
            String rejectionReason,
            UUID restockedBy,
            Instant restockedAt,
            UUID createdBy,
            Instant createdAt,
            List<SalesReturnItemDto> items
    ) {
    }

    public record PurchaseReturnItemDto(
            UUID id,
            UUID purchaseOrderItemId,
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

    public record PurchaseReturnSummaryDto(
            UUID id,
            String returnNo,
            UUID purchaseOrderId,
            String poNo,
            UUID supplierId,
            String supplierName,
            UUID sourceWarehouseId,
            String sourceWarehouseName,
            PurchaseReturnStatus status,
            BigDecimal creditTotal,
            UUID createdBy,
            Instant createdAt
    ) {
    }

    public record PurchaseReturnDto(
            UUID id,
            String returnNo,
            UUID purchaseOrderId,
            String poNo,
            UUID supplierId,
            String supplierName,
            UUID sourceWarehouseId,
            String sourceWarehouseName,
            PurchaseReturnStatus status,
            String reason,
            BigDecimal creditTotal,
            String rejectionReason,
            UUID dispatchedBy,
            Instant dispatchedAt,
            UUID createdBy,
            Instant createdAt,
            List<PurchaseReturnItemDto> items
    ) {
    }
}
