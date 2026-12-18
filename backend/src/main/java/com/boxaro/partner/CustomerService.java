package com.boxaro.partner;

import com.boxaro.common.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository customerRepo;
    private final PartnerMapper mapper;

    @Transactional(readOnly = true)
    public Page<PartnerDtos.CustomerDto> search(String q, boolean includeInactive, Pageable pageable) {
        String trimmed = q == null ? "" : q.trim();
        return customerRepo.search(!trimmed.isEmpty(), trimmed, includeInactive, pageable)
                .map(mapper::toCustomerDto);
    }

    @Transactional(readOnly = true)
    public PartnerDtos.CustomerDto get(UUID id) {
        return mapper.toCustomerDto(customerRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Customer not found")));
    }

    @Transactional
    public PartnerDtos.CustomerDto create(PartnerDtos.CustomerRequest req) {
        String code = req.code().trim().toUpperCase();
        if (customerRepo.existsByCodeIgnoreCase(code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Customer code already exists");
        }
        Customer c = new Customer();
        c.setTenantId(TenantContext.get());
        applyFields(c, req, code);
        return mapper.toCustomerDto(customerRepo.save(c));
    }

    @Transactional
    public PartnerDtos.CustomerDto update(UUID id, PartnerDtos.CustomerRequest req) {
        Customer c = customerRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Customer not found"));
        String code = req.code().trim().toUpperCase();
        if (customerRepo.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Customer code already exists");
        }
        applyFields(c, req, code);
        return mapper.toCustomerDto(customerRepo.save(c));
    }

    @Transactional
    public void deactivate(UUID id) {
        Customer c = customerRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Customer not found"));
        c.setActive(false);
    }

    private void applyFields(Customer c, PartnerDtos.CustomerRequest req, String code) {
        c.setCode(code);
        c.setName(req.name().trim());
        c.setContactName(req.contactName());
        c.setEmail(req.email());
        c.setPhone(req.phone());
        c.setBillingAddress(req.billingAddress());
        c.setShippingAddress(req.shippingAddress());
        if (req.paymentTermsDays() != null) {
            c.setPaymentTermsDays(req.paymentTermsDays());
        }
        if (req.isActive() != null) {
            c.setActive(req.isActive());
        }
    }
}
