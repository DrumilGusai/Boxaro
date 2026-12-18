package com.boxaro.inventory;

import com.boxaro.common.PaginationUtil;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class StockController {

    private final InventoryQueryService queryService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/stock-levels")
    public Page<InventoryDtos.StockLevelDto> listStockLevels(
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID productId,
            @RequestParam(defaultValue = "false") boolean lowStockOnly,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable) {
        return queryService.listStockLevels(warehouseId, productId, lowStockOnly, q, PaginationUtil.cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER')")
    @PutMapping("/stock-levels/{id}/thresholds")
    public InventoryDtos.StockLevelDto updateThresholds(
            @PathVariable UUID id,
            @Valid @RequestBody InventoryDtos.UpdateThresholdsRequest req) {
        return queryService.updateThresholds(id, req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER')")
    @PutMapping("/stock-levels/thresholds")
    public InventoryDtos.StockLevelDto upsertThresholds(
            @Valid @RequestBody InventoryDtos.UpsertThresholdsRequest req) {
        return queryService.upsertThresholds(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/stock-movements")
    public InventoryDtos.StockMovementPageDto listMovements(
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) MovementType movementType,
            @RequestParam(required = false) Instant cursorCreatedAt,
            @RequestParam(required = false) UUID cursorId,
            @RequestParam(defaultValue = "30") int limit) {
        return queryService.listMovements(productId, warehouseId, movementType, cursorCreatedAt, cursorId, limit);
    }
}
