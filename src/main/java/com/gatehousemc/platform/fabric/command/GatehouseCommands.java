package com.gatehousemc.platform.fabric.command;

import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandParser;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminResultRenderer;
import com.gatehousemc.application.admin.RequestReference;
import com.gatehousemc.application.admin.SettingsService;
import com.gatehousemc.application.chat.StaffChat;
import com.gatehousemc.config.Settings;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.platform.fabric.FabricChat;
import com.gatehousemc.platform.fabric.FabricRuntime;
import com.gatehousemc.platform.fabric.FabricStaff;
import com.gatehousemc.platform.fabric.GatehouseMod;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.function.Supplier;

/** Fabric's transport adapter for the shared Gatehouse command model. */
public final class GatehouseCommands {
    private static final long RCON_WAIT_NANOS = java.util.concurrent.TimeUnit.SECONDS.toNanos(3);

    private GatehouseCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Supplier<FabricRuntime> runtimeSupplier) {
        dispatcher.register(buildCommand(runtimeSupplier));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildCommand(
            Supplier<FabricRuntime> runtimeSupplier) {
        return Commands.literal("gatehouse")
                .requires(source -> FabricStaff.capability(source) != null)
                .executes(GatehouseCommands::help)
                .then(Commands.literal("help").executes(GatehouseCommands::help))
                .then(Commands.literal("requests")
                        .executes(context -> requests(context, runtimeSupplier, "pending"))
                        .then(Commands.argument("status", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        new String[]{"pending", "resolving", "approved", "denied", "blocked", "all"}, builder))
                                .executes(context -> requests(context, runtimeSupplier,
                                        context.getArgument("status", String.class)))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(context -> requests(context, runtimeSupplier,
                                                context.getArgument("status", String.class))))))
                .then(referenceAction("show", AdminCommand.Kind.SHOW, runtimeSupplier, false, RequestStatus.values()))
                .then(referenceAction("approve", AdminCommand.Kind.APPROVE, runtimeSupplier, true, RequestStatus.PENDING))
                .then(referenceAction("deny", AdminCommand.Kind.DENY, runtimeSupplier, true, RequestStatus.PENDING))
                .then(referenceAction("block", AdminCommand.Kind.BLOCK, runtimeSupplier, true, RequestStatus.PENDING))
                .then(referenceAction("reopen", AdminCommand.Kind.REOPEN, runtimeSupplier, true,
                        RequestStatus.DENIED, RequestStatus.BLOCKED))
                .then(referenceAction("undo", AdminCommand.Kind.UNDO, runtimeSupplier, true, RequestStatus.APPROVED))
                .then(Commands.literal("unblock")
                        .then(Commands.argument("username", StringArgumentType.string())
                                .suggests((context, builder) -> suggestNames(builder, runtimeSupplier, RequestStatus.BLOCKED))
                                .executes(context -> executeText(context, runtimeSupplier,
                                        "unblock " + context.getArgument("username", String.class)))
                                .then(Commands.argument("reason", StringArgumentType.greedyString())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "unblock " + context.getArgument("username", String.class) + " "
                                                        + context.getArgument("reason", String.class))))))
                .then(Commands.literal("status").executes(context -> executeText(context, runtimeSupplier, "status")))
                .then(Commands.literal("reload").executes(context -> reload(context, runtimeSupplier)))
                .then(Commands.literal("provider")
                        .then(Commands.literal("status")
                                .executes(context -> executeText(context, runtimeSupplier, "provider status"))
                                .then(Commands.argument("provider", StringArgumentType.word())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "provider status " + context.getArgument("provider", String.class)))))
                        .then(Commands.literal("test")
                                .then(Commands.argument("provider", StringArgumentType.word())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "provider test " + context.getArgument("provider", String.class))))))
                .then(configCommands(runtimeSupplier))
                .then(Commands.literal("setup")
                        .then(Commands.literal("status").executes(context -> executeText(context, runtimeSupplier, "setup status")))
                        .then(Commands.literal("discord").executes(context -> executeText(context, runtimeSupplier, "setup discord")))
                        .then(Commands.literal("telegram").executes(context -> executeText(context, runtimeSupplier, "setup telegram")))
                        .then(Commands.literal("bind")
                                .then(Commands.argument("provider", StringArgumentType.word())
                                        .then(Commands.argument("code", StringArgumentType.word())
                                                .executes(context -> executeText(context, runtimeSupplier,
                                                        "setup bind " + context.getArgument("provider", String.class) + " "
                                                                + context.getArgument("code", String.class))))))
                        .then(Commands.literal("cancel")
                                .then(Commands.argument("provider", StringArgumentType.word())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "setup cancel " + context.getArgument("provider", String.class))))))
                .then(Commands.literal("admin")
                        .then(Commands.literal("list")
                                .then(Commands.argument("provider", StringArgumentType.word())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "admin list " + context.getArgument("provider", String.class)))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("provider", StringArgumentType.word())
                                        .then(Commands.argument("principal", StringArgumentType.word())
                                                .then(Commands.argument("access", StringArgumentType.word())
                                                        .executes(context -> executeText(context, runtimeSupplier,
                                                                "admin add " + context.getArgument("provider", String.class) + " "
                                                                        + context.getArgument("principal", String.class) + " "
                                                                        + context.getArgument("access", String.class)))))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("provider", StringArgumentType.word())
                                        .then(Commands.argument("principal", StringArgumentType.word())
                                                .executes(context -> executeText(context, runtimeSupplier,
                                                        "admin remove " + context.getArgument("provider", String.class) + " "
                                                                + context.getArgument("principal", String.class)))))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> referenceAction(
            String name, AdminCommand.Kind kind, Supplier<FabricRuntime> supplier, boolean reasonAllowed,
            RequestStatus... applicable) {
        var request = Commands.argument("request", StringArgumentType.string())
                .suggests((context, builder) -> suggestNames(builder, supplier, applicable))
                .executes(context -> executeReference(context, supplier, kind, ""));
        if (reasonAllowed) {
            request.then(Commands.argument("reason", StringArgumentType.greedyString())
                    .executes(context -> executeReference(context, supplier, kind,
                            context.getArgument("reason", String.class))));
        }
        return Commands.literal(name).then(request);
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> configCommands(
            Supplier<FabricRuntime> supplier) {
        return Commands.literal("config")
                .executes(context -> config(context, supplier, AdminCommand.Kind.CONFIG_LIST))
                .then(Commands.literal("list")
                        .executes(context -> config(context, supplier, AdminCommand.Kind.CONFIG_LIST))
                        .then(Commands.argument("setting", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    builder.suggest("text");
                                    return SharedSuggestionProvider.suggest(Settings.sections(), builder);
                                })
                                .executes(context -> config(context, supplier, AdminCommand.Kind.CONFIG_LIST))))
                .then(Commands.literal("get").then(setting(AdminCommand.Kind.CONFIG_GET, supplier)))
                .then(Commands.literal("reset").then(setting(AdminCommand.Kind.CONFIG_RESET, supplier)))
                .then(Commands.literal("set").then(settingWithValue(AdminCommand.Kind.CONFIG_SET, supplier)))
                .then(Commands.literal("add").then(settingWithValue(AdminCommand.Kind.CONFIG_ADD, supplier)))
                .then(Commands.literal("remove").then(settingWithValue(AdminCommand.Kind.CONFIG_REMOVE, supplier)));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> setting(
            AdminCommand.Kind kind, Supplier<FabricRuntime> supplier) {
        return Commands.argument("setting", StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(SettingsService.keys(kind), builder))
                .executes(context -> config(context, supplier, kind));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> settingWithValue(
            AdminCommand.Kind kind, Supplier<FabricRuntime> supplier) {
        return setting(kind, supplier).then(Commands.argument("value", StringArgumentType.greedyString())
                .suggests((context, builder) -> {
                    FabricRuntime runtime = supplier.get();
                    return SharedSuggestionProvider.suggest(SettingsService.suggestions(
                            runtime == null ? null : runtime.config(), kind, context.getArgument("setting", String.class)), builder);
                })
                .executes(context -> config(context, supplier, kind)));
    }

    private static int config(CommandContext<CommandSourceStack> context, Supplier<FabricRuntime> supplier,
                              AdminCommand.Kind kind) {
        return execute(context, supplier, AdminCommand.config(kind, optional(context, "setting"), optional(context, "value")));
    }

    private static String optional(CommandContext<CommandSourceStack> context, String argument) {
        try {
            return context.getArgument(argument, String.class);
        } catch (IllegalArgumentException missing) {
            return null;
        }
    }

    /** Player names from the requests the action applies to. */
    private static CompletableFuture<Suggestions> suggestNames(SuggestionsBuilder builder, Supplier<FabricRuntime> supplier,
                                                               RequestStatus... statuses) {
        FabricRuntime runtime = supplier.get();
        if (runtime == null) return builder.buildFuture();
        return runtime.suggestNames(EnumSet.copyOf(List.of(statuses))).toCompletableFuture()
                .thenCompose(names -> SharedSuggestionProvider.suggest(
                        names.stream().map(StringArgumentType::escapeIfRequired), builder));
    }

    private static int requests(CommandContext<CommandSourceStack> context, Supplier<FabricRuntime> supplier, String statusText) {
        try {
            int page = 1;
            try { page = context.getArgument("page", Integer.class); } catch (IllegalArgumentException ignored) { }
            RequestStatus status = statusText.equalsIgnoreCase("all") ? null
                    : RequestStatus.valueOf(statusText.toUpperCase(Locale.ROOT));
            return execute(context, supplier, AdminCommand.base(AdminCommand.Kind.REQUESTS).withStatus(status, page));
        } catch (IllegalArgumentException error) {
            return fail(context, "Invalid request status or page: " + error.getMessage());
        }
    }

    private static int executeReference(CommandContext<CommandSourceStack> context, Supplier<FabricRuntime> supplier,
                                        AdminCommand.Kind kind, String reason) {
        try {
            return execute(context, supplier, AdminCommand.base(kind).withRequest(
                    RequestReference.parse(context.getArgument("request", String.class)), reason));
        } catch (IllegalArgumentException error) {
            return fail(context, error.getMessage());
        }
    }

    private static int executeText(CommandContext<CommandSourceStack> context, Supplier<FabricRuntime> supplier, String text) {
        AdminCommandResult parsed = AdminCommandParser.parse(text);
        if (!parsed.succeeded()) return fail(context, parsed.message());
        return execute(context, supplier, (AdminCommand) parsed.value().orElseThrow());
    }

    private static int execute(CommandContext<CommandSourceStack> context, Supplier<FabricRuntime> supplier,
                               AdminCommand command) {
        FabricRuntime runtime = supplier.get();
        CommandSourceStack source = context.getSource();
        AdminCapability capability = FabricStaff.capability(source);
        if (capability == null) return fail(context, Messages.get("provider.not_authorized"));
        boolean ready = runtime != null && runtime.adminCommands() != null && runtime.commandExecutor() != null;
        CompletionStage<AdminCommandResult> outcome;
        if (ready) {
            outcome = CompletableFuture.supplyAsync(() -> runtime.adminCommands()
                    .execute(command, FabricStaff.principal(source, capability)), runtime.commandExecutor())
                    .thenCompose(Function.identity());
        } else if (runtime != null && command.kind() == AdminCommand.Kind.RELOAD && capability == AdminCapability.MANAGE) {
            // Startup failed, usually because of a typo in config.json. A reload is the way back.
            outcome = GatehouseMod.reloadAsync();
        } else {
            return fail(context, Messages.get(runtime == null ? "command.not_available" : "command.start_failed"));
        }
        boolean toPlayer = source.getEntity() instanceof ServerPlayer;
        CompletableFuture<Void> answered = outcome.handle((result, error) -> CompletableFuture.runAsync(() -> {
                    if (error != null) source.sendFailure(Component.literal(Messages.get("command.decision_failed", safeMessage(error))));
                    else if (result.succeeded()) source.sendSuccess(() -> toPlayer
                            ? FabricChat.text(StaffChat.result(result, capability, runtime.config().buttons()))
                            : Component.literal(AdminResultRenderer.render(result)), false);
                    else source.sendFailure(Component.literal(result.message()));
                }, source.getServer())).thenCompose(Function.identity()).toCompletableFuture();
        if (source.getTextName().equals("Rcon")) {
            // An RCON client reads its answer as soon as this method returns.
            long deadline = System.nanoTime() + RCON_WAIT_NANOS;
            source.getServer().managedBlock(() -> answered.isDone() || System.nanoTime() - deadline > 0);
        }
        return 1;
    }

    private static int reload(CommandContext<CommandSourceStack> context, Supplier<FabricRuntime> supplier) {
        return executeText(context, supplier, "reload");
    }

    private static int help(CommandContext<CommandSourceStack> context) {
        return feedback(context, Messages.get("command.help"));
    }

    private static int feedback(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendFailure(Component.literal(message == null || message.isBlank() ? "Invalid Gatehouse command" : message));
        return 0;
    }

    private static String safeMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
}
