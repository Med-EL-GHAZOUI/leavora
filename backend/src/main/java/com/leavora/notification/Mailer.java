package com.leavora.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** Envoi asynchrone : la durée de la réponse ne révèle pas si un compte existe. */
@Component
public class Mailer {
    private static final Logger log = LoggerFactory.getLogger(Mailer.class);

    private final JavaMailSender sender;
    private final String from;
    private final boolean dev;

    Mailer(ObjectProvider<JavaMailSender> sender, Environment environment,
           @Value("${spring.mail.host:}") String host, @Value("${leavora.mail.from}") String from) {
        // Spring crée l'expéditeur même quand MAIL_HOST est vide
        this.sender = host.isBlank() ? null : sender.getIfAvailable();
        this.from = from;
        this.dev = environment.acceptsProfiles(Profiles.of("dev"));
    }

    @Async
    public void send(String to, String subject, String body) {
        if (sender == null) {
            // le corps contient un lien secret : il n'est journalisé qu'en développement
            if (dev) {
                log.info("E-mail non envoyé (aucun SMTP) à {} : {}\n{}", to, subject, body);
            } else {
                log.warn("E-mail « {} » non envoyé : aucun serveur SMTP configuré", subject);
            }
            return;
        }
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        sender.send(message);
    }
}
