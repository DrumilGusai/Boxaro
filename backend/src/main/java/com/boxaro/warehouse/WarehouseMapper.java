package com.boxaro.warehouse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface WarehouseMapper {

    @Mapping(target = "isActive", source = "active")
    WarehouseDtos.WarehouseDto toDto(Warehouse entity);
}
