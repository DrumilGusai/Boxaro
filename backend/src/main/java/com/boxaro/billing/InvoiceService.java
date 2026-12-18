package com.boxaro.billing;

import com.boxaro.catalog.Product;
import com.boxaro.catalog.ProductRepository;
import com.boxaro.common.IllegalStateTransitionException;
import com.boxaro.common.TenantContext;
import com.boxaro.numbering.DocType;
import com.boxaro.numbering.DocumentNumberService;
import com.boxaro.partner.Customer;
import com.boxaro.partner.CustomerRepository;
import com.boxaro.partner.Supplier;
import com.boxaro.partner.SupplierRepository;
import com.boxaro.purchasing.PurchaseOrder;
import com.boxaro.purchasing.PurchaseOrderItem;
import com.boxaro.purchasing.PurchaseOrderRepository;
import com.boxaro.purchasing.PurchaseOrderStatus;
import com.boxaro.sales.SalesOrder;
import com.boxaro.sales.SalesOrderItem;
import com.boxaro.sales.SalesOrderRepository;
import com.boxaro.sales.SalesOrderStatus;
import com.boxaro.security.UserPrincipal;
import com.boxaro.tenant.Tenant;
import com.boxaro.tenant.TenantRepository;
import com.boxaro.user.Role;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InvoiceService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final InvoiceRepository invoiceRepo;
    private final PaymentRepository paymentRepo;
    private final SalesOrderRepository salesOrderRepo;
    private final PurchaseOrderRepository purchaseOrderRepo;
    private final CustomerRepository customerRepo;
    private final SupplierRepository supplierRepo;
    private final ProductRepository productRepo;
    private final TenantRepository tenantRepo;
    private final DocumentNumberService numberService;
    private final BillingMapper mapper;
    private final PdfExportService pdfExportService;

    @Transactional(readOnly = true)
    public Page<BillingDtos.InvoiceSummaryDto> list(
            InvoiceType type,
            InvoiceStatus status,
            boolean overdueOnly,
            Pageable pageable) {
        return invoiceRepo.search(
                        TenantContext.get(),
                        type != null,
                        type,
                        status != null,
                        status,
                        overdueOnly,
                        LocalDate.now(),
                        pageable)
                .map(mapper::toSummaryDto);
    }

    @Transactional(readOnly = true)
    public BillingDtos.InvoiceDto get(UUID id) {
        UUID tenantId = TenantContext.get();
        Invoice invoice = invoiceRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Invoice not found"));
        List<BillingDtos.PaymentDto> payments = paymentRepo
                .findByTenantIdAndInvoiceIdOrderByPaidAtDesc(tenantId, id)
                .stream()
                .map(mapper::toPaymentDto)
                .toList();
        return mapper.toDto(invoice, payments);
    }

    @Transactional
    public BillingDtos.InvoiceDto create(BillingDtos.CreateInvoiceRequest req, UserPrincipal actor) {
        UUID tenantId = TenantContext.get();
        if (actor.getRole() == Role.SALES_OFFICER && req.invoiceType() != InvoiceType.SALES) {
            throw new AccessDeniedException("Sales Officer can only create sales invoices");
        }

        Tenant tenant = tenantRepo.findById(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

        Invoice invoice = new Invoice();
        invoice.setTenantId(tenantId);
        invoice.setInvoiceNo(numberService.next(tenantId, DocType.INV));
        invoice.setInvoiceType(req.invoiceType());
        LocalDate issueDate = req.issueDate() != null ? req.issueDate() : LocalDate.now();
        invoice.setIssueDate(issueDate);

        if (req.invoiceType() == InvoiceType.SALES) {
            populateSalesInvoice(invoice, req, tenant, tenantId, issueDate);
        } else {
            populatePurchaseBill(invoice, req, tenant, tenantId, issueDate);
        }

        boolean issueNow = req.issueImmediately() == null || req.issueImmediately();
        invoice.setStatus(issueNow ? InvoiceStatus.ISSUED : InvoiceStatus.DRAFT);
        invoice.setAmountPaid(BigDecimal.ZERO);
        invoice.setCreditApplied(BigDecimal.ZERO);
        invoice.setBalanceDue(invoice.getGrandTotal());

        Invoice saved = invoiceRepo.save(invoice);
        return mapper.toDto(saved, List.of());
    }

    @Transactional
    public BillingDtos.InvoiceDto issue(UUID id) {
        UUID tenantId = TenantContext.get();
        Invoice invoice = invoiceRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Invoice not found"));
        if (invoice.getStatus() != InvoiceStatus.DRAFT) {
            throw new IllegalStateTransitionException(invoice.getStatus().name(), "Only DRAFT invoices can be issued");
        }
        invoice.setStatus(InvoiceStatus.ISSUED);
        return mapper.toDto(invoice, List.of());
    }

    @Transactional
    public BillingDtos.InvoiceDto voidInvoice(UUID id) {
        UUID tenantId = TenantContext.get();
        Invoice locked = invoiceRepo.findWithLockByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Invoice not found"));
        if (locked.getStatus() != InvoiceStatus.DRAFT && locked.getStatus() != InvoiceStatus.ISSUED) {
            throw new IllegalStateTransitionException(locked.getStatus().name(), "Only DRAFT or ISSUED invoices can be voided");
        }
        if (locked.getAmountPaid().compareTo(BigDecimal.ZERO) > 0
                || locked.getCreditApplied().compareTo(BigDecimal.ZERO) > 0) {
            throw new IllegalStateTransitionException(
                    locked.getStatus().name(),
                    "Cannot void an invoice that already has payments or applied credits");
        }
        locked.setStatus(InvoiceStatus.VOID);
        locked.setBalanceDue(BigDecimal.ZERO);
        return get(id);
    }

    @Transactional(readOnly = true)
    public PdfDocument generatePdf(UUID id) {
        UUID tenantId = TenantContext.get();
        Invoice invoice = invoiceRepo.findWithItemsByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Invoice not found"));
        Tenant tenant = tenantRepo.findById(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
        return new PdfDocument(invoice.getInvoiceNo() + ".pdf", pdfExportService.renderInvoicePdf(invoice, tenant));
    }

    @Transactional(readOnly = true)
    public byte[] exportCsv(InvoiceType type, InvoiceStatus status, boolean overdueOnly) {
        Page<BillingDtos.InvoiceSummaryDto> page = list(type, status, overdueOnly, PageRequest.of(0, 1000));
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
             CSVPrinter csv = new CSVPrinter(writer, CSVFormat.DEFAULT.builder()
                     .setHeader("Invoice No", "Type", "Party", "Status", "Issue Date", "Due Date", "Overdue", "Grand Total", "Paid", "Credit", "Balance Due")
                     .build())) {
            for (BillingDtos.InvoiceSummaryDto row : page.getContent()) {
                csv.printRecord(
                        row.invoiceNo(),
                        row.invoiceType(),
                        row.partyName(),
                        row.status(),
                        row.issueDate(),
                        row.dueDate(),
                        row.overdue(),
                        row.grandTotal(),
                        row.amountPaid(),
                        row.creditApplied(),
                        row.balanceDue());
            }
            csv.flush();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to export invoices CSV", e);
        }
    }

    public record PdfDocument(String filename, byte[] bytes) {
    }

    private void populateSalesInvoice(
            Invoice invoice,
            BillingDtos.CreateInvoiceRequest req,
            Tenant tenant,
            UUID tenantId,
            LocalDate issueDate) {
        if (req.salesOrderId() != null) {
            SalesOrder so = salesOrderRepo.findWithItemsByIdAndTenantId(req.salesOrderId(), tenantId)
                    .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));
            if (so.getStatus() != SalesOrderStatus.SHIPPED) {
                throw new IllegalStateTransitionException(
                        so.getStatus().name(),
                        "Sales invoice can only be generated from a SHIPPED sales order");
            }
            if (invoiceRepo.existsByTenantIdAndSalesOrderIdAndStatusNot(tenantId, so.getId(), InvoiceStatus.VOID)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Sales order is already invoiced");
            }
            Customer customer = so.getCustomer();
            int dueDays = customer.getPaymentTermsDays() > 0 ? customer.getPaymentTermsDays() : tenant.getInvoiceDueDays();
            invoice.setSalesOrder(so);
            invoice.setCustomer(customer);
            invoice.setDueDate(req.dueDate() != null ? req.dueDate() : issueDate.plusDays(dueDays));

            for (SalesOrderItem soItem : so.getItems()) {
                InvoiceItem item = new InvoiceItem();
                item.setTenantId(tenantId);
                item.setInvoice(invoice);
                item.setProduct(soItem.getProduct());
                item.setDescription(soItem.getProduct().getSku() + " - " + soItem.getProduct().getName());
                item.setQuantity(soItem.getQuantity());
                item.setUnitPrice(soItem.getUnitPrice());
                item.setTaxRatePercent(soItem.getTaxRatePercent());
                item.setLineSubtotal(soItem.getLineSubtotal());
                item.setLineTax(soItem.getLineTax());
                item.setLineTotal(soItem.getLineTotal());
                invoice.getItems().add(item);
            }
            invoice.setSubtotal(so.getSubtotal());
            invoice.setTaxTotal(so.getTaxTotal());
            invoice.setGrandTotal(so.getGrandTotal());
        } else {
            if (req.customerId() == null) {
                throw new IllegalArgumentException("customerId or salesOrderId is required for a sales invoice");
            }
            Customer customer = customerRepo.findByIdAndTenantId(req.customerId(), tenantId)
                    .orElseThrow(() -> new EntityNotFoundException("Customer not found"));
            int dueDays = customer.getPaymentTermsDays() > 0 ? customer.getPaymentTermsDays() : tenant.getInvoiceDueDays();
            invoice.setCustomer(customer);
            invoice.setDueDate(req.dueDate() != null ? req.dueDate() : issueDate.plusDays(dueDays));
            applyManualLines(invoice, req.items(), tenantId);
        }
    }

    private void populatePurchaseBill(
            Invoice invoice,
            BillingDtos.CreateInvoiceRequest req,
            Tenant tenant,
            UUID tenantId,
            LocalDate issueDate) {
        invoice.setSupplierInvoiceNo(req.supplierInvoiceNo());
        if (req.purchaseOrderId() != null) {
            PurchaseOrder po = purchaseOrderRepo.findWithItemsByIdAndTenantId(req.purchaseOrderId(), tenantId)
                    .orElseThrow(() -> new EntityNotFoundException("Purchase order not found"));
            if (po.getStatus() != PurchaseOrderStatus.RECEIVED) {
                throw new IllegalStateTransitionException(
                        po.getStatus().name(),
                        "Purchase bill can only be recorded from a RECEIVED purchase order");
            }
            if (invoiceRepo.existsByTenantIdAndPurchaseOrderIdAndStatusNot(tenantId, po.getId(), InvoiceStatus.VOID)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Purchase order already has a supplier bill");
            }
            Supplier supplier = po.getSupplier();
            int dueDays = supplier.getPaymentTermsDays() > 0 ? supplier.getPaymentTermsDays() : tenant.getInvoiceDueDays();
            invoice.setPurchaseOrder(po);
            invoice.setSupplier(supplier);
            invoice.setDueDate(req.dueDate() != null ? req.dueDate() : issueDate.plusDays(dueDays));

            for (PurchaseOrderItem poItem : po.getItems()) {
                InvoiceItem item = new InvoiceItem();
                item.setTenantId(tenantId);
                item.setInvoice(invoice);
                item.setProduct(poItem.getProduct());
                item.setDescription(poItem.getProduct().getSku() + " - " + poItem.getProduct().getName());
                item.setQuantity(poItem.getQuantity());
                item.setUnitPrice(poItem.getUnitPrice());
                item.setTaxRatePercent(poItem.getTaxRatePercent());
                item.setLineSubtotal(poItem.getLineSubtotal());
                item.setLineTax(poItem.getLineTax());
                item.setLineTotal(poItem.getLineTotal());
                invoice.getItems().add(item);
            }
            invoice.setSubtotal(po.getSubtotal());
            invoice.setTaxTotal(po.getTaxTotal());
            invoice.setGrandTotal(po.getGrandTotal());
        } else {
            if (req.supplierId() == null) {
                throw new IllegalArgumentException("supplierId or purchaseOrderId is required for a purchase bill");
            }
            Supplier supplier = supplierRepo.findByIdAndTenantId(req.supplierId(), tenantId)
                    .orElseThrow(() -> new EntityNotFoundException("Supplier not found"));
            int dueDays = supplier.getPaymentTermsDays() > 0 ? supplier.getPaymentTermsDays() : tenant.getInvoiceDueDays();
            invoice.setSupplier(supplier);
            invoice.setDueDate(req.dueDate() != null ? req.dueDate() : issueDate.plusDays(dueDays));
            applyManualLines(invoice, req.items(), tenantId);
        }
    }

    private void applyManualLines(
            Invoice invoice,
            List<BillingDtos.ManualInvoiceItemRequest> items,
            UUID tenantId) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Manual invoice requires at least one line item");
        }
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;

        for (BillingDtos.ManualInvoiceItemRequest lineReq : items) {
            Product product = lineReq.productId() != null
                    ? productRepo.findWithDetailsByIdAndTenantId(lineReq.productId(), tenantId)
                            .orElseThrow(() -> new EntityNotFoundException("Product not found"))
                    : null;

            BigDecimal qty = lineReq.quantity().setScale(3, RoundingMode.HALF_UP);
            BigDecimal unitPrice = lineReq.unitPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal taxRate = lineReq.taxRatePercent().setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineSubtotal = qty.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTax = lineSubtotal.multiply(taxRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = lineSubtotal.add(lineTax);

            InvoiceItem item = new InvoiceItem();
            item.setTenantId(tenantId);
            item.setInvoice(invoice);
            item.setProduct(product);
            item.setDescription(lineReq.description().trim());
            item.setQuantity(qty);
            item.setUnitPrice(unitPrice);
            item.setTaxRatePercent(taxRate);
            item.setLineSubtotal(lineSubtotal);
            item.setLineTax(lineTax);
            item.setLineTotal(lineTotal);
            invoice.getItems().add(item);

            subtotal = subtotal.add(lineSubtotal);
            taxTotal = taxTotal.add(lineTax);
        }

        invoice.setSubtotal(subtotal);
        invoice.setTaxTotal(taxTotal);
        invoice.setGrandTotal(subtotal.add(taxTotal));
    }
}
