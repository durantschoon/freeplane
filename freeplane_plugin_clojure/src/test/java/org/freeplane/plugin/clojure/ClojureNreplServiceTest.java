package org.freeplane.plugin.clojure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.Assume.assumeTrue;

import java.io.Closeable;
import java.io.File;
import java.io.FilePermission;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.AllPermission;
import java.security.Permission;
import java.security.Policy;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import org.freeplane.core.util.LogUtils;
import org.freeplane.plugin.script.ScriptClassLoader;
import org.freeplane.plugin.script.ScriptingPermissions;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import clojure.java.api.Clojure;
import clojure.lang.IFn;
import clojure.lang.Keyword;
import clojure.lang.RT;
import clojure.lang.Symbol;

public class ClojureNreplServiceTest {

    private static final class StubPermissions implements PermissionSource {
        final Map<String, Boolean> flags = new HashMap<String, Boolean>();
        volatile String scriptExecution = "true";

        @Override
        public ScriptingPermissions current() {
            return new ScriptingPermissions(new HashMap<String, Boolean>(flags));
        }

        @Override
        public String scriptExecutionSetting() {
            return scriptExecution;
        }
    }

    private static final class RecordingHandler extends Handler {
        final List<LogRecord> records = Collections.synchronizedList(new ArrayList<LogRecord>());

        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }

