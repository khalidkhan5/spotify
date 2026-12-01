package com.spotifyclone.storage;

import com.spotifyclone.config.StorageProperties;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/**
 * Thin wrapper around S3 so the rest of the code talks about "store / move / delete / read a file"
 * and not about S3 request objects.
 * S3 has no real "move" or "rename": a move is COPY to the new key + DELETE the old one.
 */
@Service
public class StorageService {

    /** A signed link and the moment it stops working. */
    public record SignedUrl(String url, Instant expiresAt) {}

    /**
     * An open stream of (part of) a file, plus the HTTP facts we pass on to the client.
     * contentRange is null when the whole file was requested.
     */
    public record StoredStream(InputStream body, long contentLength, String contentType, String contentRange) {}

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;
    private final Duration signedUrlTtl;

    public StorageService(S3Client s3, S3Presigner presigner, StorageProperties props) {
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = props.bucket();
        this.signedUrlTtl = props.signedUrlTtl();
    }

    public void put(String key, Path file, String contentType) {
        s3.putObject(PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(contentType)
                        .build(),
                RequestBody.fromFile(file));
    }

    public void copy(String sourceKey, String targetKey) {
        s3.copyObject(CopyObjectRequest.builder()
                .sourceBucket(bucket).sourceKey(sourceKey)
                .destinationBucket(bucket).destinationKey(targetKey)
                .build());
    }

    public void delete(String key) {
        s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }

    /**
     * A temporary download link for one private file. The URL carries the signature + expiry
     * in its query string, so whoever holds it can GET the file until it expires, with no
     * login and without going through our server.
     */
    public SignedUrl signedGetUrl(String key) {
        var request = GetObjectPresignRequest.builder()
                .signatureDuration(signedUrlTtl)
                .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key).build())
                .build();
        var presigned = presigner.presignGetObject(request);
        return new SignedUrl(presigned.url().toString(), presigned.expiration());
    }

    /**
     * Opens the file for reading. If {@code range} is given (e.g. "bytes=1000000-"), S3 returns
     * only those bytes. That is how seeking works without downloading the whole song.
     * The caller MUST close {@code body}.
     */
    public StoredStream open(String key, String range) {
        GetObjectRequest.Builder request = GetObjectRequest.builder().bucket(bucket).key(key);
        if (range != null) {
            request.range(range);
        }
        ResponseInputStream<GetObjectResponse> stream = s3.getObject(request.build());
        GetObjectResponse meta = stream.response();
        return new StoredStream(stream, meta.contentLength(), meta.contentType(), meta.contentRange());
    }
}
