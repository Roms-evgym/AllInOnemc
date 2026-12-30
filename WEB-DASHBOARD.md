# AllInOne Web-Dashboard

Das Paper-Plugin stellt ein geschütztes Management-Dashboard mit Live-Spielern, Welten, Spielerstatistiken und einer eingeschränkten Admin-Befehlsausführung bereit.

## Cloudflare Quick Tunnel (ohne Router-Portfreigabe)

1. Installiere `cloudflared` auf demselben Rechner bzw. Container, auf dem der Minecraft-Server läuft.
2. Stelle sicher, dass `cloudflared` im PATH liegt. Alternativ trage in `plugins/ServerToolkit/config.yml` unter `web-dashboard.cloudflared-path` den absoluten Programmpfad ein.
3. Starte den Minecraft-Server bzw. lade das Plugin neu.
4. Beim ersten Start erzeugt das Plugin einen langen Admin-Token. Er wird einmalig in der Server-Konsole ausgegeben und in `plugins/ServerToolkit/config.yml` gespeichert.
5. Sobald Cloudflare den Quick Tunnel erstellt hat, erscheint eine Adresse wie `https://<zufall>.trycloudflare.com` in der Server-Konsole.
6. Öffne diese Adresse und melde dich mit dem Admin-Token an.

Quick-Tunnel-Adressen sind temporär und können sich nach einem Neustart ändern. Es ist kein eingehender Router-Port erforderlich; der Server baut die Verbindung ausgehend zu Cloudflare auf.

### Linux (Ubuntu/Debian, x86-64)

Lade die aktuelle Linux-Binärdatei von der offiziellen Cloudflare-Downloadseite herunter und installiere sie als `cloudflared` im PATH. Danach prüfen:

```bash
cloudflared --version
```

### macOS (Apple Silicon)

Installiere cloudflared mit Homebrew:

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
  token: ""
```

- `enabled: false` schaltet Dashboard und API ab.
- `cloudflare-tunnel: false` lässt nur die lokale API auf `127.0.0.1` laufen.
- Der Token wird beim ersten Start automatisch erzeugt. Teile ihn nicht und veröffentliche ihn nicht.
- Das Dashboard aktualisiert die Online-Spieler und Statistiken automatisch alle fünf Sekunden.

## Enthaltene Funktionen

- Online-Spieler inklusive Welt, Gesundheit und Ping
- Kills, Tode, Spielzeit, BABY-Score und Lifesteal-Herzen aus `stats.yml`
- Geladene Welten und Spieleranzahl
- JVM-Speichernutzung
- Kick-Aktion und eingeschränkte Konsole für freigegebene Befehle

Die Web-API ist an `127.0.0.1` gebunden. Der Cloudflare-Tunnel ist der einzige externe Zugang. Der Token ist ein geheimer Admin-Schlüssel.
