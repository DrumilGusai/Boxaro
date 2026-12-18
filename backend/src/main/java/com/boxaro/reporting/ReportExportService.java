package com.boxaro.reporting;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Service
public class ReportExportService {

    public byte[] toCsv(List<String> headers, List<List<Object>> rows) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
             CSVPrinter printer = new CSVPrinter(writer,
                     CSVFormat.DEFAULT.builder().setHeader(headers.toArray(String[]::new)).build())) {
            for (List<Object> row : rows) {
                printer.printRecord(row);
            }
            printer.flush();
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to render CSV report", ex);
        }
    }

    public byte[] toPdf(
            String title,
            String subtitle,
            List<String> headers,
            List<List<Object>> rows,
            Set<Integer> numericColumns) {
        StringBuilder th = new StringBuilder();
        for (int i = 0; i < headers.size(); i++) {
            String cls = numericColumns.contains(i) ? " class=\"num\"" : "";
            th.append("<th").append(cls).append(">").append(esc(headers.get(i))).append("</th>");
        }

        StringBuilder tbody = new StringBuilder();
        for (List<Object> row : rows) {
            tbody.append("<tr>");
            for (int i = 0; i < headers.size(); i++) {
                String cls = numericColumns.contains(i) ? " class=\"num\"" : "";
                Object val = i < row.size() ? row.get(i) : "";
                tbody.append("<td").append(cls).append(">")
                        .append(esc(val == null ? "" : String.valueOf(val)))
                        .append("</td>");
            }
            tbody.append("</tr>");
        }

        String xhtml = """
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                  <meta charset="UTF-8" />
                  <style>
                    @page { size: A4 landscape; margin: 18mm; }
                    body { font-family: sans-serif; font-size: 10px; color: #0f172a; }
                    h1 { margin: 0 0 4px 0; font-size: 16px; }
                    .muted { color: #64748b; margin-bottom: 12px; }
                    table { width: 100%%; border-collapse: collapse; margin-top: 8px; }
                    th, td { border-bottom: 1px solid #e2e8f0; padding: 6px 5px; text-align: left; }
                    th { background: #f8fafc; font-size: 9px; text-transform: uppercase; }
                    .num { text-align: right; }
                  </style>
                </head>
                <body>
                  <h1>%s</h1>
                  <div class="muted">%s | Generated: %s</div>
                  <table>
                    <thead><tr>%s</tr></thead>
                    <tbody>%s</tbody>
                  </table>
                </body>
                </html>
                """.formatted(esc(title), esc(subtitle), LocalDate.now(), th.toString(), tbody.toString());

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.withHtmlContent(xhtml, null);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to render PDF report", ex);
        }
    }

    private String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
