package com.boxaro.catalog;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public List<CatalogDtos.CategoryDto> listAll() {
        return categoryService.listAll();
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public CatalogDtos.CategoryDto get(@PathVariable UUID id) {
        return categoryService.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogDtos.CategoryDto create(@Valid @RequestBody CatalogDtos.CategoryRequest req) {
        return categoryService.create(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PutMapping("/{id}")
    public CatalogDtos.CategoryDto update(
            @PathVariable UUID id,
            @Valid @RequestBody CatalogDtos.CategoryRequest req) {
        return categoryService.update(id, req);
    }
}
