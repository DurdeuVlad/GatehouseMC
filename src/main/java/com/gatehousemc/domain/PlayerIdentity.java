package com.gatehousemc.domain;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The exact profile the server checked against its whitelist, plus the workflow key.
 *
 * <p>The UUID is the one Minecraft observed: Mojang's on an online-mode server or behind a proxy
 * that forwards profiles, Floodgate's for Bedrock players, and the name-derived one in offline
 * mode. Approval must whitelist that UUID, because the vanilla whitelist matches on UUID.</p>
 */
public record PlayerIdentity(UUID uuid, String exactUsername, String normalizedUsername) {
    /** Java names, optionally with the one-character prefix Floodgate puts on Bedrock names. */
    public static final Pattern USERNAME = Pattern.compile("(?=.{1,16}$)[.*+~!-]?[A-Za-z0-9_]{1,16}");

    /** How far the UUID can be trusted. */
    public enum Origin {
        /** Derived from the name. Proves nothing about who is connecting. */
        OFFLINE,
        /** Issued by Mojang and checked by this server or its proxy. */
        ONLINE,
        /** A Bedrock account linked through Floodgate. */
        BEDROCK
    }

    public PlayerIdentity {
        Objects.requireNonNull(uuid, "uuid");
        Objects.requireNonNull(exactUsername, "exactUsername");
        Objects.requireNonNull(normalizedUsername, "normalizedUsername");
        if (!isValidUsername(exactUsername)) {
            throw new IllegalArgumentException("Username must contain 1-16 ASCII letters, digits, or underscores");
        }
        String expected = exactUsername.toLowerCase(Locale.ROOT);
        if (!expected.equals(normalizedUsername)) {
            throw new IllegalArgumentException("normalizedUsername must be Locale.ROOT lowercase");
        }
    }

    public static boolean isValidUsername(String username) {
        return username != null && USERNAME.matcher(username).matches();
    }

    /** An offline-mode profile, whose UUID follows from the name. */
    public static PlayerIdentity of(String exactUsername) {
        Objects.requireNonNull(exactUsername, "exactUsername");
        return of(offlineUuidFor(exactUsername), exactUsername);
    }

    /** The profile Minecraft observed. A missing UUID falls back to the offline one. */
    public static PlayerIdentity of(UUID uuid, String exactUsername) {
        Objects.requireNonNull(exactUsername, "exactUsername");
        return new PlayerIdentity(uuid == null ? offlineUuidFor(exactUsername) : uuid,
                exactUsername, exactUsername.toLowerCase(Locale.ROOT));
    }

    public Origin origin() {
        if (uuid.equals(offlineUuidFor(exactUsername))) return Origin.OFFLINE;
        return uuid.getMostSignificantBits() == 0 ? Origin.BEDROCK : Origin.ONLINE;
    }

    public static UUID offlineUuidFor(String exactUsername) {
        Objects.requireNonNull(exactUsername, "exactUsername");
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + exactUsername).getBytes(StandardCharsets.UTF_8));
    }
}
