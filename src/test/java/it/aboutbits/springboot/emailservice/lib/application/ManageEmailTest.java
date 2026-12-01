package it.aboutbits.springboot.emailservice.lib.application;

import it.aboutbits.springboot.emailservice.lib.AttachmentDataSource;
import it.aboutbits.springboot.emailservice.lib.EmailDto;
import it.aboutbits.springboot.emailservice.lib.EmailState;
import it.aboutbits.springboot.emailservice.lib.exception.AttachmentException;
import it.aboutbits.springboot.emailservice.lib.exception.EmailException;
import it.aboutbits.springboot.emailservice.lib.jpa.EmailRepository;
import it.aboutbits.springboot.emailservice.support.database.factory.EmailFactory;
import it.aboutbits.springboot.emailservice.support.database.WithPostgres;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.validation.ConstraintViolationException;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.UnexpectedRollbackException;

import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest
@WithPostgres
@NullMarked
class ManageEmailTest {
    private static final String LOGO_CLASSPATH_RESOURCE = "/templates/mail/images/logo.png";

    @MockitoSpyBean
    JavaMailSender javaMailSender;

    @MockitoBean
    AttachmentDataSource attachmentDataSource;

    @Autowired
    private ManageEmail manageEmail;

    @Autowired
    private EmailRepository emailRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private SendScheduledEmails sendScheduledEmails;

    @BeforeEach
    void setup() {
        doNothing().when(javaMailSender).send(any(MimeMessage.class));
    }

    @Test
    void givenRequiredParameters_schedule_shouldCreateNewNotification() {
        var parameter = getValidParameterWithoutAttachment();

        var scheduledAt = OffsetDateTime.now().plusDays(1);

        var result = scheduleInTransaction(parameter, scheduledAt);

        assertThat(result.id()).isPositive();
        assertThat(result.state()).isEqualTo(EmailState.PENDING);
        assertThat(result.subject()).isEqualTo(parameter.subject());
        assertThat(result.fromAddress()).isEqualTo(parameter.fromAddress());
        assertThat(result.fromName()).isEqualTo(parameter.fromName());
        assertThat(result.replyToAddress()).isEqualTo(parameter.replyToAddress());
        assertThat(result.replyToName()).isEqualTo(parameter.replyToName());
        assertThat(result.recipients()).containsAll(parameter.recipients());
        assertThat(result.textBody()).isEqualTo(parameter.textBody());
        assertThat(result.htmlBody()).isEqualTo(parameter.htmlBody());
        assertThat(result.attachments()).isEmpty();
        assertThat(result.scheduledAt()).isEqualTo(scheduledAt);
    }

    @Test
    void givenRequiredParameterWithAttachedFiles_schedule_shouldCreateNewNotification() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenReturn(33L);

        var parameter = getValidParameterWithAttachment();

        var scheduledAt = OffsetDateTime.now().plusDays(1);

        var result = scheduleInTransaction(parameter, scheduledAt);

