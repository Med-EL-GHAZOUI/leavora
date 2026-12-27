package com.leavora.notification;

import com.google.auth.oauth2.ServiceAccountCredentials;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Firebase Cloud Messaging (API HTTP v1). Désactivé tant que FIREBASE_CREDENTIALS_FILE est vide. */
@Component
class PushGateway {
    private final ServiceAccountCredentials credentials;
    private final RestClient http;

    PushGateway(@Value("${leavora.firebase.credentials-file}") String file) throws IOException {
        this.credentials = file.isBlank() ? null : load(Path.of(file));
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(factory).baseUrl("https://fcm.googleapis.com").build();
    }

    private static ServiceAccountCredentials load(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return (ServiceAccountCredentials) ServiceAccountCredentials.fromStream(in)
                    .createScoped(List.of("https://www.googleapis.com/auth/firebase.messaging"));
        }
    }

    boolean enabled() {
        return credentials != null;
    }

    /** Renvoie false si l'appareil n'existe plus : son jeton doit être oublié. */
    boolean send(String deviceToken, Message message) {
        try {
            credentials.refreshIfExpired();
            http.post()
                    .uri("/v1/projects/{project}/messages:send", credentials.getProjectId())
                    .headers(h -> h.setBearerAuth(credentials.getAccessToken().getTokenValue()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("message", Map.of("token", deviceToken,
                            "notification", Map.of("title", message.subject(), "body", message.body()))))
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.NotFound e) {
            return false;
        } catch (IOException e) {
            throw new IllegalStateException("Authentification Firebase impossible", e);
        }
    }
}
