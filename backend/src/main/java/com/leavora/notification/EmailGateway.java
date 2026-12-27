package com.leavora.notification;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Désactivé tant que MAIL_HOST est vide. */
@Component
class EmailGateway {
    private final ObjectProvider<JavaMailSender> sender;
    private final String host;
    private final String from;

    EmailGateway(ObjectProvider<JavaMailSender> sender, @Value("${spring.mail.host:}") String host,
                 @Value("${leavora.mail.from}") String from) {
        this.sender = sender;
        this.host = host;
        this.from = from;
    }

    boolean enabled() {
        return !host.isBlank();
    }

    void send(String to, Message message) {
        var mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(to);
        mail.setSubject(message.subject());
        mail.setText(message.body());
        sender.getObject().send(mail);
    }
}
