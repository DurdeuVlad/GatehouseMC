package com.gatehousemc.integration.telegram;

import com.gatehousemc.port.RetryLaterException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class TelegramApiClient implements TelegramTransport {
    /**
     * How long Telegram may take to answer. getUpdates waits 20 seconds for news by itself. Without a limit,
     * a connection that dies without a word, as after a router restart, would leave the bot waiting forever.
     */
    private static final Duration ANSWER_TIME = Duration.ofSeconds(30);

    private final String baseUrl;
    private final HttpClient client;
    private final Set<CompletableFuture<?>> requests = ConcurrentHashMap.newKeySet();
    private final Object requestLock = new Object();
    private boolean closed;
    /** Until then Telegram takes no messages, in {@link System#nanoTime()}. */
    private volatile long limitedUntil = System.nanoTime();

    TelegramApiClient(String token) {
        this(token, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    TelegramApiClient(String token, HttpClient client) {
        this.baseUrl = "https://api.telegram.org/bot" + token + "/";
        this.client = client;
    }

    public CompletableFuture<JsonObject> post(String method, String payload) {
        boolean message = method.equals("sendMessage") || method.equals("editMessageText");
        long limited = limitedUntil - System.nanoTime();
        if (message && limited > 0) {
            Duration wait = Duration.ofSeconds(TimeUnit.NANOSECONDS.toSeconds(limited) + 1);
            return CompletableFuture.failedFuture(new RetryLaterException(
                    "Telegram asked to wait " + wait.toSeconds() + " more seconds", wait));
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + method))
                .timeout(ANSWER_TIME)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();
        CompletableFuture<HttpResponse<String>> rawResponse;
        synchronized (requestLock) {
            if (closed) return CompletableFuture.failedFuture(new IllegalStateException("Telegram transport is closed"));
            rawResponse = client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            requests.add(rawResponse);
        }
        rawResponse.whenComplete((ignored, error) -> requests.remove(rawResponse));
        return rawResponse
                .thenApply(response -> {
                    if (response.statusCode() / 100 != 2) {
                        String reason = "Telegram HTTP " + response.statusCode() + reason(response.body());
                        if (response.statusCode() != 429) throw new IllegalStateException(reason);
                        Duration wait = retryAfter(response.body());
                        if (message) limitedUntil = System.nanoTime() + wait.toNanos();
                        throw new RetryLaterException(reason, wait);
                    }
                    JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
                    if (!body.get("ok").getAsBoolean()) throw new IllegalStateException("Telegram API rejected request");
                    return body;
                });
    }

    /** Telegram explains itself, for example "Bad Request: chat not found". */
    private static String reason(String body) {
        try {
            return ": " + JsonParser.parseString(body).getAsJsonObject().get("description").getAsString();
        } catch (RuntimeException notTelegram) {
            return "";
        }
    }

    private static Duration retryAfter(String body) {
        try {
            return Duration.ofSeconds(JsonParser.parseString(body).getAsJsonObject()
                    .getAsJsonObject("parameters").get("retry_after").getAsLong());
        } catch (RuntimeException notTold) {
            return Duration.ZERO;
        }
    }

    @Override
    public void close() {
        synchronized (requestLock) {
            closed = true;
            requests.forEach(request -> request.cancel(true));
            requests.clear();
        }
    }
}
