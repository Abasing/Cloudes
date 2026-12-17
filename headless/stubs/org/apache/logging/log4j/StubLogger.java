package org.apache.logging.log4j;

/**
 * TEST-RIG STUB - the implementation behind {@link LogManager#getLogger}.
 * warn/error go to stdout so failures are visible in CI logs; debug stays
 * quiet (mirrors the real default level).
 */
final class StubLogger implements Logger {

    private final String name;

    StubLogger(String name) {
        this.name = name;
    }

    public void info(String message) {
        System.out.println("[" + name + "] " + message);
    }

    public void warn(String message) {
        System.out.println("[" + name + "] WARN " + message);
    }

    public void error(String message) {
        System.out.println("[" + name + "] ERROR " + message);
    }

    public void debug(String message) {
        // quiet by default - mirrors the real default log level
    }

    public void trace(String message, Object... params) {
        // quiet
    }

    public void info(String message, Object... params) {
        info(message);
    }

    public void warn(String message, Object... params) {
        warn(message);
    }

    public void error(String message, Object... params) {
        error(message);
    }

    public void debug(String message, Object... params) {
        // quiet
    }
}
