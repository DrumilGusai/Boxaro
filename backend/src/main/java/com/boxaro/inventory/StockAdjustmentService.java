package com.boxaro.inventory;

import com.boxaro.catalog.Product;
import com.boxaro.catalog.ProductRepository;
import com.boxaro.common.IllegalStateTransitionException;
import com.boxaro.common.TenantContext;
import com.boxaro.numbering.DocType;
import com.boxaro.numbering.DocumentNumberService;
import com.boxaro.tenant.Tenant;
import com.boxaro.tenant.TenantRepository;
import com.boxaro.warehouse.Warehouse;
import com.boxaro.warehouse.WarehouseRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockAdjustmentService {

    private final StockAdjustmentRepository adjustmentRepo;
    private final WarehouseRepository warehouseRepo;
    private final ProductRepository productRepo;
    private final TenantRepository tenantRepo;
    private final StockLevelRepository stockLevelRepo;
    private final DocumentNumberService numberService;
    private final StockService stockService;
    private final TransferAdjustmentMapper mapper;

    @Transactional(readOnly = true)
    public Page<TransferAdjustmentDtos.StockAdjustmentSummaryDto> list(
            StockAdjustmentStatus status,
            Pageable pageable) {
        return adjustmentRepo.search(TenantContext.get(), status != null, status, pageable)
                .map(mapper::toAdjustmentSummaryDto);
    }

    @Transactional(readOnly = true)
    public TransferAdjustmentDtos.StockAdjustmentDto get(UUID id) {
        StockAdjustment adj = adjustmentRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Stock adjustment not found"));
        return mapper.toAdjustmentDto(adj);
    }

    @Transactional
    public TransferAdjustmentDtos.StockAdjustmentDto create(
            TransferAdjustmentDtos.StockAdjustmentRequest req,
            UUID actorId) {
        UUID tenantId = TenantContext.get();
        Warehouse warehouse = warehouseRepo.findByIdAndTenantId(req.warehouseId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Warehouse not found"));

        StockAdjustment adj = new StockAdjustment();
        adj.setTenantId(tenantId);
        adj.setAdjustmentNo(numberService.next(tenantId, DocType.SA));
        adj.setWarehouse(warehouse);
        adj.setReason(req.reason());
        adj.setStatus(StockAdjustmentStatus.DRAFT);
        adj.setNote(req.note());
        adj.setSubmittedBy(actorId);
        adj.setSubmittedAt(Instant.now());

        for (TransferAdjustmentDtos.AdjustmentItemRequest line : req.items()) {
            if (line.quantityDelta().compareTo(BigDecimal.ZERO) == 0) {
                throw new IllegalArgumentException("Adjustment quantity delta cannot be zero");
            }
            Product product = productRepo.findWithDetailsByIdAndTenantId(line.productId(), tenantId)
                    .orElseThrow(() -> new EntityNotFoundException("Product not found"));
            StockAdjustmentItem item = new StockAdjustmentItem();
            item.setTenantId(tenantId);
            item.setAdjustment(adj);
            item.setProduct(product);
            item.setQuantityDelta(line.quantityDelta().setScale(3, RoundingMode.HALF_UP));
            adj.getItems().add(item);
        }

        return mapper.toAdjustmentDto(adjustmentRepo.save(adj));
    }

    @Transactional
    public TransferAdjustmentDtos.StockAdjustmentDto approve(UUID id, UUID approverId) {
        StockAdjustment adj = adjustmentRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Stock adjustment not found"));
        if (adj.getStatus() != StockAdjustmentStatus.DRAFT) {
            throw new IllegalStateTransitionException(adj.getStatus().name(), "Expected DRAFT adjustment");
        }
        if (adj.getCreatedBy() != null && adj.getCreatedBy().equals(approverId)) {
            throw new AccessDeniedException("Creator cannot approve their own stock adjustment");
        }
        adj.setStatus(StockAdjustmentStatus.APPROVED);
        adj.setApprovedBy(approverId);
        adj.setApprovedAt(Instant.now());
        return mapper.toAdjustmentDto(adj);
    }

    @Transactional
    public TransferAdjustmentDtos.StockAdjustmentDto reject(UUID id, UUID approverId, String reason) {
        StockAdjustment adj = adjustmentRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Stock adjustment not found"));
        if (adj.getStatus() != StockAdjustmentStatus.DRAFT) {
            throw new IllegalStateTransitionException(adj.getStatus().name(), "Expected DRAFT adjustment");
        }
        adj.setStatus(StockAdjustmentStatus.REJECTED);
        adj.setRejectedBy(approverId);
        adj.setRejectedAt(Instant.now());
        adj.setRejectionReason(reason.trim());
        return mapper.toAdjustmentDto(adj);
    }

    @Transactional
    public TransferAdjustmentDtos.StockAdjustmentDto post(UUID id, UUID actorId) {
        UUID tenantId = TenantContext.get();
        StockAdjustment locked = adjustmentRepo.findWithLockByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Stock adjustment not found"));
        if (locked.getStatus() != StockAdjustmentStatus.APPROVED) {
            throw new IllegalStateTransitionException(locked.getStatus().name(), "Expected APPROVED adjustment");
        }

        StockAdjustment adj = adjustmentRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Stock adjustment not found"));
        Tenant tenant = tenantRepo.findById(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

        UUID warehouseId = adj.getWarehouse().getId();
        List<StockService.StockKey> keys = adj.getItems().stream()
                .map(i -> new StockService.StockKey(i.getProduct().getId(), warehouseId))
                .toList();
        stockService.lockAll(tenantId, keys);

        for (StockAdjustmentItem item : adj.getItems()) {
            BigDecimal delta = item.getQuantityDelta();
            if (delta.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal unitCost = stockLevelRepo
                        .findByTenantIdAndProductIdAndWarehouseId(tenantId, item.getProduct().getId(), warehouseId)
                        .map(StockLevel::getAvgCost)
                        .filter(c -> c.compareTo(BigDecimal.ZERO) > 0)
                        .orElse(item.getProduct().getPurchasePrice());
                stockService.receive(
                        item.getProduct().getId(),
                        warehouseId,
                        delta,
                        unitCost,
                        MovementType.ADJUSTMENT_IN,
                        "STOCK_ADJUSTMENT",
                        adj.getId());
            } else {
                stockService.issue(
                        item.getProduct().getId(),
                        warehouseId,
                        delta.abs(),
                        tenant.isAllowNegativeStock(),
                        MovementType.ADJUSTMENT_OUT,
                        "STOCK_ADJUSTMENT",
                        adj.getId());
            }
        }

        adj.setStatus(StockAdjustmentStatus.POSTED);
        adj.setPostedBy(actorId);
        adj.setPostedAt(Instant.now());
        return mapper.toAdjustmentDto(adj);
    }
}