        boolean hasMessage(Level level, String fragment) {
            synchronized (records) {
                for (LogRecord record : records) {
                    if (record.getLevel().equals(level) && String.valueOf(record.getMessage()).contains(fragment)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private final List<ClojureNreplService> startedServices = new ArrayList<ClojureNreplService>();
    private final RecordingHandler logRecords = new RecordingHandler();
    private StubPermissions permissions;

    @BeforeClass
    public static void scriptClasspathIsSet() throws Exception {
        Class<?> scriptResources = Class.forName("org.freeplane.plugin.script.ScriptResources");
        Method getClasspath = scriptResources.getDeclaredMethod("getClasspath");
        getClasspath.setAccessible(true);
        if (getClasspath.invoke(null) == null) {
            Method setClasspath = scriptResources.getDeclaredMethod("setClasspath", List.class);
            setClasspath.setAccessible(true);
            setClasspath.invoke(null, Collections.<String>emptyList());
        }
    }

    @Before
    public void setUp() {
        permissions = new StubPermissions();
        LogUtils.getLogger().addHandler(logRecords);
    }

    @After
    public void tearDown() {
        LogUtils.getLogger().removeHandler(logRecords);
        for (ClojureNreplService service : startedServices) {
            service.stop();
        }
    }

    private ClojureNreplService service(int port, boolean ciderMiddleware) {
        NreplSettings settings = NreplSettings.parse("true", Integer.toString(port), Boolean.toString(ciderMiddleware))
            .settings();
        ClojureNreplService service = new ClojureNreplService(settings, temporaryFolder.getRoot(),
            ClojureNreplServiceTest.class.getClassLoader(), permissions);
        startedServices.add(service);
        return service;
    }

    private ClojureNreplService startedService() {
        ClojureNreplService service = service(0, false);
        service.start();
        assertThat(service.isRunning()).isTrue();
        return service;
    }

    private static Object connectAndCombine(int port, String code) throws Exception {
        return send(port, RT.map(Keyword.intern("op"), "eval", Keyword.intern("code"), code));
    }

    private static Object send(int port, Object request) throws Exception {
        Clojure.var("clojure.core", "require").invoke(Symbol.intern("nrepl.core"));
        Object transport = Clojure.var("nrepl.core", "connect").invoke(Keyword.intern("port"), port);
        try {
            Object client = Clojure.var("nrepl.core", "client").invoke(transport, 10000);
            Object responses = Clojure.var("nrepl.core", "message").invoke(client, request);
            return Clojure.var("nrepl.core", "combine-responses").invoke(responses);
        } finally {
            ((Closeable) transport).close();
        }
    }

    private static Object responseValues(int port, String code) throws Exception {
        Clojure.var("clojure.core", "require").invoke(Symbol.intern("nrepl.core"));
        Object transport = Clojure.var("nrepl.core", "connect").invoke(Keyword.intern("port"), port);
        try {
            Object client = Clojure.var("nrepl.core", "client").invoke(transport, 10000);
            Object responses = Clojure.var("nrepl.core", "message").invoke(client,
                RT.map(Keyword.intern("op"), "eval", Keyword.intern("code"), code));
            return Clojure.var("nrepl.core", "response-values").invoke(responses);
        } finally {
            ((Closeable) transport).close();
        }
    }

    private static String valueOf(int port, String code) throws Exception {
        Object combined = connectAndCombine(port, code);
        Object value = Clojure.var("clojure.core", "get").invoke(combined, Keyword.intern("value"));
        return String.valueOf(value);
    }

    private static Object field(Object combined, String name) {
        return Clojure.var("clojure.core", "get").invoke(combined, Keyword.intern(name));
    }

    private static boolean describesOp(int port, String op) throws Exception {
        Object ops = field(send(port, RT.map(Keyword.intern("op"), "describe")), "ops");
        return Clojure.var("clojure.core", "contains?").invoke(ops, Keyword.intern(op)) == Boolean.TRUE;
    }

    @Test
    public void startsOnAnEphemeralPortAndWritesThePortFile() throws Exception {
        ClojureNreplService service = startedService();

        assertThat(service.boundPort()).isGreaterThan(0);
        File portFile = new File(temporaryFolder.getRoot(), "nrepl-port");
        assertThat(new String(Files.readAllBytes(portFile.toPath()), StandardCharsets.UTF_8))
            .isEqualTo(Integer.toString(service.boundPort()));
    }

    @Test
    public void aSecondStartOnARunningServiceIsANoOp() {
        ClojureNreplService service = startedService();
        int port = service.boundPort();

        service.start();

        assertThat(service.isRunning()).isTrue();
        assertThat(service.boundPort()).isEqualTo(port);
    }

    @Test
    public void aClientCanEvaluate() throws Exception {
        ClojureNreplService service = startedService();

        Object values = responseValues(service.boundPort(), "(+ 1 2)");

        assertThat(String.valueOf(values)).isEqualTo("[3]");
    }

    @Test
    public void theUserNamespaceHasFpAndRepl() throws Exception {
        ClojureNreplService service = startedService();

        assertThat(valueOf(service.boundPort(), "(str fp/text)")).contains("freeplane.script");
        assertThat(valueOf(service.boundPort(), "(str repl/on-edt)")).contains("freeplane.repl");
    }

    @Test
    public void ciderMiddlewareAddsTheCompleteOp() throws Exception {
        ClojureNreplService plain = startedService();
        ClojureNreplService withCider = service(0, true);
        withCider.start();

        assertThat(withCider.isRunning()).isTrue();
        assertThat(describesOp(plain.boundPort(), "complete")).isFalse();
        assertThat(describesOp(withCider.boundPort(), "complete")).isTrue();
        assertThat(logRecords.hasMessage(Level.INFO, "with CIDER middleware")).isTrue();
    }

    @Test
    public void stopClosesTheSocketAndRemovesThePortFile() throws Exception {
        ClojureNreplService service = startedService();
        int port = service.boundPort();

        service.stop();
        service.stop();

        assertThat(service.isRunning()).isFalse();
        assertThat(new File(temporaryFolder.getRoot(), "nrepl-port")).doesNotExist();
        assertThatThrownBy(() -> new Socket("127.0.0.1", port).close()).isInstanceOf(java.io.IOException.class);
    }

    @Test
    public void aPortInUseIsLoggedAsSevereAndLeavesTheServiceDown() throws Exception {
        try (ServerSocket occupied = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))) {
            int port = occupied.getLocalPort();
            ClojureNreplService service = service(port, false);

            service.start();

            assertThat(service.isRunning()).isFalse();
            assertThat(logRecords.hasMessage(Level.SEVERE, "127.0.0.1:" + port)).isTrue();
        }
    }

    @Test
    public void replSessionsInheritTheScriptClassLoader() throws Exception {
        ClojureNreplService service = startedService();

        String code = "(loop [l (.getContextClassLoader (Thread/currentThread))] "
            + "(cond (nil? l) nil (instance? org.freeplane.plugin.script.ScriptClassLoader l) true :else (recur (.getParent l))))";

        assertThat(valueOf(service.boundPort(), code)).isEqualTo("[\"true\"]");
    }

    @Test
    public void permissionsAreRefreshedBeforeEveryEvaluation() throws Exception {
        permissions.flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_READ_RESTRICTION, false);
        ClojureNreplService service = startedService();
        ScriptClassLoader loader = service.scriptClassLoader();

        valueOf(service.boundPort(), "1");
        assertThat(loader.implies(new FilePermission("/x", "read"))).isFalse();

        permissions.flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_READ_RESTRICTION, true);
        valueOf(service.boundPort(), "2");
        assertThat(loader.implies(new FilePermission("/x", "read"))).isTrue();
    }

