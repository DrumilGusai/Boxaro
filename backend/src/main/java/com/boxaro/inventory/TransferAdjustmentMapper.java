package com.boxaro.inventory;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface TransferAdjustmentMapper {

    @Mapping(target = "fromWarehouseId", source = "fromWarehouse.id")
    @Mapping(target = "fromWarehouseName", source = "fromWarehouse.name")
    @Mapping(target = "toWarehouseId", source = "toWarehouse.id")
    @Mapping(target = "toWarehouseName", source = "toWarehouse.name")
    TransferAdjustmentDtos.StockTransferSummaryDto toTransferSummaryDto(StockTransfer entity);

    @Mapping(target = "fromWarehouseId", source = "fromWarehouse.id")
    @Mapping(target = "fromWarehouseCode", source = "fromWarehouse.code")
    @Mapping(target = "fromWarehouseName", source = "fromWarehouse.name")
    @Mapping(target = "toWarehouseId", source = "toWarehouse.id")
    @Mapping(target = "toWarehouseCode", source = "toWarehouse.code")
    @Mapping(target = "toWarehouseName", source = "toWarehouse.name")
    TransferAdjustmentDtos.StockTransferDto toTransferDto(StockTransfer entity);

    @Mapping(target = "productId", source = "product.id")
    @Mapping(target = "productSku", source = "product.sku")
    @Mapping(target = "productName", source = "product.name")
    @Mapping(target = "productUnit", source = "product.unit")
    TransferAdjustmentDtos.StockTransferItemDto toTransferItemDto(StockTransferItem entity);

    @Mapping(target = "warehouseId", source = "warehouse.id")
    @Mapping(target = "warehouseName", source = "warehouse.name")
    TransferAdjustmentDtos.StockAdjustmentSummaryDto toAdjustmentSummaryDto(StockAdjustment entity);

    @Mapping(target = "warehouseId", source = "warehouse.id")
    @Mapping(target = "warehouseCode", source = "warehouse.code")
    @Mapping(target = "warehouseName", source = "warehouse.name")
    TransferAdjustmentDtos.StockAdjustmentDto toAdjustmentDto(StockAdjustment entity);

    @Mapping(target = "productId", source = "product.id")
    @Mapping(target = "productSku", source = "product.sku")
    @Mapping(target = "productName", source = "product.name")
    @Mapping(target = "productUnit", source = "product.unit")
    TransferAdjustmentDtos.StockAdjustmentItemDto toAdjustmentItemDto(StockAdjustmentItem entity);
}
