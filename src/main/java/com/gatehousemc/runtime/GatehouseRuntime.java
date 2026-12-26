package com.gatehousemc.runtime;

import com.gatehousemc.application.AdmissionState;
import com.gatehousemc.application.AdmissionWorker;
import com.gatehousemc.application.ActiveRequestCounter;
import com.gatehousemc.application.ApprovalInterfaceRouter;
import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.OutboxWorker;
import com.gatehousemc.application.GatehouseStatusService;
import com.gatehousemc.application.NameList;
import com.gatehousemc.application.SetupSessionStore;
import com.gatehousemc.application.RequestAdmissionCache;
import com.gatehousemc.application.WhitelistRequestService;
import com.gatehousemc.application.admin.AdminAuthorizationService;
import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommandService;
import com.gatehousemc.application.admin.DefaultRequestResolver;
import com.gatehousemc.application.admin.ProviderPrincipalRegistry;
import com.gatehousemc.application.admin.SettingsService;
import com.gatehousemc.application.admin.SetupService;
import com.gatehousemc.application.admin.ProviderRuntimeControl;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.config.ConfigWriter;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.domain.WhitelistRequest;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.integration.telegram.TelegramApprovalInterface;
import com.gatehousemc.libs.PrivateLibraries;
import com.gatehousemc.persistence.sqlite.SqliteDatabase;
import com.gatehousemc.persistence.sqlite.SqliteWorkflowRepository;
import com.gatehousemc.port.ApprovalInterface;
import com.gatehousemc.port.ClockPort;
import com.gatehousemc.port.ProviderHealth;
import com.gatehousemc.port.StaffNotifier;
import com.gatehousemc.port.VanillaWhitelistPort;
import com.gatehousemc.port.WorkflowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Shared application wiring used by every Minecraft loader adapter. */
public final class GatehouseRuntime implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger(GatehouseRuntime.class);
    private static final String DISCORD_ADAPTER = "com.gatehousemc.integration.discord.DiscordApprovalInterface";
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(10);

    public record AdmissionResponse(AdmissionState.Kind state, String message) {}

    private final ModConfig config;
    private final RequestAdmissionCache cache;
    private final WorkflowRepository repository;
    private final WhitelistRequestService requests;
    private final DecisionService decisions;
    private final AdminCommandService adminCommands;
    private final GatehouseStatusService statusService;
    private final AdmissionWorker worker;
    private final ExecutorService decisionExecutor;
    private final ExecutorService commandExecutor;
    private final List<ApprovalInterface> providers;
    private final OutboxWorker outbox;
    private final boolean degraded;
    private final ProviderRuntimeControl providerControl;
    private final ActiveRequestCounter activeRequests;
    private final NameList ignoredNames;

    private GatehouseRuntime(ModConfig config, RequestAdmissionCache cache,
                             WorkflowRepository repository, WhitelistRequestService requests,
                             DecisionService decisions, AdminCommandService adminCommands, AdmissionWorker worker,
                             GatehouseStatusService statusService,
                             ExecutorService decisionExecutor, ExecutorService commandExecutor,
                             List<ApprovalInterface> providers, OutboxWorker outbox,
                             boolean degraded, ProviderRuntimeControl providerControl,
                             ActiveRequestCounter activeRequests) {
        this.config = config;
        this.cache = cache;
        this.repository = repository;
        this.requests = requests;
        this.decisions = decisions;
        this.adminCommands = adminCommands;
        this.statusService = statusService;
        this.worker = worker;
        this.decisionExecutor = decisionExecutor;
        this.commandExecutor = commandExecutor;
        this.providers = List.copyOf(providers);
        this.outbox = outbox;
        this.degraded = degraded;
        this.providerControl = providerControl;
        this.activeRequests = activeRequests;
        this.ignoredNames = new NameList(config.requests().ignoredNames());
    }

    public static GatehouseRuntime start(ModConfig config, VanillaWhitelistPort whitelist)
            throws IOException, SQLException {
        return start(config, whitelist, StaffNotifier.NONE,
                config.database().path().toAbsolutePath().normalize().resolveSibling("config.json"));
    }

    public static GatehouseRuntime start(ModConfig config, VanillaWhitelistPort whitelist, StaffNotifier staff,
                                         Path configFile)
            throws IOException, SQLException {
        SqliteDatabase database = null;
        WorkflowRepository repository = null;
        AdmissionWorker worker = null;
        ExecutorService decisionExecutor = null;
        ExecutorService commandExecutor = null;
        List<ApprovalInterface> providers = new ArrayList<>();
        OutboxWorker outbox = null;
        try {
            database = new SqliteDatabase(config.database().path(), config.database().busyTimeoutMs());
            repository = new SqliteWorkflowRepository(database);
            ClockPort clock = Instant::now;
            SetupSessionStore setupSessions = new SetupSessionStore(clock, new java.security.SecureRandom(),
                    new com.gatehousemc.persistence.sqlite.SqliteSetupSessionPersistence(database),
                    Duration.ofMinutes(config.setup().codeMinutes()));
            RequestAdmissionCache cache = new RequestAdmissionCache(clock);
            Duration denialCooldown = Duration.ofMinutes(config.requests().denialCooldownMinutes());
            WhitelistRequestService requests = new WhitelistRequestService(repository, clock, denialCooldown, cache,
                    config.minecraft().notifyStaff() ? staff : StaffNotifier.NONE);
            ActiveRequestCounter activeRequests = new ActiveRequestCounter(repository.countActiveRequests());
            worker = new AdmissionWorker(config.requests().queueCapacity(), requests, clock, activeRequests,
                    config.requests().newRequestRatePerMinute(), config.requests().newRequestBurst(),
                    config.requests().maxPendingRequests(), config.requests().attemptCoalesceSeconds());
            decisionExecutor = daemonExecutor("gatehousemc-decisions");
            commandExecutor = daemonExecutor("gatehousemc-commands");
            DecisionService decisions = new DecisionService(repository, whitelist, clock, cache,
                    denialCooldown, decisionExecutor, activeRequests);
            ConfigWriter configWriter = new ConfigWriter();
            ProviderPrincipalRegistry principalRegistry = new ProviderPrincipalRegistry(config, configWriter, configFile);
            ProviderRuntimeControl providerControl = new ProviderRuntimeControl(providers);
            AdminAuthorizationService authorization = new AdminAuthorizationService(actor -> {
                if (actor.provider().equals("minecraft")) {
                    if (actor.externalId().startsWith("access:")) {
                        return Optional.of(AdminCapability.valueOf(actor.externalId().split(":", 3)[1]));
                    }
                    int level = 4;
                    if (actor.externalId().startsWith("perm:")) {
                        try { level = Integer.parseInt(actor.externalId().substring("perm:".length())); }
                        catch (NumberFormatException ignored) { level = 0; }
                    }
                    if (level >= config.minecraft().managePermissionLevel()) return Optional.of(AdminCapability.MANAGE);
                    if (level >= config.minecraft().decisionPermissionLevel()) return Optional.of(AdminCapability.DECIDE);
                    if (level >= config.minecraft().viewPermissionLevel()) return Optional.of(AdminCapability.VIEW);
                    return Optional.empty();
                }
                return principalRegistry.capability(actor);
            });
            AdminCommandService adminCommands = new AdminCommandService(repository, decisions,
                    new DefaultRequestResolver(repository), authorization, principalRegistry,
                    new SetupService(config, setupSessions, principalRegistry, configWriter, configFile), providerControl,
                    new SettingsService(configFile, configWriter, config.minecraft().configCommand()),
                    config.minecraft().requestsPerPage());
            requests.hydrateCache();
            decisions.recoverInterruptedApprovals().toCompletableFuture().join();
            createProviders(config, decisions, adminCommands, providers);
            GatehouseStatusService statusService = new GatehouseStatusService(config, repository, worker, providers, false);
            providerControl.setStatus(statusService::snapshot);
            ApprovalInterfaceRouter router = new ApprovalInterfaceRouter(providers, config.routing().mode());
            outbox = new OutboxWorker(repository, router, clock,
                    Duration.ofSeconds(config.requests().providerRefreshSeconds()),
                    Duration.ofDays(config.database().keepSentMessagesDays()),
                    Duration.ofDays(config.database().keepJoinAttemptsDays()));
            providers.forEach(ApprovalInterface::start);
            // Requests made while no provider was set up still need their Discord or Telegram message.
            if (router.hasConfiguredProvider()) repository.requeueUnpublished(clock.now());
            worker.start();
            outbox.start();
            Messages.load(configFile.toAbsolutePath().normalize().getParent(), config.language());
            return new GatehouseRuntime(config, cache, repository, requests, decisions, adminCommands, worker, statusService,
                    decisionExecutor, commandExecutor, providers, outbox, false, providerControl,
                    activeRequests);
        } catch (IOException | SQLException | RuntimeException error) {
            cleanup(outbox, providers, worker, decisionExecutor, commandExecutor, repository, database, error);
            throw error;
        }
    }

    public static GatehouseRuntime degraded(ModConfig config) {
        RequestAdmissionCache cache = new RequestAdmissionCache();
        cache.markDegraded(true);
        return new GatehouseRuntime(config, cache, null, null, null, null, null,
                new GatehouseStatusService(config, null, null, List.of(), true), null, null,
                List.of(), null, true, null, null);
    }

    private static void createProviders(ModConfig config, DecisionService decisions,
                                        com.gatehousemc.application.admin.AdminCommandService adminCommands,
                                        List<ApprovalInterface> providers) {
        for (String provider : config.routing().providers()) {
            if (provider.equalsIgnoreCase("discord")) {
                providers.add(createDiscord(config, decisions, adminCommands));
            }
            if (provider.equalsIgnoreCase("telegram")) {
                providers.add(new TelegramApprovalInterface(config.telegram(), decisions, null, adminCommands,
                        config.buttons()));
            }
        }
    }

    /**
     * The Discord adapter subclasses JDA types, so it lives in the private library class loader.
     * With Discord switched off, none of JDA is loaded at all.
     */
    private static ApprovalInterface createDiscord(ModConfig config, DecisionService decisions,
                                                   AdminCommandService adminCommands) {
        if (!config.discord().enabled()) {
            return new InactiveProvider("discord", ProviderHealth.DISABLED, "provider is intentionally disabled");
        }
        try {
            return (ApprovalInterface) Class.forName(DISCORD_ADAPTER, true, PrivateLibraries.loader())
                    .getConstructor(ModConfig.Discord.class, DecisionService.class, AdminCommandService.class,
                            ModConfig.Buttons.class)
                    .newInstance(config.discord(), decisions, adminCommands, config.buttons());
        } catch (IOException | ReflectiveOperationException | LinkageError error) {
            // Discord is optional. The whitelist workflow must keep running without it.
            LOGGER.error("discord.start_failed: the Discord libraries could not be loaded", error);
            return new InactiveProvider("discord", ProviderHealth.UNAVAILABLE, "the Discord libraries could not be loaded");
        }
    }

    private static ExecutorService daemonExecutor(String name) {
        return Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    private static void cleanup(OutboxWorker outbox, List<ApprovalInterface> providers,
                                AdmissionWorker worker, ExecutorService decisionExecutor,
                                ExecutorService commandExecutor, WorkflowRepository repository,
                                SqliteDatabase database, Throwable error) {
        if (outbox != null) outbox.close();
        providers.forEach(ApprovalInterface::stop);
        if (worker != null) worker.close();
        if (decisionExecutor != null) decisionExecutor.shutdownNow();
        if (commandExecutor != null) commandExecutor.shutdownNow();
        try {
            if (repository != null) repository.close();
            else if (database != null) database.close();
        } catch (Exception closeError) {
            error.addSuppressed(closeError);
        }
    }

    public AdmissionResponse onWhitelistDenied(PlayerIdentity identity) {
        if (degraded || requests == null || worker == null) {
            return new AdmissionResponse(AdmissionState.Kind.DEGRADED, Messages.colored("reject.unavailable"));
        }
        String name = identity.exactUsername();
        if (ignoredNames.contains(name)) {
            return new AdmissionResponse(AdmissionState.Kind.UNKNOWN, Messages.colored("reject.not_whitelisted"));
        }
        AdmissionState known = cache.get(identity.normalizedUsername());
        if (known.kind() == AdmissionState.Kind.UNKNOWN && !config.requests().acceptNew()) {
            return new AdmissionResponse(known.kind(), withSupport("reject.closed", name));
        }
        AdmissionWorker.OfferResult offered = worker.offer(identity, known.kind());
        if (offered.status() == AdmissionWorker.OfferStatus.DEGRADED) {
            return new AdmissionResponse(AdmissionState.Kind.DEGRADED, withSupport("reject.unavailable"));
        }
        if (offered.status() == AdmissionWorker.OfferStatus.THROTTLED) {
            return new AdmissionResponse(AdmissionState.Kind.UNKNOWN, withSupport("reject.throttled"));
        }
        if (offered.status() == AdmissionWorker.OfferStatus.CAPACITY) {
            return new AdmissionResponse(AdmissionState.Kind.UNKNOWN, withSupport("reject.capacity"));
        }
        return new AdmissionResponse(known.kind(), switch (known.kind()) {
            case BLOCKED -> withSupport("reject.blocked", name);
            case DENIED -> withSupport("reject.denied", remaining(known.until()), name);
            case PENDING -> Messages.colored("reject.pending", name);
            case UNKNOWN -> Messages.colored("reject.unknown", name);
            case DEGRADED -> withSupport("reject.unavailable");
        });
    }

    private String withSupport(String key, Object... args) {
        String message = Messages.colored(key, args);
        String support = config.requests().supportMessage();
        return support.isBlank() ? message : message + "\n" + Messages.withColors(support);
    }

    private static String remaining(Instant until) {
        long seconds = Math.max(0, Duration.between(Instant.now(), until).getSeconds());
        long minutes = Math.max(1, (seconds + 59) / 60);
        return minutes >= 60 ? Messages.get("time.hours", minutes / 60, minutes % 60) : Messages.get("time.minutes", minutes);
    }

    public DecisionService decisions() { return decisions; }
    public AdminCommandService adminCommands() { return adminCommands; }
    public GatehouseStatusService status() { return statusService; }
    public WorkflowRepository repository() { return repository; }
    public ModConfig config() { return config; }
    public ExecutorService commandExecutor() { return commandExecutor; }
    /** Requests waiting for a decision. Safe on the server thread: it reads a counter, not the database. */
    public int waitingRequests() { return activeRequests == null ? 0 : activeRequests.current(); }

    /** Names a command argument can complete to. Runs on the command thread. */
    public CompletionStage<List<String>> suggestNames(Set<RequestStatus> statuses) {
        if (repository == null || commandExecutor == null) return CompletableFuture.completedFuture(List.of());
        try {
            return CompletableFuture.supplyAsync(() -> statuses.stream()
                    .flatMap(status -> repository.findByStatus(Optional.of(status), 100).stream())
                    .map(request -> request.identity().exactUsername()).distinct().toList(), commandExecutor)
                    .exceptionally(error -> List.of());
        } catch (RejectedExecutionException stopping) {
            return CompletableFuture.completedFuture(List.of());
        }
    }

    public int queueSize() { return worker == null ? 0 : worker.size(); }
    public boolean degraded() { return degraded || cache.isDegraded(); }
    public void setReloadHandler(Supplier<java.util.concurrent.CompletionStage<com.gatehousemc.application.admin.AdminCommandResult>> handler) {
        if (providerControl != null) providerControl.setReloadHandler(handler);
    }
    public Optional<WhitelistRequest> find(UUID id) { return repository == null ? Optional.empty() : repository.findById(id); }
    public Optional<WhitelistRequest> active(String username) {
        return repository == null ? Optional.empty() : repository.findActiveByName(username.toLowerCase(Locale.ROOT));
    }

    /**
     * Called synchronously from each platform's server-stopping hook, on the Minecraft server
     * thread. Provider shutdown (JDA/Telegram) does network I/O and must never be allowed to hang
     * that thread, so the real work runs on a daemon thread with a bounded wait; a provider that
     * doesn't finish in time is abandoned rather than blocking vanilla server shutdown.
     */
    @Override
    public void close() {
        boolean finished = runBounded(this::closeNow, CLOSE_TIMEOUT, "gatehousemc-shutdown");
        if (!finished) {
            LOGGER.warn("gatehousemc.shutdown_timeout: providers did not finish shutting down within {}s; " +
                    "letting the server continue stopping.", CLOSE_TIMEOUT.getSeconds());
        }
    }

    /**
     * Closes this runtime the same way {@link #close()} does, but waits for teardown to actually
     * finish instead of abandoning it after {@link #CLOSE_TIMEOUT}. For callers like a config
     * reload that already run off the Minecraft server thread (so blocking here is harmless) and
     * that open a replacement runtime against the same database file before this one is closed:
     * letting the old teardown run unbounded in the background would leave two open connections
     * to that file for an unpredictable extra stretch, instead of the brief, bounded overlap this
     * gives you.
     */
    public void closeAndAwait() {
        closeNow();
    }

    /**
     * Runs {@code work} on a daemon thread and waits up to {@code timeout} for it to finish.
     * Returns {@code false} (leaving the thread running in the background) instead of blocking the
     * caller past the bound; a hung provider is abandoned, never allowed to hang the caller. Package
     * -private so the timeout behavior itself can be tested directly with a deliberately hanging
     * task, without needing a live JDA connection to reproduce a stuck shutdown.
     */
    static boolean runBounded(Runnable work, Duration timeout, String threadName) {
        Thread worker = new Thread(work, threadName);
        worker.setDaemon(true);
        worker.start();
        try {
            worker.join(timeout.toMillis());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return !worker.isAlive();
    }

    private void closeNow() {
        providers.forEach(ApprovalInterface::stop);
        if (outbox != null) outbox.close();
        if (worker != null) worker.close();
        shutdown(decisionExecutor);
        shutdown(commandExecutor);
        if (repository != null) {
            try { repository.close(); } catch (Exception ignored) { }
        }
    }

    private static void shutdown(ExecutorService executor) {
        if (executor == null) return;
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }
}
