package com.boxaro.catalog;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tax-rates")
@RequiredArgsConstructor
public class TaxRateController {

    private final TaxRateService taxRateService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public List<CatalogDtos.TaxRateDto> list(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return includeInactive ? taxRateService.listAll() : taxRateService.listActive();
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public CatalogDtos.TaxRateDto get(@PathVariable UUID id) {
        return taxRateService.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogDtos.TaxRateDto create(@Valid @RequestBody CatalogDtos.TaxRateRequest req) {
        return taxRateService.create(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    @PutMapping("/{id}")
    public CatalogDtos.TaxRateDto update(
            @PathVariable UUID id,
            @Valid @RequestBody CatalogDtos.TaxRateRequest req) {
        return taxRateService.update(id, req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID id) {
        taxRateService.deactivate(id);
    }
}
