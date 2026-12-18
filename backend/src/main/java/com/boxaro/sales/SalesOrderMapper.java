package com.boxaro.sales;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface SalesOrderMapper {

    @Mapping(target = "customerId", source = "customer.id")
    @Mapping(target = "customerName", source = "customer.name")
    @Mapping(target = "warehouseId", source = "warehouse.id")
    @Mapping(target = "warehouseName", source = "warehouse.name")
    SalesOrderDtos.SalesOrderSummaryDto toSummaryDto(SalesOrder entity);

    @Mapping(target = "customerId", source = "entity.customer.id")
    @Mapping(target = "customerCode", source = "entity.customer.code")
    @Mapping(target = "customerName", source = "entity.customer.name")
    @Mapping(target = "warehouseId", source = "entity.warehouse.id")
    @Mapping(target = "warehouseCode", source = "entity.warehouse.code")
    @Mapping(target = "warehouseName", source = "entity.warehouse.name")
    @Mapping(target = "stockWarnings", source = "stockWarnings")
    SalesOrderDtos.SalesOrderDto toDto(SalesOrder entity, List<String> stockWarnings);

    @Mapping(target = "productId", source = "product.id")
    @Mapping(target = "productSku", source = "product.sku")
    @Mapping(target = "productName", source = "product.name")
    @Mapping(target = "productUnit", source = "product.unit")
    SalesOrderDtos.SalesOrderItemDto toItemDto(SalesOrderItem entity);
}
