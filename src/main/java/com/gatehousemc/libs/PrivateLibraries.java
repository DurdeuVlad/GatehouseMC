package com.gatehousemc.libs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Owns the third-party libraries shipped inside the Gatehouse jar.
 *
 * <p>Mods that embed SQLite, OkHttp, Kotlin, or Jackson through a loader's Jar-in-Jar system share
 * one namespace. Two mods shipping the same package can stop the server from booting. Gatehouse
 * therefore ships its libraries as plain resources, unpacks them next to the server's other
 * libraries, and loads them in a class loader nobody else can see.</p>
 */
public final class PrivateLibraries {
    private static final Logger LOGGER = LoggerFactory.getLogger(PrivateLibraries.class);
    private static final String ROOT = "/META-INF/libraries/";
    private static final String INDEX = ROOT + "index.txt";

    private static Path directory;
    private static volatile ClassLoader loader;

    private PrivateLibraries() {}

    /** Sets where libraries are unpacked. Call once per process, before the first {@link #loader()}. */
    public static synchronized void useDirectory(Path target) {
        directory = target;
    }

    /**
     * Returns the class loader that can see the bundled libraries. A development classpath has no
     * bundled index; the ordinary class loader already holds the libraries there.
     */
    public static ClassLoader loader() throws IOException {
        ClassLoader current = loader;
        if (current != null) return current;
        synchronized (PrivateLibraries.class) {
            if (loader == null) loader = createLoader();
            return loader;
        }
    }

    private static ClassLoader createLoader() throws IOException {
        ClassLoader parent = PrivateLibraries.class.getClassLoader();
        Map<String, String> index = readIndex();
        if (index.isEmpty()) return parent;
        List<Path> jars;
        try {
            jars = unpack(index, directory == null ? temporaryDirectory() : directory);
        } catch (IOException error) {
            if (directory == null) throw error;
            LOGGER.warn("Could not unpack libraries into {} ({}); using the temporary directory instead",
                    directory, error.toString());
            jars = unpack(index, temporaryDirectory());
        }
        URL[] urls = new URL[jars.size()];
        for (int i = 0; i < urls.length; i++) urls[i] = jars.get(i).toUri().toURL();
        return new IsolatedClassLoader(urls, parent);
    }

    private static Map<String, String> readIndex() throws IOException {
        Map<String, String> index = new LinkedHashMap<>();
        try (InputStream stream = PrivateLibraries.class.getResourceAsStream(INDEX)) {
            if (stream == null) return index;
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                int space = line.indexOf(' ');
                if (space > 0) index.put(line.substring(space + 1).trim(), line.substring(0, space));
            }
        }
        return index;
    }

    /** Unpacks every indexed jar, reusing files whose checksum already matches. */
    static List<Path> unpack(Map<String, String> index, Path target) throws IOException {
        Files.createDirectories(target);
        List<Path> jars = new ArrayList<>();
        for (Map.Entry<String, String> entry : index.entrySet()) {
            Path jar = target.resolve(entry.getKey());
            if (!Files.isRegularFile(jar) || !sha256(jar).equals(entry.getValue())) {
                Path partial = Files.createTempFile(target, "unpack", ".tmp");
                try {
                    try (InputStream stream = PrivateLibraries.class.getResourceAsStream(ROOT + entry.getKey())) {
                        if (stream == null) throw new IOException("Missing bundled library " + entry.getKey());
                        Files.copy(stream, partial, StandardCopyOption.REPLACE_EXISTING);
                    }
                    if (!sha256(partial).equals(entry.getValue())) {
                        throw new IOException("Bundled library " + entry.getKey() + " is damaged; download Gatehouse again");
                    }
                    try {
                        Files.move(partial, jar, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException unsupported) {
                        Files.move(partial, jar, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(partial);
                }
            }
            jars.add(jar);
        }
        removeOutdated(index, target);
        return jars;
    }

    private static void removeOutdated(Map<String, String> index, Path target) {
        try (Stream<Path> files = Files.list(target)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".jar") && !index.containsKey(name)) Files.deleteIfExists(file);
            }
        } catch (IOException ignored) {
            // A leftover library from an older version only costs disk space.
        }
    }

    private static Path temporaryDirectory() throws IOException {
        return Files.createTempDirectory("gatehousemc-libraries");
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream stream = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            for (int read = stream.read(buffer); read >= 0; read = stream.read(buffer)) digest.update(buffer, 0, read);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
