package com.gatehousemc.platform.fabric.command;

import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandParser;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminResultRenderer;
import com.gatehousemc.application.admin.RequestReference;
import com.gatehousemc.application.chat.StaffChat;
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
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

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

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, Supplier<FabricRuntime> runtimeSupplier) {
        dispatcher.register(buildCommand(runtimeSupplier));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> buildCommand(
            Supplier<FabricRuntime> runtimeSupplier) {
        return CommandManager.literal("gatehouse")
                .requires(source -> FabricStaff.capability(source) != null)
                .executes(GatehouseCommands::help)
                .then(CommandManager.literal("help").executes(GatehouseCommands::help))
                .then(CommandManager.literal("requests")
                        .executes(context -> requests(context, runtimeSupplier, "pending"))
                        .then(CommandManager.argument("status", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSource.suggestMatching(
                                        new String[]{"pending", "resolving", "approved", "denied", "blocked", "all"}, builder))
                                .executes(context -> requests(context, runtimeSupplier,
                                        context.getArgument("status", String.class)))
                                .then(CommandManager.argument("page", IntegerArgumentType.integer(1))
                                        .executes(context -> requests(context, runtimeSupplier,
                                                context.getArgument("status", String.class))))))
                .then(referenceAction("show", AdminCommand.Kind.SHOW, runtimeSupplier, false, RequestStatus.values()))
                .then(referenceAction("approve", AdminCommand.Kind.APPROVE, runtimeSupplier, true, RequestStatus.PENDING))
                .then(referenceAction("deny", AdminCommand.Kind.DENY, runtimeSupplier, true, RequestStatus.PENDING))
                .then(referenceAction("block", AdminCommand.Kind.BLOCK, runtimeSupplier, true, RequestStatus.PENDING))
                .then(referenceAction("reopen", AdminCommand.Kind.REOPEN, runtimeSupplier, true,
                        RequestStatus.DENIED, RequestStatus.BLOCKED))
                .then(referenceAction("undo", AdminCommand.Kind.UNDO, runtimeSupplier, true, RequestStatus.APPROVED))
                .then(CommandManager.literal("unblock")
                        .then(CommandManager.argument("username", StringArgumentType.string())
                                .suggests((context, builder) -> suggestNames(builder, runtimeSupplier, RequestStatus.BLOCKED))
                                .executes(context -> executeText(context, runtimeSupplier,
                                        "unblock " + context.getArgument("username", String.class)))
                                .then(CommandManager.argument("reason", StringArgumentType.greedyString())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "unblock " + context.getArgument("username", String.class) + " "
                                                        + context.getArgument("reason", String.class))))))
                .then(CommandManager.literal("status").executes(context -> executeText(context, runtimeSupplier, "status")))
                .then(CommandManager.literal("reload").executes(context -> reload(context, runtimeSupplier)))
                .then(CommandManager.literal("provider")
                        .then(CommandManager.literal("status")
                                .executes(context -> executeText(context, runtimeSupplier, "provider status"))
                                .then(CommandManager.argument("provider", StringArgumentType.word())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "provider status " + context.getArgument("provider", String.class)))))
                        .then(CommandManager.literal("test")
                                .then(CommandManager.argument("provider", StringArgumentType.word())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "provider test " + context.getArgument("provider", String.class))))))
                .then(CommandManager.literal("setup")
                        .then(CommandManager.literal("status").executes(context -> executeText(context, runtimeSupplier, "setup status")))
                        .then(CommandManager.literal("discord").executes(context -> executeText(context, runtimeSupplier, "setup discord")))
                        .then(CommandManager.literal("telegram").executes(context -> executeText(context, runtimeSupplier, "setup telegram")))
                        .then(CommandManager.literal("bind")
                                .then(CommandManager.argument("provider", StringArgumentType.word())
                                        .then(CommandManager.argument("code", StringArgumentType.word())
                                                .executes(context -> executeText(context, runtimeSupplier,
                                                        "setup bind " + context.getArgument("provider", String.class) + " "
                                                                + context.getArgument("code", String.class))))))
                        .then(CommandManager.literal("cancel")
                                .then(CommandManager.argument("provider", StringArgumentType.word())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "setup cancel " + context.getArgument("provider", String.class))))))
                .then(CommandManager.literal("admin")
                        .then(CommandManager.literal("list")
                                .then(CommandManager.argument("provider", StringArgumentType.word())
                                        .executes(context -> executeText(context, runtimeSupplier,
                                                "admin list " + context.getArgument("provider", String.class)))))
                        .then(CommandManager.literal("add")
                                .then(CommandManager.argument("provider", StringArgumentType.word())
                                        .then(CommandManager.argument("principal", StringArgumentType.word())
                                                .then(CommandManager.argument("access", StringArgumentType.word())
                                                        .executes(context -> executeText(context, runtimeSupplier,
                                                                "admin add " + context.getArgument("provider", String.class) + " "
                                                                        + context.getArgument("principal", String.class) + " "
                                                                        + context.getArgument("access", String.class)))))))
                        .then(CommandManager.literal("remove")
                                .then(CommandManager.argument("provider", StringArgumentType.word())
                                        .then(CommandManager.argument("principal", StringArgumentType.word())
                                                .executes(context -> executeText(context, runtimeSupplier,
                                                        "admin remove " + context.getArgument("provider", String.class) + " "
                                                                + context.getArgument("principal", String.class)))))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> referenceAction(
            String name, AdminCommand.Kind kind, Supplier<FabricRuntime> supplier, boolean reasonAllowed,
            RequestStatus... applicable) {
        var request = CommandManager.argument("request", StringArgumentType.string())
                .suggests((context, builder) -> suggestNames(builder, supplier, applicable))
                .executes(context -> executeReference(context, supplier, kind, ""));
        if (reasonAllowed) {
            request.then(CommandManager.argument("reason", StringArgumentType.greedyString())
                    .executes(context -> executeReference(context, supplier, kind,
                            context.getArgument("reason", String.class))));
        }
        return CommandManager.literal(name).then(request);
    }

    /** Player names from the requests the action applies to. */
    private static CompletableFuture<Suggestions> suggestNames(SuggestionsBuilder builder, Supplier<FabricRuntime> supplier,
                                                               RequestStatus... statuses) {
        FabricRuntime runtime = supplier.get();
        if (runtime == null) return builder.buildFuture();
        return runtime.suggestNames(EnumSet.copyOf(List.of(statuses))).toCompletableFuture()
                .thenCompose(names -> CommandSource.suggestMatching(
                        names.stream().map(StringArgumentType::escapeIfRequired), builder));
    }

    private static int requests(CommandContext<ServerCommandSource> context, Supplier<FabricRuntime> supplier, String statusText) {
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

    private static int executeReference(CommandContext<ServerCommandSource> context, Supplier<FabricRuntime> supplier,
                                        AdminCommand.Kind kind, String reason) {
        try {
            return execute(context, supplier, AdminCommand.base(kind).withRequest(
                    RequestReference.parse(context.getArgument("request", String.class)), reason));
        } catch (IllegalArgumentException error) {
            return fail(context, error.getMessage());
        }
    }

    private static int executeText(CommandContext<ServerCommandSource> context, Supplier<FabricRuntime> supplier, String text) {
        AdminCommandResult parsed = AdminCommandParser.parse(text);
        if (!parsed.succeeded()) return fail(context, parsed.message());
        return execute(context, supplier, (AdminCommand) parsed.value().orElseThrow());
    }

    private static int execute(CommandContext<ServerCommandSource> context, Supplier<FabricRuntime> supplier,
                               AdminCommand command) {
        FabricRuntime runtime = supplier.get();
        ServerCommandSource source = context.getSource();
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
        boolean toPlayer = source.getEntity() instanceof ServerPlayerEntity;
        CompletableFuture<Void> answered = outcome.handle((result, error) -> CompletableFuture.runAsync(() -> {
                    if (error != null) source.sendError(Text.literal(Messages.get("command.decision_failed", safeMessage(error))));
                    else if (result.succeeded()) source.sendFeedback(() -> toPlayer
                            ? FabricChat.text(StaffChat.result(result, capability))
                            : Text.literal(AdminResultRenderer.render(result)), false);
                    else source.sendError(Text.literal(result.message()));
                }, source.getServer())).thenCompose(Function.identity()).toCompletableFuture();
        if (source.getName().equals("Rcon")) {
            // An RCON client reads its answer as soon as this method returns.
            long deadline = System.nanoTime() + RCON_WAIT_NANOS;
            source.getServer().runTasks(() -> answered.isDone() || System.nanoTime() - deadline > 0);
        }
        return 1;
    }

    private static int reload(CommandContext<ServerCommandSource> context, Supplier<FabricRuntime> supplier) {
        return executeText(context, supplier, "reload");
    }

    private static int help(CommandContext<ServerCommandSource> context) {
        return feedback(context, Messages.get("command.help"));
    }

    private static int feedback(CommandContext<ServerCommandSource> context, String message) {
        context.getSource().sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static int fail(CommandContext<ServerCommandSource> context, String message) {
        context.getSource().sendError(Text.literal(message == null || message.isBlank() ? "Invalid Gatehouse command" : message));
        return 0;
    }

    private static String safeMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
}
