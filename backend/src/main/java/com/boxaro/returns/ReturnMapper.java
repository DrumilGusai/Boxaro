package com.boxaro.returns;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ReturnMapper {

    @Mapping(target = "salesOrderId", source = "salesOrder.id")
    @Mapping(target = "soNo", source = "salesOrder.soNo")
    @Mapping(target = "customerId", source = "customer.id")
    @Mapping(target = "customerName", source = "customer.name")
    @Mapping(target = "restockWarehouseId", source = "restockWarehouse.id")
    @Mapping(target = "restockWarehouseName", source = "restockWarehouse.name")
    ReturnDtos.SalesReturnSummaryDto toSalesReturnSummaryDto(SalesReturn entity);

    @Mapping(target = "salesOrderId", source = "salesOrder.id")
    @Mapping(target = "soNo", source = "salesOrder.soNo")
    @Mapping(target = "customerId", source = "customer.id")
    @Mapping(target = "customerName", source = "customer.name")
    @Mapping(target = "restockWarehouseId", source = "restockWarehouse.id")
    @Mapping(target = "restockWarehouseName", source = "restockWarehouse.name")
    ReturnDtos.SalesReturnDto toSalesReturnDto(SalesReturn entity);

    @Mapping(target = "salesOrderItemId", source = "salesOrderItem.id")
    @Mapping(target = "productId", source = "product.id")
    @Mapping(target = "productSku", source = "product.sku")
    @Mapping(target = "productName", source = "product.name")
    @Mapping(target = "productUnit", source = "product.unit")
    ReturnDtos.SalesReturnItemDto toSalesReturnItemDto(SalesReturnItem entity);

    @Mapping(target = "purchaseOrderId", source = "purchaseOrder.id")
    @Mapping(target = "poNo", source = "purchaseOrder.poNo")
    @Mapping(target = "supplierId", source = "supplier.id")
    @Mapping(target = "supplierName", source = "supplier.name")
    @Mapping(target = "sourceWarehouseId", source = "sourceWarehouse.id")
    @Mapping(target = "sourceWarehouseName", source = "sourceWarehouse.name")
    ReturnDtos.PurchaseReturnSummaryDto toPurchaseReturnSummaryDto(PurchaseReturn entity);

    @Mapping(target = "purchaseOrderId", source = "purchaseOrder.id")
    @Mapping(target = "poNo", source = "purchaseOrder.poNo")
    @Mapping(target = "supplierId", source = "supplier.id")
    @Mapping(target = "supplierName", source = "supplier.name")
    @Mapping(target = "sourceWarehouseId", source = "sourceWarehouse.id")
    @Mapping(target = "sourceWarehouseName", source = "sourceWarehouse.name")
    ReturnDtos.PurchaseReturnDto toPurchaseReturnDto(PurchaseReturn entity);

    @Mapping(target = "purchaseOrderItemId", source = "purchaseOrderItem.id")
    @Mapping(target = "productId", source = "product.id")
    @Mapping(target = "productSku", source = "product.sku")
    @Mapping(target = "productName", source = "product.name")
    @Mapping(target = "productUnit", source = "product.unit")
    ReturnDtos.PurchaseReturnItemDto toPurchaseReturnItemDto(PurchaseReturnItem entity);
}
