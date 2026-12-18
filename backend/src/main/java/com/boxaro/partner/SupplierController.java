package com.boxaro.partner;

import com.boxaro.common.PaginationUtil;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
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

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/suppliers")
@RequiredArgsConstructor
public class SupplierController {

    private static final Sort DEFAULT_SORT = Sort.by("name").ascending();

    private final SupplierService supplierService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public Page<PartnerDtos.SupplierDto> search(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return supplierService.search(q, includeInactive, PaginationUtil.cap(pageable, DEFAULT_SORT));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public PartnerDtos.SupplierDto get(@PathVariable UUID id) {
        return supplierService.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PartnerDtos.SupplierDto create(@Valid @RequestBody PartnerDtos.SupplierRequest req) {
        return supplierService.create(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PutMapping("/{id}")
    public PartnerDtos.SupplierDto update(
            @PathVariable UUID id,
            @Valid @RequestBody PartnerDtos.SupplierRequest req) {
        return supplierService.update(id, req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID id) {
        supplierService.deactivate(id);
    }
}
