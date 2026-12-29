package com.paybot.compat;

import java.lang.reflect.Method;

/**
 * Multi-version permission checker supporting MC 26.3/26.4+ PermissionSet/PermissionLevel APIs,
 * legacy hasPermissions(int)/hasPermission(int), and PlayerList.isOp(NameAndId/GameProfile).
 *
 * @version 2.0.0
 */
public class PermissionHelper {

    public static boolean hasPermissions(Object target, int level) {
        if (target == null) return false;

        // 1. MC 26.x PermissionSource.permissions().hasPermission(Permission)
        try {
            Method mPerms = target.getClass().getMethod("permissions");
            Object permSet = mPerms.invoke(target);
            if (permSet != null) {
                Object permObj = resolveLevelPermission(level);
                if (permObj != null) {
                    for (Method m : permSet.getClass().getMethods()) {
                        if ("hasPermission".equals(m.getName()) && m.getParameterCount() == 1
                                && m.getParameterTypes()[0].isInstance(permObj)) {
                            Object r = m.invoke(permSet, permObj);
                            if (r instanceof Boolean b) return b;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. Direct hasPermissions(int)
        try {
            Method m = target.getClass().getMethod("hasPermissions", int.class);
            return (Boolean) m.invoke(target, level);
        } catch (Throwable ignored) {}

        // 3. Direct hasPermission(int)
        try {
            Method m = target.getClass().getMethod("hasPermission", int.class);
            return (Boolean) m.invoke(target, level);
        } catch (Throwable ignored) {}

        // 4. getPermissionLevel()
        try {
            Method m = target.getClass().getMethod("getPermissionLevel");
            Object res = m.invoke(target);
            if (res instanceof Number) {
                return ((Number) res).intValue() >= level;
            }
        } catch (Throwable ignored) {}

        // 5. Fallback via server PlayerList.isOp(NameAndId / GameProfile / Player)
        try {
            Object server = invokeNoArg(target, "getServer");
            if (server == null) server = invokeNoArg(target, "server");
            if (server != null) {
                Object pl = invokeNoArg(server, "getPlayerList");
                if (pl != null) {
                    Object playerObj = invokeNoArg(target, "getPlayer");
                    if (playerObj == null) playerObj = target;
                    Object nameAndId = invokeNoArg(playerObj, "nameAndId");
                    Object profile = invokeNoArg(playerObj, "getGameProfile");
                    for (Object candidate : new Object[]{nameAndId, profile, playerObj}) {
                        if (candidate == null) continue;
                        for (Method m : pl.getClass().getMethods()) {
                            if ("isOp".equals(m.getName()) && m.getParameterCount() == 1
                                    && m.getParameterTypes()[0].isInstance(candidate)) {
                                Object r = m.invoke(pl, candidate);
                                if (r instanceof Boolean b) return b;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        return false;
    }

    private static Object resolveLevelPermission(int level) {
        String fieldName;
        if (level >= 4) fieldName = "COMMANDS_OWNER";
        else if (level >= 3) fieldName = "COMMANDS_ADMIN";
        else if (level >= 2) fieldName = "COMMANDS_GAMEMASTER";
        else if (level >= 1) fieldName = "COMMANDS_MODERATOR";
        else return null;

        try {
            Class<?> permsCls = Class.forName("net.minecraft.server.permissions.Permissions");
            return permsCls.getField(fieldName).get(null);
        } catch (Throwable ignored) {}
        return null;
    }

    private static Object invokeNoArg(Object obj, String methodName) {
        try {
            return obj.getClass().getMethod(methodName).invoke(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
