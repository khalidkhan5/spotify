package com.spotifyclone.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Binds app.storage.* from application.yml (bucket name comes from the S3_BUCKET env var). */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(String bucket, String region, Duration signedUrlTtl) {

    public StorageProperties {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("S3_BUCKET must be set");
        }
        if (region == null || region.isBlank()) {
            region = "ap-south-1";
        }
        if (signedUrlTtl == null) {
            signedUrlTtl = Duration.ofMinutes(15);
        }
    }
}
