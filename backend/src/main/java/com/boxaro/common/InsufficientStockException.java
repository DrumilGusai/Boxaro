package com.boxaro.common;

import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
public class InsufficientStockException extends RuntimeException {

    private final UUID productId;
    private final BigDecimal available;

    public InsufficientStockException(UUID productId, BigDecimal available) {
        super("Insufficient stock for product " + productId + " (available: " + available + ")");
        this.productId = productId;
        this.available = available;
    }
}
