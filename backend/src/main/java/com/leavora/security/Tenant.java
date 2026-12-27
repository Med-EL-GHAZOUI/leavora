package com.leavora.security;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

/** L'entreprise vient toujours du jeton signé, jamais d'un paramètre de la requête. */
public final class Tenant {
    private Tenant() {
    }

    public static UUID companyId(Jwt jwt) {
        String id = jwt.getClaimAsString("companyId");
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Compte sans entreprise");
        }
        return UUID.fromString(id);
    }

    public static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
