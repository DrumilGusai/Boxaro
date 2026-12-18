package com.boxaro.catalog;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaxRateRepository extends JpaRepository<TaxRate, UUID> {

    Optional<TaxRate> findByIdAndTenantId(UUID id, UUID tenantId);

    List<TaxRate> findByActiveTrueOrderByRatePercentAsc();

    List<TaxRate> findAllByOrderByRatePercentAsc();
}
