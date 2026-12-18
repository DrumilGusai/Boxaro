package com.boxaro.warehouse;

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
@RequestMapping("/api/v1/warehouses")
@RequiredArgsConstructor
public class WarehouseController {

    private final WarehouseService warehouseService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public List<WarehouseDtos.WarehouseDto> list(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return includeInactive ? warehouseService.listAll() : warehouseService.listActive();
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public WarehouseDtos.WarehouseDto get(@PathVariable UUID id) {
        return warehouseService.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WarehouseDtos.WarehouseDto create(@Valid @RequestBody WarehouseDtos.WarehouseRequest req) {
        return warehouseService.create(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER')")
    @PutMapping("/{id}")
    public WarehouseDtos.WarehouseDto update(
            @PathVariable UUID id,
            @Valid @RequestBody WarehouseDtos.WarehouseRequest req) {
        return warehouseService.update(id, req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID id) {
        warehouseService.deactivate(id);
    }
}
