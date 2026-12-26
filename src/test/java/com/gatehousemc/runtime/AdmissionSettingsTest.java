package com.gatehousemc.runtime;

import com.gatehousemc.application.NameList;
import com.gatehousemc.config.ConfigLoader;
import com.gatehousemc.config.ModConfig;
import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.port.StaffNotifier;
import com.gatehousemc.port.VanillaWhitelistPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class AdmissionSettingsTest {
    @TempDir Path dir;
    private GatehouseRuntime runtime;

    @AfterEach
    void stop() {
        if (runtime != null) runtime.closeAndAwait();
        Messages.load("en_us");
    }

    @Test
    void ignoredNamesAreTurnedAwayWithoutARequest() throws Exception {
        start("{ \"requests\": { \"ignoredNames\": [\"Bot*\"], \"supportMessage\": \"&bplay.example.com\" } }");
        assertEquals(Messages.get("reject.not_whitelisted"), join("BOT_17"));
        assertEquals(Messages.get("reject.unknown", "Steve"), join("Steve"));
        waitForRequest("Steve");
        assertTrue(runtime.active("BOT_17").isEmpty());
    }

    @Test
    void aClosedServerStillAnswersWaitingPlayers() throws Exception {
        start("{}");
        join("Steve");
        waitForRequest("Steve");
        runtime.closeAndAwait();

        start("{ \"requests\": { \"acceptNew\": false, \"supportMessage\": \"&bplay.example.com\" } }");
        assertEquals(Messages.get("reject.closed") + "\n\u00a7bplay.example.com", join("Alex"));
        assertEquals(Messages.get("reject.pending", "Steve"), join("Steve"));
        Thread.sleep(300);
        assertTrue(runtime.active("Alex").isEmpty());
        assertEquals(1, runtime.waitingRequests());
    }

    @Test
    void namesMatchWithStarsAndNothingElseIsSpecial() {
        NameList names = new NameList(List.of("Bot*", "*scan*", "a.c", "$x"));
        assertTrue(names.contains("bot"));
        assertTrue(names.contains("MyScanner"));
        assertTrue(names.contains("A.C"));
        assertTrue(names.contains("$X"));
        assertFalse(names.contains("abc"));
        assertFalse(names.contains("Robot"));
        assertFalse(new NameList(List.of()).contains(""));
    }

    private void start(String config) throws Exception {
        Files.writeString(dir.resolve("config.json"), config);
        ModConfig loaded = ConfigLoader.loadOrDefault(dir);
        runtime = GatehouseRuntime.start(loaded, new NoWhitelist(), StaffNotifier.NONE, dir.resolve("config.json"));
    }

    private String join(String name) {
        return runtime.onWhitelistDenied(PlayerIdentity.of(name)).message();
    }

    private void waitForRequest(String name) throws Exception {
        for (int i = 0; i < 100 && runtime.active(name).isEmpty(); i++) Thread.sleep(50);
        assertTrue(runtime.active(name).isPresent());
    }

    private static final class NoWhitelist implements VanillaWhitelistPort {
        @Override public CompletableFuture<Boolean> isWhitelisted(PlayerIdentity identity) { return CompletableFuture.completedFuture(false); }
        @Override public CompletableFuture<Void> addExactProfile(PlayerIdentity identity) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Void> removeExactProfile(PlayerIdentity identity) { return CompletableFuture.completedFuture(null); }
    }
}
