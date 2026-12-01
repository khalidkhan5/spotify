package com.spotifyclone.observability;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import software.amazon.awssdk.core.exception.SdkException;

/**
 * One place that turns every error into the same JSON shape (ProblemDetail):
 *
 *   { "type": "about:blank", "title": "Not Found", "status": 404,
 *     "detail": "Song 99 not found", "instance": "/api/v1/songs/99",
 *     "requestId": "6f1c…" }
 *
 * - Spring's own errors (bad JSON, validation, 413, ResponseStatusException …) are handled by
 *   the parent class; we only add requestId to them.
 * - Expected errors (4xx) are logged briefly. Unexpected ones (5xx) are logged WITH the stack
 *   trace, but the client only sees a generic message plus the requestId to quote.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** @PreAuthorize failures, e.g. a USER calling upload. Must stay 403, not become a 500. */
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail accessDenied(AccessDeniedException e) {
        return problem(HttpStatus.FORBIDDEN, "You are not allowed to do this");
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail unauthenticated(AuthenticationException e) {
        return problem(HttpStatus.UNAUTHORIZED, "Authentication required");
    }

    /** A DB constraint said no, e.g. two requests created the same album at the same instant. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail conflict(DataIntegrityViolationException e) {
        log.warn("Constraint violation: {}", e.getMostSpecificCause().getMessage());
        return problem(HttpStatus.CONFLICT, "The request conflicts with existing data; please retry");
    }

    /** S3 (or another AWS call) failed: not the client's fault, and not exactly ours either. */
    @ExceptionHandler(SdkException.class)
    public ProblemDetail storageFailure(SdkException e) {
        log.error("AWS call failed", e);
        return problem(HttpStatus.BAD_GATEWAY, "Storage is temporarily unavailable");
    }

    /** Anything else = a bug. Full details go to the log; the client gets the id to quote. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception e) {
        log.error("Unexpected error", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong. Quote requestId " + RequestIds.current());
    }

    /** Hook used by the parent class for every Spring-handled error: add requestId + log 5xx. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail pd) {
            pd.setProperty("requestId", RequestIds.current());
        }
        if (status.is5xxServerError()) {
            log.error("Server error", ex);
        } else {
            log.info("Client error {}: {}", status.value(), ex.getMessage());
        }
        return response;
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setProperty("requestId", RequestIds.current());
        return pd;
    }
}
