package com.gatehousemc.platform.fabric;

import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.port.VanillaWhitelistPort;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.UserWhiteListEntry;

import java.util.concurrent.CompletableFuture;

public final class FabricVanillaWhitelistAdapter implements VanillaWhitelistPort {
    private final MinecraftServer server;

    public FabricVanillaWhitelistAdapter(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public CompletableFuture<Boolean> isWhitelisted(PlayerIdentity identity) {
        return onServerThread(() -> {
            boolean allowed = server.getPlayerList().getWhiteList().isWhiteListed(profile(identity));
            if (!allowed && server.usesAuthentication()) {
                allowed = server.getPlayerList().getWhiteList().isWhiteListed(new GameProfile(identity.uuid(), identity.exactUsername()));
            }
            return allowed;
        });
    }

    @Override
    public CompletableFuture<Void> addExactProfile(PlayerIdentity identity) {
        return onServerThread(() -> {
            server.getPlayerList().getWhiteList().add(new UserWhiteListEntry(profile(identity)));
            return null;
        });
    }

    @Override
    public CompletableFuture<Void> removeExactProfile(PlayerIdentity identity) {
        return onServerThread(() -> {
            server.getPlayerList().getWhiteList().remove(profile(identity));
            if (server.usesAuthentication()) {
                server.getPlayerList().getWhiteList().remove(new GameProfile(identity.uuid(), identity.exactUsername()));
            }
            return null;
        });
    }

    private GameProfile profile(PlayerIdentity identity) {
        // Only requests recorded by Gatehouse 1.2 on an online-mode server lack the real UUID.
        if (identity.origin() == PlayerIdentity.Origin.OFFLINE && server.usesAuthentication() && server.getProfileCache() != null) {
            java.util.Optional<GameProfile> cached = server.getProfileCache().get(identity.exactUsername());
            if (cached.isPresent()) {
                return cached.get();
            }
        }
        return new GameProfile(identity.uuid(), identity.exactUsername());
    }

    private <T> CompletableFuture<T> onServerThread(java.util.function.Supplier<T> action) {
        CompletableFuture<T> result = new CompletableFuture<>();
        server.execute(() -> {
            try {
                result.complete(action.get());
            } catch (Throwable error) {
                result.completeExceptionally(error);
            }
        });
        return result;
    }
}
