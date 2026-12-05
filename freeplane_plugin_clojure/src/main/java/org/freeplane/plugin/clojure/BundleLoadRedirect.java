package org.freeplane.plugin.clojure;

import clojure.lang.Compiler;
import clojure.lang.DynamicClassLoader;
import clojure.lang.IFn;
import clojure.lang.ISeq;
import clojure.lang.RT;
import clojure.lang.RestFn;
import clojure.lang.Var;

final class BundleLoadRedirect extends RestFn {

    private final IFn load;
    private final ClassLoader bundleLoader;
    private final DynamicClassLoader replacement;

    BundleLoadRedirect(IFn load, ClassLoader bundleLoader, DynamicClassLoader replacement) {
        this.load = load;
        this.bundleLoader = bundleLoader;
        this.replacement = replacement;
    }

    static void install(ClassLoader bundleLoader, ClassLoader timestampLoader) {
        Var load = RT.var("clojure.core", "load");
        Object current = load.getRawRoot();
        if (!(current instanceof BundleLoadRedirect)) {
            load.bindRoot(new BundleLoadRedirect((IFn) current, bundleLoader,
                new DynamicClassLoader(timestampLoader)));
        }
    }

    @Override
    public int getRequiredArity() {
        return 0;
    }

    @Override
    protected Object doInvoke(Object paths) {
        if (RT.baseLoader() != bundleLoader) {
            return load.applyTo((ISeq) paths);
        }
        Var.pushThreadBindings(RT.map(Compiler.LOADER, replacement));
        try {
            return load.applyTo((ISeq) paths);
        } finally {
            Var.popThreadBindings();
        }
    }
}