        assertThat(result.id()).isPositive();
        assertThat(result.state()).isEqualTo(EmailState.PENDING);
        assertThat(result.subject()).isEqualTo(parameter.subject());
        assertThat(result.fromAddress()).isEqualTo(parameter.fromAddress());
        assertThat(result.fromName()).isEqualTo(parameter.fromName());
        assertThat(result.replyToAddress()).isEqualTo(parameter.replyToAddress());
        assertThat(result.replyToName()).isEqualTo(parameter.replyToName());
        assertThat(result.recipients()).containsAll(parameter.recipients());
        assertThat(result.textBody()).isEqualTo(parameter.textBody());
        assertThat(result.htmlBody()).isEqualTo(parameter.htmlBody());
        assertThat(result.attachments()).hasSize(1);
        assertThat(result.scheduledAt()).isEqualTo(scheduledAt);
    }

    @Test
    void givenRequiredParameters_sendOrFail_shouldCreateNewNotification() {
        var parameter = getValidParameterWithoutAttachment();

        var result = manageEmail.sendOrFail(parameter);

        assertThat(result.id()).isPositive();
        assertThat(result.state()).isEqualTo(EmailState.SENT);
        assertThat(result.subject()).isEqualTo(parameter.subject());
        assertThat(result.fromAddress()).isEqualTo(parameter.fromAddress());
        assertThat(result.fromName()).isEqualTo(parameter.fromName());
        assertThat(result.replyToAddress()).isEqualTo(parameter.replyToAddress());
        assertThat(result.replyToName()).isEqualTo(parameter.replyToName());
        assertThat(result.recipients()).containsAll(parameter.recipients());
        assertThat(result.textBody()).isEqualTo(parameter.textBody());
        assertThat(result.htmlBody()).isEqualTo(parameter.htmlBody());
        assertThat(result.attachments()).isEmpty();
        assertThat(result.scheduledAt()).isBeforeOrEqualTo(OffsetDateTime.now());
    }

    @Test
    void givenRequiredParameterWithAttachedFiles_sendOrFail_shouldCreateNewNotification() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenReturn(33L);
        when(attachmentDataSource.getAttachmentPayload(anyLong())).thenReturn(new ByteArrayInputStream(new byte[0]));

        var parameter = getValidParameterWithAttachment();

        var result = manageEmail.sendOrFail(parameter);

        assertThat(result.id()).isPositive();
        assertThat(result.state()).isEqualTo(EmailState.SENT);
        assertThat(result.subject()).isEqualTo(parameter.subject());
        assertThat(result.fromAddress()).isEqualTo(parameter.fromAddress());
        assertThat(result.fromName()).isEqualTo(parameter.fromName());
        assertThat(result.replyToAddress()).isEqualTo(parameter.replyToAddress());
        assertThat(result.replyToName()).isEqualTo(parameter.replyToName());
        assertThat(result.recipients()).containsAll(parameter.recipients());
        assertThat(result.textBody()).isEqualTo(parameter.textBody());
        assertThat(result.htmlBody()).isEqualTo(parameter.htmlBody());
        assertThat(result.attachments()).hasSize(1);
        assertThat(result.scheduledAt()).isBeforeOrEqualTo(OffsetDateTime.now());
    }

    @Test
    void givenRequiredParameters_sendOrFail_shouldSendImmediately() {
        EmailParameter parameter = getValidParameterWithoutAttachment();

        manageEmail.sendOrFail(parameter);

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void givenRequiredParameterWithAttachedFiles_sendOrFail_shouldSendImmediately() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenReturn(33L);
        when(attachmentDataSource.getAttachmentPayload(anyLong())).thenReturn(new ByteArrayInputStream(new byte[0]));

        var parameter = getValidParameterWithAttachment();

        manageEmail.sendOrFail(parameter);

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void givenInlineAttachment_schedule_shouldPersistContentId() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenReturn(33L);

        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1><img src=\"cid:header-logo\">",
                inlineAttachment("header-logo")
        );

        var result = scheduleInTransaction(parameter);

        assertThat(result.id()).isPositive();
        assertThat(result.state()).isEqualTo(EmailState.PENDING);
        assertThat(result.attachments()).hasSize(1);
        assertThat(result.attachments().iterator().next().contentId()).isEqualTo("header-logo");
    }

    @Test
    void givenInlineAndRegularAttachment_sendOrFail_shouldAddInlineAndRegularMimeParts() throws Exception {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenReturn(33L);
        when(attachmentDataSource.getAttachmentPayload(anyLong()))
                .thenAnswer(_ -> new ByteArrayInputStream(new byte[]{1, 2, 3}));

        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1><img src=\"cid:header-logo\">",
                inlineAttachment("header-logo"),
                regularAttachment("x.png")
        );

        var result = manageEmail.sendOrFail(parameter);

        assertThat(result.state()).isEqualTo(EmailState.SENT);

        var captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(javaMailSender).send(captor.capture());
        var message = captor.getValue();
        message.saveChanges();

        assertThat(message.getContentType()).startsWith("multipart/mixed");

        var parts = flattenParts(message.getContent());

        var inlinePart = parts.stream()
                .filter(part -> hasDisposition(part, Part.INLINE))
                .findFirst()
                .orElseThrow();
        assertThat(inlinePart.getContentID()).isEqualTo("<header-logo>");
        assertThat(inlinePart.getContentType()).startsWith("image/png");
        assertThat(inlinePart.getFileName()).isEqualTo("logo.png");

        var attachmentPart = parts.stream()
                .filter(part -> hasDisposition(part, Part.ATTACHMENT))
                .findFirst()
                .orElseThrow();
        assertThat(attachmentPart.getFileName()).isEqualTo("x.png");
    }

    @Test
    void givenUppercaseCidReference_schedule_shouldSucceed() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenReturn(33L);

        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1><img src=\"CID:header-logo\">",
                inlineAttachment("header-logo")
        );

        var result = scheduleInTransaction(parameter);

        assertThat(result.state()).isEqualTo(EmailState.PENDING);
    }

    @ParameterizedTest
    @CsvSource({
            "'', header-logo",
            ", header-logo",
            "<h1>Html email body</h1>, header-logo",
            "<img src=cid:header-logo-big>, header-logo",
            "<h1>Html email body</h1>, ' '"
    })
    void givenInvalidInlineAttachment_schedule_shouldFail(@Nullable String htmlBody, String contentId) {
        var parameter = getValidParameterWithInlineAttachment(htmlBody, inlineAttachment(contentId));

        assertThatExceptionOfType(ConstraintViolationException.class).isThrownBy(
                () -> scheduleInTransaction(parameter)
        );
    }

    @Test
    void givenDuplicateContentIds_schedule_shouldFail() {
        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1><img src=\"cid:header-logo\">",
                inlineAttachment("header-logo"),
                inlineAttachment("header-logo", "other.png")
        );

        assertThatExceptionOfType(ConstraintViolationException.class).isThrownBy(
                () -> scheduleInTransaction(parameter)
        );
    }

    @Test
    void givenAttachmentWithBlankFileName_schedule_shouldFail() {
        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1>",
                regularAttachment(" ")
        );

        assertThatExceptionOfType(ConstraintViolationException.class)
                .isThrownBy(() -> scheduleInTransaction(parameter))
                .satisfies(exception -> assertThat(exception.getConstraintViolations())
                        .singleElement()
                        .satisfies(violation -> assertThat(violation.getPropertyPath())
                                .hasToString("schedule.email.attachments[].fileName")));
    }

    @Test
    void givenClasspathAttachment_schedule_shouldPersistThePathWithoutStoringAPayload() {
        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1><img src=\"cid:header-logo\">",
                classpathAttachment("header-logo", LOGO_CLASSPATH_RESOURCE)
        );

        var result = scheduleInTransaction(parameter);

        assertThat(result.state()).isEqualTo(EmailState.PENDING);
        assertThat(result.attachments()).singleElement().satisfies(attachment -> {
            assertThat(attachment.classpathResource()).isEqualTo(LOGO_CLASSPATH_RESOURCE);
            assertThat(attachment.fileReference()).isNull();
            assertThat(attachment.contentId()).isEqualTo("header-logo");
        });
        verifyNoInteractions(attachmentDataSource);
    }

    @Test
    void givenClasspathAndPayloadAttachment_sendOrFail_shouldSendTheContentOfBoth() throws Exception {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenReturn(33L);
        when(attachmentDataSource.getAttachmentPayload(33L))
                .thenAnswer(_ -> new ByteArrayInputStream(new byte[]{1, 2, 3}));

        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1><img src=\"cid:header-logo\">",
                classpathAttachment("header-logo", LOGO_CLASSPATH_RESOURCE),
                regularAttachment("x.png")
        );

        var result = manageEmail.sendOrFail(parameter);

        assertThat(result.state()).isEqualTo(EmailState.SENT);

        var captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(javaMailSender).send(captor.capture());
        var message = captor.getValue();
        message.saveChanges();

        var parts = flattenParts(message.getContent());

        var inlinePart = parts.stream()
                .filter(part -> hasDisposition(part, Part.INLINE))
                .findFirst()
                .orElseThrow();
        assertThat(inlinePart.getContentID()).isEqualTo("<header-logo>");
        assertThat(inlinePart.getContentType()).startsWith("image/png");
        assertThat(inlinePart.getFileName()).isEqualTo("logo.png");
        assertThat(inlinePart.getInputStream().readAllBytes())
                .isEqualTo(new ClassPathResource(LOGO_CLASSPATH_RESOURCE).getContentAsByteArray());

        var attachmentPart = parts.stream()
                .filter(part -> hasDisposition(part, Part.ATTACHMENT))
                .findFirst()
                .orElseThrow();
        assertThat(attachmentPart.getInputStream().readAllBytes()).isEqualTo(new byte[]{1, 2, 3});

        // Only the payload attachment reaches the data source
        verify(attachmentDataSource, times(1)).storeAttachmentPayload(any());
        verify(attachmentDataSource, times(1)).getAttachmentPayload(anyLong());
    }

    @Test
    void givenMissingClasspathResource_sendAsync_shouldMarkTheCallersTransactionRollbackOnly()
            throws AttachmentException {
        // The payload attachment comes first, the missing resource second
        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1>",
                regularAttachment("x.png"),
                classpathAttachment(null, "/templates/mail/images/missing.png")
        );

        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        assertThatExceptionOfType(EmailException.class)
                .isThrownBy(() -> manageEmail.sendAsync(parameter))
                .withCauseInstanceOf(AttachmentException.class)
                .withMessageContaining("/templates/mail/images/missing.png");

        assertThatExceptionOfType(UnexpectedRollbackException.class).isThrownBy(
                () -> transactionManager.commit(transaction)
        );
        assertThat(emailRepository.findAll()).isEmpty();
        // The resources are checked first: the payload of the other attachment is not stored and left behind
        verify(attachmentDataSource, never()).storeAttachmentPayload(any());
        verify(javaMailSender, never()).send(any(MimeMessage.class));
    }

    @ParameterizedTest
    // a directory, and a blank path, which is the root of the classpath
    @ValueSource(strings = {"/templates/mail/images", ""})
    void givenClasspathResourceIsNotAFile_schedule_shouldFail(String classpathResource) {
        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1>",
                classpathAttachment(null, classpathResource)
        );

        assertThatExceptionOfType(EmailException.class)
                .isThrownBy(() -> scheduleInTransaction(parameter))
                .withCauseInstanceOf(AttachmentException.class);
        assertThat(emailRepository.findAll()).isEmpty();
    }

    @Test
    void givenAttachmentWithPayloadAndClasspathResource_schedule_shouldFail() {
        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1>",
                EmailParameter.Attachment.builder()
                        .contentType("image/png")
                        .fileName("logo.png")
                        .payload(new ByteArrayInputStream(new byte[]{1, 2, 3}))
                        .classpathResource(LOGO_CLASSPATH_RESOURCE)
                        .build()
        );

        assertThatExceptionOfType(ConstraintViolationException.class)
                .isThrownBy(() -> scheduleInTransaction(parameter))
                .satisfies(exception -> assertThat(exception.getConstraintViolations())
                        .singleElement()
                        .satisfies(violation -> assertThat(violation.getPropertyPath())
                                .hasToString("schedule.email.attachments[].sourceValid")));
        verifyNoInteractions(attachmentDataSource);
    }

    @Test
    void givenAttachmentWithoutPayloadAndClasspathResource_schedule_shouldFail() {
        var parameter = getValidParameterWithInlineAttachment(
                "<h1>Html email body</h1>",
                EmailParameter.Attachment.builder()
                        .contentType("image/png")
                        .fileName("logo.png")
                        .build()
        );

        assertThatExceptionOfType(ConstraintViolationException.class)
                .isThrownBy(() -> scheduleInTransaction(parameter))
                .satisfies(exception -> assertThat(exception.getConstraintViolations())
                        .singleElement()
                        .satisfies(violation -> assertThat(violation.getPropertyPath())
                                .hasToString("schedule.email.attachments[].sourceValid")));
        verifyNoInteractions(attachmentDataSource);
    }

    @Test
    void givenNoActiveTransaction_schedule_shouldPersistEmail() {
        var result = manageEmail.schedule(getValidParameterWithoutAttachment(), OffsetDateTime.now());

        // schedule() ran in a transaction of its own, which is committed by now
        assertThat(emailRepository.findById(result.id())).isPresent();
        verify(javaMailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void givenCommittingTransaction_schedule_shouldPersistEmail() {
        var result = scheduleInTransaction(getValidParameterWithoutAttachment());

        assertThat(emailRepository.findById(result.id())).isPresent();
    }

    @Test
    void givenRollingBackTransaction_schedule_shouldNotPersistEmail() {
        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        var result = manageEmail.schedule(getValidParameterWithoutAttachment(), OffsetDateTime.now());
        transactionManager.rollback(transaction);

        assertThat(emailRepository.findById(result.id())).isEmpty();
    }

    @Test
    void givenActiveTransaction_sendOrFail_shouldFail() {
        var parameter = getValidParameterWithoutAttachment();

        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        try {
            assertThatExceptionOfType(IllegalTransactionStateException.class).isThrownBy(
                    () -> manageEmail.sendOrFail(parameter)
            );
        } finally {
            transactionManager.rollback(transaction);
        }

        verify(javaMailSender, never()).send(any(MimeMessage.class));
        assertThat(emailRepository.findAll()).isEmpty();
    }

    @Test
    void givenNoActiveTransaction_sendAsync_shouldPersistAndSendEmail() {
        var result = manageEmail.sendAsync(getValidParameterWithoutAttachment());

        // sendAsync() ran in a transaction of its own, which is committed by now: the email is dispatched at once
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(emailRepository.findById(result.id()))
                        .hasValueSatisfying(email -> assertThat(email.getState()).isEqualTo(EmailState.SENT))
        );
        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void givenCommittingTransaction_sendAsync_shouldSendRightAfterCommit() {
        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        var result = manageEmail.sendAsync(getValidParameterWithoutAttachment());

        // Nothing leaves before the commit: the email is handed over only once the caller's data is committed
        assertThat(result.state()).isEqualTo(EmailState.PENDING);
        verify(javaMailSender, never()).send(any(MimeMessage.class));

        transactionManager.commit(transaction);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(emailRepository.findById(result.id()))
                        .hasValueSatisfying(email -> assertThat(
                                email.getState()).isEqualTo(
                                EmailState.SENT))
        );
        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void givenRollingBackTransaction_sendAsync_shouldNeitherPersistNorSend() {
        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        var result = manageEmail.sendAsync(getValidParameterWithoutAttachment());
        transactionManager.rollback(transaction);

        assertThat(emailRepository.findById(result.id())).isEmpty();
        // The send would happen on another thread; make sure it does not merely happen later
        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2)).untilAsserted(
                () -> verify(
                        javaMailSender,
                        never()
                ).send(any(
                        MimeMessage.class))
        );
    }

    @Test
    void givenMailSenderError_sendAsync_shouldLeaveEmailToTheScheduler() {
        doThrow(new MailSendException("any")).when(javaMailSender).send(any(MimeMessage.class));

        var result = sendAsyncInTransaction(getValidParameterWithoutAttachment());

        // One failed attempt, then back to PENDING with a backoff, exactly like a failed scheduler attempt
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(emailRepository.findById(result.id())).hasValueSatisfying(
                        email -> {
                            assertThat(email.getAttempts()).isEqualTo(
                                    1);
                            assertThat(email.getState()).isEqualTo(
                                    EmailState.PENDING);
                            assertThat(email.getScheduledAt()).isAfter(
                                    OffsetDateTime.now());
                            assertThat(email.getErrorMessage()).isNotBlank();
                        })
                );
        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void givenAttachmentError_sendAsync_shouldMarkTheCallersTransactionRollbackOnly() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenThrow(new AttachmentException("store down"));
        var email = getValidParameterWithAttachment();

        // A caller that swallows the exception and carries on
        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        assertThatExceptionOfType(EmailException.class).isThrownBy(
                () -> manageEmail.sendAsync(email)
        );

        // ... must not be able to commit its own data without the email
        assertThatExceptionOfType(UnexpectedRollbackException.class).isThrownBy(
                () -> transactionManager.commit(transaction)
        );
        assertThat(emailRepository.findAll()).isEmpty();
        verify(javaMailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void givenAttachmentError_schedule_shouldMarkTheCallersTransactionRollbackOnly() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenThrow(new AttachmentException("store down"));
        var parameter = getValidParameterWithAttachment();

        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        assertThatExceptionOfType(EmailException.class).isThrownBy(
                () -> manageEmail.schedule(parameter, OffsetDateTime.now())
        );

        assertThatExceptionOfType(UnexpectedRollbackException.class).isThrownBy(
                () -> transactionManager.commit(transaction)
        );
        assertThat(emailRepository.findAll()).isEmpty();
    }

    @Test
    void givenAlreadyAttemptedEmail_tryClaimPendingForSend_shouldLeaveItToTheScheduler() {
        var fresh = emailRepository.save(EmailFactory.once().build());
        var retried = emailRepository.save(EmailFactory.once().attempts(1).build());

        assertThat(manageEmail.tryClaimPendingForSend(fresh.getId()))
                .hasValueSatisfying(email -> assertThat(email.getState()).isEqualTo(EmailState.SENDING));

        // Retries are the scheduler's: a delayed dispatch must never perform, and possibly terminate, one
        assertThat(manageEmail.tryClaimPendingForSend(retried.getId())).isEmpty();
        assertThat(emailRepository.findById(retried.getId())).hasValueSatisfying(email -> {
            assertThat(email.getState()).isEqualTo(EmailState.PENDING);
            assertThat(email.getAttempts()).isEqualTo(1);
        });
    }

    @Test
    void givenAttachmentError_sendOrFail_shouldFail() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenThrow(new AttachmentException());

        var parameter = getValidParameterWithAttachment();

        assertThatExceptionOfType(EmailException.class).isThrownBy(
                () -> manageEmail.sendOrFail(parameter)
        );
    }

    @Test
    void givenMailSenderError_sendOrFail_shouldFail() throws AttachmentException {
        when(attachmentDataSource.storeAttachmentPayload(any())).thenReturn(33L);
        when(attachmentDataSource.getAttachmentPayload(anyLong())).thenReturn(new ByteArrayInputStream(new byte[0]));

        doThrow(new MailSendException("any")).when(javaMailSender).send(any(MimeMessage.class));

        var parameter = getValidParameterWithAttachment();

        assertThatExceptionOfType(EmailException.class).isThrownBy(
                () -> manageEmail.sendOrFail(parameter)
        );
    }

    @Nested
    @SpringBootTest(properties = "aboutbits.emailservice.async-dispatch.enabled=false")
    @WithPostgres
    class SendAsync {
        @Test
        void givenAsyncDispatchDisabled_sendAsync_shouldLeaveEmailToTheScheduler() {
            var result = sendAsyncInTransaction(getValidParameterWithoutAttachment());

            // Nothing is dispatched after the commit
            assertThat(emailRepository.findById(result.id()))
                    .hasValueSatisfying(email -> assertThat(email.getState()).isEqualTo(EmailState.PENDING));
            verify(javaMailSender, never()).send(any(MimeMessage.class));

            // The scheduler sends it on its next pass
            sendScheduledEmails.sendEmails();

            assertThat(emailRepository.findById(result.id()))
                    .hasValueSatisfying(email -> assertThat(email.getState()).isEqualTo(EmailState.SENT));
            verify(javaMailSender, times(1)).send(any(MimeMessage.class));
        }
    }

    // Runs schedule() inside a caller's transaction and commits it, as an application following the pattern would.
    private EmailDto scheduleInTransaction(EmailParameter parameter) {
        return scheduleInTransaction(parameter, OffsetDateTime.now());
    }

    private EmailDto scheduleInTransaction(EmailParameter parameter, OffsetDateTime scheduledAt) {
        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        try {
            var result = manageEmail.schedule(parameter, scheduledAt);
            transactionManager.commit(transaction);
            return result;
        } catch (RuntimeException e) {
            transactionManager.rollback(transaction);
            throw e;
        }
    }

    // Runs sendAsync() inside a caller's transaction and commits it, as an application following the pattern would.
    private EmailDto sendAsyncInTransaction(EmailParameter email) {
        var transaction = transactionManager.getTransaction(TransactionDefinition.withDefaults());
        try {
            var result = manageEmail.sendAsync(email);
            transactionManager.commit(transaction);
            return result;
        } catch (RuntimeException e) {
            transactionManager.rollback(transaction);
            throw e;
        }
    }

    private static EmailParameter getValidParameterWithoutAttachment() {
        return EmailParameter.builder()
                .subject("Example email subject")
                .textBody("Email body")
                .htmlBody("<h1>Html email body</h1>")
                .recipient("person1@example.com")
                .recipient("person2@example.com")
                .fromAddress("somebody@aboutbits.it")
                .fromName("somebody")
                .replyToAddress("somebodyElse@aboutbits.it")
                .replyToName("somebodyElse")
                .build();
    }

    private static EmailParameter getValidParameterWithAttachment() {
        return EmailParameter.builder()
                .subject("Example email subject")
                .textBody("Email body")
                .htmlBody("<h1>Html email body</h1>")
                .recipient("person1@example.com")
                .recipient("person2@example.com")
                .attachment(
                        EmailParameter.Attachment.builder()
                                .contentType("image/png")
                                .fileName("x.png")
                                .payload(new ByteArrayInputStream(new byte[0]))
                                .build()
                )
                .fromAddress("somebody@aboutbits.it")
                .fromName("somebody")
                .replyToAddress("somebodyElse@aboutbits.it")
                .replyToName("somebodyElse")
                .build();
    }

    private static EmailParameter getValidParameterWithInlineAttachment(
            @Nullable String htmlBody,
            EmailParameter.Attachment... attachments
    ) {
        var emailBuilder = EmailParameter.builder()
                .subject("Example email subject")
                .textBody("Email body")
                .recipient("person1@example.com")
                .fromAddress("somebody@aboutbits.it")
                .fromName("somebody");

        if (htmlBody != null) {
            emailBuilder.htmlBody(htmlBody);
        }
        for (var attachment : attachments) {
            emailBuilder.attachment(attachment);
        }

        return emailBuilder.build();
    }

    private static EmailParameter.Attachment inlineAttachment(String contentId) {
        return inlineAttachment(contentId, "logo.png");
    }

    private static EmailParameter.Attachment inlineAttachment(String contentId, String fileName) {
        return EmailParameter.Attachment.builder()
                .contentType("image/png")
                .fileName(fileName)
                .contentId(contentId)
                .payload(new ByteArrayInputStream(new byte[]{1, 2, 3}))
                .build();
    }

    private static EmailParameter.Attachment classpathAttachment(@Nullable String contentId, String classpathResource) {
        return EmailParameter.Attachment.builder()
                .contentType("image/png")
                .fileName("logo.png")
                .contentId(contentId)
                .classpathResource(classpathResource)
                .build();
    }

    private static EmailParameter.Attachment regularAttachment(String fileName) {
        return EmailParameter.Attachment.builder()
                .contentType("image/png")
                .fileName(fileName)
                .payload(new ByteArrayInputStream(new byte[]{1, 2, 3}))
                .build();
    }

    private static List<MimeBodyPart> flattenParts(Object content) throws Exception {
        var parts = new ArrayList<MimeBodyPart>();
        if (content instanceof MimeMultipart multipart) {
            for (var i = 0; i < multipart.getCount(); i++) {
                var part = (MimeBodyPart) multipart.getBodyPart(i);
                var partContent = part.getContent();
                if (partContent instanceof MimeMultipart) {
                    parts.addAll(flattenParts(partContent));
                } else {
                    parts.add(part);
                }
            }
        }
        return parts;
    }

    private static boolean hasDisposition(MimeBodyPart part, String disposition) {
        try {
            return disposition.equalsIgnoreCase(part.getDisposition());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
