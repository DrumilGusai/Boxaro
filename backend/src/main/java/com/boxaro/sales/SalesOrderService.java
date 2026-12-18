package com.boxaro.sales;

import com.boxaro.catalog.Product;
import com.boxaro.catalog.ProductRepository;
import com.boxaro.common.IllegalStateTransitionException;
import com.boxaro.common.TenantContext;
import com.boxaro.inventory.MovementType;
import com.boxaro.inventory.StockLevel;
import com.boxaro.inventory.StockLevelRepository;
import com.boxaro.inventory.StockService;
import com.boxaro.numbering.DocType;
import com.boxaro.numbering.DocumentNumberService;
import com.boxaro.partner.Customer;
import com.boxaro.partner.CustomerRepository;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SalesOrderService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final SalesOrderRepository soRepo;
    private final CustomerRepository customerRepo;
    private final WarehouseRepository warehouseRepo;
    private final ProductRepository productRepo;
    private final TenantRepository tenantRepo;
    private final StockLevelRepository stockLevelRepo;
    private final DocumentNumberService numberService;
    private final StockService stockService;
    private final SalesOrderMapper mapper;

    @Transactional(readOnly = true)
    public Page<SalesOrderDtos.SalesOrderSummaryDto> list(
            SalesOrderStatus status,
            UUID customerId,
            Pageable pageable) {
        return soRepo.search(
                        TenantContext.get(),
                        status != null,
                        status,
                        customerId != null,
                        customerId,
                        pageable)
                .map(mapper::toSummaryDto);
    }

    @Transactional(readOnly = true)
    public SalesOrderDtos.SalesOrderDto get(UUID id) {
        SalesOrder so = soRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));
        return mapper.toDto(so, List.of());
    }

    @Transactional
    public SalesOrderDtos.SalesOrderDto create(SalesOrderDtos.SalesOrderRequest req) {
        UUID tenantId = TenantContext.get();
        SalesOrder so = new SalesOrder();
        so.setTenantId(tenantId);
        so.setSoNo(numberService.next(tenantId, DocType.SO));
        so.setStatus(SalesOrderStatus.DRAFT);
        applyHeaderAndLines(so, req, tenantId);
        return mapper.toDto(soRepo.save(so), List.of());
    }

    @Transactional
    public SalesOrderDtos.SalesOrderDto update(UUID id, SalesOrderDtos.SalesOrderRequest req) {
        UUID tenantId = TenantContext.get();
        SalesOrder so = soRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));
        if (so.getStatus() != SalesOrderStatus.DRAFT && so.getStatus() != SalesOrderStatus.REJECTED) {
            throw new IllegalStateTransitionException(
                    so.getStatus().name(),
                    "Only DRAFT or REJECTED sales orders can be edited");
        }
        so.setStatus(SalesOrderStatus.DRAFT);
        so.setRejectionReason(null);
        applyHeaderAndLines(so, req, tenantId);
        return mapper.toDto(soRepo.save(so), List.of());
    }

    @Transactional
    public SalesOrderDtos.SalesOrderDto submit(UUID id, UUID actorId) {
        SalesOrder so = requireWithItemsAndStatus(id, SalesOrderStatus.DRAFT);
        if (so.getItems().isEmpty()) {
            throw new IllegalArgumentException("Sales order must have at least one item");
        }
        so.setStatus(SalesOrderStatus.PENDING_APPROVAL);
        so.setSubmittedBy(actorId);
        so.setSubmittedAt(Instant.now());
        return mapper.toDto(so, List.of());
    }

    @Transactional
    public SalesOrderDtos.SalesOrderDto approve(UUID id, UUID approverId) {
        UUID tenantId = TenantContext.get();
        SalesOrder so = requireWithItemsAndStatus(id, SalesOrderStatus.PENDING_APPROVAL);
        if (so.getCreatedBy() != null && so.getCreatedBy().equals(approverId)) {
            throw new AccessDeniedException("Creator cannot approve their own sales order");
        }

        // Spec 9.2: check availability on approval and surface warnings without reserving stock.
        List<String> warnings = new ArrayList<>();
        UUID warehouseId = so.getWarehouse().getId();
        for (SalesOrderItem item : so.getItems()) {
            BigDecimal available = stockLevelRepo
                    .findByTenantIdAndProductIdAndWarehouseId(tenantId, item.getProduct().getId(), warehouseId)
                    .map(StockLevel::getQuantityOnHand)
                    .orElse(BigDecimal.ZERO);
            if (available.compareTo(item.getQuantity()) < 0) {
                warnings.add("%s: requested %s, available %s".formatted(
                        item.getProduct().getSku(), item.getQuantity(), available));
            }
        }

        so.setStatus(SalesOrderStatus.APPROVED);
        so.setApprovedBy(approverId);
        so.setApprovedAt(Instant.now());
        return mapper.toDto(so, warnings);
    }

    @Transactional
    public SalesOrderDtos.SalesOrderDto reject(UUID id, UUID approverId, String reason) {
        SalesOrder so = requireWithItemsAndStatus(id, SalesOrderStatus.PENDING_APPROVAL);
        so.setStatus(SalesOrderStatus.REJECTED);
        so.setRejectedBy(approverId);
        so.setRejectedAt(Instant.now());
        so.setRejectionReason(reason.trim());
        return mapper.toDto(so, List.of());
    }

    @Transactional
    public SalesOrderDtos.SalesOrderDto cancel(UUID id) {
        SalesOrder so = soRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));
        if (so.getStatus() != SalesOrderStatus.DRAFT && so.getStatus() != SalesOrderStatus.APPROVED) {
            throw new IllegalStateTransitionException(
                    so.getStatus().name(),
                    "Only DRAFT or APPROVED sales orders can be cancelled");
        }
        so.setStatus(SalesOrderStatus.CANCELLED);
        return mapper.toDto(so, List.of());
    }

    @Transactional
    public SalesOrderDtos.SalesOrderDto ship(UUID id, UUID shipperId) {
        UUID tenantId = TenantContext.get();
        // Lock the SO row first so two concurrent ship calls serialize cleanly.
        SalesOrder locked = soRepo.findWithLockByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));
        if (locked.getStatus() != SalesOrderStatus.APPROVED) {
            throw new IllegalStateTransitionException(
                    locked.getStatus().name(),
                    "Expected APPROVED sales order");
        }

        SalesOrder so = soRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));
        Tenant tenant = tenantRepo.findById(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

        UUID warehouseId = so.getWarehouse().getId();
        List<StockService.StockKey> keys = so.getItems().stream()
                .map(item -> new StockService.StockKey(item.getProduct().getId(), warehouseId))
                .toList();
        stockService.lockAll(tenantId, keys);

        List<String> warnings = new ArrayList<>();
        for (SalesOrderItem item : so.getItems()) {
            BigDecimal costAtSale = stockService.issue(
                    item.getProduct().getId(),
                    warehouseId,
                    item.getQuantity(),
                    tenant.isAllowNegativeStock(),
                    MovementType.SALE_SHIPMENT,
                    "SALES_ORDER",
                    so.getId());
            item.setUnitCostAtSale(costAtSale);

            if (tenant.isAllowNegativeStock()) {
                stockLevelRepo.findByTenantIdAndProductIdAndWarehouseId(
                                tenantId, item.getProduct().getId(), warehouseId)
                        .filter(sl -> sl.getQuantityOnHand().compareTo(BigDecimal.ZERO) < 0)
                        .ifPresent(sl -> warnings.add("%s went negative (balance: %s)".formatted(
                                item.getProduct().getSku(), sl.getQuantityOnHand())));
            }
        }

        so.setStatus(SalesOrderStatus.SHIPPED);
        so.setShippedBy(shipperId);
        so.setShippedAt(Instant.now());
        return mapper.toDto(so, warnings);
    }

    private SalesOrder requireWithItemsAndStatus(UUID id, SalesOrderStatus expected) {
        SalesOrder so = soRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));
        if (so.getStatus() != expected) {
            throw new IllegalStateTransitionException(so.getStatus().name(), "Expected status " + expected);
        }
        return so;
    }

    private void applyHeaderAndLines(
            SalesOrder so,
            SalesOrderDtos.SalesOrderRequest req,
            UUID tenantId) {
        Customer customer = customerRepo.findByIdAndTenantId(req.customerId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Customer not found"));
        Warehouse warehouse = warehouseRepo.findByIdAndTenantId(req.warehouseId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Warehouse not found"));

        so.setCustomer(customer);
        so.setWarehouse(warehouse);
        so.setOrderDate(req.orderDate() != null ? req.orderDate() : LocalDate.now());
        so.setNote(req.note());

        so.getItems().clear();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;

        for (SalesOrderDtos.SalesOrderItemRequest lineReq : req.items()) {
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

            SalesOrderItem item = new SalesOrderItem();
            item.setTenantId(tenantId);
            item.setSalesOrder(so);
            item.setProduct(product);
            item.setQuantity(qty);
            item.setUnitPrice(unitPrice);
            item.setTaxRatePercent(taxRate);
            item.setLineSubtotal(lineSubtotal);
            item.setLineTax(lineTax);
            item.setLineTotal(lineTotal);
            so.getItems().add(item);

            subtotal = subtotal.add(lineSubtotal);
            taxTotal = taxTotal.add(lineTax);
        }

        so.setSubtotal(subtotal);
        so.setTaxTotal(taxTotal);
        so.setGrandTotal(subtotal.add(taxTotal));
    }
}
