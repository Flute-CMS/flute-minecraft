package com.flutemc.link.api;

/**
 * Raised by {@link ApiClient} on non-recoverable transport or protocol errors.
 */
public final class ApiException extends RuntimeException {

    private final int httpCode;

    public ApiException(String message) {
        super(message);
        this.httpCode = -1;
    }

    public ApiException(String message, Throwable cause) {
        super(message, cause);
        this.httpCode = -1;
    }

    public ApiException(String message, int httpCode) {
        super(message);
        this.httpCode = httpCode;
    }

    public int httpCode() {
        return httpCode;
    }
}
