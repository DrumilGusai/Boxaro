package com.boxaro.catalog;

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
public class CategoryService {

    private final CategoryRepository categoryRepo;
    private final CatalogMapper mapper;

    @Cacheable(cacheNames = "categories", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional(readOnly = true)
    public List<CatalogDtos.CategoryDto> listAll() {
        return categoryRepo.findAllByOrderByNameAsc().stream()
                .map(mapper::toCategoryDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public CatalogDtos.CategoryDto get(UUID id) {
        Category category = categoryRepo.findWithParentByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Category not found"));
        return mapper.toCategoryDto(category);
    }

    @CacheEvict(cacheNames = "categories", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public CatalogDtos.CategoryDto create(CatalogDtos.CategoryRequest req) {
        UUID tenantId = TenantContext.get();
        String name = req.name().trim();

        Category parent = resolveParent(req.parentId(), tenantId, null);
        boolean duplicate = parent == null
                ? categoryRepo.existsByNameIgnoreCaseAndParentIsNull(name)
                : categoryRepo.existsByNameIgnoreCaseAndParentId(name, parent.getId());
        if (duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category already exists under this parent");
        }

        Category category = new Category();
        category.setTenantId(tenantId);
        category.setName(name);
        category.setParent(parent);
        return mapper.toCategoryDto(categoryRepo.save(category));
    }

    @CacheEvict(cacheNames = "categories", key = "T(com.boxaro.common.TenantContext).get()")
    @Transactional
    public CatalogDtos.CategoryDto update(UUID id, CatalogDtos.CategoryRequest req) {
        UUID tenantId = TenantContext.get();
        Category category = categoryRepo.findWithParentByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Category not found"));

        String name = req.name().trim();
        Category parent = resolveParent(req.parentId(), tenantId, id);
        boolean duplicate = parent == null
                ? categoryRepo.existsByNameIgnoreCaseAndParentIsNullAndIdNot(name, id)
                : categoryRepo.existsByNameIgnoreCaseAndParentIdAndIdNot(name, parent.getId(), id);
        if (duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category already exists under this parent");
        }

        category.setName(name);
        category.setParent(parent);
        return mapper.toCategoryDto(categoryRepo.save(category));
    }

    private Category resolveParent(UUID parentId, UUID tenantId, UUID selfId) {
        if (parentId == null) {
            return null;
        }
        if (parentId.equals(selfId)) {
            throw new IllegalArgumentException("Category cannot be its own parent");
        }
        Category parent = categoryRepo.findWithParentByIdAndTenantId(parentId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Parent category not found"));
        if (selfId != null) {
            Category cursor = parent;
            while (cursor != null) {
                if (selfId.equals(cursor.getId())) {
                    throw new IllegalArgumentException("Category hierarchy cannot contain a cycle");
                }
                cursor = cursor.getParent();
            }
        }
        return parent;
    }
}
