package com.boxaro.returns;

import java.math.BigDecimal;
import java.util.UUID;

public record PurchaseReturnDispatchedEvent(
        UUID tenantId,
        UUID purchaseReturnId,
        UUID supplierId,
        BigDecimal creditTotal,
        UUID actorId
) {
}
