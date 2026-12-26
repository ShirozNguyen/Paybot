package com.paybot.security;

import com.paybot.core.security.SensitiveLogMasker;

import java.util.logging.Filter;
import java.util.logging.LogRecord;

/**
 * System-level log filter blocking accidental secret leakage (API tokens, keys,
 * passwords, card PIN/serial) without swallowing unrelated epoch timestamps.
 *
 * @version 2.0.0
 */
public final class PayBotSensitiveLogFilter implements Filter {

    private static volatile boolean registered = false;

    private PayBotSensitiveLogFilter() {
    }

    public static synchronized void register(java.util.logging.Logger logger) {
        if (registered) return;
        registered = true;

        PayBotSensitiveLogFilter filter = new PayBotSensitiveLogFilter();
        if (logger != null) {
            logger.setFilter(filter);
        }
        try {
            java.util.logging.Logger root = java.util.logging.Logger.getLogger("");
            if (root != null) {
                root.setFilter(filter);
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> logManagerClass = Class.forName("org.apache.logging.log4j.LogManager");
            Object rootLogger = logManagerClass.getMethod("getRootLogger").invoke(null);
            if (rootLogger != null) {
                registerLog4jFilter(rootLogger);
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerLog4jFilter(Object rootLogger) {
        try {
            Class<?> filterClass = Class.forName("org.apache.logging.log4j.core.Filter");
            java.lang.reflect.Method addFilter = rootLogger.getClass().getMethod("addFilter", filterClass);
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                    filterClass.getClassLoader(),
                    new Class<?>[]{filterClass},
                    (p, method, args) -> {
                        String mName = method.getName();
                        if ("filter".equals(mName) && args != null && args.length > 0) {
                            for (Object arg : args) {
                                if (arg != null && isSensitive(arg.toString())) {
                                    Class<?> resultClass = Class.forName("org.apache.logging.log4j.core.Filter$Result");
                                    return Enum.valueOf((Class<Enum>) resultClass, "DENY");
                                }
                            }
                            Class<?> resultClass = Class.forName("org.apache.logging.log4j.core.Filter$Result");
                            return Enum.valueOf((Class<Enum>) resultClass, "NEUTRAL");
                        }
                        if ("isStarted".equals(mName)) return true;
                        if ("isStopped".equals(mName)) return false;
                        return null;
                    }
            );
            addFilter.invoke(rootLogger, proxy);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean isLoggable(LogRecord record) {
        if (record == null) return true;
        String msg = record.getMessage();
        if (msg != null && isSensitive(msg)) {
            return false;
        }
        Object[] params = record.getParameters();
        if (params != null) {
            for (Object p : params) {
                if (p != null && isSensitive(p.toString())) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean isSensitive(String text) {
        return SensitiveLogMasker.containsSecret(text);
    }
}
