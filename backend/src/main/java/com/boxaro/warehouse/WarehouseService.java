package com.boxaro.warehouse;

import com.boxaro.common.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WarehouseService {

    private final WarehouseRepository warehouseRepo;
    private final WarehouseMapper mapper;

    @Cacheable(cacheNames = "warehouses", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional(readOnly = true)
    public List<WarehouseDtos.WarehouseDto> listActive() {
        return warehouseRepo.findByActiveTrueOrderByNameAsc().stream()
                .map(mapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WarehouseDtos.WarehouseDto> listAll() {
        return warehouseRepo.findAllByOrderByNameAsc().stream()
                .map(mapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public WarehouseDtos.WarehouseDto get(UUID id) {
        Warehouse w = warehouseRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Warehouse not found"));
        return mapper.toDto(w);
    }

    @CacheEvict(cacheNames = "warehouses", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public WarehouseDtos.WarehouseDto create(WarehouseDtos.WarehouseRequest req) {
        String code = req.code().trim().toUpperCase();
        if (warehouseRepo.existsByCodeIgnoreCase(code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Warehouse code already exists");
        }
        Warehouse w = new Warehouse();
        w.setTenantId(TenantContext.get());
        w.setCode(code);
        w.setName(req.name().trim());
        w.setAddress(req.address());
        w.setActive(req.isActive() == null || req.isActive());
        return mapper.toDto(warehouseRepo.save(w));
    }

    @CacheEvict(cacheNames = "warehouses", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public WarehouseDtos.WarehouseDto update(UUID id, WarehouseDtos.WarehouseRequest req) {
        Warehouse w = warehouseRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Warehouse not found"));
        String code = req.code().trim().toUpperCase();
        if (warehouseRepo.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Warehouse code already exists");
        }
        w.setCode(code);
        w.setName(req.name().trim());
        w.setAddress(req.address());
        if (req.isActive() != null) {
            w.setActive(req.isActive());
        }
        return mapper.toDto(warehouseRepo.save(w));
    }

    @CacheEvict(cacheNames = "warehouses", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public void deactivate(UUID id) {
        Warehouse w = warehouseRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Warehouse not found"));
        w.setActive(false);
    }
}
