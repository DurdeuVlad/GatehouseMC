package com.gatehousemc.integration.discord;

import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.ConfirmationStore;
import com.gatehousemc.application.ExternalCommandRateLimiter;
import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminCommandService;
import com.gatehousemc.application.admin.AdminResultRenderer;
import com.gatehousemc.application.admin.SetupService;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.*;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.integration.common.ApprovalMessageRenderer;
import com.gatehousemc.integration.common.CallbackActionParser;
import com.gatehousemc.integration.common.CallbackActionParser.ParsedCallback;
import com.gatehousemc.integration.common.ErrorText;
import com.gatehousemc.integration.common.RequestButtons;
import com.gatehousemc.port.ApprovalInterface;
import com.gatehousemc.port.ProviderHealth;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.events.session.SessionDisconnectEvent;
import net.dv8tion.jda.api.events.session.SessionRecreateEvent;
import net.dv8tion.jda.api.events.session.SessionResumeEvent;
import net.dv8tion.jda.api.events.session.ShutdownEvent;
import net.dv8tion.jda.api.exceptions.InvalidTokenException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.interactions.Interaction;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandGroupData;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;

import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;

/** Discord projection and interaction adapter. Business transitions remain in DecisionService. */
public final class DiscordApprovalInterface extends ListenerAdapter implements ApprovalInterface {
    private static final Logger LOGGER = LoggerFactory.getLogger(DiscordApprovalInterface.class);

    private static final Duration LONGEST_RETRY = Duration.ofMinutes(5);

    private final ModConfig.Discord config;
    private final DecisionService decisions;
    private final RequestButtons buttons;
    private final AdminCommandService adminCommands;
    private final ExternalCommandRateLimiter commandRateLimiter;
    private volatile ProviderHealth health = ProviderHealth.STOPPED;
    private volatile DiscordTransport transport;
    private Supplier<DiscordTransport> connector = this::connectJda;
    private Duration firstRetry = Duration.ofSeconds(15);
    private Thread retryThread;
    private volatile String botLink;
    private volatile String lastSuccessfulOperation = "";
    private volatile String lastActionableError = "";

    public DiscordApprovalInterface(ModConfig.Discord config, DecisionService decisions) {
        this.config = config;
        this.decisions = decisions;
        this.buttons = new RequestButtons(decisions, null, new ConfirmationStore(Instant::now));
        this.adminCommands = null;
        this.commandRateLimiter = new ExternalCommandRateLimiter(Instant::now);
    }

    /** Production constructor, called reflectively because this class lives in the private library loader. */
    public DiscordApprovalInterface(ModConfig.Discord config, DecisionService decisions, AdminCommandService adminCommands) {
        this(config, decisions, null, new ConfirmationStore(Instant::now), adminCommands);
    }

    /** Package-private constructor for fake-transport testing. */
    DiscordApprovalInterface(ModConfig.Discord config, DecisionService decisions, DiscordTransport transport) {
        this(config, decisions, transport, new ConfirmationStore(Instant::now));
    }

    DiscordApprovalInterface(ModConfig.Discord config, DecisionService decisions,
                             DiscordTransport transport, ConfirmationStore confirmations) {
        this(config, decisions, transport, confirmations, null);
    }

    public DiscordApprovalInterface(ModConfig.Discord config, DecisionService decisions,
                                    DiscordTransport transport, AdminCommandService adminCommands) {
        this(config, decisions, transport, new ConfirmationStore(Instant::now), adminCommands);
    }

    private DiscordApprovalInterface(ModConfig.Discord config, DecisionService decisions,
                                     DiscordTransport transport, ConfirmationStore confirmations,
                                     AdminCommandService adminCommands) {
        this.config = config;
        this.decisions = decisions;
        this.buttons = new RequestButtons(decisions, adminCommands, confirmations);
        this.adminCommands = adminCommands;
        this.commandRateLimiter = new ExternalCommandRateLimiter(Instant::now);
        this.transport = transport;
        this.health = ProviderHealth.HEALTHY;
    }

    @Override
    public String id() { return "discord"; }

    @Override
    public ProviderHealth health() { return health; }

