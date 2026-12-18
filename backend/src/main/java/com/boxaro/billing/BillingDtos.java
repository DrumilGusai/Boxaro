package com.boxaro.billing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class BillingDtos {

    private BillingDtos() {
    }

    public record ManualInvoiceItemRequest(
            UUID productId,
            @NotBlank @Size(max = 255) String description,
            @NotNull @DecimalMin("0.001") @Digits(integer = 11, fraction = 3) BigDecimal quantity,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal unitPrice,
            @NotNull @DecimalMin("0.00") @Digits(integer = 3, fraction = 2) BigDecimal taxRatePercent
    ) {
    }

    public record CreateInvoiceRequest(
            @NotNull InvoiceType invoiceType,
            UUID salesOrderId,
            UUID purchaseOrderId,
            UUID customerId,
            UUID supplierId,
            @Size(max = 80) String supplierInvoiceNo,
            LocalDate issueDate,
            LocalDate dueDate,
            Boolean issueImmediately,
            List<@Valid ManualInvoiceItemRequest> items
    ) {
    }

    public record InvoiceItemDto(
            UUID id,
            UUID productId,
            String description,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal taxRatePercent,
            BigDecimal lineSubtotal,
            BigDecimal lineTax,
            BigDecimal lineTotal
    ) {
    }

    public record PaymentDto(
            UUID id,
            String paymentNo,
            PaymentDirection direction,
            PaymentMethod method,
            BigDecimal amount,
            Instant paidAt,
            String referenceNo,
            String note
    ) {
    }

    public record InvoiceSummaryDto(
            UUID id,
            String invoiceNo,
            InvoiceType invoiceType,
            String partyName,
            String supplierInvoiceNo,
            InvoiceStatus status,
            LocalDate issueDate,
            LocalDate dueDate,
            boolean overdue,
            BigDecimal grandTotal,
            BigDecimal amountPaid,
            BigDecimal creditApplied,
            BigDecimal balanceDue
    ) {
    }

    public record InvoiceDto(
            UUID id,
            String invoiceNo,
            InvoiceType invoiceType,
            UUID salesOrderId,
            String soNo,
            UUID purchaseOrderId,
            String poNo,
            UUID customerId,
            String customerName,
            UUID supplierId,
            String supplierName,
            String supplierInvoiceNo,
            InvoiceStatus status,
            LocalDate issueDate,
            LocalDate dueDate,
            boolean overdue,
            BigDecimal subtotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal,
            BigDecimal amountPaid,
            BigDecimal creditApplied,
            BigDecimal balanceDue,
            Instant createdAt,
            List<InvoiceItemDto> items,
            List<PaymentDto> payments
    ) {
    }

    public record PaymentRequest(
            @NotNull PaymentMethod method,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @Size(max = 100) String referenceNo,
            @Size(max = 1000) String note
    ) {
    }

    public record ApplyCreditNoteRequest(
            @NotNull UUID invoiceId
    ) {
    }

    public record RefundCreditNoteRequest(
            @NotNull PaymentMethod refundMethod
    ) {
    }

    public record CreditNoteDto(
            UUID id,
            String creditNoteNo,
            CreditNoteType noteType,
            UUID salesReturnId,
            UUID purchaseReturnId,
            UUID invoiceId,
            String invoiceNo,
            UUID customerId,
            String customerName,
            UUID supplierId,
            String supplierName,
            BigDecimal amount,
            CreditNoteStatus status,
            PaymentMethod refundMethod,
            Instant refundedAt,
            Instant createdAt
    ) {
    }
}
