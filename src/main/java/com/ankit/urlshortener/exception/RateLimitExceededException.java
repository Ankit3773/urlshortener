package com.ankit.urlshortener.exception;

/** Thrown when a user exceeds their URL-creation quota for the current window. Maps to HTTP 429. */
public class RateLimitExceededException extends RuntimeException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(int limit, long retryAfterSeconds) {
        super("Rate limit exceeded: max " + limit + " URL creations per window. Retry in "
                + retryAfterSeconds + "s.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
