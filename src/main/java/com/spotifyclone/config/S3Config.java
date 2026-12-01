package com.spotifyclone.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * The S3 client. Note what is NOT here: access keys.
 * The SDK's "default credentials chain" looks in several places in order; on EC2 it finds the
 * IAM role attached to the instance and gets short-lived credentials from it automatically.
 */
@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class S3Config {

    /** Talks to S3 over the network: put, copy, delete, get. */
    @Bean(destroyMethod = "close")
    public S3Client s3Client(StorageProperties props) {
        return S3Client.builder()
                .region(Region.of(props.region()))
                .build();
    }

    /**
     * Creates signed URLs. This happens entirely in memory (a cryptographic calculation with
     * our credentials), with no call to AWS at all, so it's very fast.
     */
    @Bean(destroyMethod = "close")
    public S3Presigner s3Presigner(StorageProperties props) {
        return S3Presigner.builder()
                .region(Region.of(props.region()))
                .build();
    }
}
