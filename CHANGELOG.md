# Changelog

## 28.–30. Dezember 2026

> Zusammenfassung der in diesem Zeitraum dokumentierten Änderungen in AllInOneMC. Der Großteil der aufgeführten Commits stammt vom 30. Dezember 2026.

### Neue Spielmodi

- **BABY-Modus:** Neue Spielrunden- und Rollenmechaniken sowie Synchronisierung zwischen Server-Komponenten.
- Lobby- und Arenagenerierung erweitert; eigene End-Lobby ergänzt.
- Neue Luxusvilla-Map mit Pool und zusätzliche 3D-Modelle.
- Möbel und Geräte in der BABY-Welt sind interaktiv.
- Sechs spezielle Blöcke sowie Pixel-Art-Texturen hinzugefügt.
- Rettungs-Countdown und Schutzmechaniken ergänzt; Räume werden nach einer Runde zurückgesetzt.

- **Lifesteal:** Neuer Spielmodus mit Herzraub-Mechanik.
- Herzwerte werden in halben Herzen gespeichert und bei Schaden korrekt berechnet.
- Getrennte Inventare und Positionen sowie Shop-/Verkaufspreise ergänzt.
- Statistiken werden zwischen den Server-Komponenten synchronisiert.

### Items und Resource Pack

- Custom-Item-Texturen und 3D-Modelle miteinander verknüpft.
- Item-Texturen überarbeitet; Möbel-, Geräte- und BABY-Modelle ergänzt.
- Export des eingebetteten Resource Packs korrigiert und nicht verwendete Assets entfernt.
- Resource Pack wird als ZIP veröffentlicht und über HTTPS bereitgestellt.
- Veröffentlichung gegen parallele Zugriffe abgesichert.

### Wirtschaft und Aufträge

- `/sell` unterstützt nun grundsätzlich alle Inventar-Items.
- Für Custom Items gilt standardmäßig ein konfigurierbarer Verkaufsmultiplikator von **5×**.
- Custom Items werden bei Aufträgen anhand ihrer Item-Metadaten genauer unterschieden.
- Aufträge unterstützen Stückpreise und Teil-Erfüllungen.
- Manuelle Auftragserfüllung erfolgt standardmäßig in 10er-Schritten.
- Beim normalen Verkauf werden passende Kaufaufträge automatisch berücksichtigt, wenn deren Stückpreis höher als der reguläre Verkaufspreis ist.
- Neue `/orders`-Menüs zum Verkaufen und Erstellen von Aufträgen:
  - Items aus dem eigenen Inventar auswählen.
  - Vanilla- und Custom-Items durchsuchen.
  - Suchdialog und Seitennavigation.
  - Passende offene Kaufaufträge zum ausgewählten Item anzeigen.

### Web-Dashboard und Administration

- Öffentliche Dashboard-Seite mit Server-Statistiken und Clan-Übersicht ergänzt.
- Admin-Anmeldung über zeitlich begrenzte Einmal-Codes und Sitzungen.
- Neuer Ingame-Befehl `/webadmin` für den Dashboard-Zugang.
- Code-Abfragen gegen Missbrauch begrenzt; veraltete gemeinsame Token-Anmeldung entfernt.
- Dokumentation und Anleitung für Cloudflare Quick Tunnel ergänzt.

### NPCs und Berechtigungen

- NPC-Bearbeitung durch Rang-Berechtigungen abgesichert.
- Modus-NPCs können mit Rangvoraussetzungen konfiguriert werden.
- Öffentliche Menü-Aktionen bleiben ohne zusätzliche Rangbeschränkung nutzbar.

### Dokumentation

- Dokumentation zu Spielmodi, Welten, Resource Pack und Web-Administration erweitert.

---

*Hinweis: Dieser Changelog fasst die Änderungen thematisch zusammen und ist keine vollständige Liste jedes einzelnen Commits.*
