package com.gatehousemc.platform.fabric;

import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.chat.ChatText;
import com.gatehousemc.application.chat.StaffChat;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.WhitelistRequest;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/**
 * Who counts as staff. Checks go through the Fabric Permissions API, so LuckPerms and similar mods
 * can grant {@code gatehousemc.view}, {@code gatehousemc.decide}, and {@code gatehousemc.manage}.
 * Without such a mod the configured operator levels apply.
 */
public final class FabricStaff {
    private FabricStaff() {}

    private static ModConfig.Minecraft levels() {
        FabricRuntime runtime = GatehouseMod.runtime();
        return runtime == null ? new ModConfig.Minecraft(2, 3, 4) : runtime.config().minecraft();
    }

    /** The highest access this command source has, or null for none. */
    public static AdminCapability capability(ServerCommandSource source) {
        ModConfig.Minecraft levels = levels();
        if (allowed(source, "manage", levels.managePermissionLevel())) return AdminCapability.MANAGE;
        if (allowed(source, "decide", levels.decisionPermissionLevel())) return AdminCapability.DECIDE;
        return allowed(source, "view", levels.viewPermissionLevel()) ? AdminCapability.VIEW : null;
    }

    private static boolean allowed(ServerCommandSource source, String node, int level) {
        return Permissions.check(source, GatehouseMod.MOD_ID + "." + node, level);
    }

    public static AdminPrincipal principal(ServerCommandSource source, AdminCapability capability) {
        String who = source.getEntity() == null ? "console" : source.getEntity().getUuidAsString();
        return new AdminPrincipal("minecraft", "access:" + capability + ":" + who, source.getName());
    }

    /** Called from the persistence worker, so it hops to the server thread before touching players. */
    static void announce(MinecraftServer server, WhitelistRequest request) {
        ChatText chat = StaffChat.newRequest(request);
        server.execute(() -> {
            Text message = FabricChat.text(chat);
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (canDecide(player)) player.sendMessage(message);
            }
        });
    }

    static void remind(ServerPlayerEntity player, FabricRuntime runtime) {
        int waiting = runtime.waitingRequests();
        if (waiting > 0 && runtime.config().minecraft().notifyStaff() && canDecide(player)) {
            player.sendMessage(FabricChat.text(StaffChat.waiting(waiting)));
        }
    }

    private static boolean canDecide(ServerPlayerEntity player) {
        AdminCapability capability = capability(player.getCommandSource());
        return capability != null && capability.includes(AdminCapability.DECIDE);
    }
}
