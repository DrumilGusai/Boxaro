package com.boxaro.returns;

import com.boxaro.common.IllegalStateTransitionException;
import com.boxaro.common.TenantContext;
import com.boxaro.inventory.MovementType;
import com.boxaro.inventory.StockService;
import com.boxaro.numbering.DocType;
import com.boxaro.numbering.DocumentNumberService;
import com.boxaro.sales.SalesOrder;
import com.boxaro.sales.SalesOrderItem;
import com.boxaro.sales.SalesOrderRepository;
import com.boxaro.sales.SalesOrderStatus;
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
public class SalesReturnService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final SalesReturnRepository returnRepo;
    private final SalesOrderRepository salesOrderRepo;
    private final WarehouseRepository warehouseRepo;
    private final DocumentNumberService numberService;
    private final StockService stockService;
    private final ReturnMapper mapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public Page<ReturnDtos.SalesReturnSummaryDto> list(SalesReturnStatus status, Pageable pageable) {
        return returnRepo.search(TenantContext.get(), status != null, status, pageable)
                .map(mapper::toSalesReturnSummaryDto);
    }

    @Transactional(readOnly = true)
    public ReturnDtos.SalesReturnDto get(UUID id) {
        SalesReturn sr = returnRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Sales return not found"));
        return mapper.toSalesReturnDto(sr);
    }

    @Transactional
    public ReturnDtos.SalesReturnDto create(ReturnDtos.SalesReturnRequest req) {
        UUID tenantId = TenantContext.get();
        SalesOrder so = salesOrderRepo.findWithItemsByIdAndTenantId(req.salesOrderId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));
        if (so.getStatus() != SalesOrderStatus.SHIPPED) {
            throw new IllegalStateTransitionException(
                    so.getStatus().name(),
                    "Sales returns can only be created against SHIPPED sales orders");
        }

        Warehouse restockWh = warehouseRepo.findByIdAndTenantId(req.restockWarehouseId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Restock warehouse not found"));

        Map<UUID, SalesOrderItem> soItemsById = so.getItems().stream()
                .collect(Collectors.toMap(SalesOrderItem::getId, i -> i));

        SalesReturn ret = new SalesReturn();
        ret.setTenantId(tenantId);
        ret.setReturnNo(numberService.next(tenantId, DocType.SR));
        ret.setSalesOrder(so);
        ret.setCustomer(so.getCustomer());
        ret.setRestockWarehouse(restockWh);
        ret.setReason(req.reason());
        ret.setStatus(SalesReturnStatus.DRAFT);

        Map<UUID, BigDecimal> requestedByLine = new HashMap<>();
        BigDecimal refundTotal = BigDecimal.ZERO;

        for (ReturnDtos.SalesReturnItemRequest lineReq : req.items()) {
            SalesOrderItem soItem = soItemsById.get(lineReq.salesOrderItemId());
            if (soItem == null) {
                throw new IllegalArgumentException("Sales order item does not belong to sales order " + so.getSoNo());
            }

            BigDecimal qty = lineReq.quantity().setScale(3, RoundingMode.HALF_UP);
            BigDecimal cumulative = requestedByLine.merge(soItem.getId(), qty, BigDecimal::add);
            BigDecimal alreadyReturned = returnRepo.sumActiveReturnedQuantity(tenantId, soItem.getId(), false, null);
            if (alreadyReturned.add(cumulative).compareTo(soItem.getQuantity()) > 0) {
                throw new IllegalArgumentException("Return quantity exceeds shipped quantity for " + soItem.getProduct().getSku());
            }

            BigDecimal unitPrice = soItem.getUnitPrice();
            BigDecimal taxRate = soItem.getTaxRatePercent();
            BigDecimal lineSubtotal = qty.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTax = lineSubtotal.multiply(taxRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = lineSubtotal.add(lineTax);

            SalesReturnItem item = new SalesReturnItem();
            item.setTenantId(tenantId);
            item.setSalesReturn(ret);
            item.setSalesOrderItem(soItem);
            item.setProduct(soItem.getProduct());
            item.setQuantity(qty);
            item.setUnitPrice(unitPrice);
            item.setTaxRatePercent(taxRate);
            item.setUnitCost(soItem.getUnitCostAtSale() != null ? soItem.getUnitCostAtSale() : BigDecimal.ZERO);
            item.setLineSubtotal(lineSubtotal);
            item.setLineTax(lineTax);
            item.setLineTotal(lineTotal);
            ret.getItems().add(item);

            refundTotal = refundTotal.add(lineTotal);
        }

        ret.setRefundTotal(refundTotal);
        return mapper.toSalesReturnDto(returnRepo.save(ret));
    }

    @Transactional
    public ReturnDtos.SalesReturnDto submit(UUID id, UUID actorId) {
        SalesReturn ret = requireStatus(id, SalesReturnStatus.DRAFT);
        ret.setStatus(SalesReturnStatus.PENDING_APPROVAL);
        ret.setSubmittedBy(actorId);
        ret.setSubmittedAt(Instant.now());
        return mapper.toSalesReturnDto(ret);
    }

    @Transactional
    public ReturnDtos.SalesReturnDto approve(UUID id, UUID approverId) {
        SalesReturn ret = requireStatus(id, SalesReturnStatus.PENDING_APPROVAL);
        if (ret.getCreatedBy() != null && ret.getCreatedBy().equals(approverId)) {
            throw new AccessDeniedException("Creator cannot approve their own sales return");
        }
        ret.setStatus(SalesReturnStatus.APPROVED);
        ret.setApprovedBy(approverId);
        ret.setApprovedAt(Instant.now());
        return mapper.toSalesReturnDto(ret);
    }

    @Transactional
    public ReturnDtos.SalesReturnDto reject(UUID id, UUID approverId, String reason) {
        SalesReturn ret = requireStatus(id, SalesReturnStatus.PENDING_APPROVAL);
        ret.setStatus(SalesReturnStatus.REJECTED);
        ret.setRejectedBy(approverId);
        ret.setRejectedAt(Instant.now());
        ret.setRejectionReason(reason.trim());
        return mapper.toSalesReturnDto(ret);
    }

    @Transactional
    public ReturnDtos.SalesReturnDto cancel(UUID id) {
        SalesReturn ret = returnRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Sales return not found"));
        if (ret.getStatus() != SalesReturnStatus.DRAFT && ret.getStatus() != SalesReturnStatus.APPROVED) {
            throw new IllegalStateTransitionException(
                    ret.getStatus().name(),
                    "Only DRAFT or APPROVED sales returns can be cancelled");
        }
        ret.setStatus(SalesReturnStatus.CANCELLED);
        return mapper.toSalesReturnDto(ret);
    }

    @Transactional
    public ReturnDtos.SalesReturnDto restock(UUID id, UUID actorId) {
        UUID tenantId = TenantContext.get();
        SalesReturn locked = returnRepo.findWithLockByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Sales return not found"));
        if (locked.getStatus() != SalesReturnStatus.APPROVED) {
            throw new IllegalStateTransitionException(locked.getStatus().name(), "Expected APPROVED sales return");
        }

        SalesReturn ret = returnRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Sales return not found"));

        UUID warehouseId = ret.getRestockWarehouse().getId();
        List<StockService.StockKey> keys = ret.getItems().stream()
                .map(i -> new StockService.StockKey(i.getProduct().getId(), warehouseId))
                .toList();
        stockService.lockAll(tenantId, keys);

        for (SalesReturnItem item : ret.getItems()) {
            BigDecimal alreadyReturned = returnRepo.sumActiveReturnedQuantity(
                    tenantId, item.getSalesOrderItem().getId(), true, ret.getId());
            if (alreadyReturned.add(item.getQuantity()).compareTo(item.getSalesOrderItem().getQuantity()) > 0) {
                throw new IllegalArgumentException(
                        "Return quantity exceeds shipped quantity for " + item.getProduct().getSku());
            }

            // Spec 9.4: restock at original sale unit cost so weighted avg cost isn't distorted.
            stockService.receive(
                    item.getProduct().getId(),
                    warehouseId,
                    item.getQuantity(),
                    item.getUnitCost(),
                    MovementType.SALES_RETURN,
                    "SALES_RETURN",
                    ret.getId());
        }

        ret.setStatus(SalesReturnStatus.RESTOCKED);
        ret.setRestockedBy(actorId);
        ret.setRestockedAt(Instant.now());

        eventPublisher.publishEvent(new SalesReturnRestockedEvent(
                tenantId,
                ret.getId(),
                ret.getCustomer().getId(),
                ret.getRefundTotal(),
                actorId
        ));

        return mapper.toSalesReturnDto(ret);
    }

    private SalesReturn requireStatus(UUID id, SalesReturnStatus expected) {
        SalesReturn ret = returnRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Sales return not found"));
        if (ret.getStatus() != expected) {
            throw new IllegalStateTransitionException(ret.getStatus().name(), "Expected status " + expected);
        }
        return ret;
    }
}
