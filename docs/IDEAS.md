# Dropcrate – Ideensammlung für spätere Versionen

Sammlung möglicher Erweiterungen nach v1.0. Nichts davon ist beschlossen; Prioritäten werden bei Bedarf festgelegt.
IDs mit Präfix **IDEA-** (bei Übernahme in die [Spezifikation](SPEC.md) bekommen sie eine reguläre ID).

## Wiedergabe

| ID | Idee | Notiz |
|---|---|---|
| IDEA-01 | **Sleep-Timer**: Wiedergabe nach X Minuten oder am Ende des aktuellen Titels stoppen, optional sanft ausblenden. | Fehlt in v1.0 komplett; häufig gewünscht. |
| IDEA-02 | **Synchronisierte Songtexte**: LRC-Zeitstempel nutzen, aktuelle Zeile hervorheben und mitscrollen. | v1.0 zeigt LRC nur als Text (LYR-02). |
| IDEA-03 | **Android Auto**: Bibliothek (Ordner, Alben, Playlists, Warteschlangen) im Auto durchsuchen. | Erfordert Umstieg auf `MediaLibraryService` mit Browse-Baum. |
| IDEA-04 | **Startbildschirm-Widget** mit Cover, Titel und Steuerung. | Glance (Compose für Widgets). |
| IDEA-05 | **ReplayGain / Lautstärkeangleich** aus Tags (RVA2/TXXX:REPLAYGAIN_*). | Nur wenn Tags vorhanden. |

## Bibliothek & Tags

| ID | Idee | Notiz |
|---|---|---|
| IDEA-10 | **Rückgängig** für die letzte Tag-Änderung (Original-Tags in der DB sichern). | Spezifikation EDT-08 (COULD). |
| IDEA-11 | **Dateien nach Muster umbenennen** (z. B. `%track% - %title%`), lokal und in der Dropbox. | Spezifikation EDT-09 (COULD). |
| IDEA-12 | **Kompilations-Flag (TCMP) zur Erkennung nutzen**, nicht nur am Album-Künstler. | Erfordert Speichern des Flags je Song (DB-Spalte) und einmaliges Neu-Einlesen. |
| IDEA-13 | **Album-Künstler-Anzeige frei wählbar** (z. B. „&“, „und“, „;“). | Aktuell fest „A & B“ bzw. „A, B & C“. |
| IDEA-15 | **Ziehen zum Markieren**: In der Mehrfachauswahl lang drücken und über mehrere Songs ziehen, um alle am Stück zu markieren. | Ergänzung zur Mehrfachauswahl (v1.2). |
| IDEA-16 | **Kombination als „Mix“ speichern**: Eine Auswahl mehrerer Interpreten, Genres oder Sammlungen (z. B. Paramore + Hayley Williams) als automatische Playlist speichern, die neue Songs dieser Einträge von selbst aufnimmt. | Ergänzung zu „Kombinationen abspielen“ (v1.3). |

## Dropbox & Sicherung

| ID | Idee | Notiz |
|---|---|---|
| IDEA-20 | **Dropbox als Ziel der automatischen Sicherung** (`<Dropbox-Wurzel>/../Dropcrate-Backups/`). | Spezifikation BAK-01/BAK-06 („später“). |
| IDEA-21 | **Import-„Waisen“**: Einträge aus einer Sicherung, deren Song (noch) fehlt, aufheben und später automatisch zuordnen. | Spezifikation BAK-04; v1.0 meldet sie nur im Bericht. |
| IDEA-22 | **Periodischer Dropbox-Sync** im Hintergrund (z. B. alle 6 h, nur WLAN). | Für v1.0 bewusst verworfen (Sync beim Start reicht); bei Bedarf wieder aufnehmen. |
| IDEA-27 | **Kontowechsel absichern**: Dropbox-Konto-ID (`account_id`) speichern. Wird ein *anderes* Konto verbunden, offene Dropbox-Aufträge des alten Kontos (Tag-Ausgang, Übertragungen) mit Hinweis verwerfen und den Streaming-Cache leeren. | Anlass: Dropbox-Hinweis zu Multi-Workspace-OAuth (Dez. 2026). Die E-Mail dient nur der Anzeige; ohne Absicherung entstehen beim Kontowechsel nur Fehlermeldungen, kein Datenverlust. |

## Streaming bei langsamem oder wackeligem Netz

Aktueller Stand (v1.5): Wiedergabe startet nach ca. 2,5 s Puffer, gepuffert werden bis ca. 50 s (Media3-Standard), HTTP-Zeitlimit ca. 8 s.
Schlägt das Laden nach den automatischen Wiederholungen fehl, springt die App zum nächsten abspielbaren Titel. Vorausladen (nächste 2 Titel) und Cache helfen bereits.
Umsetzen, sobald es einen konkreten Anlassfall gibt.

| ID | Idee | Notiz |
|---|---|---|
| IDEA-23 | **WLAN beim Streamen wachhalten**: `WAKE_MODE_NETWORK` statt `WAKE_MODE_LOCAL`, damit Android das WLAN bei ausgeschaltetem Bildschirm nicht drosselt. | Einzeiler in `PlaybackService`. |
| IDEA-24 | **Größerer Puffer für Dropbox-Titel**: bis ca. 3 Minuten statt 50 s, um längere Funklöcher zu überbrücken. | Eigene `DefaultLoadControl`; bei MP3 nur wenige MB. |
| IDEA-25 | **Längere Zeitlimits und mehr Wiederholungen** beim Laden (ca. 20 s statt 8 s). | `DefaultHttpDataSource`-Timeouts, `LoadErrorHandlingPolicy`. |
| IDEA-26 | **Warten statt überspringen**: Bei Netzfehlern pausieren, „Warte auf Verbindung …“ anzeigen und automatisch weiterspielen, sobald das Netz zurück ist. Überspringen nur, wenn der Titel wirklich nicht abspielbar ist (Netz laut Regeln verboten, offline, Datei fehlt). | Änderung in `onPlayerError`; Fehlerart unterscheiden. |

## Statistiken

| ID | Idee | Notiz |
|---|---|---|
| IDEA-31 | **Statistiken in die Sicherung** auch als lesbaren CSV-Export. | |
