package com.boxaro.notification;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailOutboxWorkerUnitTest {

    @Mock
    private EmailOutboxRepository repo;

    @Mock
    private JavaMailSender mailSender;

    @Test
    void flushMarksEmailSentWhenMailSenderSucceeds() {
        EmailOutbox email = sampleEmail(0);
        when(repo.findDueBatch(any(Instant.class), any(Pageable.class))).thenReturn(List.of(email));

        EmailOutboxWorker worker = new EmailOutboxWorker(repo, mailSender);
        ReflectionTestUtils.setField(worker, "fromAddress", "alerts@company.gmail.com");
        worker.flush();

        ArgumentCaptor<SimpleMailMessage> msgCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(msgCaptor.capture());
        assertThat(msgCaptor.getValue().getFrom()).isEqualTo("alerts@company.gmail.com");
        assertThat(msgCaptor.getValue().getTo()).containsExactly("buyer@boxaro.test");
        assertThat(msgCaptor.getValue().getSubject()).isEqualTo("Low stock");
        assertThat(email.getStatus()).isEqualTo(OutboxStatus.SENT);
        verify(repo).save(email);
    }

    @Test
    void flushSchedulesExponentialBackoffOnTransientFailure() {
        EmailOutbox email = sampleEmail(1);
        Instant before = Instant.now();
        when(repo.findDueBatch(any(Instant.class), any(Pageable.class))).thenReturn(List.of(email));
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));

        EmailOutboxWorker worker = new EmailOutboxWorker(repo, mailSender);
        worker.flush();

        assertThat(email.getAttempts()).isEqualTo(2);
        assertThat(email.getStatus()).isEqualTo(OutboxStatus.PENDING);
        // 2^2 * 30s = 120s backoff
        assertThat(email.getNextAttemptAt()).isAfterOrEqualTo(before.plusSeconds(115));
        verify(repo).save(email);
    }

    @Test
    void flushMarksEmailFailedAfterFifthAttempt() {
        EmailOutbox email = sampleEmail(4);
        when(repo.findDueBatch(any(Instant.class), any(Pageable.class))).thenReturn(List.of(email));
        doThrow(new MailSendException("Permanent bounce")).when(mailSender).send(any(SimpleMailMessage.class));

        EmailOutboxWorker worker = new EmailOutboxWorker(repo, mailSender);
        worker.flush();

        assertThat(email.getAttempts()).isEqualTo(5);
        assertThat(email.getStatus()).isEqualTo(OutboxStatus.FAILED);
        verify(repo).save(email);
    }

    private EmailOutbox sampleEmail(int attempts) {
        EmailOutbox e = new EmailOutbox();
        e.setTenantId(UUID.randomUUID());
        e.setToAddress("buyer@boxaro.test");
        e.setSubject("Low stock");
        e.setBody("Reorder needed");
        e.setStatus(OutboxStatus.PENDING);
        e.setAttempts(attempts);
        e.setNextAttemptAt(Instant.now().minusSeconds(5));
        return e;
    }
}
