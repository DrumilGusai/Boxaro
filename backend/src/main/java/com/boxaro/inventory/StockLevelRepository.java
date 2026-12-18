package com.boxaro.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockLevelRepository extends JpaRepository<StockLevel, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StockLevel s where s.tenantId = :tenantId and s.product.id = :productId and s.warehouse.id = :warehouseId")
    Optional<StockLevel> lockByTenantAndProductAndWarehouse(
            @Param("tenantId") UUID tenantId,
            @Param("productId") UUID productId,
            @Param("warehouseId") UUID warehouseId);

    @EntityGraph(attributePaths = {"product", "warehouse"})
    Optional<StockLevel> findWithDetailsByIdAndTenantId(UUID id, UUID tenantId);

    Optional<StockLevel> findByTenantIdAndProductIdAndWarehouseId(UUID tenantId, UUID productId, UUID warehouseId);

    @Query("select s from StockLevel s join fetch s.product join fetch s.warehouse where s.quantityOnHand <= s.lowStockThreshold")
    List<StockLevel> findAllBelowThreshold();

    @Query("select s from StockLevel s join fetch s.product join fetch s.warehouse where s.tenantId = :tenantId and s.quantityOnHand <= s.lowStockThreshold")
    List<StockLevel> findAllBelowThresholdByTenantId(@Param("tenantId") UUID tenantId);

    @EntityGraph(attributePaths = {"product", "warehouse"})
    @Query("""
            select s from StockLevel s
            where s.tenantId = :tenantId
              and (:hasWarehouse = false or s.warehouse.id = :warehouseId)
              and (:hasProduct = false or s.product.id = :productId)
              and (:lowStockOnly = false or s.quantityOnHand <= s.lowStockThreshold)
              and (
                    :hasQuery = false
                    or lower(s.product.name) like lower(concat('%', :q, '%'))
                    or lower(s.product.sku) like lower(concat('%', :q, '%'))
                  )
            order by s.warehouse.name asc, s.product.name asc
            """)
    Page<StockLevel> search(
            @Param("tenantId") UUID tenantId,
            @Param("hasWarehouse") boolean hasWarehouse,
            @Param("warehouseId") UUID warehouseId,
            @Param("hasProduct") boolean hasProduct,
            @Param("productId") UUID productId,
            @Param("lowStockOnly") boolean lowStockOnly,
            @Param("hasQuery") boolean hasQuery,
            @Param("q") String query,
            Pageable pageable);
}
