package com.boxaro.catalog;

import com.boxaro.common.TenantOwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "tax_rates")
@Getter
@Setter
public class TaxRate extends TenantOwnedEntity {

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal ratePercent;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
