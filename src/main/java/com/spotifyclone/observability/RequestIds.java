package com.spotifyclone.observability;

import org.slf4j.MDC;

/** The current request's correlation id (set by RequestIdFilter), or null outside a request. */
public final class RequestIds {

    private RequestIds() {}

    public static String current() {
        return MDC.get(RequestIdFilter.MDC_KEY);
    }
}
