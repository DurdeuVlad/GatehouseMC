package com.gatehousemc.platform.neoforge;

import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.chat.ChatText;
import com.gatehousemc.application.chat.StaffChat;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.domain.WhitelistRequest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.util.function.ToIntFunction;

/**
 * Who counts as staff. Players are checked through the loader's permission API, so LuckPerms and
 * similar mods can grant {@code gatehousemc.view}, {@code gatehousemc.decide}, and
 * {@code gatehousemc.manage}. Without such a mod the configured operator levels apply.
 */
final class NeoForgeStaff {
    private static final PermissionNode<Boolean> VIEW = node("view", ModConfig.Minecraft::viewPermissionLevel);
    private static final PermissionNode<Boolean> DECIDE = node("decide", ModConfig.Minecraft::decisionPermissionLevel);
    private static final PermissionNode<Boolean> MANAGE = node("manage", ModConfig.Minecraft::managePermissionLevel);

    private NeoForgeStaff() {}

    static void registerPermissions(PermissionGatherEvent.Nodes event) {
        event.addNodes(VIEW, DECIDE, MANAGE);
    }

    private static PermissionNode<Boolean> node(String name, ToIntFunction<ModConfig.Minecraft> level) {
        return new PermissionNode<>(GatehouseNeoForgeMod.MOD_ID, name, PermissionTypes.BOOLEAN,
                (player, uuid, context) -> player != null && hasLevel(player.permissions(), level.applyAsInt(levels())));
    }

    private static ModConfig.Minecraft levels() {
        NeoForgeRuntime runtime = GatehouseNeoForgeMod.runtime();
        return runtime == null ? new ModConfig.Minecraft(2, 3, 4) : runtime.config().minecraft();
    }

    private static boolean hasLevel(PermissionSet permissions, int level) {
        return permissions.hasPermission(new Permission.HasCommandLevel(PermissionLevel.byId(level)));
    }

    /** The highest access this command source has, or null for none. */
    static AdminCapability capability(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer player ? capability(player) : capabilityByLevel(source);
    }

    private static AdminCapability capabilityByLevel(CommandSourceStack source) {
        ModConfig.Minecraft levels = levels();
        if (hasLevel(source.permissions(), levels.managePermissionLevel())) return AdminCapability.MANAGE;
        if (hasLevel(source.permissions(), levels.decisionPermissionLevel())) return AdminCapability.DECIDE;
        return hasLevel(source.permissions(), levels.viewPermissionLevel()) ? AdminCapability.VIEW : null;
    }

    static AdminCapability capability(ServerPlayer player) {
        if (isJoining(player)) return capabilityByLevel(player.createCommandSourceStack());
        if (PermissionAPI.getPermission(player, MANAGE)) return AdminCapability.MANAGE;
        if (PermissionAPI.getPermission(player, DECIDE)) return AdminCapability.DECIDE;
        return PermissionAPI.getPermission(player, VIEW) ? AdminCapability.VIEW : null;
    }

    /**
     * True while the server builds the first command list of a player. Permission mods do not know the
     * player yet: LuckPerms for NeoForge 1.21.1 throws, and the player could not join.
     */
    private static boolean isJoining(ServerPlayer player) {
        return player.level().getServer().getPlayerList().getPlayer(player.getUUID()) == null;
    }

    /** The first command list only knew operator levels. Sends it again when the permission mod says something else. */
    static void refreshCommands(ServerPlayer player) {
        boolean shown = capabilityByLevel(player.createCommandSourceStack()) != null;
        if (shown != (capability(player) != null)) player.level().getServer().getCommands().sendCommands(player);
    }

    static AdminPrincipal principal(CommandSourceStack source, AdminCapability capability) {
        String who = source.getEntity() == null ? "console" : source.getEntity().getStringUUID();
        return new AdminPrincipal("minecraft", "access:" + capability + ":" + who, source.getTextName());
    }

    /** Called from the persistence worker, so it hops to the server thread before touching players. */
    static void announce(MinecraftServer server, WhitelistRequest request, ModConfig.Buttons buttons) {
        ChatText chat = StaffChat.newRequest(request, buttons);
        server.execute(() -> {
            Component message = NeoForgeChat.component(chat);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (canDecide(player)) player.sendSystemMessage(message);
            }
        });
    }

    static void remind(ServerPlayer player, NeoForgeRuntime runtime) {
        int waiting = runtime.waitingRequests();
        if (waiting > 0 && runtime.config().minecraft().notifyStaff()
                && runtime.config().minecraft().remindStaffOnJoin() && canDecide(player)) {
            player.sendSystemMessage(NeoForgeChat.component(StaffChat.waiting(waiting)));
        }
    }

    private static boolean canDecide(ServerPlayer player) {
        AdminCapability capability = capability(player);
        return capability != null && capability.includes(AdminCapability.DECIDE);
    }
}
