package com.comebackroom.global.email;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EmailProperties.class)
public class EmailConfig {

    @Bean
    public EmailSender emailSender(EmailProperties emailProperties) {
        return switch (emailProperties.deliveryMode()) {
            case CONSOLE -> new ConsoleEmailSender();
            case RESEND -> new ResendEmailSender(
                    createResendClient(emailProperties),
                    emailProperties.fromAddress()
            );
            case SMTP -> new GmailSmtpEmailSender(
                    createGmailMailSender(emailProperties),
                    emailProperties.smtpUsername()
            );
        };
    }

    private static JavaMailSenderImpl createGmailMailSender(EmailProperties emailProperties) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("smtp.gmail.com");
        sender.setPort(587);
        sender.setUsername(emailProperties.smtpUsername());
        sender.setPassword(emailProperties.smtpAppPassword());
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());

        Properties properties = sender.getJavaMailProperties();
        properties.setProperty("mail.smtp.auth", "true");
        properties.setProperty("mail.smtp.starttls.enable", "true");
        properties.setProperty("mail.smtp.starttls.required", "true");
        properties.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        properties.setProperty("mail.smtp.connectiontimeout", Long.toString(emailProperties.connectTimeout().toMillis()));
        String readTimeout = Long.toString(emailProperties.readTimeout().toMillis());
        properties.setProperty("mail.smtp.timeout", readTimeout);
        properties.setProperty("mail.smtp.writetimeout", readTimeout);
        return sender;
    }

    private static RestClient createResendClient(EmailProperties emailProperties) {
        SimpleClientHttpRequestFactory requestFactory =
                new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(emailProperties.connectTimeout());
        requestFactory.setReadTimeout(emailProperties.readTimeout());

        return RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(emailProperties.resendBaseUrl().toString())
                .defaultHeader(
                        HttpHeaders.AUTHORIZATION,
                        "Bearer " + emailProperties.resendApiKey()
                )
                .build();
    }
}
