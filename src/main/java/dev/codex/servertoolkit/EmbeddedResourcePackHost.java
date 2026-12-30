package dev.codex.servertoolkit;

import com.sun.net.httpserver.HttpServer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.InetSocketAddress;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.Executors;

final class EmbeddedResourcePackHost {
    private final JavaPlugin plugin;
    private HttpServer server;
    private byte[] packBytes;
    private byte[] sha1;

    EmbeddedResourcePackHost(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        String host = plugin.getConfig().getString("resource-pack.host", "").trim();
        if (host.isEmpty()) {
            plugin.getLogger().warning("Resource-Pack ist im Plugin-JAR enthalten. Setze resource-pack.host auf die öffentliche IP oder Domain, damit Spieler es automatisch laden können.");
            return;
        }
        try (var input = plugin.getResource("resource-pack.zip")) {
            if (input == null) throw new IllegalStateException("resource-pack.zip fehlt im Plugin-JAR");
            packBytes = input.readAllBytes();
            sha1 = MessageDigest.getInstance("SHA-1").digest(packBytes);
            int port = plugin.getConfig().getInt("resource-pack.port", 8765);
            server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
            server.createContext("/allinone-resource-pack.zip", exchange -> {
                if (!exchange.getRequestMethod().equalsIgnoreCase("GET") && !exchange.getRequestMethod().equalsIgnoreCase("HEAD")) {
                    exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                    exchange.sendResponseHeaders(405, -1);
                } else {
                    exchange.getResponseHeaders().set("Content-Type", "application/zip");
                    exchange.getResponseHeaders().set("Cache-Control", "public, max-age=300");
                    if (exchange.getRequestMethod().equalsIgnoreCase("HEAD")) {
                        exchange.getResponseHeaders().set("Content-Length", Integer.toString(packBytes.length));
                        exchange.sendResponseHeaders(200, -1);
                    } else {
                        exchange.sendResponseHeaders(200, packBytes.length);
                        try (var out = exchange.getResponseBody()) { out.write(packBytes); }
                    }
                }
                exchange.close();
            });
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread thread = new Thread(r, "AllInOne-ResourcePack");
                thread.setDaemon(true);
                return thread;
            }));
            server.start();
            String url = "http://" + host + ":" + port + "/allinone-resource-pack.zip";
            plugin.getConfig().set("resource-pack.url", url);
            plugin.getConfig().set("resource-pack.sha1", HexFormat.of().formatHex(sha1));
            plugin.saveConfig();
            plugin.getLogger().info("Eingebettetes Resource-Pack wird unter " + url + " bereitgestellt.");
        } catch (Exception exception) {
            plugin.getLogger().severe("Resource-Pack-Server konnte nicht gestartet werden: " + exception.getMessage());
        }
    }

    void send(Player player) {
        if (packBytes == null || sha1 == null) return;
        String url = plugin.getConfig().getString("resource-pack.url", "").trim();
        if (!url.isEmpty()) player.setResourcePack(url, sha1, false);
    }

    void shutdown() {
        if (server != null) server.stop(1);
    }
}
