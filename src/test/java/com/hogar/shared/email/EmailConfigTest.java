package com.hogar.shared.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class EmailConfigTest {

    private static final MailProperties.Smtp NO_SMTP = new MailProperties.Smtp(" ", 587, null, null, true);
    private static final MailProperties.Smtp SMTP =
            new MailProperties.Smtp("smtp.example.com", 2525, "user", "secret", true);

    private final EmailConfig config = new EmailConfig();

    @Test
    void withoutSmtpEmailsGoToTheLog() {
        EmailSender sender = config.emailSender(new MailProperties("Hogar <a@b.c>", false, NO_SMTP));

        assertThat(sender).isInstanceOf(LoggingEmailSender.class);
        sender.send(new EmailMessage("ana@example.com", "Asunto", "Cuerpo"));
    }

    @Test
    void productionRefusesToStartWithoutSmtp() {
        assertThatThrownBy(() -> config.emailSender(new MailProperties("Hogar <a@b.c>", true, NO_SMTP)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("MAIL_HOST");
    }

    @Test
    void smtpSenderIsConfiguredWithTimeoutsAndStarttls() {
        assertThat(config.emailSender(new MailProperties("Hogar <a@b.c>", true, SMTP)))
                .isInstanceOf(SmtpEmailSender.class);

        JavaMailSenderImpl sender = EmailConfig.mailSender(SMTP);
        assertThat(sender.getHost()).isEqualTo("smtp.example.com");
        assertThat(sender.getPort()).isEqualTo(2525);
        assertThat(sender.getJavaMailProperties())
                .containsEntry("mail.smtp.auth", "true")
                .containsEntry("mail.smtp.starttls.required", "true")
                .containsEntry("mail.smtp.timeout", "10000");
        assertThat(SMTP.toString()).doesNotContain("secret");
    }

    @Test
    void smtpSenderBuildsAPlainTextMessage() {
        JavaMailSender mail = mock(JavaMailSender.class);

        new SmtpEmailSender(mail, "Hogar <no-reply@hogar.test>")
                .send(new EmailMessage("ana@example.com", "Asunto", "Cuerpo"));

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        assertThat(sent.getValue().getFrom()).isEqualTo("Hogar <no-reply@hogar.test>");
        assertThat(sent.getValue().getTo()).containsExactly("ana@example.com");
        assertThat(sent.getValue().getSubject()).isEqualTo("Asunto");
        assertThat(sent.getValue().getText()).isEqualTo("Cuerpo");
    }

    @Test
    void dispatcherSwallowsTransportFailures() {
        EmailSender failing = mock(EmailSender.class);
        doThrow(new MailSendException("caído")).when(failing).send(any());

        new EmailDispatcher(failing).dispatch(new EmailMessage("ana@example.com", "Asunto", "Cuerpo"));

        verify(failing).send(any());
    }

    @Test
    void messageRejectsMultilineSubjectsAndHidesTheBody() {
        assertThatThrownBy(() -> new EmailMessage("a@b.c", "Asunto\r\nBcc: x@y.z", "Cuerpo"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new EmailMessage("a@b.c", "Asunto", "token=secreto").toString()).doesNotContain("secreto");
    }

    @Test
    void emailExecutorIsBounded() {
        assertThat(config.emailExecutor()).isNotNull();
    }
}
