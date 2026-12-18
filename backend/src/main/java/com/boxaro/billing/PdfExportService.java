package com.boxaro.billing;

import com.boxaro.tenant.Tenant;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;

@Service
public class PdfExportService {

    public byte[] renderInvoicePdf(Invoice invoice, Tenant tenant) {
        String partyLabel = invoice.getInvoiceType() == InvoiceType.SALES ? "Bill To" : "Supplier";
        String partyName = invoice.getCustomer() != null
                ? invoice.getCustomer().getName()
                : (invoice.getSupplier() != null ? invoice.getSupplier().getName() : "");

        StringBuilder rows = new StringBuilder();
        for (InvoiceItem item : invoice.getItems()) {
            rows.append("""
                    <tr>
                      <td>%s</td>
                      <td class="num">%s</td>
                      <td class="num">%s</td>
                      <td class="num">%s%%</td>
                      <td class="num">%s</td>
                    </tr>
                    """.formatted(
                    esc(item.getDescription()),
                    item.getQuantity(),
                    fmt(item.getUnitPrice()),
                    item.getTaxRatePercent(),
                    fmt(item.getLineTotal())));
        }

        String xhtml = """
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                  <meta charset="UTF-8" />
                  <style>
                    body { font-family: sans-serif; font-size: 12px; color: #0f172a; margin: 28px; }
                    h1 { margin: 0 0 4px 0; font-size: 20px; }
                    .muted { color: #64748b; }
                    .meta { margin: 16px 0; border-top: 1px solid #cbd5e1; border-bottom: 1px solid #cbd5e1; padding: 10px 0; }
                    table { width: 100%%; border-collapse: collapse; margin-top: 14px; }
                    th, td { border-bottom: 1px solid #e2e8f0; padding: 8px 6px; text-align: left; }
                    th { background: #f8fafc; font-size: 11px; text-transform: uppercase; }
                    .num { text-align: right; }
                    .totals { margin-top: 16px; width: 45%%; margin-left: auto; }
                  </style>
                </head>
                <body>
                  <h1>%s</h1>
                  <div class="muted">%s | Currency: %s</div>
                  <div class="meta">
                    <div><strong>Document:</strong> %s (%s)</div>
                    <div><strong>%s:</strong> %s</div>
                    <div><strong>Issue Date:</strong> %s | <strong>Due Date:</strong> %s | <strong>Status:</strong> %s</div>
                  </div>
                  <table>
                    <thead>
                      <tr><th>Description</th><th class="num">Qty</th><th class="num">Unit Price</th><th class="num">Tax</th><th class="num">Line Total</th></tr>
                    </thead>
                    <tbody>%s</tbody>
                  </table>
                  <table class="totals">
                    <tr><td>Subtotal</td><td class="num">%s</td></tr>
                    <tr><td>Tax</td><td class="num">%s</td></tr>
                    <tr><td><strong>Grand Total</strong></td><td class="num"><strong>%s</strong></td></tr>
                    <tr><td>Paid</td><td class="num">%s</td></tr>
                    <tr><td>Credit Applied</td><td class="num">%s</td></tr>
                    <tr><td><strong>Balance Due</strong></td><td class="num"><strong>%s</strong></td></tr>
                  </table>
                </body>
                </html>
                """.formatted(
                esc(tenant.getName()),
                esc(tenant.getAddress() != null ? tenant.getAddress() : "Boxaro Inventory & Order Management"),
                esc(tenant.getCurrencyCode()),
                esc(invoice.getInvoiceNo()),
                esc(invoice.getInvoiceType().name()),
                partyLabel,
                esc(partyName),
                invoice.getIssueDate(),
                invoice.getDueDate(),
                invoice.getStatus().name(),
                rows.toString(),
                fmt(invoice.getSubtotal()),
                fmt(invoice.getTaxTotal()),
                fmt(invoice.getGrandTotal()),
                fmt(invoice.getAmountPaid()),
                fmt(invoice.getCreditApplied()),
                fmt(invoice.getBalanceDue())
        );

        return renderXhtmlToPdf(xhtml);
    }

    public byte[] renderCreditNotePdf(CreditNote note, Tenant tenant) {
        String partyName = note.getCustomer() != null
                ? note.getCustomer().getName()
                : (note.getSupplier() != null ? note.getSupplier().getName() : "");

        String xhtml = """
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                  <meta charset="UTF-8" />
                  <style>
                    body { font-family: sans-serif; font-size: 12px; color: #0f172a; margin: 28px; }
                    h1 { margin: 0 0 6px 0; font-size: 20px; }
                    .box { margin-top: 16px; border: 1px solid #cbd5e1; border-radius: 6px; padding: 14px; }
                    p { margin: 6px 0; }
                  </style>
                </head>
                <body>
                  <h1>Credit Note %s</h1>
                  <div>Issued by: %s (%s)</div>
                  <div class="box">
                    <p><strong>Type:</strong> %s</p>
                    <p><strong>Party:</strong> %s</p>
                    <p><strong>Amount:</strong> %s %s</p>
                    <p><strong>Status:</strong> %s</p>
                    <p><strong>Issued At:</strong> %s</p>
                  </div>
                </body>
                </html>
                """.formatted(
                esc(note.getCreditNoteNo()),
                esc(tenant.getName()),
                esc(tenant.getCurrencyCode()),
                note.getNoteType().name(),
                esc(partyName),
                esc(tenant.getCurrencyCode()),
                fmt(note.getAmount()),
                note.getStatus().name(),
                note.getCreatedAt()
        );

        return renderXhtmlToPdf(xhtml);
    }

    private byte[] renderXhtmlToPdf(String xhtml) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.withHtmlContent(xhtml, null);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate PDF", e);
        }
    }

    private String fmt(BigDecimal val) {
        return val != null ? val.toPlainString() : "0.00";
    }

    private String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
