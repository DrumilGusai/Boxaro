package com.boxaro.partner;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface SupplierRepository extends JpaRepository<Supplier, UUID> {

    Optional<Supplier> findByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

    @Query("""
            select s from Supplier s
            where (:includeInactive = true or s.active = true)
              and (
                    :hasQuery = false
                    or lower(s.name) like lower(concat('%', :q, '%'))
                    or lower(s.code) like lower(concat('%', :q, '%'))
                  )
            """)
    Page<Supplier> search(
            @Param("hasQuery") boolean hasQuery,
            @Param("q") String query,
            @Param("includeInactive") boolean includeInactive,
            Pageable pageable);
}
