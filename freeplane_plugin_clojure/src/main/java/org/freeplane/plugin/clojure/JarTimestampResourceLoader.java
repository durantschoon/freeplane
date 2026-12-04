package org.freeplane.plugin.clojure;

import java.io.File;
import java.io.FileFilter;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.security.PrivilegedActionException;
import java.security.PrivilegedExceptionAction;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.freeplane.core.util.LogUtils;

final class JarTimestampResourceLoader extends ClassLoader {

    private static final FileFilter JAR_FILES = new FileFilter() {
        @Override
        public boolean accept(File file) {
            return file.isFile() && file.getName().endsWith(".jar");
        }
    };

    private final Map<String, Long> entryTimes;

    JarTimestampResourceLoader(File libDirectory, ClassLoader parent) {
        super(parent);
        this.entryTimes = Collections.unmodifiableMap(clojureEntryTimes(libDirectory));
    }

    @Override
    public URL getResource(final String name) {
        final URL parentUrl = super.getResource(name);
        final Long entryTime = entryTimes.get(name);
        if (parentUrl == null || entryTime == null)
            return parentUrl;
        return AccessController.doPrivileged(new PrivilegedAction<URL>() {
            @Override
            public URL run() {
                return withTimestamp(parentUrl, entryTime.longValue());
            }
        });
    }

    private static URL withTimestamp(final URL parentUrl, final long entryTime) {
        try {
            return new URL(parentUrl.getProtocol(), parentUrl.getHost(), parentUrl.getPort(), parentUrl.getFile(),
                new URLStreamHandler() {
                    @Override
                    protected URLConnection openConnection(URL url) {
                        return new TimestampedConnection(url, parentUrl, entryTime);
                    }
                });
        } catch (MalformedURLException e) {
            return parentUrl;
        }
    }

    private static final class TimestampedConnection extends URLConnection {
        private final URL parentUrl;
        private final long entryTime;

        TimestampedConnection(URL url, URL parentUrl, long entryTime) {
            super(url);
            this.parentUrl = parentUrl;
            this.entryTime = entryTime;
        }

        @Override
        public void connect() {
            connected = true;
        }

        @Override
        public long getLastModified() {
            return entryTime;
        }

        @Override
        public InputStream getInputStream() throws IOException {
            try {
                return AccessController.doPrivileged(new PrivilegedExceptionAction<InputStream>() {
                    @Override
                    public InputStream run() throws IOException {
                        return parentUrl.openStream();
                    }
                });
            } catch (PrivilegedActionException e) {
                throw (IOException) e.getCause();
            }
        }
    }

    private static Map<String, Long> clojureEntryTimes(File libDirectory) {
        final Map<String, Long> times = new HashMap<String, Long>();
        final File[] jars = libDirectory.listFiles(JAR_FILES);
        if (jars == null)
            return times;
        for (File jar : jars)
            addClojureEntryTimes(jar, times);
        return times;
    }

    private static void addClojureEntryTimes(File jar, Map<String, Long> times) {
        try (JarFile jarFile = new JarFile(jar)) {
            for (Enumeration<JarEntry> entries = jarFile.entries(); entries.hasMoreElements();) {
                final JarEntry entry = entries.nextElement();
                if (isComparedByClojureLoad(entry.getName()) && !times.containsKey(entry.getName()))
                    times.put(entry.getName(), Long.valueOf(entry.getTime()));
            }
        } catch (IOException e) {
            LogUtils.warn("Clojure library timestamps not read from " + jar + ": " + e);
        }
    }

    private static boolean isComparedByClojureLoad(String name) {
        return name.endsWith("__init.class") || name.endsWith(".clj") || name.endsWith(".cljc");
    }
}
