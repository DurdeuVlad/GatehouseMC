package com.gatehousemc.integration.telegram;

import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.ConfirmationStore;
import com.gatehousemc.application.ExternalCommandRateLimiter;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandService;
import com.gatehousemc.application.admin.SetupService;
import com.gatehousemc.application.admin.AdminCommandParser;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminResultRenderer;
import com.gatehousemc.application.admin.RequestAction;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.*;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.integration.common.ApprovalMessageRenderer;
import com.gatehousemc.integration.common.ErrorText;
import com.gatehousemc.integration.common.RequestButtons;
import com.gatehousemc.integration.common.CallbackActionParser;
import com.gatehousemc.integration.common.CallbackActionParser.ParsedCallback;
import com.gatehousemc.port.ApprovalInterface;
import com.gatehousemc.port.ProviderHealth;
import com.gatehousemc.port.RetryLaterException;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.Optional;
import java.util.UUID;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Telegram Bot API adapter using Java 21 HttpClient and a dedicated long-polling thread. */
public final class TelegramApprovalInterface implements ApprovalInterface {
    private final ModConfig.Telegram config;
    private final DecisionService decisions;
    private final RequestButtons buttons;
    private final ModConfig.Buttons look;
    private final AdminCommandService adminCommands;
    private final ExternalCommandRateLimiter commandRateLimiter;
    private volatile ProviderHealth health = ProviderHealth.STOPPED;
    private volatile TelegramTransport api;
    private volatile ExecutorService poller;
    private volatile boolean running;
    private volatile long offset;
    private volatile String botUsername;
    private volatile String lastSuccessfulOperation = "";
    private volatile String lastActionableError = "";

    public TelegramApprovalInterface(ModConfig.Telegram config, DecisionService decisions) {
        this.look = ModConfig.Buttons.DEFAULT;
        this.config = config;
        this.decisions = decisions;
        this.buttons = new RequestButtons(decisions, null, new ConfirmationStore(Instant::now));
        this.adminCommands = null;
        this.commandRateLimiter = new ExternalCommandRateLimiter(Instant::now);
    }

    /** Package-private constructor for fake-transport testing. */
    TelegramApprovalInterface(ModConfig.Telegram config, DecisionService decisions, TelegramTransport transport) {
        this(config, decisions, transport, new ConfirmationStore(Instant::now));
    }

    TelegramApprovalInterface(ModConfig.Telegram config, DecisionService decisions,
                              TelegramTransport transport, ConfirmationStore confirmations) {
        this(config, decisions, transport, confirmations, null, ModConfig.Buttons.DEFAULT);
    }

    public TelegramApprovalInterface(ModConfig.Telegram config, DecisionService decisions,
                                     TelegramTransport transport, AdminCommandService adminCommands) {
        this(config, decisions, transport, adminCommands, ModConfig.Buttons.DEFAULT);
    }

    public TelegramApprovalInterface(ModConfig.Telegram config, DecisionService decisions, TelegramTransport transport,
                                     AdminCommandService adminCommands, ModConfig.Buttons look) {
        this(config, decisions, transport, new ConfirmationStore(Instant::now, Duration.ofSeconds(look.confirmSeconds())),
                adminCommands, look);
    }

    private TelegramApprovalInterface(ModConfig.Telegram config, DecisionService decisions,
                                      TelegramTransport transport, ConfirmationStore confirmations,
                                      AdminCommandService adminCommands, ModConfig.Buttons look) {
        this.look = look;
        this.config = config;
        this.decisions = decisions;
        this.buttons = new RequestButtons(decisions, adminCommands, confirmations, look.confirm());
        this.adminCommands = adminCommands;
        this.commandRateLimiter = new ExternalCommandRateLimiter(Instant::now);
        this.api = transport;
        this.health = ProviderHealth.HEALTHY;
    }

    @Override
    public String id() { return "telegram"; }

    @Override
    public ProviderHealth health() { return health; }

    @Override
    public String configuredDestination() { return config.chatId().isBlank() ? "unconfigured" : "Telegram chat " + config.chatId(); }
    @Override
    public String lastSuccessfulOperation() { return lastSuccessfulOperation; }
    @Override
    public String lastActionableError() { return lastActionableError; }

