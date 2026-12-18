package com.boxaro.inventory;

import com.boxaro.catalog.Product;
import com.boxaro.catalog.ProductRepository;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockTransferService {

    private final StockTransferRepository transferRepo;
    private final WarehouseRepository warehouseRepo;
    private final ProductRepository productRepo;
    private final TenantRepository tenantRepo;
    private final DocumentNumberService numberService;
    private final StockService stockService;
    private final TransferAdjustmentMapper mapper;

    @Transactional(readOnly = true)
    public Page<TransferAdjustmentDtos.StockTransferSummaryDto> list(
            StockTransferStatus status,
            Pageable pageable) {
        return transferRepo.search(TenantContext.get(), status != null, status, pageable)
                .map(mapper::toTransferSummaryDto);
    }

    @Transactional(readOnly = true)
    public TransferAdjustmentDtos.StockTransferDto get(UUID id) {
        StockTransfer t = transferRepo.findWithItemsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Stock transfer not found"));
        return mapper.toTransferDto(t);
    }

    @Transactional
    public TransferAdjustmentDtos.StockTransferDto complete(TransferAdjustmentDtos.StockTransferRequest req) {
        UUID tenantId = TenantContext.get();
        if (req.fromWarehouseId().equals(req.toWarehouseId())) {
            throw new IllegalArgumentException("Source and destination warehouses must differ");
        }

        Tenant tenant = tenantRepo.findById(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
        Warehouse fromWh = warehouseRepo.findByIdAndTenantId(req.fromWarehouseId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Source warehouse not found"));
        Warehouse toWh = warehouseRepo.findByIdAndTenantId(req.toWarehouseId(), tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Destination warehouse not found"));

        StockTransfer transfer = new StockTransfer();
        transfer.setTenantId(tenantId);
        transfer.setTransferNo(numberService.next(tenantId, DocType.ST));
        transfer.setFromWarehouse(fromWh);
        transfer.setToWarehouse(toWh);
        transfer.setNote(req.note());

        List<StockService.StockKey> keys = new ArrayList<>();
        for (TransferAdjustmentDtos.TransferItemRequest line : req.items()) {
            Product product = productRepo.findWithDetailsByIdAndTenantId(line.productId(), tenantId)
                    .orElseThrow(() -> new EntityNotFoundException("Product not found"));
            StockTransferItem item = new StockTransferItem();
            item.setTenantId(tenantId);
            item.setTransfer(transfer);
            item.setProduct(product);
            item.setQuantity(line.quantity().setScale(3, RoundingMode.HALF_UP));
            transfer.getItems().add(item);

            keys.add(new StockService.StockKey(product.getId(), fromWh.getId()));
            keys.add(new StockService.StockKey(product.getId(), toWh.getId()));
        }

        // Canonical multi-row lock order before issuing/receiving across lines.
        stockService.lockAll(tenantId, keys);

        for (StockTransferItem item : transfer.getItems()) {
            stockService.transfer(
                    item.getProduct().getId(),
                    fromWh.getId(),
                    toWh.getId(),
                    item.getQuantity(),
                    tenant.isAllowNegativeStock(),
                    transfer.getId());
        }

        transfer.setStatus(StockTransferStatus.COMPLETED);
        transfer.setCompletedAt(Instant.now());
        return mapper.toTransferDto(transferRepo.save(transfer));
    }
}
