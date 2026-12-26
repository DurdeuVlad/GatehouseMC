package com.gatehousemc.application.admin;

import com.gatehousemc.application.SetupSessionStore;
import com.gatehousemc.config.ConfigWriter;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.AdminPrincipal;
import com.gatehousemc.i18n.Messages;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Connects Discord or Telegram without anyone having to look up ids.
 *
 * <p>The operator puts the bot token in config.json, runs {@code /gatehouse setup <provider>} in
 * the game, and repeats the one-time code in the chat that should receive requests. The message
 * itself tells Gatehouse which chat that is and who the first manager is.</p>
 */
public final class SetupService {
    /** The chat a setup code was typed in, and who typed it. */
    public record Pairing(String provider, String code, String userId, String guildId, String chatId,
                          boolean directMessage) {}

    private static final AdminPrincipal SETUP = new AdminPrincipal("console", "setup", "Setup");

    private final ModConfig config;
    private final SetupSessionStore sessions;
    private final ProviderPrincipalRegistry principals;
    private final ConfigWriter configWriter;
    private final Path configFile;

    public SetupService(ModConfig config, SetupSessionStore sessions, ProviderPrincipalRegistry principals,
                        ConfigWriter configWriter, Path configFile) {
        this.config = Objects.requireNonNull(config, "config");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
        this.principals = Objects.requireNonNull(principals, "principals");
        this.configWriter = Objects.requireNonNull(configWriter, "configWriter");
        this.configFile = Objects.requireNonNull(configFile, "configFile");
    }

    public AdminCommandResult status(Predicate<String> connected) {
        return AdminCommandResult.success(state("discord", connected) + "\n" + state("telegram", connected));
    }

    /** Answers with the next step: add the token, wait for the bot, or type the code. */
    public AdminCommandResult guide(String provider, Optional<String> botLink) {
        String normalized = provider(provider);
        if (!hasToken(normalized)) {
            return AdminCommandResult.success(Messages.get("setup." + normalized + ".token", configFile));
        }
        if (!config.routing().providers().contains(normalized)) {
            return AdminCommandResult.error(AdminCommandResultCode.INVALID_STATE,
                    Messages.get("setup.not_routed", normalized, configFile));
        }
        if (botLink.isEmpty()) {
            return AdminCommandResult.error(AdminCommandResultCode.INVALID_STATE,
                    Messages.get("setup.not_connected", normalized));
        }
        String code = sessions.issue(normalized).code();
        return AdminCommandResult.success(Messages.get("setup." + normalized + ".pair", botLink.orElseThrow(), code,
                config.setup().codeMinutes()));
    }

    /** Accepts a code typed in Discord or Telegram and stores that chat. The caller reloads afterwards. */
    public AdminCommandResult pair(Pairing pairing) {
        String provider = provider(pairing.provider());
        SetupSessionStore.ConsumeResult consumed = sessions.consume(provider, pairing.code());
        if (consumed.status() != SetupSessionStore.ConsumeStatus.CONSUMED) {
            return AdminCommandResult.error(AdminCommandResultCode.INVALID_ARGUMENT,
                    Messages.get("setup.code_invalid", provider));
        }
        try {
            if (provider.equals("discord")) {
                configWriter.writeDiscordDestination(configFile, pairing.directMessage() ? "" : pairing.guildId(),
                        pairing.directMessage() ? "" : pairing.chatId(), pairing.directMessage() ? pairing.userId() : "");
            } else {
                configWriter.writeTelegramDestination(configFile, pairing.chatId());
            }
            principals.add(SETUP, provider, pairing.userId(), AdminCapability.MANAGE);
        } catch (IOException | IllegalStateException error) {
            return AdminCommandResult.error(AdminCommandResultCode.FAILED, Messages.get("setup.not_saved", configFile));
        }
        return AdminCommandResult.success(Messages.get("setup.done"));
    }

    public AdminCommandResult cancel(String provider) {
        String normalized = provider(provider);
        sessions.cancel(normalized);
        return AdminCommandResult.success(Messages.get("setup.cancelled", normalized));
    }

    private boolean hasToken(String provider) {
        return provider.equals("discord")
                ? config.discord().enabled() && !config.discord().token().isBlank()
                : config.telegram().enabled() && !config.telegram().token().isBlank();
    }

    private String state(String provider, Predicate<String> connected) {
        String destination = provider.equals("discord")
                ? config.discord().channelId() + config.discord().dmUserId() : config.telegram().chatId();
        String name = Character.toUpperCase(provider.charAt(0)) + provider.substring(1);
        if (!hasToken(provider)) return Messages.get("setup.state.no_token", name, provider);
        if (!connected.test(provider)) return Messages.get("setup.state.offline", name);
        return Messages.get(destination.isBlank() ? "setup.state.no_chat" : "setup.state.ready", name, provider);
    }

    private static String provider(String value) {
        String normalized = Objects.requireNonNull(value, "provider").trim().toLowerCase(Locale.ROOT);
        if (!normalized.equals("discord") && !normalized.equals("telegram")) {
            throw new IllegalArgumentException("provider must be discord or telegram");
        }
        return normalized;
    }
}
