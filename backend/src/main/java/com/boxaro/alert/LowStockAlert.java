package com.boxaro.alert;

import com.boxaro.catalog.Product;
import com.boxaro.common.TenantOwnedEntity;
import com.boxaro.warehouse.Warehouse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "low_stock_alerts")
@Getter
@Setter
public class LowStockAlert extends TenantOwnedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AlertStatus status = AlertStatus.OPEN;

    @Column(name = "quantity_at_trigger", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantityAtTrigger;

    @Column(name = "threshold_at_trigger", nullable = false, precision = 14, scale = 3)
    private BigDecimal thresholdAtTrigger;

    @Column(name = "suggested_reorder_qty", nullable = false, precision = 14, scale = 3)
    private BigDecimal suggestedReorderQty;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt = Instant.now();

    @Column(name = "resolved_at")
    private Instant resolvedAt;
}
