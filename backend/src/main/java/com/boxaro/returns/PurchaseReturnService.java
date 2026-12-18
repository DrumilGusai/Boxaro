package com.boxaro.returns;

import com.boxaro.common.IllegalStateTransitionException;
import com.boxaro.common.TenantContext;
import com.boxaro.inventory.MovementType;
import com.boxaro.inventory.StockService;
import com.boxaro.numbering.DocType;
import com.boxaro.numbering.DocumentNumberService;
import com.boxaro.purchasing.PurchaseOrder;
import com.boxaro.purchasing.PurchaseOrderItem;
import com.boxaro.purchasing.PurchaseOrderRepository;
import com.boxaro.purchasing.PurchaseOrderStatus;
import com.boxaro.tenant.Tenant;
import com.boxaro.tenant.TenantRepository;
import com.boxaro.warehouse.Warehouse;
import com.boxaro.warehouse.WarehouseRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PurchaseReturnService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final PurchaseReturnRepository returnRepo;
    private final PurchaseOrderRepository purchaseOrderRepo;
    private final WarehouseRepository warehouseRepo;
    private final TenantRepository tenantRepo;
    private final DocumentNumberService numberService;
    private final StockService stockService;
    private final ReturnMapper mapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public Page<ReturnDtos.PurchaseReturnSummaryDto> list(PurchaseReturnStatus status, Pageable pageable) {
        return returnRepo.search(TenantContext.get(), status != null, status, pageable)
                .map(mapper::toPurchaseReturnSummaryDto);
    }

    @Transactional(readOnly = true)
    public ReturnDtos.PurchaseReturnDto get(UUID id) {
        PurchaseReturn pr = returnRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Purchase return not found"));
        return mapper.toPurchaseReturnDto(pr);
    }

    @Transactional
    public ReturnDtos.PurchaseReturnDto create(ReturnDtos.PurchaseReturnRequest req) {
        UUID tenantId = TenantContext.get();
        PurchaseOrder po = purchaseOrderRepo.findWithItemsByIdAndTenantId(req.purchaseOrderId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));
        if (po.getStatus() != PurchaseOrderStatus.RECEIVED) {
            throw new IllegalStateTransitionException(
                    po.getStatus().name(),
                    "Purchase returns can only be created against RECEIVED purchase orders");
        }

        Warehouse sourceWh = warehouseRepo.findByIdAndTenantId(req.sourceWarehouseId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Source warehouse not found"));

        Map<UUID, PurchaseOrderItem> poItemsById = po.getItems().stream()
                .collect(Collectors.toMap(PurchaseOrderItem::getId, i -> i));

        PurchaseReturn ret = new PurchaseReturn();
        ret.setTenantId(tenantId);
        ret.setReturnNo(numberService.next(tenantId, DocType.PR));
        ret.setPurchaseOrder(po);
        ret.setSupplier(po.getSupplier());
        ret.setSourceWarehouse(sourceWh);
        ret.setReason(req.reason());
        ret.setStatus(PurchaseReturnStatus.DRAFT);

        Map<UUID, BigDecimal> requestedByLine = new HashMap<>();
        BigDecimal creditTotal = BigDecimal.ZERO;

        for (ReturnDtos.PurchaseReturnItemRequest lineReq : req.items()) {
            PurchaseOrderItem poItem = poItemsById.get(lineReq.purchaseOrderItemId());
            if (poItem == null) {
                throw new IllegalArgumentException("Purchase order item does not belong to purchase order " + po.getPoNo());
            }

            BigDecimal qty = lineReq.quantity().setScale(3, RoundingMode.HALF_UP);
            BigDecimal cumulative = requestedByLine.merge(poItem.getId(), qty, BigDecimal::add);
            BigDecimal alreadyReturned = returnRepo.sumActiveReturnedQuantity(tenantId, poItem.getId(), false, null);
            if (alreadyReturned.add(cumulative).compareTo(poItem.getQuantity()) > 0) {
                throw new IllegalArgumentException("Return quantity exceeds received quantity for " + poItem.getProduct().getSku());
            }

            BigDecimal unitPrice = poItem.getUnitPrice();
            BigDecimal taxRate = poItem.getTaxRatePercent();
            BigDecimal lineSubtotal = qty.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTax = lineSubtotal.multiply(taxRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = lineSubtotal.add(lineTax);

            PurchaseReturnItem item = new PurchaseReturnItem();
            item.setTenantId(tenantId);
            item.setPurchaseReturn(ret);
            item.setPurchaseOrderItem(poItem);
            item.setProduct(poItem.getProduct());
            item.setQuantity(qty);
            item.setUnitPrice(unitPrice);
            item.setTaxRatePercent(taxRate);
            item.setLineSubtotal(lineSubtotal);
            item.setLineTax(lineTax);
            item.setLineTotal(lineTotal);
            ret.getItems().add(item);

            creditTotal = creditTotal.add(lineTotal);
        }

        ret.setCreditTotal(creditTotal);
        return mapper.toPurchaseReturnDto(returnRepo.save(ret));
    }

    @Transactional
    public ReturnDtos.PurchaseReturnDto submit(UUID id, UUID actorId) {
        PurchaseReturn ret = requireStatus(id, PurchaseReturnStatus.DRAFT);
        ret.setStatus(PurchaseReturnStatus.PENDING_APPROVAL);
        ret.setSubmittedBy(actorId);
        ret.setSubmittedAt(Instant.now());
        return mapper.toPurchaseReturnDto(ret);
    }

    @Transactional
    public ReturnDtos.PurchaseReturnDto approve(UUID id, UUID approverId) {
        PurchaseReturn ret = requireStatus(id, PurchaseReturnStatus.PENDING_APPROVAL);
        if (ret.getCreatedBy() != null && ret.getCreatedBy().equals(approverId)) {
            throw new AccessDeniedException("Creator cannot approve their own purchase return");
        }
        ret.setStatus(PurchaseReturnStatus.APPROVED);
        ret.setApprovedBy(approverId);
        ret.setApprovedAt(Instant.now());
        return mapper.toPurchaseReturnDto(ret);
    }

    @Transactional
    public ReturnDtos.PurchaseReturnDto reject(UUID id, UUID approverId, String reason) {
        PurchaseReturn ret = requireStatus(id, PurchaseReturnStatus.PENDING_APPROVAL);
        ret.setStatus(PurchaseReturnStatus.REJECTED);
        ret.setRejectedBy(approverId);
        ret.setRejectedAt(Instant.now());
        ret.setRejectionReason(reason.trim());
        return mapper.toPurchaseReturnDto(ret);
    }

    @Transactional
    public ReturnDtos.PurchaseReturnDto cancel(UUID id) {
        PurchaseReturn ret = returnRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Purchase return not found"));
        if (ret.getStatus() != PurchaseReturnStatus.DRAFT && ret.getStatus() != PurchaseReturnStatus.APPROVED) {
            throw new IllegalStateTransitionException(
                    ret.getStatus().name(),
                    "Only DRAFT or APPROVED purchase returns can be cancelled");
        }
        ret.setStatus(PurchaseReturnStatus.CANCELLED);
        return mapper.toPurchaseReturnDto(ret);
    }

    @Transactional
    public ReturnDtos.PurchaseReturnDto dispatch(UUID id, UUID actorId) {
        UUID tenantId = TenantContext.get();
        PurchaseReturn locked = returnRepo.findWithLockByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Purchase return not found"));
        if (locked.getStatus() != PurchaseReturnStatus.APPROVED) {
            throw new IllegalStateTransitionException(locked.getStatus().name(), "Expected APPROVED purchase return");
        }

        PurchaseReturn ret = returnRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Purchase return not found"));
        Tenant tenant = tenantRepo.findById(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

        UUID warehouseId = ret.getSourceWarehouse().getId();
        List<StockService.StockKey> keys = ret.getItems().stream()
                .map(i -> new StockService.StockKey(i.getProduct().getId(), warehouseId))
                .toList();
        stockService.lockAll(tenantId, keys);

        for (PurchaseReturnItem item : ret.getItems()) {
            BigDecimal alreadyReturned = returnRepo.sumActiveReturnedQuantity(
                    tenantId, item.getPurchaseOrderItem().getId(), true, ret.getId());
            if (alreadyReturned.add(item.getQuantity()).compareTo(item.getPurchaseOrderItem().getQuantity()) > 0) {
                throw new IllegalArgumentException(
                        "Return quantity exceeds received quantity for " + item.getProduct().getSku());
            }

            stockService.issue(
                    item.getProduct().getId(),
                    warehouseId,
                    item.getQuantity(),
                    tenant.isAllowNegativeStock(),
                    MovementType.PURCHASE_RETURN,
                    "PURCHASE_RETURN",
                    ret.getId());
        }

        ret.setStatus(PurchaseReturnStatus.DISPATCHED);
        ret.setDispatchedBy(actorId);
        ret.setDispatchedAt(Instant.now());

        eventPublisher.publishEvent(new PurchaseReturnDispatchedEvent(
                tenantId,
                ret.getId(),
                ret.getSupplier().getId(),
                ret.getCreditTotal(),
                actorId
        ));

        return mapper.toPurchaseReturnDto(ret);
    }

    private PurchaseReturn requireStatus(UUID id, PurchaseReturnStatus expected) {
        PurchaseReturn ret = returnRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Purchase return not found"));
        if (ret.getStatus() != expected) {
            throw new IllegalStateTransitionException(ret.getStatus().name(), "Expected status " + expected);
        }
        return ret;
    }
}
