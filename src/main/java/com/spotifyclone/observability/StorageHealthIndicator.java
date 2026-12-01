package com.spotifyclone.observability;

import com.spotifyclone.config.StorageProperties;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;

/**
 * Adds "storage" to /actuator/health next to "db". Asks S3 "does this bucket exist and may I
 * use it?" (HeadBucket, a tiny request). Fails if the bucket name is wrong, the IAM role lacks
 * permission, or S3 is unreachable. All three are worth knowing before users notice.
 * The bean name "storageHealthIndicator" becomes the key "storage" in the health JSON.
 */
@Component
public class StorageHealthIndicator extends AbstractHealthIndicator {

    private final S3Client s3;
    private final String bucket;

    public StorageHealthIndicator(S3Client s3, StorageProperties props) {
        super("S3 health check failed");
        this.s3 = s3;
        this.bucket = props.bucket();
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build());   // throws if not OK → DOWN
        builder.up().withDetail("bucket", bucket);
    }
}
