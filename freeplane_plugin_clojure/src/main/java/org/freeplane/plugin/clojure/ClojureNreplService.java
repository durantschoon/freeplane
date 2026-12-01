package org.freeplane.plugin.clojure;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;

import org.freeplane.core.util.LogUtils;
import org.freeplane.plugin.script.ScriptClassLoader;

import clojure.java.api.Clojure;
import clojure.lang.AFn;
import clojure.lang.IFn;
import clojure.lang.Keyword;
import clojure.lang.Symbol;
import clojure.lang.Var;

final class ClojureNreplService {
    static final String PORT_FILE_NAME = "nrepl-port";
    static final long START_WAIT_SECONDS = 60;
    private static final String LOOPBACK_ADDRESS = "127.0.0.1";
    private static final String SCRIPT_EXECUTION_DISABLED = "false";

    private final NreplSettings settings;
    private final File portFileDirectory;
    private final ClassLoader pluginLoader;
    private final PermissionSource permissionSource;
    private final Object lifecycleLock = new Object();
    private volatile ScriptClassLoader scriptClassLoader;
    private volatile Object server;
    private volatile int boundPort = -1;

    ClojureNreplService(NreplSettings settings, File portFileDirectory, ClassLoader pluginLoader,
                        PermissionSource permissionSource) {
        this.settings = settings;
        this.portFileDirectory = portFileDirectory;
        this.pluginLoader = pluginLoader;
        this.permissionSource = permissionSource;
    }

    void start() {
        synchronized (lifecycleLock) {
            if (isRunning()) {
                return;
            }
            if (SCRIPT_EXECUTION_DISABLED.equals(permissionSource.scriptExecutionSetting())) {
                LogUtils.info("Clojure nREPL server not started: script execution is disabled");
                return;
            }
            CountDownLatch finished = new CountDownLatch(1);
            Thread startThread = new Thread(() -> {
                try {
                    startServer();
                } finally {
                    finished.countDown();
                }
            }, "clojure-nrepl");
            startThread.setDaemon(false);
            startThread.start();
            if (!SwingUtilities.isEventDispatchThread()) {
                awaitStart(finished);
            }
        }
    }

    private void awaitStart(CountDownLatch finished) {
        try {
            if (!finished.await(START_WAIT_SECONDS, TimeUnit.SECONDS)) {
                LogUtils.warn("Clojure nREPL server is still starting after " + START_WAIT_SECONDS
                        + " s; it will report when it is up");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void startServer() {
        String step = "creating the script class loader";
        try {
            ScriptClassLoader loader = ScriptClassLoader.createClassLoader(pluginLoader);
            scriptClassLoader = loader;
            Thread.currentThread().setContextClassLoader(loader);
            step = "namespace freeplane.repl";
            ClojureUserNamespace.get();
            IFn require = Clojure.var("clojure.core", "require");
            step = "namespace freeplane.repl.middleware";
            require.invoke(Symbol.intern("freeplane.repl.middleware"));
            ((Var) Clojure.var("freeplane.repl.middleware", "*refresh-permissions*")).bindRoot(refreshPermissions(loader));
            step = "namespace nrepl.server";
            require.invoke(Symbol.intern("nrepl.server"));
            Object handler = settings.ciderMiddleware() ? ciderHandler(require) : defaultHandler();
            step = "socket " + LOOPBACK_ADDRESS + ":" + settings.port();
            Object started = Clojure.var("nrepl.server", "start-server").invoke(
                    Keyword.intern("bind"), LOOPBACK_ADDRESS,
                    Keyword.intern("port"), settings.port(),
                    Keyword.intern("handler"), handler);
            int port = ((Number) ((clojure.lang.ILookup) started).valAt(Keyword.intern("port"))).intValue();
            server = started;
            boundPort = port;
            writePortFile(port);
            LogUtils.info("Clojure nREPL server on " + LOOPBACK_ADDRESS + ":" + port
                    + (settings.ciderMiddleware() ? " with CIDER middleware" : ""));
        } catch (Throwable failure) {
            LogUtils.severe("Clojure nREPL server failed at " + step + " (class loader "
                    + Thread.currentThread().getContextClassLoader() + "): " + failure, failure);
        }
    }

    private Object defaultHandler() {
        return Clojure.var("nrepl.server", "default-handler").invoke(permissionMiddleware());
    }

    private Object ciderHandler(IFn require) {
        require.invoke(Symbol.intern("cider.nrepl"));
        IFn resolve = Clojure.var("clojure.core", "resolve");
        IFn mapv = Clojure.var("clojure.core", "mapv");
        Object withPiggieback = Clojure.var("cider.nrepl.middleware.util.cljs", "maybe-add-piggieback-mware-sym")
                .invoke(((Var) Clojure.var("cider.nrepl", "cider-middleware")).deref());
        Object ciderMiddleware = mapv.invoke(resolve, withPiggieback);
        Object allMiddleware = Clojure.var("clojure.core", "conj").invoke(ciderMiddleware, permissionMiddleware());
        return Clojure.var("clojure.core", "apply").invoke(
                Clojure.var("nrepl.server", "default-handler"), allMiddleware);
    }

    private Object permissionMiddleware() {
        return Clojure.var("freeplane.repl.middleware", "wrap-permissions");
    }

    private IFn refreshPermissions(ScriptClassLoader loader) {
        return new AFn() {
            @Override
            public Object invoke() {
                loader.applyPermissions(permissionSource.current());
                return null;
            }
        };
    }

    private void writePortFile(int port) {
        File portFile = new File(portFileDirectory, PORT_FILE_NAME);
        try {
            Files.write(portFile.toPath(), Integer.toString(port).getBytes(StandardCharsets.UTF_8));
        } catch (IOException cannotWrite) {
            LogUtils.warn("Clojure nREPL port file " + portFile + " not written; the port is " + port
                    + ": " + cannotWrite);
        }
    }

    void stop() {
        synchronized (lifecycleLock) {
            Object running = server;
            if (running == null) {
                return;
            }
            server = null;
            boundPort = -1;
            try {
                Clojure.var("nrepl.server", "stop-server").invoke(running);
            } catch (Throwable failure) {
                LogUtils.severe("Clojure nREPL server did not stop cleanly: " + failure, failure);
            }
            new File(portFileDirectory, PORT_FILE_NAME).delete();
            LogUtils.info("Clojure nREPL server stopped");
        }
    }

    boolean isRunning() {
        return server != null;
    }

    int boundPort() {
        return boundPort;
    }

    ScriptClassLoader scriptClassLoader() {
        return scriptClassLoader;
    }
}
