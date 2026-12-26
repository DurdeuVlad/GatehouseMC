package com.gatehousemc.port;

import java.time.Duration;

/** A chat service refused a request because of its rate limit and said how long to wait. */
public final class RetryLaterException extends RuntimeException {
    private final Duration wait;

    public RetryLaterException(String message, Duration wait) {
        super(message);
        this.wait = wait;
    }

    public Duration waitTime() {
        return wait;
    }

    /** The wait asked for anywhere in this failure, or zero. */
    public static Duration waitIn(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof RetryLaterException limited) return limited.wait;
        }
        return Duration.ZERO;
    }
}
