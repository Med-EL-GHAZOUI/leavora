package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AccountSecurityTest extends IntegrationTest {

    private Reply refresh(String token) throws Exception {
        return create(null, "/api/v1/auth/refresh", "{'refreshToken':'%s'}", token);
    }

    @Test
    void refreshTokensAreSingleUseAndReuseClosesTheSession() throws Exception {
        String first = login("yasmine@demo.test", PASSWORD).text("refreshToken");
        Reply rotated = refresh(first);
        assertThat(rotated.status()).isEqualTo(200);
        String second = rotated.text("refreshToken");

        assertThat(refresh(first).status()).isEqualTo(401);
        assertThat(refresh(second).status()).isEqualTo(401);
    }

    @Test
    void logoutAndExpiryEndTheSession() throws Exception {
        String token = login("yasmine@demo.test", PASSWORD).text("refreshToken");
        assertThat(create(null, "/api/v1/auth/logout", "{'refreshToken':'%s'}", token).status()).isEqualTo(204);
        assertThat(refresh(token).status()).isEqualTo(401);

        String old = login("yasmine@demo.test", PASSWORD).text("refreshToken");
        clock.now = START.plus(Duration.ofDays(31));
        assertThat(refresh(old).status()).isEqualTo(401);
    }

    @Test
    void fiveFailuresBlockTheAccountForAQuarterOfAnHour() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(login("yasmine@demo.test", "mauvais").status()).isEqualTo(401);
        }
        assertThat(login("yasmine@demo.test", PASSWORD).status()).isEqualTo(429);
        assertThat(login("karim@demo.test", PASSWORD).status()).isEqualTo(200);
        clock.now = START.plus(Duration.ofMinutes(16));
        assertThat(login("yasmine@demo.test", PASSWORD).status()).isEqualTo(200);
    }

    @Test
    void forgottenPasswordUsesASingleUseLink() throws Exception {
        String session = login("yasmine@demo.test", PASSWORD).text("refreshToken");
        assertThat(create(null, "/api/v1/auth/password/forgot", "{'email':'inconnu@demo.test'}").status()).isEqualTo(202);
        verify(mailer, never()).send(anyString(), any(), any());

        assertThat(create(null, "/api/v1/auth/password/forgot", "{'email':'yasmine@demo.test'}").status()).isEqualTo(202);
        String link = mailedToken("yasmine@demo.test");
        String reset = "{'token':'%s','password':'%s'}";
        assertThat(create(null, "/api/v1/auth/password/reset", reset, link, "court").status()).isEqualTo(422);
        assertThat(create(null, "/api/v1/auth/password/reset", reset, link, "nouveau-mot-de-passe").status()).isEqualTo(204);
        assertThat(create(null, "/api/v1/auth/password/reset", reset, link, "encore-un-autre-mdp").status()).isEqualTo(422);

        assertThat(login("yasmine@demo.test", PASSWORD).status()).isEqualTo(401);
        assertThat(login("yasmine@demo.test", "nouveau-mot-de-passe").status()).isEqualTo(200);
        assertThat(refresh(session).status()).isEqualTo(401);
    }

    @Test
    void anExpiredLinkIsRefused() throws Exception {
        create(null, "/api/v1/auth/password/forgot", "{'email':'yasmine@demo.test'}");
        String link = mailedToken("yasmine@demo.test");
        clock.now = START.plus(Duration.ofMinutes(31));
        assertThat(create(null, "/api/v1/auth/password/reset", "{'token':'%s','password':'%s'}", link, PASSWORD)
                .status()).isEqualTo(422);
    }
}
