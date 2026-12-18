package com.boxaro.alert;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class AlertDtos {

    private AlertDtos() {
    }

    public record LowStockAlertDto(
            UUID id,
            UUID productId,
            String productSku,
            String productName,
            String productUnit,
            UUID warehouseId,
            String warehouseCode,
            String warehouseName,
            AlertStatus status,
            BigDecimal quantityAtTrigger,
            BigDecimal thresholdAtTrigger,
            BigDecimal suggestedReorderQty,
            Instant openedAt,
            Instant resolvedAt
    ) {
    }
}
