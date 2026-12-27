package com.leavora.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("leavora.jwt")
public record JwtProperties(String secret, Duration lifetime, Duration refreshLifetime) {
}
