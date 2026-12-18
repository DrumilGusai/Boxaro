package com.boxaro.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class EmailOutboxWorker {

    private static final int MAX_ATTEMPTS = 5;

    private final EmailOutboxRepository repo;
    private final JavaMailSender mailSender;

    @Scheduled(fixedDelay = 30_000)
    @Transactional
    public void flush() {
        Instant now = Instant.now();
        for (EmailOutbox email : repo.findDueBatch(now, PageRequest.of(0, 50))) {
            try {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom("noreply@boxaro.local");
                msg.setTo(email.getToAddress());
                msg.setSubject(email.getSubject());
                msg.setText(email.getBody());
                mailSender.send(msg);
                email.setStatus(OutboxStatus.SENT);
            } catch (MailException ex) {
                int attempts = email.getAttempts() + 1;
                email.setAttempts(attempts);
                long backoffSeconds = (long) Math.pow(2, attempts) * 30L;
                email.setNextAttemptAt(Instant.now().plusSeconds(backoffSeconds));
                if (attempts >= MAX_ATTEMPTS) {
                    email.setStatus(OutboxStatus.FAILED);
                }
                log.debug("Email delivery failed for {} (attempt {}): {}", email.getToAddress(), attempts, ex.getMessage());
            }
            repo.save(email);
        }
    }
}
