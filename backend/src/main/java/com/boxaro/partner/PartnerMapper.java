package com.boxaro.partner;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PartnerMapper {

    @Mapping(target = "isActive", source = "active")
    PartnerDtos.SupplierDto toSupplierDto(Supplier entity);

    @Mapping(target = "isActive", source = "active")
    PartnerDtos.CustomerDto toCustomerDto(Customer entity);
}
