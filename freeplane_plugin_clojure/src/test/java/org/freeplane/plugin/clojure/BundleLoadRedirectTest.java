package org.freeplane.plugin.clojure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import clojure.lang.Compiler;
import clojure.lang.DynamicClassLoader;
import clojure.lang.ISeq;
import clojure.lang.RT;
import clojure.lang.RestFn;
import clojure.lang.Var;

public class BundleLoadRedirectTest {

    private static final class RecordingLoad extends RestFn {
        ClassLoader baseLoader;
        final List<Object> paths = new ArrayList<Object>();

        @Override
        public int getRequiredArity() {
            return 0;
        }

        @Override
        protected Object doInvoke(Object args) {
            baseLoader = RT.baseLoader();
            for (ISeq seq = (ISeq) args; seq != null; seq = seq.next())
                paths.add(seq.first());
            return null;
        }
    }

    private final ClassLoader bundleLoader = new DynamicClassLoader();
    private final DynamicClassLoader replacement = new DynamicClassLoader();
    private final RecordingLoad load = new RecordingLoad();
    private final BundleLoadRedirect redirect = new BundleLoadRedirect(load, bundleLoader, replacement);

    private void loadWithBaseLoader(ClassLoader baseLoader, Object... paths) {
        Var.pushThreadBindings(RT.map(Compiler.LOADER, baseLoader));
        try {
            redirect.applyTo(RT.seq(paths));
        } finally {
            Var.popThreadBindings();
        }
    }

    @Test
    public void loadFromTheBundleLoaderUsesTheReplacement() {
        loadWithBaseLoader(bundleLoader, "/clojure/string");

        assertThat(load.baseLoader).isSameAs(replacement);
    }

    @Test
    public void loadFromAnyOtherLoaderIsUnchanged() {
        ClassLoader other = new DynamicClassLoader();

        loadWithBaseLoader(other, "/clojure/string");

        assertThat(load.baseLoader).isSameAs(other);
    }

    @Test
    public void everyPathReachesTheOriginalLoad() {
        loadWithBaseLoader(bundleLoader, "/a", "/b");

        assertThat(load.paths).containsExactly("/a", "/b");
    }

    @Test
    public void installingTwiceWrapsOnce() {
        Var coreLoad = RT.var("clojure.core", "load");
        Object original = coreLoad.getRawRoot();
        try {
            BundleLoadRedirect.install(bundleLoader, replacement);
            Object installed = coreLoad.getRawRoot();
            BundleLoadRedirect.install(bundleLoader, replacement);

            assertThat(installed).isInstanceOf(BundleLoadRedirect.class);
            assertThat(coreLoad.getRawRoot()).isSameAs(installed);
        } finally {
            coreLoad.bindRoot(original);
        }
    }
}
