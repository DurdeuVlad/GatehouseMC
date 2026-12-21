package com.gatehousemc.libs;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;

/**
 * Child-first class loader for the bundled libraries.
 *
 * <p>Library classes always come from the bundled jars, whatever versions other mods put on the
 * shared classpath. The Discord adapter subclasses JDA types, so its classes are defined here too.
 * Everything else (Gatehouse itself, Gson, SLF4J, the JDK) comes from the parent.</p>
 */
final class IsolatedClassLoader extends URLClassLoader {
    static {
        registerAsParallelCapable();
    }

    private static final String GATEHOUSE = "com.gatehousemc.";
    private static final String DISCORD_ADAPTER = "com.gatehousemc.integration.discord.";

    IsolatedClassLoader(URL[] libraries, ClassLoader parent) {
        super("gatehousemc-libraries", libraries, parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> type = findLoadedClass(name);
            if (type == null) type = locate(name);
            if (resolve) resolveClass(type);
            return type;
        }
    }

    private Class<?> locate(String name) throws ClassNotFoundException {
        if (name.startsWith(DISCORD_ADAPTER)) return defineAdapterClass(name);
        if (name.startsWith("java.") || name.startsWith(GATEHOUSE)) return getParent().loadClass(name);
        try {
            return findClass(name);
        } catch (ClassNotFoundException notBundled) {
            return getParent().loadClass(name);
        }
    }

    private Class<?> defineAdapterClass(String name) throws ClassNotFoundException {
        try (InputStream stream = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (stream == null) throw new ClassNotFoundException(name);
            byte[] bytes = stream.readAllBytes();
            return defineClass(name, bytes, 0, bytes.length);
        } catch (IOException error) {
            throw new ClassNotFoundException(name, error);
        }
    }

    @Override
    public URL getResource(String name) {
        URL bundled = findResource(name);
        return bundled != null ? bundled : super.getResource(name);
    }
}
