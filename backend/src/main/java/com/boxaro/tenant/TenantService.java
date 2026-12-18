package com.boxaro.tenant;

import com.boxaro.common.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class TenantService {

    private final TenantRepository tenantRepo;
    private final TenantMapper mapper;

    @Cacheable(cacheNames = "tenantSettings", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional(readOnly = true)
    public TenantDtos.TenantSettingsDto getSettings() {
        Tenant tenant = tenantRepo.findById(TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
        return mapper.toSettingsDto(tenant);
    }

    @CacheEvict(cacheNames = "tenantSettings", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public TenantDtos.TenantSettingsDto updateSettings(TenantDtos.UpdateTenantSettingsRequest req) {
        Tenant tenant = tenantRepo.findById(TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
        tenant.setName(req.name().trim());
        tenant.setCurrencyCode(req.currencyCode().trim().toUpperCase(Locale.ROOT));
        tenant.setAllowNegativeStock(req.allowNegativeStock());
        tenant.setInvoiceDueDays(req.invoiceDueDays());
        tenant.setAddress(req.address());
        tenant.setTaxRegistrationNo(req.taxRegistrationNo());
        tenant.setLowStockEmailEnabled(req.lowStockEmailEnabled());
        return mapper.toSettingsDto(tenantRepo.save(tenant));
    }
}
