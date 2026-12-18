package com.boxaro.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    @EntityGraph(attributePaths = {"category", "taxRate"})
    Optional<Product> findWithDetailsByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, UUID id);

    boolean existsByBarcode(String barcode);

    boolean existsByBarcodeAndIdNot(String barcode, UUID id);

    @EntityGraph(attributePaths = {"category", "taxRate"})
    @Query("""
            select p from Product p
            where (:includeInactive = true or p.active = true)
              and (:hasCategory = false or p.category.id = :categoryId)
              and (
                    :hasQuery = false
                    or lower(p.name) like lower(concat('%', :q, '%'))
                    or lower(p.sku) like lower(concat('%', :q, '%'))
                    or lower(coalesce(p.barcode, '')) like lower(concat('%', :q, '%'))
                    or function('similarity', p.name, :q) > 0.2
                  )
            """)
    Page<Product> search(
            @Param("hasQuery") boolean hasQuery,
            @Param("q") String query,
            @Param("hasCategory") boolean hasCategory,
            @Param("categoryId") UUID categoryId,
            @Param("includeInactive") boolean includeInactive,
            Pageable pageable);
}
