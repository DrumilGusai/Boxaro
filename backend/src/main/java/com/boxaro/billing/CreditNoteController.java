package com.boxaro.billing;

import com.boxaro.common.PaginationUtil;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/credit-notes")
@RequiredArgsConstructor
public class CreditNoteController {

    private final CreditNoteService creditNoteService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public Page<BillingDtos.CreditNoteDto> list(
            @RequestParam(required = false) CreditNoteStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return creditNoteService.list(status, PaginationUtil.cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public BillingDtos.CreditNoteDto get(@PathVariable UUID id) {
        return creditNoteService.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    @PostMapping("/{id}/apply")
    public BillingDtos.CreditNoteDto apply(
            @PathVariable UUID id,
            @Valid @RequestBody BillingDtos.ApplyCreditNoteRequest req) {
        return creditNoteService.applyToInvoice(id, req.invoiceId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    @PostMapping("/{id}/refund")
    public BillingDtos.CreditNoteDto refund(
            @PathVariable UUID id,
            @Valid @RequestBody BillingDtos.RefundCreditNoteRequest req) {
        return creditNoteService.refund(id, req.refundMethod());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> downloadPdf(@PathVariable UUID id) {
        InvoiceService.PdfDocument doc = creditNoteService.generatePdf(id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment().filename(doc.filename()).build());
        return ResponseEntity.ok().headers(headers).body(doc.bytes());
    }
}
