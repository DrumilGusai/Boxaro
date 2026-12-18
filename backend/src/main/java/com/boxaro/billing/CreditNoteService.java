package com.boxaro.billing;

import com.boxaro.common.IllegalStateTransitionException;
import com.boxaro.common.TenantContext;
import com.boxaro.numbering.DocType;
import com.boxaro.numbering.DocumentNumberService;
import com.boxaro.returns.PurchaseReturn;
import com.boxaro.returns.PurchaseReturnDispatchedEvent;
import com.boxaro.returns.PurchaseReturnRepository;
import com.boxaro.returns.SalesReturn;
import com.boxaro.returns.SalesReturnRepository;
import com.boxaro.returns.SalesReturnRestockedEvent;
import com.boxaro.tenant.Tenant;
import com.boxaro.tenant.TenantRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CreditNoteService {

    private final CreditNoteRepository creditNoteRepo;
    private final InvoiceRepository invoiceRepo;
    private final SalesReturnRepository salesReturnRepo;
    private final PurchaseReturnRepository purchaseReturnRepo;
    private final TenantRepository tenantRepo;
    private final DocumentNumberService numberService;
    private final BillingMapper mapper;
    private final PdfExportService pdfExportService;

    @EventListener
    @Transactional
    public void onSalesReturnRestocked(SalesReturnRestockedEvent event) {
        if (event.refundTotal().compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        SalesReturn sr = salesReturnRepo.findWithItemsByIdAndTenantId(event.salesReturnId(), event.tenantId())
                .orElseThrow(() -> new EntityNotFoundException("Sales return not found"));

        CreditNote cn = new CreditNote();
        cn.setTenantId(event.tenantId());
        cn.setCreditNoteNo(numberService.next(event.tenantId(), DocType.CN));
        cn.setNoteType(CreditNoteType.CUSTOMER);
        cn.setSalesReturn(sr);
        cn.setCustomer(sr.getCustomer());
        cn.setAmount(event.refundTotal());
        cn.setStatus(CreditNoteStatus.ISSUED);
        creditNoteRepo.save(cn);
    }

    @EventListener
    @Transactional
    public void onPurchaseReturnDispatched(PurchaseReturnDispatchedEvent event) {
        if (event.creditTotal().compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        PurchaseReturn pr = purchaseReturnRepo.findWithItemsByIdAndTenantId(event.purchaseReturnId(), event.tenantId())
                .orElseThrow(() -> new EntityNotFoundException("Purchase return not found"));

        CreditNote cn = new CreditNote();
        cn.setTenantId(event.tenantId());
        cn.setCreditNoteNo(numberService.next(event.tenantId(), DocType.CN));
        cn.setNoteType(CreditNoteType.SUPPLIER);
        cn.setPurchaseReturn(pr);
        cn.setSupplier(pr.getSupplier());
        cn.setAmount(event.creditTotal());
        cn.setStatus(CreditNoteStatus.ISSUED);
        creditNoteRepo.save(cn);
    }

    @Transactional(readOnly = true)
    public Page<BillingDtos.CreditNoteDto> list(CreditNoteStatus status, Pageable pageable) {
        return creditNoteRepo.search(TenantContext.get(), status != null, status, pageable)
                .map(mapper::toCreditNoteDto);
    }

    @Transactional(readOnly = true)
    public BillingDtos.CreditNoteDto get(UUID id) {
        CreditNote cn = creditNoteRepo.findWithDetailsByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new EntityNotFoundException("Credit note not found"));
        return mapper.toCreditNoteDto(cn);
    }

    @Transactional
    public BillingDtos.CreditNoteDto applyToInvoice(UUID creditNoteId, UUID invoiceId) {
        UUID tenantId = TenantContext.get();
        CreditNote cn = creditNoteRepo.findWithLockByIdAndTenantId(creditNoteId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Credit note not found"));
        if (cn.getStatus() != CreditNoteStatus.ISSUED) {
            throw new IllegalStateTransitionException(cn.getStatus().name(), "Credit note is already closed");
        }

        Invoice invoice = invoiceRepo.findWithLockByIdAndTenantId(invoiceId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Invoice not found"));
        if (invoice.getStatus() == InvoiceStatus.DRAFT
                || invoice.getStatus() == InvoiceStatus.VOID
                || invoice.getStatus() == InvoiceStatus.PAID) {
            throw new IllegalStateTransitionException(invoice.getStatus().name(), "Invoice cannot accept credit");
        }

        if (cn.getNoteType() == CreditNoteType.CUSTOMER) {
            if (invoice.getInvoiceType() != InvoiceType.SALES
                    || invoice.getCustomer() == null
                    || !invoice.getCustomer().getId().equals(cn.getCustomer().getId())) {
                throw new IllegalArgumentException("Customer credit note can only be applied to a sales invoice for the same customer");
            }
        } else {
            if (invoice.getInvoiceType() != InvoiceType.PURCHASE_BILL
                    || invoice.getSupplier() == null
                    || !invoice.getSupplier().getId().equals(cn.getSupplier().getId())) {
                throw new IllegalArgumentException("Supplier credit note can only be applied to a purchase bill for the same supplier");
            }
        }

        if (cn.getAmount().compareTo(invoice.getBalanceDue()) > 0) {
            throw new IllegalArgumentException("Credit note amount exceeds invoice balance due");
        }

        BigDecimal newCreditApplied = invoice.getCreditApplied().add(cn.getAmount());
        BigDecimal newBalance = invoice.getGrandTotal()
                .subtract(invoice.getAmountPaid())
                .subtract(newCreditApplied);

        invoice.setCreditApplied(newCreditApplied);
        invoice.setBalanceDue(newBalance);
        invoice.setStatus(newBalance.compareTo(BigDecimal.ZERO) <= 0
                ? InvoiceStatus.PAID
                : InvoiceStatus.PARTIALLY_PAID);

        cn.setInvoice(invoice);
        cn.setStatus(CreditNoteStatus.APPLIED);

        CreditNote detailed = creditNoteRepo.findWithDetailsByIdAndTenantId(creditNoteId, tenantId).orElse(cn);
        return mapper.toCreditNoteDto(detailed);
    }

    @Transactional
    public BillingDtos.CreditNoteDto refund(UUID creditNoteId, PaymentMethod method) {
        UUID tenantId = TenantContext.get();
        CreditNote cn = creditNoteRepo.findWithLockByIdAndTenantId(creditNoteId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Credit note not found"));
        if (cn.getStatus() != CreditNoteStatus.ISSUED) {
            throw new IllegalStateTransitionException(cn.getStatus().name(), "Only ISSUED credit notes can be refunded");
        }
        cn.setStatus(CreditNoteStatus.REFUNDED);
        cn.setRefundMethod(method);
        cn.setRefundedAt(Instant.now());

        CreditNote detailed = creditNoteRepo.findWithDetailsByIdAndTenantId(creditNoteId, tenantId).orElse(cn);
        return mapper.toCreditNoteDto(detailed);
    }

    @Transactional(readOnly = true)
    public InvoiceService.PdfDocument generatePdf(UUID id) {
        UUID tenantId = TenantContext.get();
        CreditNote cn = creditNoteRepo.findWithDetailsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Credit note not found"));
        Tenant tenant = tenantRepo.findById(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
        return new InvoiceService.PdfDocument(cn.getCreditNoteNo() + ".pdf", pdfExportService.renderCreditNotePdf(cn, tenant));
    }
}
