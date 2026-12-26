package com.gatehousemc.platform.fabric;

import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.chat.ChatText;
import com.gatehousemc.application.chat.StaffChat;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.WhitelistRequest;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;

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
    public static AdminCapability capability(CommandSourceStack source) {
        ModConfig.Minecraft levels = levels();
        if (allowed(source, "manage", levels.managePermissionLevel())) return AdminCapability.MANAGE;
        if (allowed(source, "decide", levels.decisionPermissionLevel())) return AdminCapability.DECIDE;
        return allowed(source, "view", levels.viewPermissionLevel()) ? AdminCapability.VIEW : null;
    }

    private static boolean allowed(CommandSourceStack source, String node, int level) {
        return Permissions.check(source, GatehouseMod.MOD_ID + "." + node, level);
    }

    public static AdminPrincipal principal(CommandSourceStack source, AdminCapability capability) {
        String who = source.getEntity() == null ? "console" : source.getEntity().getStringUUID();
        return new AdminPrincipal("minecraft", "access:" + capability + ":" + who, source.getTextName());
    }

    /** Called from the persistence worker, so it hops to the server thread before touching players. */
    static void announce(MinecraftServer server, WhitelistRequest request, ModConfig.Buttons buttons) {
        ChatText chat = StaffChat.newRequest(request, buttons);
        server.execute(() -> {
            Component message = FabricChat.text(chat);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (canDecide(player)) player.sendSystemMessage(message);
            }
        });
    }

    static void remind(ServerPlayer player, FabricRuntime runtime) {
        int waiting = runtime.waitingRequests();
        if (waiting > 0 && runtime.config().minecraft().notifyStaff()
                && runtime.config().minecraft().remindStaffOnJoin() && canDecide(player)) {
            player.sendSystemMessage(FabricChat.text(StaffChat.waiting(waiting)));
        }
    }

    private static boolean canDecide(ServerPlayer player) {
        AdminCapability capability = capability(player.createCommandSourceStack());
        return capability != null && capability.includes(AdminCapability.DECIDE);
    }
}
