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
public class SupplierService {

    private final SupplierRepository supplierRepo;
    private final PartnerMapper mapper;

    @Transactional(readOnly = true)
    public Page<PartnerDtos.SupplierDto> search(String q, boolean includeInactive, Pageable pageable) {
        String trimmed = q == null ? "" : q.trim();
        return supplierRepo.search(!trimmed.isEmpty(), trimmed, includeInactive, pageable)
                .map(mapper::toSupplierDto);
    }

    @Transactional(readOnly = true)
    public PartnerDtos.SupplierDto get(UUID id) {
        return mapper.toSupplierDto(supplierRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Supplier not found")));
    }

    @Transactional
    public PartnerDtos.SupplierDto create(PartnerDtos.SupplierRequest req) {
        String code = req.code().trim().toUpperCase();
        if (supplierRepo.existsByCodeIgnoreCase(code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Supplier code already exists");
        }
        Supplier s = new Supplier();
        s.setTenantId(TenantContext.get());
        applyFields(s, req, code);
        return mapper.toSupplierDto(supplierRepo.save(s));
    }

    @Transactional
    public PartnerDtos.SupplierDto update(UUID id, PartnerDtos.SupplierRequest req) {
        Supplier s = supplierRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Supplier not found"));
        String code = req.code().trim().toUpperCase();
        if (supplierRepo.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Supplier code already exists");
        }
        applyFields(s, req, code);
        return mapper.toSupplierDto(supplierRepo.save(s));
    }

    @Transactional
    public void deactivate(UUID id) {
        Supplier s = supplierRepo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Supplier not found"));
        s.setActive(false);
    }

    private void applyFields(Supplier s, PartnerDtos.SupplierRequest req, String code) {
        s.setCode(code);
        s.setName(req.name().trim());
        s.setContactName(req.contactName());
        s.setEmail(req.email());
        s.setPhone(req.phone());
        s.setAddress(req.address());
        if (req.paymentTermsDays() != null) {
            s.setPaymentTermsDays(req.paymentTermsDays());
        }
        if (req.isActive() != null) {
            s.setActive(req.isActive());
        }
    }
}
