package com.boxaro.billing;

import com.boxaro.common.PaginationUtil;
import com.boxaro.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoices")
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final PaymentService paymentService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public Page<BillingDtos.InvoiceSummaryDto> list(
            @RequestParam(required = false) InvoiceType invoiceType,
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(defaultValue = "false") boolean overdueOnly,
            @PageableDefault(size = 20) Pageable pageable) {
        return invoiceService.list(invoiceType, status, overdueOnly, PaginationUtil.cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public BillingDtos.InvoiceDto get(@PathVariable UUID id) {
        return invoiceService.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT','SALES_OFFICER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BillingDtos.InvoiceDto create(
            @Valid @RequestBody BillingDtos.CreateInvoiceRequest req,
            @AuthenticationPrincipal UserPrincipal actor) {
        return invoiceService.create(req, actor);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    @PostMapping("/{id}/issue")
    public BillingDtos.InvoiceDto issue(@PathVariable UUID id) {
        return invoiceService.issue(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    @PostMapping("/{id}/void")
    public BillingDtos.InvoiceDto voidInvoice(@PathVariable UUID id) {
        return invoiceService.voidInvoice(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    @PostMapping("/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public BillingDtos.PaymentDto recordPayment(
            @PathVariable UUID id,
            @Valid @RequestBody BillingDtos.PaymentRequest req,
            @AuthenticationPrincipal UserPrincipal actor) {
        return paymentService.record(id, req, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> downloadPdf(@PathVariable UUID id) {
        InvoiceService.PdfDocument doc = invoiceService.generatePdf(id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment().filename(doc.filename()).build());
        return ResponseEntity.ok().headers(headers).body(doc.bytes());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT','VIEWER')")
    @GetMapping("/export")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) InvoiceType invoiceType,
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(defaultValue = "false") boolean overdueOnly) {
        byte[] csv = invoiceService.exportCsv(invoiceType, status, overdueOnly);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv"));
        headers.setContentDisposition(ContentDisposition.attachment().filename("invoices.csv").build());
        return ResponseEntity.ok().headers(headers).body(csv);
    }
}
