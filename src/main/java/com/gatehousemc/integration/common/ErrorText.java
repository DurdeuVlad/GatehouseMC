package com.gatehousemc.integration.common;

import java.net.ConnectException;
import java.net.UnknownHostException;

/** Turns a provider failure into one line an operator can act on. */
public final class ErrorText {
    private ErrorText() {}

    /** The deepest cause that says something; libraries often wrap or append exceptions without a message. */
    public static String of(Throwable error, String secret) {
        String text = error.getClass().getSimpleName();
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnknownHostException) {
                text = "cannot find " + cause.getMessage() + ", check the internet connection of the server";
                break;
            }
            if (cause instanceof ConnectException && cause.getMessage() == null) {
                text = "no connection to the internet";
                break;
            }
            if (cause.getMessage() != null && !cause.getMessage().isBlank()) text = cause.getMessage();
        }
        return secret == null || secret.isBlank() ? text : text.replace(secret, "[redacted]");
    }
}
