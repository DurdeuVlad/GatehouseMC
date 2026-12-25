package com.gatehousemc.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Where the database is, for every way older versions wrote database.path on Fabric. */
class DatabasePathTest {
    private static final String OLD_DEFAULT = "./config/gatehousemc/requests.sqlite";

    @TempDir
    Path server;
    private Path config;

    @BeforeEach
    void createConfigFolder() throws IOException {
        config = Files.createDirectories(server.resolve("config/gatehousemc"));
    }

    @Test
    void oldDefaultFindsTheExistingDatabase() throws IOException {
        Path database = Files.createFile(config.resolve("requests.sqlite"));

        assertEquals(database, locate(OLD_DEFAULT));
        assertEquals(database, locate(".\\config\\gatehousemc\\requests.sqlite"));
    }

    @Test
    void oldDefaultWithoutADatabaseUsesTheConfigFolder() {
        assertEquals(config.resolve("requests.sqlite"), locate(OLD_DEFAULT));
    }

    @Test
    void customPathFromTheServerFolderIsStillFound() throws IOException {
        Path database = Files.createFile(Files.createDirectories(server.resolve("data")).resolve("requests.sqlite"));

        assertEquals(database, locate("data/requests.sqlite"));
    }

    @Test
    void databaseFromBeforeTheRenameIsStillFound() throws IOException {
        Path database = Files.createFile(
                Files.createDirectories(server.resolve("config/whitelistrequest")).resolve("requests.sqlite"));

        assertEquals(database, locate("./config/whitelistrequest/requests.sqlite"));
    }

    @Test
    void databaseOpenedByVersionOneThreeStaysInUse() throws IOException {
        Files.createFile(config.resolve("requests.sqlite"));
        Path current = Files.createFile(
                Files.createDirectories(config.resolve("config/gatehousemc")).resolve("requests.sqlite"));

        assertEquals(current, locate(OLD_DEFAULT));
    }

    @Test
    void newPathsStartAtTheConfigFolder() throws IOException {
        Files.createFile(server.resolve("requests.sqlite"));

        assertEquals(config.resolve("requests.sqlite"), locate("requests.sqlite"));
        assertEquals(config.resolve("data/requests.sqlite"), locate("data/requests.sqlite"));
    }

    private Path locate(String configured) {
        return ConfigLoader.databasePath(configured, config, server);
    }
}
