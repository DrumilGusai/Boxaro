package com.boxaro.partner;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    Optional<Customer> findByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

    @Query("""
            select c from Customer c
            where (:includeInactive = true or c.active = true)
              and (
                    :hasQuery = false
                    or lower(c.name) like lower(concat('%', :q, '%'))
                    or lower(c.code) like lower(concat('%', :q, '%'))
                  )
            """)
    Page<Customer> search(
            @Param("hasQuery") boolean hasQuery,
            @Param("q") String query,
            @Param("includeInactive") boolean includeInactive,
            Pageable pageable);
}
