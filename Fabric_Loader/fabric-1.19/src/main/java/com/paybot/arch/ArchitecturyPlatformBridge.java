package com.paybot.arch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Unified Architectury API platform bridge with automatic native fallback.
 * Detects Architectury API at runtime (supporting both dev.architectury and legacy
 * me.shedaniel packages) and exposes platform metadata cleanly across loaders.
 *
 * @version 1.0.0
 */
public final class ArchitecturyPlatformBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("paybot");
    private static volatile boolean initialized = false;
    private static volatile boolean architecturyActive = false;
    private static volatile String detectedEnvironment = "native-fallback";

    private ArchitecturyPlatformBridge() {
    }

    public static synchronized void initialize(String loaderHint) {
        if (initialized) {
            return;
        }
        initialized = true;
        if (probePlatformClass("dev.architectury.platform.Platform")) {
            architecturyActive = true;
            detectedEnvironment = "architectury:" + loaderHint;
            LOGGER.info("[Paybot] Architectury API bridge active ({}).", detectedEnvironment);
        } else if (probePlatformClass("me.shedaniel.architectury.platform.Platform")) {
            architecturyActive = true;
            detectedEnvironment = "architectury-legacy:" + loaderHint;
            LOGGER.info("[Paybot] Architectury API legacy bridge active ({}).", detectedEnvironment);
        } else {
            architecturyActive = false;
            detectedEnvironment = "native-fallback:" + loaderHint;
            LOGGER.info("[Paybot] Architectury API not present — running in safe native fallback mode ({}).", loaderHint);
        }
    }

    public static boolean isArchitecturyActive() {
        return architecturyActive;
    }

    public static String getDetectedEnvironment() {
        return detectedEnvironment;
    }

    public static Path resolveConfigFolder(Path fallbackPath) {
        for (String clsName : new String[]{
                "dev.architectury.platform.Platform",
                "me.shedaniel.architectury.platform.Platform"}) {
            try {
                Class<?> cls = Class.forName(clsName);
                Object res = cls.getMethod("getConfigFolder").invoke(null);
                if (res instanceof Path) {
                    return (Path) res;
                }
            } catch (Throwable ignored) {
            }
        }
        return fallbackPath;
    }

    private static boolean probePlatformClass(String className) {
        try {
            Class.forName(className);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
