package org.freeplane.plugin.clojure;

final class NreplSettings {
    static final String ENABLED_PROPERTY = "clojure_nrepl_enabled";
    static final String PORT_PROPERTY = "clojure_nrepl_port";
    static final String CIDER_MIDDLEWARE_PROPERTY = "clojure_nrepl_cider_middleware";
    static final int DEFAULT_PORT = 7888;
    private static final int MAXIMUM_PORT = 65535;

    static final class Result {
        private final NreplSettings settings;
        private final String problem;

        private Result(NreplSettings settings, String problem) {
            this.settings = settings;
            this.problem = problem;
        }

        boolean isValid() {
            return settings != null;
        }

        NreplSettings settings() {
            return settings;
        }

        String problem() {
            return problem;
        }
    }

    private final boolean enabled;
    private final int port;
    private final boolean ciderMiddleware;

    private NreplSettings(boolean enabled, int port, boolean ciderMiddleware) {
        this.enabled = enabled;
        this.port = port;
        this.ciderMiddleware = ciderMiddleware;
    }

    static Result parse(String enabled, String port, String ciderMiddleware) {
        String portText = port == null ? "" : port.trim();
        int parsedPort = DEFAULT_PORT;
        if (!portText.isEmpty()) {
            try {
                parsedPort = Integer.parseInt(portText);
            } catch (NumberFormatException notAnInteger) {
                return new Result(null, PORT_PROPERTY + " is not an integer: '" + port + "'");
            }
            if (parsedPort < 0 || parsedPort > MAXIMUM_PORT) {
                return new Result(null, PORT_PROPERTY + " is outside 0.." + MAXIMUM_PORT + ": " + parsedPort);
            }
        }
        return new Result(new NreplSettings(parseBoolean(enabled), parsedPort, parseBoolean(ciderMiddleware)), null);
    }

    private static boolean parseBoolean(String value) {
        return value != null && Boolean.parseBoolean(value.trim());
    }

    boolean enabled() {
        return enabled;
    }

    int port() {
        return port;
    }

    boolean ciderMiddleware() {
        return ciderMiddleware;
    }
}
