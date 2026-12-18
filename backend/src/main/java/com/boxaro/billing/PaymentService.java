package com.boxaro.billing;

import com.boxaro.common.IllegalStateTransitionException;
import com.boxaro.common.TenantContext;
import com.boxaro.numbering.DocType;
import com.boxaro.numbering.DocumentNumberService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final InvoiceRepository invoiceRepo;
    private final PaymentRepository paymentRepo;
    private final DocumentNumberService numberService;
    private final BillingMapper mapper;

    @Transactional
    public BillingDtos.PaymentDto record(UUID invoiceId, BillingDtos.PaymentRequest req, UUID recordedBy) {
        UUID tenantId = TenantContext.get();
        Invoice invoice = invoiceRepo.findWithLockByIdAndTenantId(invoiceId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Invoice not found"));

        if (invoice.getStatus() == InvoiceStatus.DRAFT
                || invoice.getStatus() == InvoiceStatus.VOID
                || invoice.getStatus() == InvoiceStatus.PAID) {
            throw new IllegalStateTransitionException(invoice.getStatus().name(), "Invoice is not payable");
        }

        BigDecimal amount = req.amount().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(invoice.getBalanceDue()) > 0) {
            throw new IllegalArgumentException("Payment exceeds the outstanding balance");
        }

        Payment payment = new Payment();
        payment.setTenantId(tenantId);
        payment.setPaymentNo(numberService.next(tenantId, DocType.PAY));
        payment.setInvoice(invoice);
        payment.setDirection(invoice.getInvoiceType() == InvoiceType.SALES
                ? PaymentDirection.RECEIVED
                : PaymentDirection.PAID);
        payment.setMethod(req.method());
        payment.setAmount(amount);
        payment.setPaidAt(Instant.now());
        payment.setReferenceNo(req.referenceNo());
        payment.setNote(req.note());
        payment.setRecordedBy(recordedBy);
        Payment saved = paymentRepo.save(payment);

        BigDecimal newPaid = invoice.getAmountPaid().add(amount);
        BigDecimal newBalance = invoice.getGrandTotal()
                .subtract(newPaid)
                .subtract(invoice.getCreditApplied());

        invoice.setAmountPaid(newPaid);
        invoice.setBalanceDue(newBalance);
        invoice.setStatus(newBalance.compareTo(BigDecimal.ZERO) <= 0
                ? InvoiceStatus.PAID
                : InvoiceStatus.PARTIALLY_PAID);

        return mapper.toPaymentDto(saved);
    }
}
