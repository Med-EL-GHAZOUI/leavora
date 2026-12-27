package com.leavora.organization;

import com.leavora.common.Api;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** Qui peut attribuer quoi : les rôles sensibles sont réservés à l'administrateur d'entreprise. */
@Component
public class UserService {
    private static final Set<String> COMPANY_ROLES = Set.of("COMPANY_ADMIN", "HR", "MANAGER", "EMPLOYEE");
    private static final Set<String> PRIVILEGED = Set.of("COMPANY_ADMIN", "HR");

    private final JdbcClient jdbc;

    UserService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void checkGrant(Jwt actor, Set<String> roles) {
        if (roles.isEmpty() || !COMPANY_ROLES.containsAll(roles)) {
            throw Api.unprocessable("Rôles autorisés : COMPANY_ADMIN, HR, MANAGER, EMPLOYEE");
        }
        if (!isAdmin(actor) && roles.stream().anyMatch(PRIVILEGED::contains)) {
            throw Api.forbidden("Seul l'administrateur peut attribuer ce rôle");
        }
    }

    /** L'utilisateur doit être de l'entreprise ; un RH ne touche ni un RH ni un administrateur. */
    public void checkManage(Jwt actor, UUID company, UUID user) {
        boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE id = ? AND company_id = ?)")
                .params(user, company).query(Boolean.class).single();
        if (!exists) {
            throw Api.notFound();
        }
        if (actor.getSubject().equals(user.toString())) {
            throw Api.forbidden("Vous ne pouvez pas modifier votre propre accès");
        }
        List<String> current = jdbc.sql("SELECT role FROM user_roles WHERE user_id = ?")
                .param(user).query(String.class).list();
        if (!isAdmin(actor) && current.stream().anyMatch(PRIVILEGED::contains)) {
            throw Api.forbidden("Seul l'administrateur peut modifier ce compte");
        }
    }

    private boolean isAdmin(Jwt actor) {
        return actor.getClaimAsStringList("roles").contains("COMPANY_ADMIN");
    }
}
