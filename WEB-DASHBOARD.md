# AllInOne Web-Website und Admin-Dashboard

Das Plugin stellt eine öffentliche Server-Website und einen getrennten, nur per Ingame-Code erreichbaren Admin-Bereich bereit.

## Öffentliche Website

- Die Hauptseite unter `/` ist ohne Anmeldung erreichbar.
- Sie zeigt Online-Spieler, erfasste Spieler, Kills, Tode, Economy-Gesamtguthaben und eine Clan-Rangliste.
- Öffentliche Daten werden automatisch aktualisiert.
- Der Admin-Bereich wird erst nach erfolgreicher Code-Verknüpfung angezeigt.

## Admin-Zugang per Ingame-Code

1. Gib einem Spieler die Permission `servertoolkit.webadmin`.
2. Der berechtigte Spieler gibt im Spiel `/webadmin` ein.
3. Der Server zeigt einen sechsstelligen Einmal-Code an.
4. Der Spieler öffnet die öffentliche Website und gibt den Code im Abschnitt „Admin-Verbindung“ ein.
5. Bei Erfolg wird das Admin-Dashboard freigeschaltet.

Sicherheit:
- Die Permission wird serverseitig geprüft.
- Der Code ist fünf Minuten gültig und kann nur einmal verwendet werden.
- Nach dem Einlösen erhält der Browser eine zufällige Sitzung, die zwölf Stunden gültig ist.
- Die alte gemeinsame Token-Anmeldung ist deaktiviert.
- Standardmäßig hat nur die Operator-Gruppe die Permission. Mit deinem Permissionsystem kannst du sie gezielt vergeben, z. B. `/lp user <Spieler> permission set servertoolkit.webadmin true`.

## Cloudflare Quick Tunnel (ohne Router-Portfreigabe)

1. Installiere `cloudflared` auf demselben Rechner bzw. Container, auf dem der Minecraft-Server läuft.
2. Stelle sicher, dass `cloudflared` im PATH liegt. Alternativ trage unter `web-dashboard.cloudflared-path` den absoluten Programmpfad ein.
3. Starte den Minecraft-Server bzw. lade das Plugin neu.
4. Sobald Cloudflare den Quick Tunnel erstellt hat, erscheint eine Adresse wie `https://<zufall>.trycloudflare.com` in der Server-Konsole.
5. Öffne diese Adresse für die öffentliche Website. Admins verknüpfen sich anschließend mit `/webadmin`.

Quick-Tunnel-Adressen sind temporär und können sich nach einem Neustart ändern. Es ist kein eingehender Router-Port erforderlich; der Server baut die Verbindung ausgehend zu Cloudflare auf.

### Linux (Ubuntu/Debian, x86-64)

Lade die aktuelle Linux-Binärdatei von der offiziellen Cloudflare-Downloadseite herunter und installiere sie als `cloudflared` im PATH. Danach prüfen:

```bash
cloudflared --version
```

### macOS (Apple Silicon)

```bash
brew install cloudflared
cloudflared --version
```

### Windows

Installiere cloudflared über das offizielle Windows-Installationspaket von Cloudflare. Prüfe danach in PowerShell:

```powershell
cloudflared.exe --version
```

Falls Windows den Befehl für den Serverprozess nicht findet, setze `web-dashboard.cloudflared-path` auf den vollständigen Pfad zur `cloudflared.exe`.

## Konfiguration

```yaml
web-dashboard:
  enabled: true
  port: 8765
  cloudflare-tunnel: true
  cloudflared-path: "cloudflared"
```

- `enabled: false` schaltet Website und API ab.
- `cloudflare-tunnel: false` lässt nur den lokalen Server auf `127.0.0.1) laufen.

## Admin-Dashboard

- Online-Spieler inklusive Welt, Gesundheit und Ping
- Kills, Tode, Spielzeit, BABY-Score und Lifesteal-Herzen aus `stats.yml`
- Geladene Welten und Spieleranzahl
- JVM-Speichernutzung
- Kick-Aktion und eingeschränkte Konsole für freigegebene Befehle

Die Web-API ist an `127.0.0.1` gebunden. Der Cloudflare-Tunnel ist der externe Zugang. Die öffentliche API enthält ausschließlich die für die Website vorgesehenen Serverübersichten; Verwaltungsaktionen erfordern eine gültige Admin-Sitzung.
