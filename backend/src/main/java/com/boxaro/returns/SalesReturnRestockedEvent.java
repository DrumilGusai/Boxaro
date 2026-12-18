package com.boxaro.returns;

import java.math.BigDecimal;
import java.util.UUID;

public record SalesReturnRestockedEvent(
        UUID tenantId,
        UUID salesReturnId,
        UUID customerId,
        BigDecimal refundTotal,
        UUID actorId
) {
}
