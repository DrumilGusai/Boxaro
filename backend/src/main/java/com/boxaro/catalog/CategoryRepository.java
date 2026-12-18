package com.boxaro.catalog;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    @EntityGraph(attributePaths = {"parent"})
    List<Category> findAllByOrderByNameAsc();

    @EntityGraph(attributePaths = {"parent"})
    Optional<Category> findWithParentByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByNameIgnoreCaseAndParentIsNull(String name);

    boolean existsByNameIgnoreCaseAndParentId(String name, UUID parentId);

    boolean existsByNameIgnoreCaseAndParentIsNullAndIdNot(String name, UUID id);

    boolean existsByNameIgnoreCaseAndParentIdAndIdNot(String name, UUID parentId, UUID id);
}
