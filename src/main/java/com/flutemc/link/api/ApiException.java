package com.flutemc.link.api;

/**
 * A failed Game Link call. {@link #code()} is the protocol error code
 * ({@code not_linked}, {@code link_code_invalid}, …) or {@code network_error}
 * when the site could not be reached; branch on it, never on the message.
 */
public final class ApiException extends RuntimeException {

    private final int httpStatus;
    private final String code;
    private final long retryAfterSeconds;

    public ApiException(int httpStatus, String code, String message, long retryAfterSeconds) {
        super(message == null || message.isBlank() ? code : message);
        this.httpStatus = httpStatus;
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public ApiException(String message, Throwable cause) {
        super(message, cause);
        this.httpStatus = -1;
        this.code = "network_error";
        this.retryAfterSeconds = 0;
    }

    public int httpStatus()          { return httpStatus; }
    public String code()             { return code; }
    public long retryAfterSeconds()  { return retryAfterSeconds; }

    /** 429, 5xx and network failures are worth retrying; other 4xx are not. */
    public boolean retryable() {
        return httpStatus < 0 || httpStatus == 429 || httpStatus >= 500;
    }
}
