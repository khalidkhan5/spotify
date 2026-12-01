package com.spotifyclone.config;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binds the app.jwt.* block of application.yml.
 * The secret comes from the JWT_SECRET environment variable, never from Git.
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, Duration ttl, String issuer) {

    public JwtProperties {
        // HS256 needs a key of at least 256 bits = 32 bytes. Fail at startup, not at the first login.
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be set and at least 32 characters long");
        }
        if (ttl == null) {
            ttl = Duration.ofHours(1);
        }
        if (issuer == null) {
            issuer = "spotify-clone";
        }
    }
}