    @Override
    public CompletionStage<Void> testDelivery() {
        TelegramTransport current = api;
        if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("Telegram is unavailable"));
        String payload = "{" + destination()
                + ",\"text\":\"GatehouseMC provider test: delivery is working.\"}";
        return current.post("sendMessage", payload)
                .thenRun(() -> { lastSuccessfulOperation = "provider test"; lastActionableError = ""; })
                .whenComplete((ignored, error) -> {
                    if (error != null && health != ProviderHealth.STOPPED) {
                        lastActionableError = safeError(error);
                        health = ProviderHealth.DEGRADED;
                    }
                });
    }

    @Override
    public void start() {
        if (!config.enabled()) {
            health = ProviderHealth.DISABLED;
            lastActionableError = "provider is intentionally disabled";
            return;
        }
        if (config.token() == null || config.token().isBlank()) {
            health = ProviderHealth.SETUP_REQUIRED;
            lastActionableError = "the bot token is missing";
            return;
        }
        // Without a chat or a manager the bot still listens, so that a setup code can be sent to it.
        if (needsPairing()) lastActionableError = "no chat has been chosen yet";
        if (api == null) api = new TelegramApiClient(config.token());
        TelegramTransport currentApi = api;
        currentApi.post("setMyCommands", "{\"commands\":[{\"command\":\"gatehouse\",\"description\":\"Gatehouse administration and whitelist requests\"}]}")
                .thenRun(() -> { if (health != ProviderHealth.STOPPED) lastSuccessfulOperation = "setMyCommands"; })
                .exceptionally(error -> {
                    if (health != ProviderHealth.STOPPED) {
                        health = ProviderHealth.DEGRADED;
                        lastActionableError = safeError(error);
                    }
                    return null;
                });
        currentApi.post("getMe", "{}").thenAccept(body -> {
            JsonObject bot = body.getAsJsonObject("result");
            if (bot.has("username")) botUsername = bot.get("username").getAsString();
        }).exceptionally(error -> null);
        running = true;
        health = needsPairing() ? ProviderHealth.SETUP_REQUIRED : ProviderHealth.STARTING;
        poller = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "gatehousemc-telegram");
            thread.setDaemon(true);
            return thread;
        });
        poller.submit(this::pollLoop);
    }

    @Override
    public void stop() {
        running = false;
        health = ProviderHealth.STOPPED;
        TelegramTransport currentApi = api;
        api = null;
        ExecutorService current = poller;
        poller = null;
        try {
            if (currentApi != null) currentApi.close();
        } finally {
            if (current != null) {
                current.shutdownNow();
                try {
                    if (!current.awaitTermination(1, TimeUnit.SECONDS)) {
                        lastActionableError = "Telegram poller did not stop within one second";
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    @Override
    public CompletionStage<PublicationRef> publish(RequestView request) {
        TelegramTransport current = api;
        if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("Telegram is stopped"));
        String payload = "{" + destination() + ",\"text\":\"" + json(render(request)) + "\",\"reply_markup\":" + keyboard(request.id(), request.status()) + "}";
        return current.post("sendMessage", payload).thenApply(body -> {
            JsonObject message = body.getAsJsonObject("result");
            lastSuccessfulOperation = "publish";
            lastActionableError = "";
            return new PublicationRef(id(), config.chatId(), message.get("message_id").getAsString());
        }).whenComplete((ignored, error) -> {
            if (error != null && health != ProviderHealth.STOPPED) {
                health = ProviderHealth.DEGRADED;
                lastActionableError = safeError(error);
            }
        });
    }

    @Override
    public CompletionStage<Void> update(PublicationRef publication, RequestView request) {
        TelegramTransport current = api;
        if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("Telegram is stopped"));
        String payload = "{\"chat_id\":\"" + json(publication.containerId()) + "\",\"message_id\":\"" + json(publication.messageId()) + "\",\"text\":\"" + json(render(request)) + "\",\"reply_markup\":" + keyboard(request.id(), request.status()) + "}";
        return current.post("editMessageText", payload).exceptionallyCompose(error ->
                nothingToEdit(publication, String.valueOf(error.getMessage()))
                        ? CompletableFuture.completedFuture(new JsonObject()) : CompletableFuture.failedFuture(error))
                .thenApply(ignored -> {
            lastSuccessfulOperation = "update";
            lastActionableError = "";
            return null;
        }).thenApply(ignored -> (Void) null)
                .whenComplete((ignored, error) -> {
                    if (error != null && health != ProviderHealth.STOPPED) {
                        health = ProviderHealth.DEGRADED;
                        lastActionableError = safeError(error);
                    }
                });
    }

    /** The chat, and the topic in it, as the start of a Telegram request. */
    private String destination() {
        return "\"chat_id\":\"" + json(config.chatId()) + "\""
                + (config.topicId() > 0 ? ",\"message_thread_id\":" + config.topicId() : "")
                + (config.silent() ? ",\"disable_notification\":true" : "");
    }

    /** The message is already right, was deleted, or belongs to a chat that is no longer used. */
    private boolean nothingToEdit(PublicationRef publication, String reason) {
        return reason.contains("message is not modified") || reason.contains("message to edit not found")
                || !publication.containerId().equals(config.chatId());
    }

    private boolean needsPairing() {
        return config.chatId().isBlank() || (config.principals().isEmpty() && config.allowedUserIds().isEmpty());
    }

    @Override
    public Optional<String> botLink() {
        String username = botUsername;
        return username == null || health == ProviderHealth.STOPPED
                ? Optional.empty() : Optional.of("https://t.me/" + username);
    }

    /**
     * Setup codes arrive as "/start CODE" from the t.me link, or as "/gatehouse setup bind CODE".
     * Open to everyone: only someone who can run setup in the game has a valid code.
     */
    static Optional<String> parseSetupCode(String text) {
        String[] words = text.trim().split("\\s+");
        if (words.length == 2 && (words[0].equals("/start") || words[0].startsWith("/start@"))) return Optional.of(words[1]);
        if (words.length < 4 || !(words[0].equals("/gatehouse") || words[0].startsWith("/gatehouse@"))) return Optional.empty();
        if (!words[1].equalsIgnoreCase("setup") || !words[2].equalsIgnoreCase("bind")) return Optional.empty();
        return Optional.of(words[words.length - 1]);
    }

    private void pair(String chatId, String userId, String code) {
        if (adminCommands == null || !commandRateLimiter.allow("telegram", userId, true).allowed()) return;
        AdminCommandResult result = adminCommands.pair(
                new SetupService.Pairing("telegram", code, userId, "", chatId, chatId.equals(userId)));
        // The reload closes this connection, so the answer has to be delivered first.
        sendText(chatId, result.message()).whenComplete((sent, error) -> {
            if (result.succeeded()) adminCommands.reloadAfterPairing();
        });
    }

    private void pollLoop() {
        long retrySeconds = 2;
        // The first question, and the first after a failure, does not wait for news.
        // So the bot is known to work at once and not after 20 seconds.
        int waitSeconds = 0;
        while (running) {
            try {
                String payload = "{\"timeout\":" + waitSeconds + ",\"offset\":" + offset + ",\"allowed_updates\":[\"callback_query\",\"message\"]}";
                JsonArray updates = api.post("getUpdates", payload).join().getAsJsonArray("result");
                if (!running) return;
                retrySeconds = 2;
                waitSeconds = 20;
                health = needsPairing() ? ProviderHealth.SETUP_REQUIRED : ProviderHealth.HEALTHY;
                updates.forEach(update -> {
                    JsonObject value = update.getAsJsonObject();
                    offset = Math.max(offset, value.get("update_id").getAsLong() + 1);
                    if (value.has("callback_query")) handleCallback(value.getAsJsonObject("callback_query"));
                    if (value.has("message")) handleMessage(value.getAsJsonObject("message"));
                });
            } catch (Exception error) {
                if (!running) return;
                health = ProviderHealth.DEGRADED;
                lastActionableError = safeError(error);
                waitSeconds = 0;
                long wait = Math.max(retrySeconds, RetryLaterException.waitIn(error).toSeconds());
                try { TimeUnit.SECONDS.sleep(wait); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
                retrySeconds = Math.min(60, retrySeconds * 2);
            }
        }
    }

    private void handleCallback(JsonObject callback) {
        String callbackId = callback.get("id").getAsString();
        JsonObject from = callback.getAsJsonObject("from");
        JsonObject message = callback.getAsJsonObject("message");
        String chatId = message.getAsJsonObject("chat").get("id").getAsString();
        String messageId = message.get("message_id").getAsString();
        String userId = from.get("id").getAsString();
        ParsedCallback parsed = CallbackActionParser.parse(callback.get("data").getAsString());
        if (parsed == null || !config.chatId().equals(chatId) || !authorizedUser(userId)) {
            api.post("answerCallbackQuery", "{\"callback_query_id\":\"" + json(callbackId) + "\",\"text\":\"" + json(Messages.get("provider.not_authorized_telegram")) + "\",\"show_alert\":true}");
            return;
        }
        ExternalCommandRateLimiter.Decision callbackRate = commandRateLimiter.allow("telegram", userId, true);
        if (!callbackRate.allowed()) {
            api.post("answerCallbackQuery", "{\"callback_query_id\":\"" + json(callbackId)
                    + "\",\"text\":\"" + json(rateLimited(callbackRate)) + "\",\"show_alert\":true}");
            return;
        }
        AdminPrincipal principal = new AdminPrincipal("telegram", userId,
                from.has("username") ? from.get("username").getAsString() : userId);
        buttons.press(parsed, principal).whenComplete((result, error) -> {
            if (error != null) {
                answer(callbackId, Messages.get("provider.decision_failed"));
                return;
            }
            result.card().ifPresent(request -> edit(chatId, messageId, render(request), keyboard(request.id(), request.status())));
            result.prompt().ifPresent(prompt -> edit(chatId, messageId, prompt.text(), confirmKeyboard(prompt)));
            answer(callbackId, result.note());
        });
    }

    private void edit(String chatId, String messageId, String text, String keyboard) {
        api.post("editMessageText", "{\"chat_id\":\"" + json(chatId) + "\",\"message_id\":\"" + json(messageId)
                + "\",\"text\":\"" + json(text) + "\",\"reply_markup\":" + keyboard + "}");
    }

    /** Ends the waiting animation on the button. Telegram accepts at most 200 characters here. */
    private void answer(String callbackId, String note) {
        String text = note.length() <= 200 ? note : note.substring(0, 199) + "\u2026";
        api.post("answerCallbackQuery", "{\"callback_query_id\":\"" + json(callbackId) + "\""
                + (text.isEmpty() ? "" : ",\"text\":\"" + json(text) + "\",\"show_alert\":true") + "}");
    }

    private void handleMessage(JsonObject message) {
        if (!message.has("text") || !message.has("chat") || !message.has("from")) return;
        String chatId = message.getAsJsonObject("chat").get("id").getAsString();
        JsonObject from = message.getAsJsonObject("from");
        String userId = from.get("id").getAsString();
        Optional<String> setupCode = parseSetupCode(message.get("text").getAsString());
        if (setupCode.isPresent()) {
            pair(chatId, userId, setupCode.get());
            return;
        }
        if (!config.chatId().equals(chatId)) return;
        if (!authorizedUser(userId)) return;
        Optional<String> commandText = parseGatehouseMessage(message.get("text").getAsString());
        if (commandText.isEmpty() || adminCommands == null) return;
        AdminCommandResult parsed = AdminCommandParser.parse(commandText.get());
        if (!parsed.succeeded() || parsed.value().isEmpty() || !(parsed.value().get() instanceof AdminCommand command)) {
            sendText(chatId, parsed.message());
            return;
        }
        ExternalCommandRateLimiter.Decision commandRate = commandRateLimiter.allow("telegram", userId, isMutating(command));
        if (!commandRate.allowed()) {
            sendText(chatId, rateLimited(commandRate));
            return;
        }
        if (command.kind() == AdminCommand.Kind.SETUP_PROVIDER && !chatId.equals(userId)) {
            // The answer holds a code that makes its user a manager, so a group must not see it.
            sendText(chatId, Messages.get("setup.not_in_group"));
            return;
        }
        AdminPrincipal principal = new AdminPrincipal("telegram", userId,
                from.has("username") ? from.get("username").getAsString() : userId);
        adminCommands.execute(command, principal)
                .thenAccept(result -> sendText(chatId, AdminResultRenderer.render(result)));
    }

    private static String rateLimited(ExternalCommandRateLimiter.Decision rate) {
        return Messages.get("provider.rate_limited", Math.max(1, rate.retryAfter().toSeconds()));
    }

    private static boolean isMutating(AdminCommand command) {
        return switch (command.kind()) {
            case APPROVE, DENY, BLOCK, REOPEN, UNDO, UNBLOCK, RELOAD, PROVIDER_TEST,
                    SETUP_PROVIDER, SETUP_BIND, SETUP_CANCEL, ADMIN_ADD, ADMIN_REMOVE -> true;
            default -> false;
        };
    }

    private boolean authorizedUser(String userId) {
        return config.principals().isEmpty()
                ? config.allowedUserIds().contains(userId)
                : config.principals().stream().anyMatch(principal -> principal.kind().equals("USER")
                && principal.id().equals(userId));
    }

    static Optional<String> parseGatehouseMessage(String text) {
        if (text == null) return Optional.empty();
        String value = text.trim();
        if (value.equals("/gatehouse")) return Optional.of("");
        if (value.startsWith("/gatehouse@")) {
            int space = value.indexOf(' ');
            return Optional.of(space < 0 ? "" : value.substring(space + 1).trim());
        }
        if (value.startsWith("/gatehouse ")) return Optional.of(value.substring("/gatehouse ".length()).trim());
        return Optional.empty();
    }

    private CompletableFuture<JsonObject> sendText(String chatId, String text) {
        return api.post("sendMessage", "{\"chat_id\":\"" + json(chatId) + "\",\"text\":\"" + json(text) + "\"}");
    }

    private static String confirmKeyboard(RequestButtons.Prompt prompt) {
        return "{\"inline_keyboard\":[[" +
                "{\"text\":\"✅ " + json(Messages.get("button.confirm")) + "\",\"callback_data\":\"" + json(CallbackActionParser.formatConfirmToken(prompt.token(), prompt.requestId())) + "\"}," +
                "{\"text\":\"❌ " + json(Messages.get("button.cancel")) + "\",\"callback_data\":\"" + json(CallbackActionParser.formatCancelToken(prompt.token(), prompt.requestId())) + "\"}]]}";
    }


    private static String render(RequestView request) {
        return ApprovalMessageRenderer.render(request);
    }

    /** The actions that make sense in this state; none while a decision is being applied. */
    private String keyboard(UUID requestId, RequestStatus status) {
        String rows = switch (status) {
            case PENDING -> "[" + Stream.of(
                            look.shows(RequestAction.APPROVE) ? button("✅", "button.approve", DecisionAction.APPROVE, requestId) : "",
                            look.shows(RequestAction.DENY) ? button("❌", "button.deny", DecisionAction.DENY, requestId) : "",
                            look.shows(RequestAction.BLOCK) ? button("🚫", "button.block", DecisionAction.BLOCK, requestId) : "")
                    .filter(button -> !button.isEmpty()).collect(Collectors.joining(",")) + "]";
            case APPROVED -> "[" + button("↩", "button.undo", DecisionAction.UNDO, requestId) + "]";
            case DENIED, BLOCKED -> "[" + button("↩", "button.reopen", DecisionAction.UNDO, requestId) + "]";
            case RESOLVING -> "";
        };
        return "{\"inline_keyboard\":[" + rows + "]}";
    }

    private static String button(String icon, String label, DecisionAction action, UUID requestId) {
        return "{\"text\":\"" + icon + " " + json(Messages.get(label)) + "\",\"callback_data\":\""
                + json(CallbackActionParser.formatPrimary(action, requestId)) + "\"}";
    }

    private static String json(String value) {
        String quoted = new JsonPrimitive(value).toString();
        return quoted.substring(1, quoted.length() - 1);
    }

    private String safeError(Throwable error) {
        return ErrorText.of(error, config.token());
    }
}
