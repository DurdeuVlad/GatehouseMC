package com.gatehousemc.libs;

import com.gatehousemc.port.ApprovalInterface;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.JDBC;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.Driver;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PrivateLibrariesTest {
    private static final URL SQLITE = JDBC.class.getProtectionDomain().getCodeSource().getLocation();

    @Test
    void bundledLibraryWinsOverTheOneAnotherModLoaded(@TempDir Path temp) throws Exception {
        try (IsolatedClassLoader loader = new IsolatedClassLoader(new URL[]{SQLITE}, getClass().getClassLoader())) {
            Class<?> isolated = loader.loadClass("org.sqlite.JDBC");
            assertNotSame(JDBC.class, isolated);

            Driver driver = (Driver) isolated.getDeclaredConstructor().newInstance();
            try (Connection connection = driver.connect("jdbc:sqlite:" + temp.resolve("x.sqlite"), new Properties())) {
                assertFalse(connection.isClosed());
            }
        }
    }

    @Test
    void discordAdapterIsIsolatedButSharesGatehouseTypes() throws Exception {
        try (IsolatedClassLoader loader = new IsolatedClassLoader(new URL[0], getClass().getClassLoader())) {
            Class<?> adapter = loader.loadClass("com.gatehousemc.integration.discord.DiscordApprovalInterface");

            assertSame(loader, adapter.getClassLoader());
            assertSame(ApprovalInterface.class, loader.loadClass(ApprovalInterface.class.getName()));
        }
    }

    @Test
    void intactLibrariesAreReusedAndOldOnesRemoved(@TempDir Path temp) throws Exception {
        Path current = Files.writeString(temp.resolve("current.jar"), "library");
        Files.writeString(temp.resolve("outdated.jar"), "library");
        Path unrelated = Files.writeString(temp.resolve("notes.txt"), "mine");

        List<Path> jars = PrivateLibraries.unpack(Map.of("current.jar", sha256(current)), temp);

        assertEquals(List.of(current), jars);
        assertFalse(Files.exists(temp.resolve("outdated.jar")));
        assertEquals("mine", Files.readString(unrelated));
    }

    @Test
    void damagedLibraryIsNotTrusted(@TempDir Path temp) throws Exception {
        Files.writeString(temp.resolve("current.jar"), "truncated");

        // There is no bundled copy on the test classpath, so replacing the damaged file must fail loudly.
        assertThrows(IOException.class, () -> PrivateLibraries.unpack(Map.of("current.jar", "00"), temp));
    }

    private static String sha256(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }
}
