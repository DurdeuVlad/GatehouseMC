package com.gatehousemc.platform.neoforge;

import com.gatehousemc.application.admin.AdminCapability;
import com.gatehousemc.application.admin.AdminCommand;
import com.gatehousemc.application.admin.AdminCommandResult;
import com.gatehousemc.application.admin.AdminCommandParser;
import com.gatehousemc.application.admin.AdminResultRenderer;
import com.gatehousemc.application.admin.RequestReference;
import com.gatehousemc.application.chat.StaffChat;
import com.gatehousemc.domain.DecisionAction;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.i18n.Messages;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.function.Supplier;

public final class GatehouseNeoForgeCommands {
    private static final long RCON_WAIT_NANOS = java.util.concurrent.TimeUnit.SECONDS.toNanos(3);

    private GatehouseNeoForgeCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                 Supplier<NeoForgeRuntime> runtimeSupplier) {
        dispatcher.register(build("gatehouse", runtimeSupplier));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> build(
            String name, Supplier<NeoForgeRuntime> supplier) {
        return Commands.literal(name)
                .requires(source -> NeoForgeStaff.capability(source) != null)
                .executes(context -> help(context))
                .then(Commands.literal("help").executes(context -> help(context)))
                .then(Commands.literal("requests")
                        .executes(context -> list(context, supplier, "pending", 1))
                        .then(Commands.argument("status", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        new String[]{"pending", "resolving", "approved", "denied", "blocked", "all"}, builder))
                                .executes(context -> list(context, supplier, context.getArgument("status", String.class), 1))
                                .then(Commands.argument("page", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                        .executes(context -> list(context, supplier, context.getArgument("status", String.class),
                                                context.getArgument("page", Integer.class))))))
                .then(Commands.literal("show")
                        .then(requestArgument(supplier, RequestStatus.values())
                                .executes(context -> show(context, supplier))))
                .then(decision("approve", DecisionAction.APPROVE, supplier))
                .then(decision("deny", DecisionAction.DENY, supplier))
                .then(decision("block", DecisionAction.BLOCK, supplier))
                .then(reopen(supplier))
                .then(decision("undo", DecisionAction.UNDO, supplier))
                .then(Commands.literal("unblock")
                        .then(Commands.argument("username", StringArgumentType.string())
                                .suggests((context, builder) -> suggestNames(builder, supplier, RequestStatus.BLOCKED))
                                .executes(context -> unblock(context, supplier, ""))
                                .then(Commands.argument("reason", StringArgumentType.greedyString())
                                        .executes(context -> unblock(context, supplier,
                                                context.getArgument("reason", String.class))))))
                .then(Commands.literal("status").executes(context -> executeText(context, supplier, "status")))
                .then(Commands.literal("reload").executes(context -> executeText(context, supplier, "reload")))
                .then(providerCommands(supplier))
                .then(setupCommands(supplier))
                .then(adminCommands(supplier));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> providerCommands(
            Supplier<NeoForgeRuntime> supplier) {
        var root = Commands.literal("provider");
        root.then(Commands.literal("status").executes(context -> executeText(context, supplier, "provider status"))
                .then(Commands.argument("provider", StringArgumentType.word())
                        .executes(context -> executeText(context, supplier, "provider status "
                                + context.getArgument("provider", String.class)))));
        root.then(Commands.literal("test").then(Commands.argument("provider", StringArgumentType.word())
                .executes(context -> executeText(context, supplier, "provider test "
                        + context.getArgument("provider", String.class)))));
        return root;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> setupCommands(
            Supplier<NeoForgeRuntime> supplier) {
        var root = Commands.literal("setup");
        root.then(Commands.literal("status").executes(context -> executeText(context, supplier, "setup status")));
        root.then(Commands.literal("discord").executes(context -> executeText(context, supplier, "setup discord")));
        root.then(Commands.literal("telegram").executes(context -> executeText(context, supplier, "setup telegram")));
        root.then(Commands.literal("bind").then(Commands.argument("provider", StringArgumentType.word())
                .then(Commands.argument("code", StringArgumentType.word())
                        .executes(context -> executeText(context, supplier, "setup bind "
                                + context.getArgument("provider", String.class) + " "
                                + context.getArgument("code", String.class))))));
        root.then(Commands.literal("cancel").then(Commands.argument("provider", StringArgumentType.word())
                .executes(context -> executeText(context, supplier, "setup cancel "
                        + context.getArgument("provider", String.class)))));
        return root;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> adminCommands(
            Supplier<NeoForgeRuntime> supplier) {
        var root = Commands.literal("admin");
        root.then(Commands.literal("list").then(Commands.argument("provider", StringArgumentType.word())
                .executes(context -> executeText(context, supplier, "admin list "
                        + context.getArgument("provider", String.class)))));
        root.then(Commands.literal("add")
                .then(Commands.argument("provider", StringArgumentType.word())
                        .then(Commands.argument("principal", StringArgumentType.word())
                                .then(Commands.argument("access", StringArgumentType.word())
                                        .executes(context -> executeText(context, supplier, "admin add "
                                                + context.getArgument("provider", String.class) + " "
                                                + context.getArgument("principal", String.class) + " "
                                                + context.getArgument("access", String.class)))))));
        root.then(Commands.literal("remove")
                .then(Commands.argument("provider", StringArgumentType.word())
                        .then(Commands.argument("principal", StringArgumentType.word())
                                .executes(context -> executeText(context, supplier, "admin remove "
                                        + context.getArgument("provider", String.class) + " "
                                        + context.getArgument("principal", String.class))))));
        return root;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> decision(
            String name, DecisionAction action, Supplier<NeoForgeRuntime> supplier) {
        RequestStatus applicable = action == DecisionAction.UNDO ? RequestStatus.APPROVED : RequestStatus.PENDING;
        return Commands.literal(name)
                .then(requestArgument(supplier, applicable)
                        .executes(context -> decide(context, supplier, action, ""))
                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                .executes(context -> decide(context, supplier, action,
                                        context.getArgument("reason", String.class)))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> reopen(
            Supplier<NeoForgeRuntime> supplier) {
        return Commands.literal("reopen")
                .then(requestArgument(supplier, RequestStatus.DENIED, RequestStatus.BLOCKED)
                        .executes(context -> reopen(context, supplier, ""))
                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                .executes(context -> reopen(context, supplier,
                                        context.getArgument("reason", String.class)))));
    }

    /** A player name or request id, completed from requests the action applies to. */
    private static RequiredArgumentBuilder<CommandSourceStack, String> requestArgument(
            Supplier<NeoForgeRuntime> supplier, RequestStatus... statuses) {
        return Commands.argument("request", StringArgumentType.string())
                .suggests((context, builder) -> suggestNames(builder, supplier, statuses));
    }

    private static CompletableFuture<Suggestions> suggestNames(SuggestionsBuilder builder, Supplier<NeoForgeRuntime> supplier,
                                                               RequestStatus... statuses) {
        NeoForgeRuntime runtime = supplier.get();
        if (runtime == null) return builder.buildFuture();
        return runtime.suggestNames(EnumSet.copyOf(List.of(statuses))).toCompletableFuture()
                .thenCompose(names -> SharedSuggestionProvider.suggest(
                        names.stream().map(StringArgumentType::escapeIfRequired), builder));
    }

    private static int list(CommandContext<CommandSourceStack> context, Supplier<NeoForgeRuntime> supplier,
                             String status, int page) {
        try {
            return execute(context, supplier, AdminCommand.base(AdminCommand.Kind.REQUESTS)
                    .withStatus(parseStatus(status).orElse(null), page));
        } catch (IllegalArgumentException error) { return fail(context, error.getMessage()); }
    }

    private static int help(CommandContext<CommandSourceStack> context) {
        context.getSource().sendSuccess(() -> Component.literal(Messages.get("command.help")), false);
        return 1;
    }

    private static int show(CommandContext<CommandSourceStack> context, Supplier<NeoForgeRuntime> supplier) {
        try {
            return execute(context, supplier, AdminCommand.base(AdminCommand.Kind.SHOW)
                    .withRequest(RequestReference.parse(context.getArgument("request", String.class)), null));
        } catch (IllegalArgumentException error) { return fail(context, error.getMessage()); }
    }

    private static int decide(CommandContext<CommandSourceStack> context, Supplier<NeoForgeRuntime> supplier,
                               DecisionAction action, String reason) {
        try {
            AdminCommand.Kind kind = switch (action) {
                case APPROVE -> AdminCommand.Kind.APPROVE;
                case DENY -> AdminCommand.Kind.DENY;
                case BLOCK -> AdminCommand.Kind.BLOCK;
                case UNDO -> AdminCommand.Kind.UNDO;
            };
            return execute(context, supplier, AdminCommand.base(kind)
                    .withRequest(RequestReference.parse(context.getArgument("request", String.class)), reason));
        } catch (IllegalArgumentException error) { return fail(context, error.getMessage()); }
    }

    private static int unblock(CommandContext<CommandSourceStack> context, Supplier<NeoForgeRuntime> supplier, String reason) {
        return executeText(context, supplier, "unblock " + context.getArgument("username", String.class)
                + (reason == null || reason.isBlank() ? "" : " " + reason));
    }

    private static int reopen(CommandContext<CommandSourceStack> context, Supplier<NeoForgeRuntime> supplier, String reason) {
        try {
            return execute(context, supplier, AdminCommand.base(AdminCommand.Kind.REOPEN)
                    .withRequest(RequestReference.parse(context.getArgument("request", String.class)), reason));
        } catch (IllegalArgumentException error) { return fail(context, error.getMessage()); }
    }


    private static int executeText(CommandContext<CommandSourceStack> context, Supplier<NeoForgeRuntime> supplier, String text) {
        AdminCommandResult parsed = AdminCommandParser.parse(text);
        if (!parsed.succeeded()) return fail(context, parsed.message());
        return execute(context, supplier, (AdminCommand) parsed.value().orElseThrow());
    }

    private static int execute(CommandContext<CommandSourceStack> context, Supplier<NeoForgeRuntime> supplier,
                               AdminCommand command) {
        NeoForgeRuntime runtime = supplier.get();
        CommandSourceStack source = context.getSource();
        AdminCapability capability = NeoForgeStaff.capability(source);
        if (capability == null) return fail(context, Messages.get("provider.not_authorized"));
        boolean ready = runtime != null && runtime.adminCommands() != null && runtime.commandExecutor() != null;
        CompletionStage<AdminCommandResult> outcome;
        if (ready) {
            outcome = CompletableFuture.supplyAsync(() -> runtime.adminCommands()
                    .execute(command, NeoForgeStaff.principal(source, capability)), runtime.commandExecutor())
                    .thenCompose(Function.identity());
        } else if (runtime != null && command.kind() == AdminCommand.Kind.RELOAD && capability == AdminCapability.MANAGE) {
            // Startup failed, usually because of a typo in config.json. A reload is the way back.
            outcome = GatehouseNeoForgeMod.reloadAsync();
        } else {
            return fail(context, Messages.get(runtime == null ? "command.not_available" : "command.start_failed"));
        }
        boolean toPlayer = source.getEntity() instanceof ServerPlayer;
        CompletableFuture<Void> answered = outcome.handle((result, error) -> CompletableFuture.runAsync(() -> {
                    if (error != null) source.sendFailure(Component.literal(Messages.get("command.decision_failed", safeMessage(error))));
                    else if (result.succeeded()) source.sendSuccess(() -> toPlayer
                            ? NeoForgeChat.component(StaffChat.result(result, capability))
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

    private static Optional<RequestStatus> parseStatus(String value) {
        if (value.equalsIgnoreCase("all")) return Optional.empty();
        try { return Optional.of(RequestStatus.valueOf(value.toUpperCase(Locale.ROOT))); }
        catch (IllegalArgumentException ignored) { throw new IllegalArgumentException("invalid request status: " + value); }
    }

    private static int fail(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendFailure(Component.literal(message));
        return 0;
    }
    private static String safeMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
}
