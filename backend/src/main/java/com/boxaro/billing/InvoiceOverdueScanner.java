package com.boxaro.billing;

import com.boxaro.notification.NotificationService;
import com.boxaro.user.Role;
import com.boxaro.user.User;
import com.boxaro.user.UserRepository;
import com.boxaro.user.UserStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class InvoiceOverdueScanner {

    private static final List<Role> REMINDER_ROLES = List.of(Role.OWNER, Role.ACCOUNTANT);

    private final JdbcTemplate jdbc;
    private final UserRepository userRepo;
    private final NotificationService notificationService;

    @Scheduled(cron = "${boxaro.billing.overdue-cron:0 0 8 * * *}")
    @Transactional
    public int scanOverdueInvoices() {
        LocalDate today = LocalDate.now();
        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);

        List<OverdueRow> rows = jdbc.query("""
                SELECT id, tenant_id, invoice_no, invoice_type, due_date, balance_due
                FROM invoices
                WHERE status IN ('ISSUED', 'PARTIALLY_PAID')
                  AND balance_due > 0
                  AND due_date < ?
                """, (rs, i) -> new OverdueRow(
                UUID.fromString(rs.getString("id")),
                UUID.fromString(rs.getString("tenant_id")),
                rs.getString("invoice_no"),
                rs.getString("invoice_type"),
                rs.getDate("due_date").toLocalDate(),
                rs.getBigDecimal("balance_due")), Date.valueOf(today));

        int reminders = 0;
        for (OverdueRow row : rows) {
            String title = "Overdue %s: %s".formatted(
                    "SALES".equals(row.invoiceType()) ? "invoice" : "bill", row.invoiceNo());
            Integer recent = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM notifications
                    WHERE tenant_id = ? AND type = 'INVOICE_OVERDUE' AND title = ? AND created_at >= ?
                    """, Integer.class, row.tenantId(), title, java.sql.Timestamp.from(since));
            if (recent != null && recent > 0) {
                continue;
            }

            List<User> recipients = userRepo.findByTenantIdAndRoleInAndStatus(
                    row.tenantId(), REMINDER_ROLES, UserStatus.ACTIVE);
            String body = "%s due on %s has an outstanding balance of %s."
                    .formatted(row.invoiceNo(), row.dueDate(), row.balanceDue());
            for (User u : recipients) {
                notificationService.create(
                        row.tenantId(), u.getId(), "INVOICE_OVERDUE", title, body, "/invoices");
            }
            reminders++;
        }
        return reminders;
    }

    private record OverdueRow(
            UUID id,
            UUID tenantId,
            String invoiceNo,
            String invoiceType,
            LocalDate dueDate,
            BigDecimal balanceDue) {
    }
}
