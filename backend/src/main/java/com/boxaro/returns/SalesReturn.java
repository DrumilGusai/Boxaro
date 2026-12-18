package com.boxaro.returns;

import com.boxaro.common.TenantOwnedEntity;
import com.boxaro.partner.Customer;
import com.boxaro.sales.SalesOrder;
import com.boxaro.warehouse.Warehouse;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "sales_returns")
@Getter
@Setter
public class SalesReturn extends TenantOwnedEntity {

    @Column(name = "return_no", nullable = false, length = 40)
    private String returnNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id", nullable = false)
    private SalesOrder salesOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "restock_warehouse_id", nullable = false)
    private Warehouse restockWarehouse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SalesReturnStatus status = SalesReturnStatus.DRAFT;

    private String reason;

    @Column(name = "refund_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal refundTotal = BigDecimal.ZERO;

    @Column(name = "submitted_by")
    private UUID submittedBy;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "rejected_by")
    private UUID rejectedBy;

    @Column(name = "rejected_at")
    private Instant rejectedAt;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "restocked_by")
    private UUID restockedBy;

    @Column(name = "restocked_at")
    private Instant restockedAt;

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    @OneToMany(mappedBy = "salesReturn", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SalesReturnItem> items = new ArrayList<>();
}
