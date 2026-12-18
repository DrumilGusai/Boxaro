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
@RequestMapping("/api/v1/customers")
@RequiredArgsConstructor
public class CustomerController {

    private static final Sort DEFAULT_SORT = Sort.by("name").ascending();

    private final CustomerService customerService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public Page<PartnerDtos.CustomerDto> search(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return customerService.search(q, includeInactive, PaginationUtil.cap(pageable, DEFAULT_SORT));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public PartnerDtos.CustomerDto get(@PathVariable UUID id) {
        return customerService.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','SALES_OFFICER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PartnerDtos.CustomerDto create(@Valid @RequestBody PartnerDtos.CustomerRequest req) {
        return customerService.create(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','SALES_OFFICER')")
    @PutMapping("/{id}")
    public PartnerDtos.CustomerDto update(
            @PathVariable UUID id,
            @Valid @RequestBody PartnerDtos.CustomerRequest req) {
        return customerService.update(id, req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','SALES_OFFICER')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID id) {
        customerService.deactivate(id);
    }
}
