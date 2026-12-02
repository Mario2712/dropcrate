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

## Statistiken

| ID | Idee | Notiz |
|---|---|---|
| IDEA-30 | **Jahresrückblick „Mein Musikjahr“**: Top-Titel/-Interpreten, Hörzeit, neu entdeckt, Lieblingsmonat. | Spezifikation STA-07 (COULD). |
| IDEA-31 | **Statistiken in die Sicherung** auch als lesbaren CSV-Export. | |
