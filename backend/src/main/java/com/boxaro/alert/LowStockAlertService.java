package com.boxaro.alert;

import com.boxaro.catalog.Product;
import com.boxaro.common.TenantContext;
import com.boxaro.inventory.StockChangedEvent;
import com.boxaro.inventory.StockLevel;
import com.boxaro.inventory.StockLevelRepository;
import com.boxaro.notification.EmailOutboxService;
import com.boxaro.notification.NotificationService;
import com.boxaro.tenant.Tenant;
import com.boxaro.tenant.TenantRepository;
import com.boxaro.user.Role;
import com.boxaro.user.User;
import com.boxaro.user.UserRepository;
import com.boxaro.user.UserStatus;
import com.boxaro.warehouse.Warehouse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LowStockAlertService {

    private static final List<Role> ALERT_RECIPIENT_ROLES = List.of(
            Role.OWNER,
            Role.ADMIN,
            Role.WAREHOUSE_MANAGER,
            Role.PURCHASE_OFFICER
    );

    private final LowStockAlertRepository alertRepo;
    private final StockLevelRepository stockLevelRepo;
    private final UserRepository userRepo;
    private final TenantRepository tenantRepo;
    private final NotificationService notificationService;
    private final EmailOutboxService emailOutboxService;

    @PersistenceContext
    private EntityManager em;

    @Transactional(readOnly = true)
    public Page<AlertDtos.LowStockAlertDto> list(AlertStatus status, Pageable pageable) {
        return alertRepo.search(TenantContext.get(), status != null, status, pageable)
                .map(this::toDto);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onStockChanged(StockChangedEvent event) {
        evaluate(
                event.tenantId(),
                event.productId(),
                event.warehouseId(),
                event.quantityOnHand(),
                event.lowStockThreshold(),
                event.reorderQuantity());
    }

    @Scheduled(cron = "${boxaro.alerts.sweep-cron:0 */15 * * * *}")
    @Transactional
    public void sweepAllTenants() {
        for (StockLevel level : stockLevelRepo.findAllBelowThreshold()) {
            evaluate(
                    level.getTenantId(),
                    level.getProduct().getId(),
                    level.getWarehouse().getId(),
                    level.getQuantityOnHand(),
                    level.getLowStockThreshold(),
                    level.getReorderQuantity());
        }
    }

    @Transactional
    public int sweepCurrentTenant() {
        UUID tenantId = TenantContext.get();
        int evaluated = 0;
        for (StockLevel level : stockLevelRepo.findAllBelowThresholdByTenantId(tenantId)) {
            evaluate(
                    tenantId,
                    level.getProduct().getId(),
                    level.getWarehouse().getId(),
                    level.getQuantityOnHand(),
                    level.getLowStockThreshold(),
                    level.getReorderQuantity());
            evaluated++;
        }
        return evaluated;
    }

    @Transactional
    public void evaluate(
            UUID tenantId,
            UUID productId,
            UUID warehouseId,
            BigDecimal quantityOnHand,
            BigDecimal lowStockThreshold,
            BigDecimal reorderQuantity) {
        boolean isLow = quantityOnHand.compareTo(lowStockThreshold) <= 0;
        Optional<LowStockAlert> existingOpen = alertRepo.findByTenantIdAndProductIdAndWarehouseIdAndStatus(
                tenantId, productId, warehouseId, AlertStatus.OPEN);

        if (isLow && existingOpen.isEmpty()) {
            UUID candidateId = UUID.randomUUID();
            int inserted = em.createNativeQuery("""
                    INSERT INTO low_stock_alerts (
                        id, tenant_id, product_id, warehouse_id, status,
                        quantity_at_trigger, threshold_at_trigger, suggested_reorder_qty,
                        opened_at, created_at, updated_at
                    )
                    VALUES (:id, :tenantId, :productId, :warehouseId, 'OPEN',
                            :qty, :threshold, :reorderQty, now(), now(), now())
                    ON CONFLICT (tenant_id, product_id, warehouse_id) WHERE status = 'OPEN' DO NOTHING
                    """)
                    .setParameter("id", candidateId)
                    .setParameter("tenantId", tenantId)
                    .setParameter("productId", productId)
                    .setParameter("warehouseId", warehouseId)
                    .setParameter("qty", quantityOnHand)
                    .setParameter("threshold", lowStockThreshold)
                    .setParameter("reorderQty", reorderQuantity)
                    .executeUpdate();

            if (inserted > 0) {
                Product product = em.getReference(Product.class, productId);
                Warehouse warehouse = em.getReference(Warehouse.class, warehouseId);
                notifyOpened(tenantId, product, warehouse, quantityOnHand, lowStockThreshold, reorderQuantity);
            }
        } else if (!isLow && existingOpen.isPresent()) {
            LowStockAlert alert = existingOpen.get();
            alert.setStatus(AlertStatus.RESOLVED);
            alert.setResolvedAt(Instant.now());
            alertRepo.save(alert);
        }
    }

    private void notifyOpened(
            UUID tenantId,
            Product product,
            Warehouse warehouse,
            BigDecimal qty,
            BigDecimal threshold,
            BigDecimal reorderQty) {
        String title = "Low stock: %s (%s)".formatted(product.getSku(), warehouse.getCode());
        String body = "%s at %s is at %s %s (threshold: %s). Suggested reorder: %s %s.".formatted(
                product.getName(),
                warehouse.getName(),
                qty,
                product.getUnit(),
                threshold,
                reorderQty,
                product.getUnit());

        boolean emailEnabled = tenantRepo.findById(tenantId)
                .map(Tenant::isLowStockEmailEnabled)
                .orElse(true);

        List<User> recipients = userRepo.findByTenantIdAndRoleInAndStatus(
                tenantId, ALERT_RECIPIENT_ROLES, UserStatus.ACTIVE);

        for (User recipient : recipients) {
            notificationService.create(
                    tenantId,
                    recipient.getId(),
                    "LOW_STOCK",
                    title,
                    body,
                    "/purchase-orders");
            if (emailEnabled) {
                emailOutboxService.enqueue(tenantId, recipient.getEmail(), title, body);
            }
        }
    }

    private AlertDtos.LowStockAlertDto toDto(LowStockAlert a) {
        return new AlertDtos.LowStockAlertDto(
                a.getId(),
                a.getProduct().getId(),
                a.getProduct().getSku(),
                a.getProduct().getName(),
                a.getProduct().getUnit(),
                a.getWarehouse().getId(),
                a.getWarehouse().getCode(),
                a.getWarehouse().getName(),
                a.getStatus(),
                a.getQuantityAtTrigger(),
                a.getThresholdAtTrigger(),
                a.getSuggestedReorderQty(),
                a.getOpenedAt(),
                a.getResolvedAt()
        );
    }
}
