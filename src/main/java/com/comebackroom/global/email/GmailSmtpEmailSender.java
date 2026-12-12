package com.comebackroom.global.email;

import org.springframework.mail.MailException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;

final class GmailSmtpEmailSender implements EmailSender {

    private final MailSender mailSender;
    private final String fromAddress;

    GmailSmtpEmailSender(MailSender mailSender, String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public void send(EmailMessage emailMessage) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(emailMessage.recipient());
        message.setSubject(emailMessage.subject());
        message.setText(emailMessage.text());

        try {
            mailSender.send(message);
        } catch (MailException exception) {
            throw new EmailDeliveryException("이메일 발송에 실패했습니다.", exception);
        }
    }
}
