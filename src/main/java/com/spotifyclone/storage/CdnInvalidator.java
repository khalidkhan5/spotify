package com.spotifyclone.storage;

/**
 * Step 6.5 of the upload flow: tell the CDN to drop cached copies under a path.
 * There is no CDN yet, so the only implementation does nothing (NoOpCdnInvalidator).
 * In Phase 11 a CloudFront implementation replaces it, and no upload code has to change.
 */
public interface CdnInvalidator {

    void invalidate(String pathPrefix);
}
