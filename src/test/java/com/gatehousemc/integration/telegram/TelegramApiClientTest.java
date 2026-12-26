package com.gatehousemc.integration.telegram;

import com.gatehousemc.port.RetryLaterException;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegramApiClientTest {

    @Test
    void closeCancelsInFlightRequests() {
        BlockingHttpClient httpClient = new BlockingHttpClient();
        TelegramApiClient client = new TelegramApiClient("token", httpClient);

        CompletableFuture<JsonObject> response = client.post("getUpdates", "{}");
        client.close();

        assertTrue(httpClient.pending.isCancelled());
        CompletionException error = assertThrows(CompletionException.class, response::join);
        assertTrue(error.getCause() instanceof CancellationException);
        CompletionException closed = assertThrows(CompletionException.class,
                () -> client.post("getUpdates", "{}").join());
        assertTrue(closed.getCause() instanceof IllegalStateException);
    }

    @Test
    void everyRequestHasATimeLimitLongerThanTheWaitForNews() {
        BlockingHttpClient httpClient = new BlockingHttpClient();
        new TelegramApiClient("token", httpClient).post("getUpdates", "{}");

        assertTrue(httpClient.last.timeout().orElseThrow().toSeconds() > 20);
    }

    @Test
    void rateLimitSaysHowLongToWait() {
        BlockingHttpClient httpClient = new BlockingHttpClient();
        TelegramApiClient client = new TelegramApiClient("token", httpClient);
        CompletableFuture<JsonObject> response = client.post("sendMessage", "{}");
        httpClient.pending.complete(new Answer(429, "{\"ok\":false,\"error_code\":429,"
                + "\"description\":\"Too Many Requests: retry after 35\",\"parameters\":{\"retry_after\":35}}"));

        CompletionException error = assertThrows(CompletionException.class, response::join);
        assertEquals(Duration.ofSeconds(35), RetryLaterException.waitIn(error));
        assertEquals("Telegram HTTP 429: Too Many Requests: retry after 35", error.getCause().getMessage());

        // The next message is held back here, but the answer to a button is not a message.
        httpClient.last = null;
        CompletionException held = assertThrows(CompletionException.class, () -> client.post("editMessageText", "{}").join());
        assertTrue(RetryLaterException.waitIn(held).toSeconds() > 30);
        assertNull(httpClient.last);
        client.post("answerCallbackQuery", "{}");
        assertNotNull(httpClient.last);
    }

    @Test
    void otherErrorsAskForNoWait() {
        BlockingHttpClient httpClient = new BlockingHttpClient();
        CompletableFuture<JsonObject> response = new TelegramApiClient("token", httpClient).post("sendMessage", "{}");
        httpClient.pending.complete(new Answer(502, "<html>Bad Gateway</html>"));

        CompletionException error = assertThrows(CompletionException.class, response::join);
        assertEquals(Duration.ZERO, RetryLaterException.waitIn(error));
    }

    private record Answer(int statusCode, String body) implements HttpResponse<String> {
        @Override
        public HttpRequest request() { return null; }

        @Override
        public Optional<HttpResponse<String>> previousResponse() { return Optional.empty(); }

        @Override
        public HttpHeaders headers() { return HttpHeaders.of(Map.of(), (name, value) -> true); }

        @Override
        public Optional<SSLSession> sslSession() { return Optional.empty(); }

        @Override
        public URI uri() { return null; }

        @Override
        public HttpClient.Version version() { return HttpClient.Version.HTTP_1_1; }
    }

    private static final class BlockingHttpClient extends HttpClient {
        private final CompletableFuture<HttpResponse<String>> pending = new CompletableFuture<>();
        private HttpRequest last;

        @Override
        public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }

        @Override
        public Optional<Duration> connectTimeout() { return Optional.empty(); }

        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }

        @Override
        public Optional<ProxySelector> proxy() { return Optional.empty(); }

        @Override
        public SSLContext sslContext() { return null; }

        @Override
        public SSLParameters sslParameters() { return new SSLParameters(); }

        @Override
        public Optional<Authenticator> authenticator() { return Optional.empty(); }

        @Override
        public Version version() { return Version.HTTP_1_1; }

        @Override
        public Optional<Executor> executor() { return Optional.empty(); }

        @Override
        public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler) {
            throw new UnsupportedOperationException();
        }

        @SuppressWarnings("unchecked")
        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler) {
            last = request;
            return (CompletableFuture<HttpResponse<T>>) (CompletableFuture<?>) pending;
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler,
                HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public WebSocket.Builder newWebSocketBuilder() {
            throw new UnsupportedOperationException();
        }
    }
}
