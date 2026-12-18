package com.boxaro.billing;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Mapper(componentModel = "spring")
public interface BillingMapper {

    default boolean isOverdue(Invoice entity) {
        return entity.getStatus() != InvoiceStatus.PAID
                && entity.getStatus() != InvoiceStatus.VOID
                && entity.getBalanceDue().compareTo(BigDecimal.ZERO) > 0
                && entity.getDueDate().isBefore(LocalDate.now());
    }

    @Mapping(target = "partyName", expression = "java(entity.getCustomer() != null ? entity.getCustomer().getName() : (entity.getSupplier() != null ? entity.getSupplier().getName() : \"\"))")
    @Mapping(target = "overdue", expression = "java(isOverdue(entity))")
    BillingDtos.InvoiceSummaryDto toSummaryDto(Invoice entity);

    @Mapping(target = "salesOrderId", source = "entity.salesOrder.id")
    @Mapping(target = "soNo", source = "entity.salesOrder.soNo")
    @Mapping(target = "purchaseOrderId", source = "entity.purchaseOrder.id")
    @Mapping(target = "poNo", source = "entity.purchaseOrder.poNo")
    @Mapping(target = "customerId", source = "entity.customer.id")
    @Mapping(target = "customerName", source = "entity.customer.name")
    @Mapping(target = "supplierId", source = "entity.supplier.id")
    @Mapping(target = "supplierName", source = "entity.supplier.name")
    @Mapping(target = "overdue", expression = "java(isOverdue(entity))")
    @Mapping(target = "payments", source = "payments")
    BillingDtos.InvoiceDto toDto(Invoice entity, List<BillingDtos.PaymentDto> payments);

    @Mapping(target = "productId", source = "product.id")
    BillingDtos.InvoiceItemDto toItemDto(InvoiceItem entity);

    BillingDtos.PaymentDto toPaymentDto(Payment entity);

    @Mapping(target = "salesReturnId", source = "salesReturn.id")
    @Mapping(target = "purchaseReturnId", source = "purchaseReturn.id")
    @Mapping(target = "invoiceId", source = "invoice.id")
    @Mapping(target = "invoiceNo", source = "invoice.invoiceNo")
    @Mapping(target = "customerId", source = "customer.id")
    @Mapping(target = "customerName", source = "customer.name")
    @Mapping(target = "supplierId", source = "supplier.id")
    @Mapping(target = "supplierName", source = "supplier.name")
    BillingDtos.CreditNoteDto toCreditNoteDto(CreditNote entity);
}
