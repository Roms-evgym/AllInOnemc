package dev.codex.servertoolkit;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Local management API and optional Cloudflare Quick Tunnel. */
public final class WebDashboardManager {
    private final ServerToolkit plugin;
    private HttpServer server;
    private Process tunnel;
    private volatile String publicUrl = "";
    private final Map<String, Long> pendingCodes = new ConcurrentHashMap<>();
    private final Map<String, Long> sessions = new ConcurrentHashMap<>();
    private final Map<String, Integer> exchangeFailures = new ConcurrentHashMap<>();
    private final Map<String, Long> exchangeBlockedUntil = new ConcurrentHashMap<>();

    public String issueCode(Player player) {
        if (!player.hasPermission("servertoolkit.webadmin")) return null;
        pendingCodes.entrySet().removeIf(entry -> entry.getValue() < System.currentTimeMillis());
        String code;
        do { code = String.format(Locale.ROOT, "%06d", new SecureRandom().nextInt(1_000_000)); }
        while (pendingCodes.containsKey(code));
        pendingCodes.put(code, System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(5));
        return code;
    }

    public WebDashboardManager(ServerToolkit plugin) {
        this.plugin = plugin;
        if (!plugin.getConfig().getBoolean("web-dashboard.enabled", true)) {
            plugin.getLogger().info("Web-Dashboard ist deaktiviert (web-dashboard.enabled=false).");
            return;
        }
        int port = Math.max(1024, Math.min(65535, plugin.getConfig().getInt("web-dashboard.port", 8765)));
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
            server.createContext("/", this::handle);
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "AllInOne-WebDashboard");
                t.setDaemon(true);
                return t;
            }));
            server.start();
            plugin.getLogger().info("Web-Dashboard API lokal gestartet: http://127.0.0.1:" + port);
            if (plugin.getConfig().getBoolean("web-dashboard.cloudflare-tunnel", true)) startTunnel(port);
        } catch (IOException ex) {
            plugin.getLogger().severe("Web-Dashboard konnte nicht gestartet werden: " + ex.getMessage());
        }
    }

    private void startTunnel(int port) {
        String executable = plugin.getConfig().getString("web-dashboard.cloudflared-path", "cloudflared");
        try {
            tunnel = new ProcessBuilder(executable, "tunnel", "--no-autoupdate", "--url",
                    "http://127.0.0.1:" + port).redirectErrorStream(true).start();
            Thread reader = new Thread(() -> {
                try (var input = tunnel.getInputStream();
                     var lines = new java.io.BufferedReader(new java.io.InputStreamReader(input, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = lines.readLine()) != null) {
                        java.util.regex.Matcher m = java.util.regex.Pattern
                                .compile("https://[a-z0-9-]+\\.trycloudflare\\.com").matcher(line);
                        if (m.find()) {
                            publicUrl = m.group();
                            plugin.getLogger().info("==============================================");
                            plugin.getLogger().info("AllInOne Management Website: " + publicUrl);
                            plugin.getLogger().info("Admin-Zugang nur über /webadmin und einmaligen Ingame-Code.");
                            plugin.getLogger().info("==============================================");
                        } else if (line.toLowerCase(Locale.ROOT).contains("error")) {
                            plugin.getLogger().warning("[Cloudflare Tunnel] " + line);
                        }
                    }
                } catch (IOException ex) {
                    if (plugin.isEnabled()) plugin.getLogger().warning("Cloudflare-Tunnel-Ausgabe: " + ex.getMessage());
                }
            }, "AllInOne-CloudflareTunnel-Output");
            reader.setDaemon(true);
            reader.start();
        } catch (IOException ex) {
            plugin.getLogger().warning("cloudflared wurde nicht gefunden. Installiere cloudflared auf dem Minecraft-Server; danach Plugin neu starten. Lokale API läuft auf Port " + port + ".");
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path.equals("/") || path.equals("/index.html") || path.equals("/admin")) {
            send(exchange, 200, "text/html; charset=utf-8", PAGE);
            return;
        }
        if (path.equals("/api/public") && exchange.getRequestMethod().equals("GET")) {
            send(exchange, 200, "application/json", onMainThread(this::publicOverviewJson));
            return;
        }
        if (path.equals("/api/exchange") && exchange.getRequestMethod().equals("POST")) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String ip = exchange.getRemoteAddress().getAddress().getHostAddress();
            long now = System.currentTimeMillis();
            Long blockedUntil = exchangeBlockedUntil.get(ip);
            if (blockedUntil != null && blockedUntil > now) {
                send(exchange, 429, "application/json", "{\"error\":\"Zu viele Versuche. Bitte eine Minute warten.\"}");
                return;
            }
            if (blockedUntil != null) exchangeBlockedUntil.remove(ip);
            String code = extractJsonString(body, "code").trim();
            Long expiry = pendingCodes.remove(code);
            if (expiry == null || expiry < now) {
                int failures = exchangeFailures.merge(ip, 1, Integer::sum);
                if (failures >= 5) {
                    exchangeFailures.remove(ip);
                    exchangeBlockedUntil.put(ip, now + TimeUnit.MINUTES.toMillis(1));
                }
                send(exchange, 401, "application/json", "{\"error\":\"Code ungültig oder abgelaufen\"}");
                return;
            }
            exchangeFailures.remove(ip);
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            String session = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            sessions.put(session, System.currentTimeMillis() + TimeUnit.HOURS.toMillis(12));
            send(exchange, 200, "application/json", "{\"token\":\"" + session + "\"}");
            return;
        }
        if (!path.startsWith("/api/")) { send(exchange, 404, "text/plain", "Not found"); return; }
        if (!authorized(exchange)) { send(exchange, 401, "application/json", "{\"error\":\"Nicht angemeldet\"}"); return; }
        if (path.equals("/api/overview") && exchange.getRequestMethod().equals("GET")) {
            send(exchange, 200, "application/json", onMainThread(this::overviewJson));
            return;
        }
        if (path.equals("/api/action") && exchange.getRequestMethod().equals("POST")) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String command = extractJsonString(body, "command").trim();
            if (!safeCommand(command)) { send(exchange, 400, "application/json", "{\"error\":\"Befehl nicht erlaubt\"}"); return; }
            String result = onMainThread(() -> {
                boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
                return "{\"ok\":" + ok + ",\"message\":\"Befehl ausgeführt\"}";
            });
            send(exchange, 200, "application/json", result);
            return;
        }
        send(exchange, 404, "application/json", "{\"error\":\"Nicht gefunden\"}");
    }

    private String extractJsonString(String body, String key) {
        String marker = "\"" + key + "\"";
        int keyAt = body.indexOf(marker);
        if (keyAt < 0) return "";
        int colon = body.indexOf(':', keyAt + marker.length());
        if (colon < 0) return "";
        int start = body.indexOf('"', colon + 1);
        if (start < 0) return "";
        StringBuilder value = new StringBuilder();
        boolean escaped = false;
        for (int i = start + 1; i < body.length(); i++) {
            char ch = body.charAt(i);
            if (escaped) { value.append(ch); escaped = false; }
            else if (ch == 92) escaped = true;
            else if (ch == 34) return value.toString();
            else value.append(ch);
        }
        return "";
    }

    private boolean safeCommand(String command) {
        if (command.isBlank() || command.length() > 220 || command.startsWith("/")) return false;
        String root = command.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        if (!java.util.Set.of("say", "kick", "ban", "pardon", "gamemode", "time", "weather",
                "difficulty", "whitelist", "rank", "punish", "mute", "unmute", "tp", "tphere",
                "heal", "feed", "fly", "vanish", "eco", "money", "broadcast").contains(root)) return false;
        return !command.contains("\n") && !command.contains("\r") && !command.contains(";");
    }

    private boolean authorized(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) return false;
        String session = header.substring(7);
        Long expiry = sessions.get(session);
        if (expiry == null) return false;
        if (expiry < System.currentTimeMillis()) { sessions.remove(session); return false; }
        return true;
    }

    private String publicOverviewJson() {
        YamlConfiguration stats = YamlConfiguration.loadConfiguration(new java.io.File(plugin.getDataFolder(), "stats.yml"));
        var playerSection = stats.getConfigurationSection("players");
        int tracked = 0, kills = 0, deaths = 0;
        if (playerSection != null) {
            tracked = playerSection.getKeys(false).size();
            for (String id : playerSection.getKeys(false)) {
                kills += stats.getInt("players." + id + ".kills");
                deaths += stats.getInt("players." + id + ".deaths");
            }
        }
        YamlConfiguration clans = YamlConfiguration.loadConfiguration(new java.io.File(plugin.getDataFolder(), "clans.yml"));
        var clanSection = clans.getConfigurationSection("clans");
        StringBuilder clanJson = new StringBuilder("[");
        boolean first = true;
        if (clanSection != null) for (String key : clanSection.getKeys(false)) {
            if (!first) clanJson.append(",");
            first = false;
            clanJson.append("{\"name\":\"").append(json(clans.getString("clans." + key + ".name", key)))
                    .append("\",\"members\":").append(clans.getStringList("clans." + key + ".members").size())
                    .append(",\"wins\":").append(clans.getInt("clans." + key + ".maceWins")).append("}");
        }
        clanJson.append("]");
        YamlConfiguration economy = YamlConfiguration.loadConfiguration(new java.io.File(plugin.getDataFolder(), "economy.yml"));
        var balances = economy.getConfigurationSection("balances");
        double total = 0;
        if (balances != null) for (String id : balances.getKeys(false)) total += economy.getDouble("balances." + id);
        return "{\"server\":\"" + json(Bukkit.getName()) + "\",\"online\":" + Bukkit.getOnlinePlayers().size()
                + ",\"maxPlayers\":" + Bukkit.getMaxPlayers() + ",\"trackedPlayers\":" + tracked
                + ",\"kills\":" + kills + ",\"deaths\":" + deaths + ",\"clans\":" + clanJson
                + ",\"clanCount\":" + (clanSection == null ? 0 : clanSection.getKeys(false).size())
                + ",\"economyTotal\":" + String.format(Locale.US, "%.2f", total)
                + ",\"currency\":\"" + json(plugin.getConfig().getString("economy.currency-name", "Coins")) + "\"}";
    }

    private String overviewJson() {
        StringBuilder out = new StringBuilder("{");
        out.append("\"server\":\"").append(json(Bukkit.getName())).append("\",");
        out.append("\"mode\":\"").append(json(plugin.getConfig().getString("mode", "SURVIVAL"))).append("\",");
        out.append("\"online\":").append(Bukkit.getOnlinePlayers().size()).append(",");
        out.append("\"maxPlayers\":").append(Bukkit.getMaxPlayers()).append(",");
        out.append("\"worlds\":[");
        boolean first = true;
        for (var world : Bukkit.getWorlds()) {
            if (!first) out.append(",");
            first = false;
            out.append("{\"name\":\"").append(json(world.getName())).append("\",\"players\":")
                    .append(world.getPlayers().size()).append("}");
        }
        out.append("],\"players\":[");
        first = true;
        for (Player p : Bukkit.getOnlinePlayers().stream().sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER)).toList()) {
            if (!first) out.append(",");
            first = false;
            out.append("{\"name\":\"").append(json(p.getName())).append("\",\"uuid\":\"")
                    .append(p.getUniqueId()).append("\",\"world\":\"").append(json(p.getWorld().getName()))
                    .append("\",\"health\":").append(String.format(Locale.US, "%.1f", p.getHealth()))
                    .append(",\"food\":").append(p.getFoodLevel()).append(",\"ping\":").append(p.getPing()).append("}");
        }
        out.append("],\"stats\":[");
        YamlConfiguration stats = YamlConfiguration.loadConfiguration(new java.io.File(plugin.getDataFolder(), "stats.yml"));
        var section = stats.getConfigurationSection("players");
        first = true;
        if (section != null) for (String id : section.getKeys(false)) {
            String base = "players." + id;
            if (!first) out.append(",");
            first = false;
            out.append("{\"uuid\":\"").append(json(id)).append("\",\"name\":\"")
                    .append(json(stats.getString(base + ".name", "Unbekannt"))).append("\",\"kills\":")
                    .append(stats.getInt(base + ".kills")).append(",\"deaths\":").append(stats.getInt(base + ".deaths"))
                    .append(",\"playtime\":").append(stats.getLong(base + ".playtime-seconds"))
                    .append(",\"babyScore\":").append(stats.getInt(base + ".baby-score"))
                    .append(",\"hearts\":").append(stats.getDouble(base + ".heart-units", 0) / 2.0).append("}");
        }
        out.append("],\"memoryUsed\":").append((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576L);
        out.append(",\"memoryMax\":").append(Runtime.getRuntime().maxMemory() / 1048576L);
        out.append(",\"tunnelUrl\":\"").append(json(publicUrl)).append("\"}");
        return out.toString();
    }

    private <T> T onMainThread(java.util.concurrent.Callable<T> task) {
        if (Bukkit.isPrimaryThread()) {
            try { return task.call(); } catch (Exception ex) { throw new RuntimeException(ex); }
        }
        var future = new java.util.concurrent.CompletableFuture<T>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try { future.complete(task.call()); } catch (Exception ex) { future.completeExceptionally(ex); }
        });
        try { return future.get(5, TimeUnit.SECONDS); }
        catch (Exception ex) { throw new RuntimeException("Server-Thread antwortet nicht", ex); }
    }

    private boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return java.security.MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
    private String json(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == 34 || ch == 92) out.append((char) 92).append(ch);
            else if (ch == 10) out.append((char) 92).append('n');
            else if (ch == 13) out.append((char) 92).append('r');
            else if (ch == 9) out.append((char) 92).append('t');
            else out.append(ch);
        }
        return out.toString();
    }

    private void send(HttpExchange exchange, int status, String type, String body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Content-Security-Policy", "default-src 'self'; style-src 'unsafe-inline'; script-src 'unsafe-inline'");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) { out.write(bytes); }
    }

    public void shutdown() {
        if (server != null) server.stop(0);
        if (tunnel != null) {
            tunnel.destroy();
            try { if (!tunnel.waitFor(2, TimeUnit.SECONDS)) tunnel.destroyForcibly(); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); tunnel.destroyForcibly(); }
        }
    }

    private static final String PAGE = """
<!doctype html><html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>AllInOne • Management</title>
<style>
:root{color-scheme:dark;--bg:#0b1020;--panel:#131b2f;--line:#26334e;--muted:#91a0ba;--text:#eef3ff;--accent:#8b7cff;--green:#42d6a4}
*{box-sizing:border-box}body{margin:0;background:radial-gradient(ellipse at top,#182446,var(--bg) 60%);color:var(--text);font:15px system-ui,Arial}header{padding:24px max(20px,calc((100vw - 1200px)/2));border-bottom:1px solid var(--line);display:flex;justify-content:space-between;align-items:center}h1{font-size:22px;margin:0}small,.muted{color:var(--muted)}main{max-width:1200px;margin:28px auto;padding:0 20px}.grid{display:grid;grid-template-columns:repeat(4,1fr);gap:14px}.panel,.metric{background:#131b2fdd;border:1px solid var(--line);border-radius:16px;padding:18px}.metric b{display:block;font-size:30px;margin-top:8px}.wide{grid-column:span 2}h2{font-size:17px;margin:0 0 14px}.row{display:flex;gap:10px;align-items:center;justify-content:space-between;padding:10px 0;border-bottom:1px solid #26334e}.row:last-child{border:0}button,input{font:inherit;border:1px solid var(--line);border-radius:10px;padding:10px 13px;background:#0c1428;color:var(--text)}button{cursor:pointer;background:var(--accent);border:0;font-weight:650}button.secondary{background:#253451}input{width:100%;margin:6px 0 12px}.login{max-width:420px;margin:12vh auto}.hidden{display:none}.tag{color:var(--green)}table{width:100%;border-collapse:collapse}td,th{text-align:left;padding:10px 7px;border-bottom:1px solid var(--line)}th{color:var(--muted);font-weight:500}.scroll{overflow:auto}.actions{display:grid;grid-template-columns:1fr auto;gap:8px}.actions input{margin:0}@media(max-width:800px){.grid{grid-template-columns:repeat(2,1fr)}.wide{grid-column:span 2}}@media(max-width:480px){.grid{grid-template-columns:1fr}.wide{grid-column:auto}header{padding:18px}}
</style></head><body><header><div><h1>✦ AllInOne <span class="muted">Management</span></h1><small id="subtitle">Server-Dashboard</small></div><button id="logout" class="secondary hidden" onclick="logout()">Abmelden</button></header>
<main id="public" class="login panel"><h2 id="publicTitle">AllInOne Server</h2><p class="muted">Öffentliche Server-Website · Live-Statistiken</p><div class="grid"><div class="metric"><small>Spieler online</small><b id="pubOnline">–</b></div><div class="metric"><small>Spieler insgesamt</small><b id="pubPlayers">–</b></div><div class="metric"><small>Clans</small><b id="pubClans">–</b></div><div class="metric"><small>Economy gesamt</small><b id="pubMoney">–</b></div><div class="metric"><small>Kills</small><b id="pubKills">–</b></div><div class="metric"><small>Tode</small><b id="pubDeaths">–</b></div></div><section class="panel" style="margin-top:16px"><h2>Clan-Rangliste</h2><div id="pubClanList" class="muted">Lade Daten …</div></section><section class="panel" style="margin-top:16px"><h2>Admin-Verbindung</h2><p class="muted">Im Spiel <b>/webadmin</b> eingeben. Den einmaligen Code hier eintragen. Du benötigst <b>servertoolkit.webadmin</b>.</p><input id="connectCode" inputmode="numeric" maxlength="6" autocomplete="one-time-code" placeholder="6-stelliger Ingame-Code"><button onclick="login()">Admin-Dashboard öffnen</button><p id="loginError" class="muted"></p></section></main>
<main id="app" class="hidden"><div class="grid">
<div class="metric"><small>Spieler online</small><b id="online">–</b><span class="muted" id="max">–</span></div>
<div class="metric"><small>Spielmodus</small><b id="mode">–</b><span class="muted">Aktiver Backend-Modus</span></div>
<div class="metric"><small>Arbeitsspeicher</small><b id="memory">–</b><span class="muted">belegt / maximal</span></div>
<div class="metric"><small>Welten</small><b id="worldCount">–</b><span class="muted">geladene Welten</span></div>
<section class="panel wide"><h2>Online-Spieler</h2><div class="scroll"><table><thead><tr><th>Spieler</th><th>Welt</th><th>HP</th><th>Ping</th><th>Aktion</th></tr></thead><tbody id="players"></tbody></table></div></section>
<section class="panel wide"><h2>Spielerstatistiken</h2><div class="scroll"><table><thead><tr><th>Spieler</th><th>Kills</th><th>Tode</th><th>Spielzeit</th><th>BABY Score</th><th>Herzen</th></tr></thead><tbody id="stats"></tbody></table></div></section>
<section class="panel wide"><h2>Welten</h2><div id="worlds"></div></section>
<section class="panel wide"><h2>Server-Verwaltung</h2><p class="muted">Erlaubte Konsolenbefehle: say, kick, ban, pardon, gamemode, time, weather, difficulty, whitelist, rank, punish, mute, tp, heal, feed, fly, vanish, eco.</p><div class="actions"><input id="command" placeholder="z. B. say Hallo vom Dashboard"><button onclick="runCommand()">Ausführen</button></div><p id="actionResult" class="muted"></p></section>
</div></main><script>
let token=sessionStorage.getItem('aio-token')||'';
async function loadPublic(){try{let r=await fetch('/api/public');let d=await r.json();document.getElementById('publicTitle').textContent=d.server+' • Server';document.getElementById('pubOnline').textContent=d.online+' / '+d.maxPlayers;document.getElementById('pubPlayers').textContent=d.trackedPlayers;document.getElementById('pubClans').textContent=d.clanCount;document.getElementById('pubMoney').textContent=Number(d.economyTotal).toLocaleString('de-DE',{minimumFractionDigits:2})+' '+d.currency;document.getElementById('pubKills').textContent=d.kills;document.getElementById('pubDeaths').textContent=d.deaths;document.getElementById('pubClanList').innerHTML=d.clans.sort((a,b)=>b.wins-a.wins).map((c,i)=>'<div class=row><span>'+(i+1)+'. '+esc(c.name)+'</span><span>'+c.members+' Mitglieder · '+c.wins+' Siege</span></div>').join('')||'Noch keine Clans.'}catch(e){document.getElementById('pubClanList').textContent='Statistiken derzeit nicht verfügbar.'}}

async function api(path,opts={}){let r=await fetch(path,{...opts,headers:{'Content-Type':'application/json','Authorization':'Bearer '+token,...opts.headers}});if(r.status===401){logout();throw Error('Anmeldung abgelaufen')}let d=await r.json();if(!r.ok)throw Error(d.error||'Fehler');return d}
async function login(){try{let r=await fetch('/api/exchange',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({code:document.getElementById('connectCode').value})});let d=await r.json();if(!r.ok)throw Error(d.error||'Code ungültig');token=d.token;sessionStorage.setItem('aio-token',token);document.getElementById('public').classList.add('hidden');show();refresh()}catch(e){document.getElementById('loginError').textContent=e.message||'Verbindung fehlgeschlagen.'}}
function show(){document.getElementById('public').classList.add('hidden');document.getElementById('app').classList.remove('hidden');document.getElementById('logout').classList.remove('hidden')}
function logout(){token='';sessionStorage.removeItem('aio-token');document.getElementById('public').classList.remove('hidden');document.getElementById('app').classList.add('hidden');document.getElementById('logout').classList.add('hidden')}
function duration(s){let h=Math.floor(s/3600),m=Math.floor(s%3600/60);return h+'h '+m+'m'}
async function refresh(){try{let d=await api('/api/overview');document.getElementById('online').textContent=d.online;document.getElementById('max').textContent='von '+d.maxPlayers+' Slots';document.getElementById('mode').textContent=d.mode;document.getElementById('memory').textContent=d.memoryUsed+' / '+d.memoryMax+' MB';document.getElementById('worldCount').textContent=d.worlds.length;document.getElementById('subtitle').textContent=d.server+(d.tunnelUrl?' • '+d.tunnelUrl:'');
document.getElementById('players').innerHTML=d.players.map(p=>'<tr><td>'+esc(p.name)+'</td><td>'+esc(p.world)+'</td><td>'+p.health+'</td><td>'+p.ping+' ms</td><td><button class="secondary" onclick="kick(\''+esc(p.name)+'\')">Kick</button></td></tr>').join('')||'<tr><td colspan="5">Niemand online</td></tr>';
document.getElementById('stats').innerHTML=d.stats.sort((a,b)=>b.kills-a.kills).map(p=>'<tr><td>'+esc(p.name)+'</td><td>'+p.kills+'</td><td>'+p.deaths+'</td><td>'+duration(p.playtime)+'</td><td>'+p.babyScore+'</td><td>'+p.hearts+'</td></tr>').join('');
document.getElementById('worlds').innerHTML=d.worlds.map(w=>'<div class="row"><span>'+esc(w.name)+'</span><span class="tag">'+w.players+' Spieler</span></div>').join('')}catch(e){}}
function esc(s){return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
async function runCommand(){let c=document.getElementById('command').value;try{let d=await api('/api/action',{method:'POST',body:JSON.stringify({command:c})});document.getElementById('actionResult').textContent=d.message;document.getElementById('command').value='';refresh()}catch(e){document.getElementById('actionResult').textContent=e.message}}
async function kick(name){let reason=prompt('Kick-Grund für '+name+':','Vom Management entfernt');if(reason===null)return;try{await api('/api/action',{method:'POST',body:JSON.stringify({command:'kick '+name+' '+reason})});refresh()}catch(e){alert(e.message)}}
loadPublic();if(token){api('/api/overview').then(()=>{document.getElementById('public').classList.add('hidden');show();refresh()}).catch(()=>logout())}setInterval(()=>{loadPublic();if(token)refresh()},15000);
</script></body></html>
""";
}
