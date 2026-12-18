package com.boxaro.purchasing;

import com.boxaro.catalog.Product;
import com.boxaro.catalog.ProductRepository;
import com.boxaro.common.IllegalStateTransitionException;
import com.boxaro.common.TenantContext;
import com.boxaro.inventory.MovementType;
import com.boxaro.inventory.StockService;
import com.boxaro.numbering.DocType;
import com.boxaro.numbering.DocumentNumberService;
import com.boxaro.partner.Supplier;
import com.boxaro.partner.SupplierRepository;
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
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PurchaseOrderService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final PurchaseOrderRepository poRepo;
    private final SupplierRepository supplierRepo;
    private final WarehouseRepository warehouseRepo;
    private final ProductRepository productRepo;
    private final DocumentNumberService numberService;
    private final StockService stockService;
    private final PurchaseOrderMapper mapper;

    @Transactional(readOnly = true)
    public Page<PurchaseOrderDtos.PurchaseOrderSummaryDto> list(
            PurchaseOrderStatus status,
            UUID supplierId,
            Pageable pageable) {
        return poRepo.search(
                        TenantContext.get(),
                        status != null,
                        status,
                        supplierId != null,
                        supplierId,
                        pageable)
                .map(mapper::toSummaryDto);
    }

    @Transactional(readOnly = true)
    public PurchaseOrderDtos.PurchaseOrderDto get(UUID id) {
        PurchaseOrder po = poRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));
        return mapper.toDto(po);
    }

    @Transactional
    public PurchaseOrderDtos.PurchaseOrderDto create(PurchaseOrderDtos.PurchaseOrderRequest req) {
        UUID tenantId = TenantContext.get();
        PurchaseOrder po = new PurchaseOrder();
        po.setTenantId(tenantId);
        po.setPoNo(numberService.next(tenantId, DocType.PO));
        po.setStatus(PurchaseOrderStatus.DRAFT);
        applyHeaderAndLines(po, req, tenantId);
        return mapper.toDto(poRepo.save(po));
    }

    @Transactional
    public PurchaseOrderDtos.PurchaseOrderDto update(UUID id, PurchaseOrderDtos.PurchaseOrderRequest req) {
        UUID tenantId = TenantContext.get();
        PurchaseOrder po = poRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));
        if (po.getStatus() != PurchaseOrderStatus.DRAFT && po.getStatus() != PurchaseOrderStatus.REJECTED) {
            throw new IllegalStateTransitionException(
                    po.getStatus().name(),
                    "Only DRAFT or REJECTED purchase orders can be edited");
        }
        po.setStatus(PurchaseOrderStatus.DRAFT);
        po.setRejectionReason(null);
        applyHeaderAndLines(po, req, tenantId);
        return mapper.toDto(poRepo.save(po));
    }

    @Transactional
    public PurchaseOrderDtos.PurchaseOrderDto submit(UUID id, UUID actorId) {
        PurchaseOrder po = requireWithItemsAndStatus(id, PurchaseOrderStatus.DRAFT);
        if (po.getItems().isEmpty()) {
            throw new IllegalArgumentException("Purchase order must have at least one item");
        }
        po.setStatus(PurchaseOrderStatus.PENDING_APPROVAL);
        po.setSubmittedBy(actorId);
        po.setSubmittedAt(Instant.now());
        return mapper.toDto(po);
    }

    @Transactional
    public PurchaseOrderDtos.PurchaseOrderDto approve(UUID id, UUID approverId) {
        PurchaseOrder po = requireWithItemsAndStatus(id, PurchaseOrderStatus.PENDING_APPROVAL);
        if (po.getCreatedBy() != null && po.getCreatedBy().equals(approverId)) {
            throw new AccessDeniedException("Creator cannot approve their own purchase order");
        }
        po.setStatus(PurchaseOrderStatus.APPROVED);
        po.setApprovedBy(approverId);
        po.setApprovedAt(Instant.now());
        return mapper.toDto(po);
    }

    @Transactional
    public PurchaseOrderDtos.PurchaseOrderDto reject(UUID id, UUID approverId, String reason) {
        PurchaseOrder po = requireWithItemsAndStatus(id, PurchaseOrderStatus.PENDING_APPROVAL);
        po.setStatus(PurchaseOrderStatus.REJECTED);
        po.setRejectedBy(approverId);
        po.setRejectedAt(Instant.now());
        po.setRejectionReason(reason.trim());
        return mapper.toDto(po);
    }

    @Transactional
    public PurchaseOrderDtos.PurchaseOrderDto cancel(UUID id) {
        PurchaseOrder po = poRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));
        if (po.getStatus() != PurchaseOrderStatus.DRAFT && po.getStatus() != PurchaseOrderStatus.APPROVED) {
            throw new IllegalStateTransitionException(
                    po.getStatus().name(),
                    "Only DRAFT or APPROVED purchase orders can be cancelled");
        }
        po.setStatus(PurchaseOrderStatus.CANCELLED);
        return mapper.toDto(po);
    }

    @Transactional
    public PurchaseOrderDtos.PurchaseOrderDto receive(UUID id, UUID receiverId) {
        UUID tenantId = TenantContext.get();
        // Lock the PO row first so two concurrent receive requests serialize cleanly.
        PurchaseOrder locked = poRepo.findWithLockByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));
        if (locked.getStatus() != PurchaseOrderStatus.APPROVED) {
            throw new IllegalStateTransitionException(
                    locked.getStatus().name(),
                    "Expected APPROVED purchase order");
        }

        PurchaseOrder po = poRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));

        UUID warehouseId = po.getWarehouse().getId();
        List<StockService.StockKey> keys = po.getItems().stream()
                .map(item -> new StockService.StockKey(item.getProduct().getId(), warehouseId))
                .toList();
        stockService.lockAll(tenantId, keys);

        for (PurchaseOrderItem item : po.getItems()) {
            stockService.receive(
                    item.getProduct().getId(),
                    warehouseId,
                    item.getQuantity(),
                    item.getUnitPrice(),
                    MovementType.PURCHASE_RECEIPT,
                    "PURCHASE_ORDER",
                    po.getId());
        }

        po.setStatus(PurchaseOrderStatus.RECEIVED);
        po.setReceivedBy(receiverId);
        po.setReceivedAt(Instant.now());
        return mapper.toDto(po);
    }

    private PurchaseOrder requireWithItemsAndStatus(UUID id, PurchaseOrderStatus expected) {
        PurchaseOrder po = poRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));
        if (po.getStatus() != expected) {
            throw new IllegalStateTransitionException(po.getStatus().name(), "Expected status " + expected);
        }
        return po;
    }

    private void applyHeaderAndLines(
            PurchaseOrder po,
            PurchaseOrderDtos.PurchaseOrderRequest req,
            UUID tenantId) {
        Supplier supplier = supplierRepo.findByIdAndTenantId(req.supplierId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Supplier not found"));
        Warehouse warehouse = warehouseRepo.findByIdAndTenantId(req.warehouseId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Warehouse not found"));

        po.setSupplier(supplier);
        po.setWarehouse(warehouse);
        po.setOrderDate(req.orderDate() != null ? req.orderDate() : LocalDate.now());
        po.setExpectedDate(req.expectedDate());
        po.setNote(req.note());

        po.getItems().clear();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;

        for (PurchaseOrderDtos.PurchaseOrderItemRequest lineReq : req.items()) {
            Product product = productRepo.findWithDetailsByIdAndTenantId(lineReq.productId(), tenantId)
                    .orElseThrow(() -> new EntityNotFoundException("Product not found"));

            BigDecimal qty = lineReq.quantity().setScale(3, RoundingMode.HALF_UP);
            BigDecimal unitPrice = lineReq.unitPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal taxRate = product.getTaxRate() != null
                    ? product.getTaxRate().getRatePercent()
                    : BigDecimal.ZERO;

            BigDecimal lineSubtotal = qty.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTax = lineSubtotal.multiply(taxRate)
                    .divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = lineSubtotal.add(lineTax);

            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setTenantId(tenantId);
            item.setPurchaseOrder(po);
            item.setProduct(product);
            item.setQuantity(qty);
            item.setUnitPrice(unitPrice);
            item.setTaxRatePercent(taxRate);
            item.setLineSubtotal(lineSubtotal);
            item.setLineTax(lineTax);
            item.setLineTotal(lineTotal);
            po.getItems().add(item);

            subtotal = subtotal.add(lineSubtotal);
            taxTotal = taxTotal.add(lineTax);
        }

        po.setSubtotal(subtotal);
        po.setTaxTotal(taxTotal);
        po.setGrandTotal(subtotal.add(taxTotal));
    }
}
