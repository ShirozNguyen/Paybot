package com.paybot.managers;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.paybot.PayBotPlugin;
import com.paybot.utils.SchedulerUtils;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Localhost HTTP IPC bridge client connecting the Minecraft server to the Paybot Discord bot.
 * Uses Gson exclusively and always attaches X-Secret-Key authentication header.
 *
 * @version 2.0.0
 */
public class DiscordIpcClient {

    private static final Gson GSON = new Gson();
    private final PayBotPlugin plugin;

    public DiscordIpcClient(PayBotPlugin plugin) {
        this.plugin = plugin;
    }

    private String getBaseUrl() {
        int port = plugin.getConfig().getInt("discord.ipc-port", 24733);
        return "http://127.0.0.1:" + port + "/internal";
    }

    private String getSecretKey() {
        return plugin.getConfig().getString("discord.ipc-secret",
                plugin.getConfig().getString("discord.bot-secret", "")).trim();
    }

    public void pingAsync(Consumer<Boolean> callback) {
        SchedulerUtils.runAsync(plugin, () -> {
            boolean online = false;
            HttpURLConnection conn = null;
            try {
                URL url = new URL(getBaseUrl() + "/status");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(2500);
                conn.setReadTimeout(2500);
                String secret = getSecretKey();
                if (!secret.isEmpty()) {
                    conn.setRequestProperty("X-Secret-Key", secret);
                }
                online = (conn.getResponseCode() == 200);
            } catch (Exception ignored) {
                online = false;
            } finally {
                if (conn != null) conn.disconnect();
            }
            final boolean result = online;
            if (callback != null) {
                SchedulerUtils.runSync(plugin, () -> callback.accept(result));
            }
        });
    }

    public void notifyPaymentAsync(String playerName, String txType, int amount, String code) {
        if (!plugin.getConfig().getBoolean("discord.enabled", false)) return;

        SchedulerUtils.runAsync(plugin, () -> {
            JsonObject payload = new JsonObject();
            payload.addProperty("player_name", playerName);
            payload.addProperty("tx_type", txType);
            payload.addProperty("amount", amount);
            payload.addProperty("code", code);
            postJson("/notify-payment", payload);
        });
    }

    public void syncConfigAsync(Map<String, Object> settings) {
        if (!plugin.getConfig().getBoolean("discord.enabled", false)) return;

        SchedulerUtils.runAsync(plugin, () -> {
            JsonObject payload = new JsonObject();
            payload.addProperty("source", "MINECRAFT");
            payload.add("settings", GSON.toJsonTree(settings != null ? settings : Map.of()));
            postJson("/sync-from-game", payload);
        });
    }

    private void postJson(String endpoint, JsonObject payload) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(getBaseUrl() + endpoint);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            String secret = getSecretKey();
            if (!secret.isEmpty()) {
                conn.setRequestProperty("X-Secret-Key", secret);
            }
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setDoOutput(true);

            byte[] out = GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(out);
            }
            conn.getResponseCode();
        } catch (Exception e) {
            if (plugin.getConfig().getBoolean("debug-mode", false)) {
                plugin.getLogger().warning("[Paybot] Discord IPC request failed (" + endpoint + "): " + e.getMessage());
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
