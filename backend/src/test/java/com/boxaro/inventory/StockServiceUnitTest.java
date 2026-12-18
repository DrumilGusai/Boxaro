package com.boxaro.inventory;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class StockServiceUnitTest {

    @Test
    void weightedAverageCostRecomputesAccuratelyAcrossReceipts() {
        // 10 units @ 100.0000 + 5 units @ 130.0000 = 1650 / 15 = 110.0000
        BigDecimal avg = StockService.computeWeightedAvgCost(
                new BigDecimal("10.000"),
                new BigDecimal("100.0000"),
                new BigDecimal("5.000"),
                new BigDecimal("130.0000"),
                new BigDecimal("15.000"));

        assertThat(avg).isEqualByComparingTo("110.0000");
    }

    @Test
    void weightedAverageCostResetsToReceiptPriceWhenExistingStockWasZeroOrNegative() {
        BigDecimal fromZero = StockService.computeWeightedAvgCost(
                BigDecimal.ZERO,
                new BigDecimal("99.0000"),
                new BigDecimal("4.000"),
                new BigDecimal("55.2500"),
                new BigDecimal("4.000"));
        assertThat(fromZero).isEqualByComparingTo("55.2500");

        BigDecimal fromNegative = StockService.computeWeightedAvgCost(
                new BigDecimal("-2.000"),
                new BigDecimal("80.0000"),
                new BigDecimal("5.000"),
                new BigDecimal("60.0000"),
                new BigDecimal("3.000"));
        assertThat(fromNegative).isEqualByComparingTo("60.0000");
    }
}
