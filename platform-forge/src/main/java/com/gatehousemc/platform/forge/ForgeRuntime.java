package com.gatehousemc.platform.forge;

import com.gatehousemc.application.DecisionService;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminCommandService;
import com.gatehousemc.application.GatehouseStatusService;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.domain.WhitelistRequest;
import com.gatehousemc.port.WorkflowRepository;
import com.gatehousemc.runtime.GatehouseRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;

public final class ForgeRuntime implements AutoCloseable {
    private final MinecraftServer server;
    private final GatehouseRuntime delegate;

    private ForgeRuntime(MinecraftServer server, GatehouseRuntime delegate) {
        this.server = server;
        this.delegate = delegate;
    }

    static ForgeRuntime start(MinecraftServer server, ModConfig config, Path configDir)
            throws IOException, SQLException {
        return new ForgeRuntime(server, GatehouseRuntime.start(config, new ForgeVanillaWhitelistAdapter(server),
                request -> ForgeStaff.announce(server, request, config.buttons()), configDir.resolve("config.json")));
    }

    static ForgeRuntime degraded(MinecraftServer server, ModConfig config) {
        return new ForgeRuntime(server, GatehouseRuntime.degraded(config));
    }

    public Component onWhitelistDenied(GameProfileIdentity profile) {
        return Component.literal(delegate.onWhitelistDenied(profile.toDomain()).message());
    }

    public DecisionService decisions() { return delegate.decisions(); }
    public AdminCommandService adminCommands() { return delegate.adminCommands(); }
    public GatehouseStatusService status() { return delegate.status(); }
    public WorkflowRepository repository() { return delegate.repository(); }
    public ModConfig config() { return delegate.config(); }
    public ExecutorService commandExecutor() { return delegate.commandExecutor(); }
    public int waitingRequests() { return delegate.waitingRequests(); }
    public CompletionStage<List<String>> suggestNames(Set<RequestStatus> statuses) { return delegate.suggestNames(statuses); }
    public int queueSize() { return delegate.queueSize(); }
    public boolean degraded() { return delegate.degraded(); }
    public void setReloadHandler(Supplier<java.util.concurrent.CompletionStage<AdminCommandResult>> handler) {
        delegate.setReloadHandler(handler);
    }
    public Optional<WhitelistRequest> find(UUID id) { return delegate.find(id); }
    public Optional<WhitelistRequest> active(String username) { return delegate.active(username); }
    MinecraftServer server() { return server; }

    @Override
    public void close() { delegate.close(); }

    public void closeAndAwait() { delegate.closeAndAwait(); }

    public record GameProfileIdentity(UUID uuid, String exactUsername) {
        public PlayerIdentity toDomain() { return PlayerIdentity.of(uuid, exactUsername); }
    }
}
