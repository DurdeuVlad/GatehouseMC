package com.gatehousemc.integration.common;

import org.junit.jupiter.api.Test;

import java.net.UnknownHostException;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ErrorTextTest {
    @Test
    void skipsCausesWithoutAMessage() {
        Throwable error = new CompletionException(new IllegalStateException("Missing Access", new RuntimeException()));
        assertEquals("Missing Access", ErrorText.of(error, "token"));
    }

    @Test
    void explainsMissingInternetAndHidesTheToken() {
        assertEquals("cannot find discord.com, check the internet connection of the server",
                ErrorText.of(new RuntimeException(new UnknownHostException("discord.com")), ""));
        assertEquals("bad [redacted]", ErrorText.of(new RuntimeException("bad s3cret"), "s3cret"));
        assertEquals("RuntimeException", ErrorText.of(new RuntimeException(), null));
    }
}
