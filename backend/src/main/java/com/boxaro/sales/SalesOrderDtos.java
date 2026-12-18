package com.boxaro.sales;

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

public final class SalesOrderDtos {

    private SalesOrderDtos() {
    }

    public record SalesOrderItemRequest(
            @NotNull UUID productId,
            @NotNull @DecimalMin("0.001") @Digits(integer = 11, fraction = 3) BigDecimal quantity,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal unitPrice
    ) {
    }

    public record SalesOrderRequest(
            @NotNull UUID customerId,
            @NotNull UUID warehouseId,
            LocalDate orderDate,
            @Size(max = 2000) String note,
            @NotEmpty List<@Valid SalesOrderItemRequest> items
    ) {
    }

    public record RejectRequest(
            @NotBlank @Size(max = 1000) String reason
    ) {
    }

    public record SalesOrderItemDto(
            UUID id,
            UUID productId,
            String productSku,
            String productName,
            String productUnit,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal taxRatePercent,
            BigDecimal unitCostAtSale,
            BigDecimal lineSubtotal,
            BigDecimal lineTax,
            BigDecimal lineTotal
    ) {
    }

    public record SalesOrderSummaryDto(
            UUID id,
            String soNo,
            UUID customerId,
            String customerName,
            UUID warehouseId,
            String warehouseName,
            SalesOrderStatus status,
            LocalDate orderDate,
            BigDecimal subtotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal,
            UUID createdBy,
            Instant createdAt
    ) {
    }

    public record SalesOrderDto(
            UUID id,
            String soNo,
            UUID customerId,
            String customerCode,
            String customerName,
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            SalesOrderStatus status,
            LocalDate orderDate,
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
            UUID shippedBy,
            Instant shippedAt,
            Long version,
            UUID createdBy,
            Instant createdAt,
            List<SalesOrderItemDto> items,
            List<String> stockWarnings
    ) {
    }
}
