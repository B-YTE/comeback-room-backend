package com.comebackroom.global.email;

import org.junit.jupiter.api.Test;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class GmailSmtpEmailSenderTest {

    private final MailSender mailSender = mock(MailSender.class);
    private final GmailSmtpEmailSender sender = new GmailSmtpEmailSender(mailSender, "sender@example.com");
    private final EmailMessage email = new EmailMessage(
            "recipient@example.com", "인증코드", "인증코드는 123456입니다.", "verification/1"
    );

    @Test
    void sendsVerificationEmailFromConfiguredAccount() {
        sender.send(email);

        SimpleMailMessage expected = new SimpleMailMessage();
        expected.setFrom("sender@example.com");
        expected.setTo(email.recipient());
        expected.setSubject(email.subject());
        expected.setText(email.text());
        verify(mailSender).send(expected);
    }

    @Test
    void mapsSmtpFailureToEmailDeliveryException() {
        var failure = new MailAuthenticationException("SMTP authentication failed");
        doThrow(failure).when(mailSender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> sender.send(email))
                .isInstanceOf(EmailDeliveryException.class)
                .hasCause(failure);
    }
}
