package com.boxaro.inventory;

import java.math.BigDecimal;
import java.util.UUID;

public record StockChangedEvent(
        UUID tenantId,
        UUID stockLevelId,
        UUID productId,
        UUID warehouseId,
        BigDecimal quantityOnHand,
        BigDecimal lowStockThreshold,
        BigDecimal reorderQuantity
) {
}