    @Override
    public String configuredDestination() {
        return !config.dmUserId().isBlank() ? "Discord DM " + config.dmUserId()
                : (config.channelId().isBlank() ? "unconfigured" : "Discord channel " + config.channelId());
    }

    @Override
    public String lastSuccessfulOperation() { return lastSuccessfulOperation; }

    @Override
    public String lastActionableError() { return lastActionableError; }

    @Override
    public CompletionStage<Void> testDelivery() {
        DiscordTransport current = transport;
        if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("Discord is unavailable"));
        String destination = destination();
        return current.sendMessage(destination, "GatehouseMC provider test: delivery is working.", UUID.randomUUID(), RequestStatus.RESOLVING)
                .thenRun(() -> delivered("provider test"))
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
        // Without a chat or a manager the bot still connects, so that a setup code can be typed in Discord.
        if (needsPairing()) lastActionableError = "no chat has been chosen yet";
        if (transport != null) {
            transport.start();
            health = connectedHealth();
            return;
        }
        health = ProviderHealth.STARTING;
        if (!connect()) retryInBackground();
    }

    /** For tests of the connection retry. */
    DiscordApprovalInterface connectWith(Supplier<DiscordTransport> connector, Duration firstRetry) {
        this.connector = connector;
        this.firstRetry = firstRetry;
        return this;
    }

    private DiscordTransport connectJda() {
        // GatehouseRuntime.close() is the canonical shutdown owner (invoked from each platform's
        // server-stopping hook); JDA's own JVM shutdown hook must stay disabled so it can never
        // race that call and shut down the same JDA instance's thread pools from a second thread.
        // Slash commands and buttons need no gateway intents, so JDA does not cache members or messages.
        JDA jda = JDABuilder.createLight(config.token(), List.of()).setEnableShutdownHook(false).addEventListeners(this).build();
        return new JdaDiscordTransport(jda, config.guildId(), config.dmUserId());
    }

    /** Returns false when trying again later can help: Discord or the internet connection was down. */
    private boolean connect() {
        try {
            DiscordTransport connected = connector.get();
            synchronized (this) {
                if (health != ProviderHealth.STOPPED) {
                    transport = connected;
                    return true;
                }
            }
            connected.stop();
            return true;
        } catch (InvalidTokenException error) {
            LOGGER.error("Discord refused the bot token. Copy it again from https://discord.com/developers/applications, "
                    + "put it in config.json and run /gatehouse reload.");
            unavailable("Discord refused the bot token");
            return true;
        } catch (RuntimeException error) {
            LOGGER.warn("Could not connect to Discord: {}. Gatehouse keeps trying.", safeError(error));
            unavailable(safeError(error));
            return false;
        } catch (LinkageError error) {
            LOGGER.error("discord.start_failed: failed to initialize JDA", error);
            unavailable(safeError(error));
            return true;
        }
    }

    private synchronized void unavailable(String reason) {
        if (health == ProviderHealth.STOPPED) return;
        health = ProviderHealth.UNAVAILABLE;
        lastActionableError = reason;
    }

    private synchronized void retryInBackground() {
        if (health == ProviderHealth.STOPPED) return;
        retryThread = new Thread(() -> {
            Duration wait = firstRetry;
            try {
                do {
                    Thread.sleep(wait.toMillis());
                    wait = wait.multipliedBy(2).compareTo(LONGEST_RETRY) > 0 ? LONGEST_RETRY : wait.multipliedBy(2);
                } while (!connect());
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        }, "gatehousemc-discord-retry");
        retryThread.setDaemon(true);
        retryThread.start();
    }

    @Override
    public void stop() {
        DiscordTransport current;
        synchronized (this) {
            current = transport;
            transport = null;
            health = ProviderHealth.STOPPED;
            if (retryThread != null) retryThread.interrupt();
        }
        if (current != null) current.stop();
    }

    @Override
    public void onReady(ReadyEvent event) {
        if (health == ProviderHealth.STOPPED) return;
        health = connectedHealth();
        lastActionableError = needsPairing() ? "no chat has been chosen yet" : "";
        JDA readyJda = event == null ? null : event.getJDA();
        if (readyJda != null) {
            botLink = readyJda.setRequiredScopes("applications.commands")
                    .getInviteUrl(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY);
            registerSlashCommands(readyJda);
        }
        if (needsPairing()) {
            LOGGER.info("The Discord bot is connected. Run /gatehouse setup discord to choose the channel for requests.");
            return;
        }
        if (!isDirectMessageMode() && transport instanceof JdaDiscordTransport jdaTransport) {
            String destination = destination();
            if (destination != null && !destination.isBlank()) {
                jdaTransport.validateChannel(destination).whenComplete((channel, error) -> {
                    if (error != null) {
                        Throwable cause = error.getCause() != null ? error.getCause() : error;
                        LOGGER.error("discord.channel_unusable: GatehouseMC cannot publish to configured Discord channel {}: {}",
                                destination, cause.getMessage());
                    } else if (channel instanceof StandardGuildMessageChannel guildChannel) {
                        LOGGER.info("discord.channel_verified: Connected to Discord channel '{}' ({}) in guild '{}'",
                                guildChannel.getName(), guildChannel.getId(), guildChannel.getGuild().getName());
                    }
                });
            }
        }
    }

    @Override
    public void onSessionDisconnect(SessionDisconnectEvent event) {
        if (health != ProviderHealth.STOPPED && !needsPairing()) health = ProviderHealth.STARTING;
    }

    /** JDA usually resumes a dropped session instead of announcing itself as ready again. */
    @Override
    public void onSessionResume(SessionResumeEvent event) {
        if (health != ProviderHealth.STOPPED) health = connectedHealth();
    }

    @Override
    public void onSessionRecreate(SessionRecreateEvent event) {
        if (health != ProviderHealth.STOPPED) health = connectedHealth();
    }

    private ProviderHealth connectedHealth() {
        return needsPairing() ? ProviderHealth.SETUP_REQUIRED : ProviderHealth.HEALTHY;
    }

    private boolean needsPairing() {
        return (config.channelId().isBlank() && config.dmUserId().isBlank())
                || (config.principals().isEmpty() && config.allowedUserIds().isEmpty() && config.allowedRoleIds().isEmpty());
    }

    /** A delivery that worked ends a degraded spell. */
    private void delivered(String operation) {
        lastSuccessfulOperation = operation;
        lastActionableError = "";
        if (health == ProviderHealth.DEGRADED) health = ProviderHealth.HEALTHY;
    }

    @Override
    public Optional<String> botLink() {
        return health == ProviderHealth.STOPPED ? Optional.empty() : Optional.ofNullable(botLink);
    }

    @Override
    public void onShutdown(ShutdownEvent event) {
        if (health != ProviderHealth.STOPPED) health = ProviderHealth.UNAVAILABLE;
    }

    @Override
    public CompletionStage<PublicationRef> publish(RequestView request) {
        DiscordTransport current = transport;
        if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("Discord is unavailable"));
        String destination = destination();
        CompletionStage<String> send;
        try {
            send = current.sendMessage(destination, plain(render(request)), request.id(), request.status());
        } catch (RuntimeException error) {
            LOGGER.error("discord.publish_failed destination={}: {}", destination, error.getMessage());
            return CompletableFuture.failedFuture(error);
        }
        return send.thenApply(messageId -> {
                    delivered("publish");
                    return new PublicationRef(id(), destination, messageId);
                })
                .exceptionallyCompose(error -> {
                    Throwable cause = error.getCause() != null ? error.getCause() : error;
                    lastActionableError = safeError(cause);
                    if (health != ProviderHealth.STOPPED) health = ProviderHealth.DEGRADED;
                    LOGGER.error("discord.publish_failed destination={}: {}", destination, cause.getMessage());
                    return CompletableFuture.failedFuture(cause);
                });
    }

    @Override
    public CompletionStage<Void> update(PublicationRef publication, RequestView request) {
        DiscordTransport current = transport;
        if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("Discord is stopped"));
        return current.editMessage(publication.containerId(), publication.messageId(), plain(render(request)), request.id(), request.status())
                .thenCompose(ignored -> {
                    if (!request.status().isTerminal()) return CompletableFuture.completedFuture(null);
                    return current.sendActionFollowUp(publication.containerId(), publication.messageId(),
                                    plain(followUpMessage(request)), request.id(), request.status())
                            .exceptionally(error -> {
                                LOGGER.warn("discord.followup_failed destination={}: {}", publication.containerId(), error.getMessage());
                                return null;
                            });
                })
                .thenRun(() -> delivered("update"))
                .exceptionallyCompose(error -> {
                    // Requests from before the chat was moved: the old channel no longer matters.
                    if (!publication.containerId().equals(destination())) return CompletableFuture.completedFuture(null);
                    lastActionableError = safeError(error);
                    if (health != ProviderHealth.STOPPED) health = ProviderHealth.DEGRADED;
                    return CompletableFuture.failedFuture(error);
                });
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        String customId = event.getComponentId();
        ParsedCallback callback = CallbackActionParser.parse(customId);
        if (callback == null) {
            event.reply(Messages.get("provider.invalid_action")).setEphemeral(true).queue();
            return;
        }
        if (!authorized(event)) {
            event.reply(Messages.get("provider.not_authorized")).setEphemeral(true).queue();
            return;
        }
        ExternalCommandRateLimiter.Decision rate = commandRateLimiter.allow("discord", event.getUser().getId(), true);
        if (!rate.allowed()) {
            event.reply("Rate limited; retry in " + Math.max(1, rate.retryAfter().toSeconds()) + "s.").setEphemeral(true).queue();
            return;
        }
        event.deferEdit().queue();
        buttons.press(callback, principalOf(event)).whenComplete((result, error) -> {
            if (error != null) {
                event.getHook().sendMessage(Messages.get("provider.decision_failed")).setEphemeral(true).queue();
                return;
            }
            result.card().ifPresent(request -> {
                // The reply under a decided request holds its undo button, so the request itself needs none.
                boolean followUp = event.getMessage().getMessageReference() != null;
                Button[] actions = followUp ? actionButtons(request.id(), request.status()) : cardButtons(request.id(), request.status());
                event.getHook().editOriginal(plain(render(request)))
                        .setComponents(actions.length == 0 ? List.of() : List.of(ActionRow.of(Arrays.asList(actions)))).queue();
            });
            result.prompt().ifPresent(prompt -> event.getHook().editOriginal(plain(prompt.text())).setComponents(ActionRow.of(
                    Button.danger(CallbackActionParser.formatConfirmToken(prompt.token(), prompt.requestId()), Messages.get("button.confirm")),
                    Button.secondary(CallbackActionParser.formatCancelToken(prompt.token(), prompt.requestId()), Messages.get("button.cancel"))))
                    .queue());
            if (!result.note().isEmpty()) event.getHook().sendMessage(plain(result.note())).setEphemeral(true).queue();
        });
    }

    /** Shows names such as _Steve_ as they are instead of in italics. Links are left alone. */
    static String plain(String text) {
        return text.contains("://") ? text : MarkdownSanitizer.escape(text);
    }

    private void registerSlashCommands(JDA jda) {
        jda.updateCommands().addCommands(
                Commands.slash("gatehouse", "Gatehouse administration and whitelist requests")
                        .addSubcommands(new SubcommandData("help", "Show Gatehouse help"))
                        .addSubcommands(new SubcommandData("requests", "Browse requests")
                                .addOption(OptionType.STRING, "status", "Request status", false)
                                .addOption(OptionType.INTEGER, "page", "Page number", false))
                        .addSubcommands(new SubcommandData("show", "Show one request")
                                .addOption(OptionType.STRING, "request", "Request UUID, prefix, or username", true))
                        .addSubcommands(new SubcommandData("approve", "Approve a request")
                                .addOption(OptionType.STRING, "request", "Request reference", true)
                                .addOption(OptionType.STRING, "reason", "Optional reason", false))
                        .addSubcommands(new SubcommandData("deny", "Deny a request")
                                .addOption(OptionType.STRING, "request", "Request reference", true)
                                .addOption(OptionType.STRING, "reason", "Optional reason", false))
                        .addSubcommands(new SubcommandData("block", "Block a request")
                                .addOption(OptionType.STRING, "request", "Request reference", true)
                                .addOption(OptionType.STRING, "reason", "Optional reason", false))
                        .addSubcommands(new SubcommandData("reopen", "Reopen a request")
                                .addOption(OptionType.STRING, "request", "Request reference", true)
                                .addOption(OptionType.STRING, "reason", "Optional reason", false))
                        .addSubcommands(new SubcommandData("undo", "Undo an approval")
                                .addOption(OptionType.STRING, "request", "Request reference", true)
                                .addOption(OptionType.STRING, "reason", "Optional reason", false))
                        .addSubcommands(new SubcommandData("unblock", "Remove an active identity block")
                                .addOption(OptionType.STRING, "username", "Minecraft username", true)
                                .addOption(OptionType.STRING, "reason", "Optional reason", false))
                        .addSubcommands(new SubcommandData("status", "Show runtime status"))
                        .addSubcommands(new SubcommandData("reload", "Reload configuration"))
                                        .addSubcommandGroups(
                                new SubcommandGroupData("provider", "Provider operations")
                                        .addSubcommands(new SubcommandData("status", "Show provider status")
                                                .addOption(OptionType.STRING, "provider", "discord or telegram", false))
                                        .addSubcommands(new SubcommandData("test", "Send one provider test")
                                                .addOption(OptionType.STRING, "provider", "discord or telegram", true)))
                        .addSubcommandGroups(
                                new SubcommandGroupData("setup", "Connect a chat to the Minecraft server")
                                        .addSubcommands(new SubcommandData("status", "Show setup status"))
                                        .addSubcommands(new SubcommandData("discord", "Start Discord setup"))
                                        .addSubcommands(new SubcommandData("telegram", "Start Telegram setup"))
                                        .addSubcommands(new SubcommandData("bind", "Send whitelist requests to this channel")
                                                .addOption(OptionType.STRING, "code", "Code from /gatehouse setup discord in the game", true))
                                        .addSubcommands(new SubcommandData("cancel", "Cancel setup")
                                                .addOption(OptionType.STRING, "provider", "Provider", true)))
                        .addSubcommandGroups(
                                new SubcommandGroupData("admin", "External administrator management")
                                        .addSubcommands(new SubcommandData("list", "List principals")
                                                .addOption(OptionType.STRING, "provider", "Provider", true))
                                        .addSubcommands(new SubcommandData("add", "Add a principal")
                                                .addOption(OptionType.STRING, "provider", "Provider", true)
                                                .addOption(OptionType.STRING, "principal", "Stable principal ID", true)
                                                .addOption(OptionType.STRING, "access", "VIEW, DECIDE, or MANAGE", true))
                                        .addSubcommands(new SubcommandData("remove", "Remove a principal")
                                                .addOption(OptionType.STRING, "provider", "Provider", true)
                                                .addOption(OptionType.STRING, "principal", "Stable principal ID", true)))
        ).queue();
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (!event.getName().equals("gatehouse")) return;
        if ("setup".equals(event.getSubcommandGroup()) && "bind".equals(event.getSubcommandName())) {
            pair(event);
            return;
        }
        if (!authorized(event)) {
            event.reply(Messages.get("provider.not_authorized")).setEphemeral(true).queue();
            return;
        }
        String text = slashText(event);
        com.gatehousemc.application.admin.AdminCommandResult parsed =
                com.gatehousemc.application.admin.AdminCommandParser.parse(text);
        if (!parsed.succeeded()) {
            event.reply(parsed.message()).setEphemeral(true).queue();
            return;
        }
        ExternalCommandRateLimiter.Decision rate = commandRateLimiter.allow("discord", event.getUser().getId(),
                isMutating((AdminCommand) parsed.value().orElseThrow()));
        if (!rate.allowed()) {
            event.reply("Rate limited; retry in " + Math.max(1, rate.retryAfter().toSeconds()) + "s.").setEphemeral(true).queue();
            return;
        }
        if (adminCommands == null) {
            event.reply(Messages.get("command.not_available")).setEphemeral(true).queue();
            return;
        }
        event.deferReply(true).queue();
        adminCommands.execute((AdminCommand) parsed.value().orElseThrow(), principalOf(event))
                .thenAccept(result -> event.getHook().editOriginal(plain(AdminResultRenderer.render(result))).queue())
                .exceptionally(error -> { event.getHook().editOriginal(Messages.get("provider.decision_failed")).queue(); return null; });
    }

    /** Open to everyone in Discord: only someone who can run setup in the game has a valid code. */
    private void pair(SlashCommandInteractionEvent event) {
        String userId = event.getUser().getId();
        ExternalCommandRateLimiter.Decision rate = commandRateLimiter.allow("discord", userId, true);
        OptionMapping code = event.getOption("code");
        if (!rate.allowed() || code == null || adminCommands == null) {
            event.reply(Messages.get("command.not_available")).setEphemeral(true).queue();
            return;
        }
        boolean directMessage = event.getGuild() == null;
        if (!directMessage && !(event.getChannel() instanceof StandardGuildMessageChannel channel && channel.canTalk())) {
            event.reply(Messages.get("setup.discord.cannot_talk")).setEphemeral(true).queue();
            return;
        }
        event.deferReply(true).queue();
        AdminCommandResult result = adminCommands.pair(new SetupService.Pairing("discord", code.getAsString(), userId,
                directMessage ? "" : event.getGuild().getId(), event.getChannel().getId(), directMessage));
        // The reload closes this connection, so the answer has to be delivered first.
        event.getHook().editOriginal(result.message()).queue(
                sent -> { if (result.succeeded()) adminCommands.reloadAfterPairing(); },
                failed -> { if (result.succeeded()) adminCommands.reloadAfterPairing(); });
    }


    private static String followUpMessage(RequestView request) {
        String player = request.identity().exactUsername();
        String id = shortId(request.id());
        return switch (request.status()) {
            case APPROVED -> Messages.get("discord.followup.approved", player, id);
            case DENIED -> Messages.get("discord.followup.denied", player, id);
            case BLOCKED -> Messages.get("discord.followup.blocked", player, id);
            default -> "";
        };
    }

    private static String shortId(UUID id) { return id.toString().substring(0, 8); }

    private String safeError(Throwable error) {
        return ErrorText.of(error, config.token());
    }

    /** Buttons rendered on the request card itself: primary actions while pending, none once resolved. */
    static Button[] cardButtons(UUID requestId, RequestStatus status) {
        return status == RequestStatus.PENDING ? actionButtons(requestId, status) : new Button[0];
    }

    /** Actions valid for a request status; also used on the post-resolution follow-up reply. */
    static Button[] actionButtons(UUID requestId, RequestStatus status) {
        return switch (status) {
            case PENDING -> new Button[]{
                    Button.success(CallbackActionParser.formatPrimary(DecisionAction.APPROVE, requestId), Messages.get("button.approve")),
                    Button.danger(CallbackActionParser.formatPrimary(DecisionAction.DENY, requestId), Messages.get("button.deny")),
                    Button.secondary(CallbackActionParser.formatPrimary(DecisionAction.BLOCK, requestId), Messages.get("button.block"))};
            case APPROVED -> new Button[]{
                    Button.secondary(CallbackActionParser.formatPrimary(DecisionAction.UNDO, requestId), Messages.get("button.undo"))};
            case DENIED, BLOCKED -> new Button[]{
                    Button.secondary(CallbackActionParser.formatPrimary(DecisionAction.UNDO, requestId), Messages.get("button.reopen"))};
            default -> new Button[0];
        };
    }

    private boolean isDirectMessageMode() { return config.dmUserId() != null && !config.dmUserId().isBlank(); }

    private boolean authorized(Interaction event) {
        if (!config.principals().isEmpty()) {
            if (event.getGuild() == null) {
                return isDirectMessageMode() && config.dmUserId().equals(event.getUser().getId())
                        && config.principals().stream().anyMatch(principal -> principal.kind().equals("USER")
                        && principal.id().equals(event.getUser().getId()));
            }
            if (!event.getGuild().getId().equals(config.guildId())) return false;
            if (config.principals().stream().anyMatch(principal -> principal.kind().equals("USER")
                    && principal.id().equals(event.getUser().getId()))) return true;
            Member member = event.getMember();
            return member != null && member.getRoles().stream().map(Role::getId)
                    .anyMatch(roleId -> config.principals().stream().anyMatch(principal -> principal.kind().equals("ROLE")
                            && principal.id().equals(roleId)));
        }
        if (isDirectMessageMode()) return event.getGuild() == null
                && config.dmUserId().equals(event.getUser().getId())
                && config.allowedUserIds().contains(event.getUser().getId());
        if (event.getGuild() == null || !event.getGuild().getId().equals(config.guildId())) return false;
        if (config.allowedUserIds().contains(event.getUser().getId())) return true;
        Member member = event.getMember();
        return member != null && member.getRoles().stream().map(Role::getId).anyMatch(config.allowedRoleIds()::contains);
    }

    /** Someone with several roles, or a role and a personal entry, gets the strongest of them. */
    private AdminPrincipal principalOf(Interaction event) {
        List<String> roles = event.getMember() == null ? List.of()
                : event.getMember().getRoles().stream().map(Role::getId).toList();
        return strongest(config.principals(), event.getUser().getId(), roles, event.getUser().getEffectiveName());
    }

    static AdminPrincipal strongest(List<ModConfig.Principal> principals, String userId, List<String> roleIds, String name) {
        String id = principals.stream()
                .filter(principal -> principal.kind().equals("ROLE") ? roleIds.contains(principal.id()) : principal.id().equals(userId))
                .max(Comparator.comparing((ModConfig.Principal principal) -> AdminCapability.valueOf(principal.access()))
                        .thenComparing(principal -> principal.kind().equals("USER")))
                .filter(principal -> principal.kind().equals("ROLE"))
                .map(principal -> "role:" + principal.id())
                .orElse(userId);
        return new AdminPrincipal("discord", id, name);
    }

    private static String slashText(SlashCommandInteractionEvent event) {
        String group = event.getSubcommandGroup();
        String subcommand = event.getSubcommandName();
        if (subcommand == null) return "help";
        StringBuilder text = new StringBuilder();
        if (group != null) text.append(group).append(' ');
        text.append(subcommand);
        appendOption(text, event, "status");
        appendOption(text, event, "page");
        appendOption(text, event, "request");
        appendOption(text, event, "username");
        appendOption(text, event, "reason");
        appendOption(text, event, "provider");
        appendOption(text, event, "principal");
        appendOption(text, event, "access");
        appendOption(text, event, "code");
        return text.toString();
    }

    private static void appendOption(StringBuilder text, SlashCommandInteractionEvent event, String name) {
        OptionMapping option = event.getOption(name);
        if (option != null) text.append(' ').append(option.getAsString());
    }

    private static boolean isMutating(AdminCommand command) {
        return switch (command.kind()) {
            case APPROVE, DENY, BLOCK, REOPEN, UNDO, UNBLOCK, RELOAD, PROVIDER_TEST,
                    SETUP_PROVIDER, SETUP_BIND, SETUP_CANCEL, ADMIN_ADD, ADMIN_REMOVE -> true;
            default -> false;
        };
    }

    private String destination() { return isDirectMessageMode() ? config.dmUserId() : config.channelId(); }

    static String render(RequestView request) {
        return ApprovalMessageRenderer.render(request);
    }

    static ParsedAction parseAction(String value) {
        CallbackActionParser.ParsedAction parsed = CallbackActionParser.parseAction(value);
        return parsed == null ? null : new ParsedAction(parsed.action(), parsed.requestId());
    }

    /** Thin subclass of the shared {@link CallbackActionParser.ParsedAction} for backward-compatible test access. */
    static final class ParsedAction extends CallbackActionParser.ParsedAction {
        ParsedAction(DecisionAction action, UUID requestId) {
            super(action, requestId);
        }
    }
}
