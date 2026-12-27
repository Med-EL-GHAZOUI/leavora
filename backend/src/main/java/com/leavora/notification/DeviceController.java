package com.leavora.notification;

import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Jetons Firebase des téléphones : à enregistrer après la connexion, à retirer à la déconnexion. */
@RestController
@RequestMapping("/api/v1/devices")
class DeviceController {
    private final JdbcClient jdbc;

    DeviceController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Device(@NotBlank @Size(max = 4096) String token) {
    }

    /** Un téléphone n'appartient qu'au dernier compte connecté. */
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Device device) {
        jdbc.sql("""
                        INSERT INTO device_tokens (token, company_id, user_id) VALUES (?, ?, ?)
                        ON CONFLICT (token) DO UPDATE SET company_id = excluded.company_id, user_id = excluded.user_id""")
                .params(device.token(), Tenant.companyId(jwt), Tenant.userId(jwt))
                .update();
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unregister(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Device device) {
        jdbc.sql("DELETE FROM device_tokens WHERE token = ? AND user_id = ?")
                .params(device.token(), Tenant.userId(jwt))
                .update();
    }
}
