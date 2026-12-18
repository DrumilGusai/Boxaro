package com.boxaro.billing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    List<Payment> findByTenantIdAndInvoiceIdOrderByPaidAtDesc(UUID tenantId, UUID invoiceId);
}
