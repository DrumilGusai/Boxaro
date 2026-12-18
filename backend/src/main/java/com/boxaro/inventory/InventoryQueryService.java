package com.boxaro.inventory;

import com.boxaro.common.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InventoryQueryService {

    private final StockLevelRepository stockLevelRepo;
    private final StockMovementRepository movementRepo;
    private final StockService stockService;
    private final InventoryMapper mapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public Page<InventoryDtos.StockLevelDto> listStockLevels(
            UUID warehouseId,
            UUID productId,
            boolean lowStockOnly,
            String q,
            Pageable pageable) {
        String trimmed = q == null ? "" : q.trim();
        return stockLevelRepo.search(
                        TenantContext.get(),
                        warehouseId != null,
                        warehouseId,
                        productId != null,
                        productId,
                        lowStockOnly,
                        !trimmed.isEmpty(),
                        trimmed,
                        pageable)
                .map(mapper::toStockLevelDto);
    }

    @Transactional
    public InventoryDtos.StockLevelDto updateThresholds(UUID stockLevelId, InventoryDtos.UpdateThresholdsRequest req) {
        UUID tenantId = TenantContext.get();
        StockLevel level = stockLevelRepo.findWithDetailsByIdAndTenantId(stockLevelId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Stock level not found"));
        return saveThresholds(level, req.lowStockThreshold(), req.reorderQuantity());
    }

    @Transactional
    public InventoryDtos.StockLevelDto upsertThresholds(InventoryDtos.UpsertThresholdsRequest req) {
        UUID tenantId = TenantContext.get();
        StockLevel level = stockService.lockOrCreate(tenantId, req.productId(), req.warehouseId());
        return saveThresholds(level, req.lowStockThreshold(), req.reorderQuantity());
    }

    @Transactional(readOnly = true)
    public InventoryDtos.StockMovementPageDto listMovements(
            UUID productId,
            UUID warehouseId,
            MovementType movementType,
            Instant cursorCreatedAt,
            UUID cursorId,
            int limit) {
        int cappedLimit = Math.min(Math.max(limit, 1), 100);
        boolean hasCursor = cursorCreatedAt != null && cursorId != null;

        // Fetch limit + 1 rows to detect whether another page exists without a COUNT(*) query.
        List<StockMovement> fetched = movementRepo.findLedgerPage(
                TenantContext.get(),
                productId != null,
                productId,
                warehouseId != null,
                warehouseId,
                movementType != null,
                movementType,
                hasCursor,
                cursorCreatedAt,
                cursorId,
                PageRequest.of(0, cappedLimit + 1));

        boolean hasMore = fetched.size() > cappedLimit;
        List<StockMovement> pageRows = hasMore ? fetched.subList(0, cappedLimit) : fetched;
        List<InventoryDtos.StockMovementDto> items = pageRows.stream()
                .map(mapper::toStockMovementDto)
                .toList();

        Instant nextCreatedAt = hasMore ? pageRows.get(pageRows.size() - 1).getCreatedAt() : null;
        UUID nextId = hasMore ? pageRows.get(pageRows.size() - 1).getId() : null;

        return new InventoryDtos.StockMovementPageDto(items, nextCreatedAt, nextId, hasMore);
    }

    private InventoryDtos.StockLevelDto saveThresholds(
            StockLevel level,
            java.math.BigDecimal threshold,
            java.math.BigDecimal reorderQty) {
        level.setLowStockThreshold(threshold);
        level.setReorderQuantity(reorderQty);
        StockLevel saved = stockLevelRepo.save(level);
        eventPublisher.publishEvent(new StockChangedEvent(
                saved.getTenantId(),
                saved.getId(),
                saved.getProduct().getId(),
                saved.getWarehouse().getId(),
                saved.getQuantityOnHand(),
                saved.getLowStockThreshold(),
                saved.getReorderQuantity()
        ));
        return mapper.toStockLevelDto(saved);
    }
}