    @Test
    public void scriptExecutionDisabledKeepsTheServerDown() {
        permissions.scriptExecution = "false";
        ClojureNreplService service = service(0, false);

        service.start();

        assertThat(service.isRunning()).isFalse();
        assertThat(new File(temporaryFolder.getRoot(), "nrepl-port")).doesNotExist();
        assertThat(logRecords.hasMessage(Level.INFO,
            "Clojure nREPL server not started: script execution is disabled")).isTrue();
    }

    @Test
    public void startOnTheEventDispatchThreadReturnsAtOnceAndTheServerComesUpLater() throws Exception {
        ClojureNreplService service = service(0, true);
        long[] elapsedMillis = new long[1];

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            long begin = System.nanoTime();
            service.start();
            elapsedMillis[0] = (System.nanoTime() - begin) / 1000000;
        });

        assertThat(elapsedMillis[0]).isLessThan(2000);
        for (int attempt = 0; attempt < 600 && !service.isRunning(); attempt++) {
            Thread.sleep(100);
        }
        assertThat(service.isRunning()).isTrue();
    }

    @Test
    public void scriptExecutionAskStartsTheServer() {
        permissions.scriptExecution = "ask";
        ClojureNreplService service = service(0, false);

        service.start();

        assertThat(service.isRunning()).isTrue();
    }

    @Test
    public void securityManagerDeniesFileReadUnlessThePreferencePermitsIt() throws Exception {
        File secret = temporaryFolder.newFile("secret.txt");
        Files.write(secret.toPath(), "contents".getBytes(StandardCharsets.UTF_8));
        permissions.flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_NETWORK_RESTRICTION, true);
        ClojureNreplService service = startedService();
        String code = "(slurp \"" + secret.getAbsolutePath() + "\")";

        Policy originalPolicy = Policy.getPolicy();
        SecurityManager originalManager = System.getSecurityManager();
        try {
            installEnforcement(originalPolicy);
            Object denied = connectAndCombine(service.boundPort(), code);
            permissions.flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_READ_RESTRICTION, true);
            Object allowed = connectAndCombine(service.boundPort(), code);

            assertThat(String.valueOf(field(denied, "err"))).contains("AccessControlException");
            assertThat(String.valueOf(field(allowed, "value"))).isEqualTo("[\"contents\"]");
        } finally {
            System.setSecurityManager(originalManager);
            Policy.setPolicy(originalPolicy);
        }
    }

    private static final class Connection implements Closeable {
        final Closeable transport;
        final Object client;

        Connection(int port) {
            Clojure.var("clojure.core", "require").invoke(Symbol.intern("nrepl.core"));
            transport = (Closeable) Clojure.var("nrepl.core", "connect").invoke(Keyword.intern("port"), port);
            client = Clojure.var("nrepl.core", "client").invoke(transport, 10000);
        }

        String newSession() {
            return (String) Clojure.var("nrepl.core", "new-session").invoke(client);
        }

        Object message(Object... keysAndValues) {
            Object responses = Clojure.var("nrepl.core", "message").invoke(client, RT.mapUniqueKeys(keysAndValues));
            return Clojure.var("nrepl.core", "combine-responses").invoke(responses);
        }

        Object sendOnly(Object... keysAndValues) {
            return Clojure.var("nrepl.core", "message").invoke(client, RT.mapUniqueKeys(keysAndValues));
        }

        String sessionValue(String session, String code) {
            Object combined = message(Keyword.intern("op"), "eval", Keyword.intern("code"), code,
                Keyword.intern("session"), session);
            Object values = field(combined, "value");
            assertThat(values).as("eval of %s answered %s", code, combined).isNotNull();
            return String.valueOf(Clojure.var("clojure.core", "first").invoke(values));
        }

        @Override
        public void close() throws java.io.IOException {
            transport.close();
        }
    }

    private static String firstScriptClassLoaderAbove(String form) {
        return "(loop [l (.getClassLoader (class " + form + "))] "
            + "(cond (nil? l) nil "
            + "(instance? org.freeplane.plugin.script.ScriptClassLoader l) (System/identityHashCode l) "
            + ":else (recur (.getParent l))))";
    }

    @Test
    public void theServerLoaderIsPermissiveAndTheSessionLoaderIsNot() {
        permissions.flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_READ_RESTRICTION, false);
        ClojureNreplService service = startedService();

        assertThat(service.serverClassLoader().implies(new FilePermission("/x", "read"))).isTrue();
        assertThat(service.scriptClassLoader().implies(new FilePermission("/x", "read"))).isFalse();
    }

    // Clojure loads a namespace once per JVM, so nREPL's classes descend from the server loader of the first
    // service started in this test JVM; every service's server loader is recorded to find that one.
    private static final List<ScriptClassLoader> SERVER_LOADERS_OF_EARLIER_SERVICES = new ArrayList<ScriptClassLoader>();

    @After
    public void recordServerLoaders() {
        for (ClojureNreplService service : startedServices) {
            if (service.serverClassLoader() != null) {
                SERVER_LOADERS_OF_EARLIER_SERVICES.add(service.serverClassLoader());
            }
        }
    }

    @Test
    public void nreplsOwnClassesDescendFromTheServerLoader() throws Exception {
        ClojureNreplService service = startedService();
        List<ScriptClassLoader> serverLoaders = new ArrayList<ScriptClassLoader>(SERVER_LOADERS_OF_EARLIER_SERVICES);
        serverLoaders.add(service.serverClassLoader());

        try (Connection connection = new Connection(service.boundPort())) {
            String session = connection.newSession();
            String probe = connection.sessionValue(session, firstScriptClassLoaderAbove("nrepl.server/start-server"));

            ScriptClassLoader loadedNrepl = null;
            for (ScriptClassLoader serverLoader : serverLoaders) {
                if (probe.equals(Integer.toString(System.identityHashCode(serverLoader)))) {
                    loadedNrepl = serverLoader;
                }
            }
            assertThat(loadedNrepl).as("server loader with identity hash %s", probe).isNotNull();
            assertThat(loadedNrepl.implies(new AllPermission())).isTrue();
            assertThat(probe).isNotEqualTo(Integer.toString(System.identityHashCode(service.scriptClassLoader())));
            if (SERVER_LOADERS_OF_EARLIER_SERVICES.isEmpty()) {
                assertThat(loadedNrepl).isSameAs(service.serverClassLoader());
            }
        }
    }

    @Test
    public void sessionCompiledClassesDescendFromTheSessionLoader() throws Exception {
        ClojureNreplService service = startedService();

        try (Connection connection = new Connection(service.boundPort())) {
            String session = connection.newSession();
            String probe = connection.sessionValue(session, firstScriptClassLoaderAbove("(fn [])"));

            assertThat(probe).isEqualTo(Integer.toString(System.identityHashCode(service.scriptClassLoader())));
            assertThat(probe).isNotEqualTo(Integer.toString(System.identityHashCode(service.serverClassLoader())));
        }
    }

    @Test
    public void afterAnInterruptTheSessionStillCompilesUnderTheSessionLoader() throws Exception {
        ClojureNreplService service = startedService();

        try (Connection connection = new Connection(service.boundPort())) {
            String session = connection.newSession();
            // the session thread is replaced only when an evaluation is running
            connection.sendOnly(Keyword.intern("op"), "eval", Keyword.intern("code"), "(Thread/sleep 60000)",
                Keyword.intern("session"), session, Keyword.intern("id"), "long-running");
            Object interrupted = null;
            for (int attempt = 0; attempt < 100; attempt++) {
                interrupted = connection.message(Keyword.intern("op"), "interrupt", Keyword.intern("session"), session,
                    Keyword.intern("interrupt-id"), "long-running");
                if (!String.valueOf(field(interrupted, "status")).contains("session-idle")) {
                    break;
                }
                Thread.sleep(50);
            }
            assertThat(String.valueOf(field(interrupted, "status"))).as("interrupt answered %s", interrupted)
                .doesNotContain("session-idle").doesNotContain("error");
            String probe = connection.sessionValue(session, firstScriptClassLoaderAbove("(fn [])"));

            assertThat(probe).isEqualTo(Integer.toString(System.identityHashCode(service.scriptClassLoader())));
            assertThat(probe).isNotEqualTo(Integer.toString(System.identityHashCode(service.serverClassLoader())));
        }
    }

    @Test
    public void ciderMiddlewareNamespacesAreLoadedAtStartUnderTheServerLoader() throws Exception {
        ClojureNreplService service = service(0, true);
        long begin = System.nanoTime();
        service.start();
        System.out.println("T6: start() with CIDER middleware took " + (System.nanoTime() - begin) / 1000000 + " ms");
        assertThat(service.isRunning()).isTrue();
        List<ScriptClassLoader> serverLoaders = new ArrayList<ScriptClassLoader>(SERVER_LOADERS_OF_EARLIER_SERVICES);
        serverLoaders.add(service.serverClassLoader());

        try (Connection connection = new Connection(service.boundPort())) {
            String session = connection.newSession();
            assertThat(connection.sessionValue(session, "(some? (find-ns 'cider.nrepl.middleware.complete))"))
                .isEqualTo("true");
            String probe = connection.sessionValue(session,
                firstScriptClassLoaderAbove("cider.nrepl.middleware.complete/handle-complete"));

            ScriptClassLoader loadedCider = null;
            for (ScriptClassLoader serverLoader : serverLoaders) {
                if (probe.equals(Integer.toString(System.identityHashCode(serverLoader)))) {
                    loadedCider = serverLoader;
                }
            }
            assertThat(loadedCider).as("server loader with identity hash %s", probe).isNotNull();
            assertThat(loadedCider.implies(new AllPermission())).isTrue();
            assertThat(probe).isNotEqualTo(Integer.toString(System.identityHashCode(service.scriptClassLoader())));
        }
    }

    private static void installEnforcement(Policy originalPolicy) throws Exception {
        Class<?> scriptingPolicy = Class.forName("org.freeplane.plugin.script.ScriptingPolicy");
        Method install = scriptingPolicy.getDeclaredMethod("installRestrictingPolicy");
        install.setAccessible(true);
        Policy.setPolicy(new Policy() {
            @Override
            public boolean implies(ProtectionDomain domain, Permission permission) {
                for (ClassLoader loader = domain.getClassLoader(); loader != null; loader = loader.getParent()) {
                    if (loader instanceof ScriptClassLoader) {
                        return false;
                    }
                }
                return true;
            }
        });
        install.invoke(null);
        try {
            System.setSecurityManager(new SecurityManager());
        } catch (UnsupportedOperationException refused) {
            Policy.setPolicy(originalPolicy);
            assumeTrue("this JVM does not allow installing a SecurityManager: " + refused, false);
        }
    }
}
