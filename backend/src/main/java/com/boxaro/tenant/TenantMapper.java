package com.boxaro.tenant;

import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TenantMapper {

    TenantDtos.TenantSettingsDto toSettingsDto(Tenant entity);
}
