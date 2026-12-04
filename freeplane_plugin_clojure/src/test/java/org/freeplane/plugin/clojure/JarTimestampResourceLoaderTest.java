package org.freeplane.plugin.clojure;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;

import org.junit.Before;
import org.junit.Test;

import clojure.lang.RT;

public class JarTimestampResourceLoaderTest {

    private static final long BUNDLE_INSTALL_TIME = 1796422487604L;
    private static final String PPRINT_CLASS = "clojure/pprint__init.class";
    private static final String PPRINT_SOURCE = "clojure/pprint.clj";

    private static final class SameTimestampConnection extends URLConnection {
        private final URL target;

        SameTimestampConnection(URL url, URL target) {
            super(url);
            this.target = target;
        }

        @Override
        public void connect() {
        }

        @Override
        public long getLastModified() {
            return BUNDLE_INSTALL_TIME;
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return target.openStream();
        }
    }

    private static final class BundleLikeLoader extends ClassLoader {
        BundleLikeLoader() {
            super(RT.class.getClassLoader());
        }

        @Override
        public URL getResource(String name) {
            final URL target = super.getResource(name);
            if (target == null)
                return null;
            try {
                return new URL("bundle", "3", 2, "/" + name, new URLStreamHandler() {
                    @Override
                    protected URLConnection openConnection(URL url) {
                        return new SameTimestampConnection(url, target);
                    }
                });
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private BundleLikeLoader bundleLoader;
    private JarTimestampResourceLoader loader;

    @Before
    public void createLoaders() throws URISyntaxException {
        bundleLoader = new BundleLikeLoader();
        loader = new JarTimestampResourceLoader(clojureLibDirectory(), bundleLoader);
    }

    private static File clojureLibDirectory() throws URISyntaxException {
        return new File(RT.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParentFile();
    }

    private static long clojureLastModified(ClassLoader classLoader, String name) throws IOException {
        return RT.lastModified(classLoader.getResource(name), name);
    }

    private static byte[] contentOf(URL url) throws IOException {
        try (InputStream in = url.openStream()) {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] buffer = new byte[8192];
            for (int read; (read = in.read(buffer)) != -1;)
                out.write(buffer, 0, read);
            return out.toByteArray();
        }
    }

    @Test
    public void bundleLikeUrlsHideThatCompiledClassesAreNewer() throws IOException {
        assertThat(clojureLastModified(bundleLoader, PPRINT_CLASS))
            .isEqualTo(clojureLastModified(bundleLoader, PPRINT_SOURCE));
    }

    @Test
    public void compiledNamespaceIsNewerThanItsSource() throws IOException {
        assertThat(clojureLastModified(loader, PPRINT_CLASS))
            .isGreaterThan(clojureLastModified(loader, PPRINT_SOURCE));
    }

    @Test
    public void resourceKeepsTheParentLocationAndContent() throws IOException {
        final URL parentUrl = bundleLoader.getResource(PPRINT_SOURCE);
        final URL url = loader.getResource(PPRINT_SOURCE);

        assertThat(url.toExternalForm()).isEqualTo(parentUrl.toExternalForm());
        assertThat(contentOf(url)).isEqualTo(contentOf(parentUrl));
    }

    @Test
    public void resourceAsStreamReadsTheParentContent() throws IOException {
        try (InputStream in = loader.getResourceAsStream(PPRINT_SOURCE)) {
            assertThat(in).isNotNull();
        }
    }

    @Test
    public void resourceOutsideThePluginJarsIsTheParentUrl() throws IOException {
        assertThat(RT.lastModified(loader.getResource("org/junit/Test.class"), "org/junit/Test.class"))
            .isEqualTo(BUNDLE_INSTALL_TIME);
    }

    @Test
    public void missingResourceIsNull() {
        assertThat(loader.getResource("no/such/namespace.clj")).isNull();
    }

    @Test
    public void classesComeFromTheParentSoThereIsOneRuntime() throws ClassNotFoundException {
        assertThat(loader.loadClass("clojure.lang.RT")).isSameAs(RT.class);
    }
}
