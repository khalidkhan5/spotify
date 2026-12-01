package com.spotifyclone.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class NoOpCdnInvalidator implements CdnInvalidator {

    private static final Logger log = LoggerFactory.getLogger(NoOpCdnInvalidator.class);

    @Override
    public void invalidate(String pathPrefix) {
        log.debug("No CDN configured; skipping invalidation of {}", pathPrefix);
    }
}
