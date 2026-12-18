package com.boxaro.catalog;

import com.boxaro.common.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaxRateService {

    private final TaxRateRepository taxRateRepo;
    private final CatalogMapper mapper;

    @Cacheable(cacheNames = "taxRates", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional(readOnly = true)
    public List<CatalogDtos.TaxRateDto> listActive() {
        return taxRateRepo.findByActiveTrueOrderByRatePercentAsc().stream()
                .map(mapper::toTaxRateDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CatalogDtos.TaxRateDto> listAll() {
        return taxRateRepo.findAllByOrderByRatePercentAsc().stream()
                .map(mapper::toTaxRateDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public CatalogDtos.TaxRateDto get(UUID id) {
        TaxRate tr = taxRateRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Tax rate not found"));
        return mapper.toTaxRateDto(tr);
    }

    @CacheEvict(cacheNames = "taxRates", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public CatalogDtos.TaxRateDto create(CatalogDtos.TaxRateRequest req) {
        TaxRate tr = new TaxRate();
        tr.setTenantId(TenantContext.get());
        tr.setName(req.name().trim());
        tr.setRatePercent(req.ratePercent());
        tr.setActive(req.isActive() == null || req.isActive());
        return mapper.toTaxRateDto(taxRateRepo.save(tr));
    }

    @CacheEvict(cacheNames = "taxRates", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public CatalogDtos.TaxRateDto update(UUID id, CatalogDtos.TaxRateRequest req) {
        TaxRate tr = taxRateRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Tax rate not found"));
        tr.setName(req.name().trim());
        tr.setRatePercent(req.ratePercent());
        if (req.isActive() != null) {
            tr.setActive(req.isActive());
        }
        return mapper.toTaxRateDto(taxRateRepo.save(tr));
    }

    @CacheEvict(cacheNames = "taxRates", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public void deactivate(UUID id) {
        TaxRate tr = taxRateRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Tax rate not found"));
        tr.setActive(false);
    }
}
