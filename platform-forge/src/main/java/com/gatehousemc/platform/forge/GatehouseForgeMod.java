package com.gatehousemc.platform.forge;

import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminCommandResultCode;
import com.gatehousemc.application.admin.ReloadResult;
import com.gatehousemc.config.ConfigLoader;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.libs.PrivateLibraries;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Mod(GatehouseForgeMod.MOD_ID)
public final class GatehouseForgeMod {
    public static final String MOD_ID = "gatehousemc";
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(GatehouseForgeMod.class);
    private static final ExecutorService STARTUP_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "gatehousemc-forge-startup");
        thread.setDaemon(true);
        return thread;
    });
    private static final AtomicBoolean STOPPING = new AtomicBoolean();
    private static final AtomicBoolean RELOADING = new AtomicBoolean();
    private static final Object RUNTIME_LOCK = new Object();
    private static volatile ForgeRuntime runtime;

    public GatehouseForgeMod() {
        // Nothing to do in singleplayer, so a client that ships this mod is left alone.
        if (!FMLEnvironment.dist.isDedicatedServer()) return;
        PrivateLibraries.useDirectory(FMLPaths.GAMEDIR.get().resolve("libraries").resolve(MOD_ID));
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::onPlayerJoined);
        MinecraftForge.EVENT_BUS.addListener(ForgeStaff::registerPermissions);
        MinecraftForge.EVENT_BUS.addListener(this::onServerStarted);
        MinecraftForge.EVENT_BUS.addListener(this::onServerStopping);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
    }

    private void onServerStarted(ServerStartedEvent event) {
        STOPPING.set(false);
        if (!event.getServer().getPlayerList().isUsingWhitelist()) {
            LOGGER.warn("The whitelist is off, so everyone can join and Gatehouse has nothing to do. "
                    + "Turn it on with: /whitelist on");
        }
        STARTUP_EXECUTOR.execute(() -> startRuntime(event.getServer(), FMLPaths.CONFIGDIR.get().resolve(MOD_ID)));
    }

    private static void startRuntime(net.minecraft.server.MinecraftServer server, Path configDir) {
        if (STOPPING.get()) return;
        ModConfig config = null;
        try {
            config = ConfigLoader.loadOrDefault(configDir);
            Messages.load(configDir, config.language());
            ForgeRuntime started = ForgeRuntime.start(server, config, configDir);
            started.setReloadHandler(GatehouseForgeMod::reloadAsync);
            synchronized (RUNTIME_LOCK) {
                if (STOPPING.get() || runtime != null) {
                    started.close();
                    return;
                }
                runtime = started;
            }
            LOGGER.info("GatehouseMC started: {}", config.redactedSummary());
        } catch (Exception | LinkageError error) {
            synchronized (RUNTIME_LOCK) {
                if (!STOPPING.get() && runtime == null) {
                    runtime = ForgeRuntime.degraded(server, config == null ? ModConfig.defaults(configDir) : config);
                    LOGGER.error("GatehouseMC could not start; whitelist requests are not being recorded", error);
                }
            }
        }
    }

    private void onServerStopping(ServerStoppingEvent event) {
        ForgeRuntime current;
        synchronized (RUNTIME_LOCK) {
            STOPPING.set(true);
            current = runtime;
            runtime = null;
        }
        if (current != null) current.close();
    }

    private void onPlayerJoined(PlayerEvent.PlayerLoggedInEvent event) {
        ForgeRuntime current = runtime;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ForgeStaff.refreshCommands(player);
        if (current != null) ForgeStaff.remind(player, current);
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        GatehouseForgeCommands.register(event.getDispatcher(), () -> runtime);
    }

    public static Component handleWhitelistDenial(GameProfile profile) {
        ForgeRuntime current = runtime;
        if (current == null) return Component.translatable("multiplayer.disconnect.not_whitelisted");
        try {
            if (!PlayerIdentity.isValidUsername(profile.getName())) {
                return Component.translatable("multiplayer.disconnect.not_whitelisted");
            }
            return current.onWhitelistDenied(new ForgeRuntime.GameProfileIdentity(profile.getId(), profile.getName()));
        } catch (Exception error) {
            LOGGER.warn("Whitelist denial handling failed for profile {}", profile, error);
            return Component.translatable("multiplayer.disconnect.not_whitelisted");
        }
    }

    public static ForgeRuntime runtime() { return runtime; }

    public static CompletionStage<AdminCommandResult> reloadAsync() {
        CompletableFuture<AdminCommandResult> result = new CompletableFuture<>();
        if (!RELOADING.compareAndSet(false, true)) {
            result.complete(AdminCommandResult.error(AdminCommandResultCode.INVALID_STATE,
                    "A Gatehouse reload is already in progress."));
            return result;
        }
        STARTUP_EXECUTOR.execute(() -> {
            try {
                ForgeRuntime current;
                synchronized (RUNTIME_LOCK) {
                    current = runtime;
                    if (current == null) {
                        result.complete(AdminCommandResult.error(AdminCommandResultCode.UNAVAILABLE,
                                "Gatehouse runtime is unavailable; reload cannot start."));
                        return;
                    }
                }
                Path configDir = FMLPaths.CONFIGDIR.get().resolve(MOD_ID);
                ForgeRuntime started = null;
                boolean installed = false;
                try {
                    ModConfig next = ConfigLoader.loadOrDefault(configDir);
                    if (current.repository() != null
                            && !samePath(current.config().database().path(), next.database().path())) {
                        LOGGER.warn("Config reload rejected: database.path changes require a server restart");
                        result.complete(AdminCommandResult.error(AdminCommandResultCode.INVALID_ARGUMENT,
                                "database.path changes require a server restart"));
                        return;
                    }
                    started = ForgeRuntime.start(current.server(), next, configDir);
                    started.setReloadHandler(GatehouseForgeMod::reloadAsync);
                    synchronized (RUNTIME_LOCK) {
                        if (STOPPING.get()) {
                            started.close();
                            result.complete(AdminCommandResult.error(AdminCommandResultCode.UNAVAILABLE,
                                    "Gatehouse server is stopping."));
                            return;
                        }
                        runtime = started;
                        installed = true;
                    }
                    Messages.load(configDir, next.language());
                    // closeAndAwait(), not close(): this runs on STARTUP_EXECUTOR, off the Minecraft
                    // main thread, so blocking here is fine -- and it matters, because `started`
                    // already opened a new connection to the same database file above. close()'s
                    // bounded abandon-on-timeout (needed for the server-stop path) would let that
                    // overlap run unbounded in the background instead of ending here.
                    current.closeAndAwait();
                    LOGGER.info("GatehouseMC configuration reloaded: {}", next.redactedSummary());
                    result.complete(ReloadResult.done());
                } catch (Exception | LinkageError error) {
                    if (started != null && !installed) started.close();
                    Messages.load(configDir, current.config().language());
                    LOGGER.error("Config reload failed; keeping the current GatehouseMC runtime", error);
                    result.complete(AdminCommandResult.error(AdminCommandResultCode.FAILED,
                            error instanceof IllegalArgumentException
                                    ? "Reload failed, nothing was changed: " + error.getMessage()
                                    : "Reload failed, nothing was changed. The server log has the details."));
                }
            } finally {
                RELOADING.set(false);
            }
        });
        return result;
    }

    private static boolean samePath(Path left, Path right) {
        return Objects.equals(left.toAbsolutePath().normalize(), right.toAbsolutePath().normalize());
    }
}
