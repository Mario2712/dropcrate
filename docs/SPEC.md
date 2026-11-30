# Dropcrate – Spezifikation (v1.0)

> Schlanker, werbefreier Offline-First-Musikplayer für Android (Google Pixel, Android 17),
> orientiert an Musicolet, mit lokaler Bibliothek **und** Dropbox als zweiter Quelle.
>
> **Stand v1.0:** Umgesetzt bis einschließlich M9; Release-Kandidat in Vorbereitung. Weitere Ideen: [IDEAS.md](IDEAS.md).
> Prioritäten: **MUST** = MVP · **SHOULD** = v1.0 · **COULD** = später/optional · **WONT** = bewusst nicht in v1.

---

## 0. Eckdaten & Entscheidungen auf einen Blick

| Thema | Entscheidung |
|---|---|
| Bibliothek | lokal ~1.300 Songs / ~8 GB, Dropbox ~10 GB (wachsend); **nur MP3** |
| Quellen | genau **ein** lokaler Wurzelordner (`/Musik`) + genau **ein** Dropbox-Ordner (`/Medien/Musik`); Struktur `<Interpret>/<JJJJ_Album>/`; lokal ist i. d. R. Teilmenge der Dropbox, teils auch lokal-only |
| Speicherzugriff | „Zugriff auf alle Dateien“ (`MANAGE_EXTERNAL_STORAGE`), Sideload |
| Dropbox-Zugriff | zwei „Full Dropbox“-Registrierungen; Release-Wurzel `/Medien/Musik`, Debug-Wurzel `/Medien/MusikDebug` (Test-Subset); harte Schreibsperre außerhalb der Wurzel (DBX-09) |
| Trennzeichen | `,` `;` `/` `|` `&` `ft.` `feat.` + Ausnahmeliste; Schreiben immer als `A; B` |
| Fehlende Tags | **nichts erfinden, nichts in Dateien schreiben**; nur Anzeige-Platzhalter |
| Sortierung | Ordner: natürliche Sortierung nach Ordnername (`JJJJ_Titel`); Alben eines Interpreten: nach Jahr-Tag |
| Queues | automatisch beim Abspielen, max. **5**, die am längsten nicht gespielte wird ersetzt, Bereinigung nach 7 Tagen |
| Favoriten | **ein** Favoriten-Flag (Herz), kein separates „Like“ |
| Wiedergabe-Extras | keine (kein EQ, Sleep-Timer, ReplayGain, Crossfade, Android Auto, Widget); Repeat: aus / Queue / Song |
| Lyrics | nur unsynchronisiert; integrierte Suche (LRCLIB) + Browser-Fallback |
| Cover | nur eingebettet (keine `cover.jpg`), integrierte Suche + Browser-Fallback, Standard 800 px |
| Sammlungen | neues Konzept „Sammlungen“ statt Genre-Missbrauch (2.3b) |
| Netz | WLAN alles · Hotspot alles, Streaming nach Rückfrage · Mobil-Heimnetz alles · **Roaming: nur lokal** |
| Cache | Default **1 GB**, Vorausladen der nächsten **2** Songs |
| Tag-Edit Dropbox | Offline-Edit mit automatischem späteren Upload (Outbox); lokale + Dropbox-Kopie werden beide aktualisiert |
| UI | dunkel: AMOLED-Schwarz, grüner Akzent, Musicolet-artige Bedienung |
| Build | GitHub Actions (öffentliches Repo), Debug- & Release-App getrennt, Release per Git-Tag |
| Backup | Export/Import als ZIP; Auto-Backup wöchentlich lokal, später optional Dropbox |
| Löschen | **Die App löscht nie einen Song vollständig.** Einzige Ausnahme: lokale Kopie entfernen, wenn eine verifiziert identische Kopie in der Dropbox liegt |
| Package | `io.github.mario2712.dropcrate` |
| Projekt | ein Gradle-Modul; Entwicklung durch Claude Code direkt im Repo |
| Musicolet | kein Import von Favoriten/Play-Counts |

---

## 1. Ziele & Nicht-Ziele

### Ziele
- Musicolet-ähnliche Bedienung für die tatsächlich genutzten Funktionen – schnell, offline, ohne Werbung/Tracking.
- **Zwei Quellen, eine Bibliothek:** lokaler Ordner + Dropbox-Ordner, zusammengeführt; **lokal hat Vorrang**.
- **Benutzerdaten sind vom Datei-Lebenszyklus entkoppelt:** Favoriten, Playlists, Play-Counts überleben Löschen, Verschieben und erneutes Kopieren einer Datei.
- Bequemes Verschieben zwischen „lokal“ und „nur Dropbox“ direkt aus der App.
- Tag-Bearbeitung inkl. Cover- und Lyrics-Suche, mit Rückschreiben in die Dropbox.

### Nicht-Ziele (v1)
- Kein Play-Store-Release, Single-User, Sideload.
- Keine Online-Dienste außer Dropbox – **Ausnahme:** Cover-/Lyrics-Suche auf Knopfdruck (2.14).
- Kein Equalizer, Sleep-Timer, ReplayGain, Crossfade, Geschwindigkeit, Android Auto, Wear OS, Widget.
- Kein vollwertiger Dropbox-Sync-Client.
- Chromecast: frühestens nach v1 (siehe PLY-12).

---

## 2. Funktionale Requirements

### 2.0 UI-Referenz (aus Musicolet-Screenshots abgeleitet)

Vorbild für Bedienung und Informationsdichte, nicht Pixel-Vorlage.

- **Theme:** dunkel. Default **AMOLED-Schwarz**, Option „Dunkelgrau“; Akzentfarbe Default Grün, wählbar.
  Kein helles Theme in v1. Material-3-Komponenten, aber kompakte, listenlastige Dichte.
- **Navigation:** untere Icon-Tab-Leiste, swipebar, Indikator über dem aktiven Tab:
  `Warteschlangen · Wiedergabe · Ordner · Alben · Interpreten · Genres · Playlists · Suche · ⋮ Mehr`.
  **Now Playing ist ein eigener Tab.**
- **Listen-Tabs:** eigenes Filter-Suchfeld, Sortieren-Button, Zahnrad für Tab-Einstellungen.
- **Interpreten-Tab:** Chips `Interpreten | Album-Künstler | Komponisten`.
- **Genres-Tab:** Chips `Genres | Sammlungen` (2.3b).
- **Now Playing:** großes Cover; Titel, Interpret, Album; Aktionsreihe `♥ · ⓘ · Zu Playlist · ⋯` links,
  `Repeat · Shuffle` rechts; Seekbar; Steuerzeile `Lyrics · ⏮ · ⏯ · ⏭ · Queue` (statt Lautstärke/EQ).
- **Warteschlangen-Dialog:** siehe QUE-08.
- **Playlists-Tab:** Smart-Listen oben, darunter eigene Playlists, „+ Neue Wiedergabeliste“.
- **Tag-Editor:** Cover mit Overlay „Bearbeiten“/„Löschen“, „Songtext bearbeiten“, Formular (EDT-01).

### 2.1 Bibliothek & Quellen

| ID | Req | Prio |
|---|---|---|
| LIB-01 | Genau **ein** lokaler Musik-Wurzelordner (Default `/Musik`), rekursiv indexiert. | MUST |
| LIB-02 | Dropbox-Konto verbinden, genau **ein** Dropbox-Wurzelordner (Default Release `/Medien/Musik`, Debug `/Medien/MusikDebug`). | MUST |
| LIB-03 | Format **MP3** (ID3v1, ID3v2.3, ID3v2.4). Weitere Formate (M4A, FLAC, Opus) technisch vorbereitet, aber nicht getestet. | MUST (MP3) / COULD (Rest) |
| LIB-04 | Inkrementeller Rescan: lokal per mtime/Größe (+ FileObserver solange App läuft), Dropbox per `list_folder`-Cursor. | MUST |
| LIB-05 | Gleicher Song lokal **und** in Dropbox → **ein** Bibliothekseintrag; Wiedergabe lokal, Dropbox als Fallback. | MUST |
| LIB-06 | Verschwundene Dateien werden „nicht verfügbar“, nie gelöscht (Benutzerdaten bleiben). | MUST |
| LIB-07 | Quellen-Badge pro Song: lokal / Dropbox gecacht / nur Dropbox / lokal-only (nicht in Dropbox). | SHOULD |
| LIB-08 | **„Aufs Handy laden“**: Dropbox-Song / Album / Ordner / Queue / Playlist **in den lokalen Musikordner** herunterladen (gleicher relativer Pfad wie in der Dropbox). Danach regulär „lokal“. Läuft als Hintergrund-Download mit Fortschritt, nach Netzwerk-Matrix. | MUST |
| LIB-11 | **„Nur in Dropbox behalten“** (Gegenstück): lokale Kopie löschen – **nur wenn** die Dropbox-Kopie nachweislich identisch ist (Dropbox-`content_hash` lokal berechnet und verglichen). Sonst Abbruch mit Hinweis. | MUST |
| LIB-12 | **Lokal-only-Songs** (z. B. frisch aufs Handy heruntergeladen) sind erkennbar und **nur per Aktion** in die Dropbox hochladbar (gleicher relativer Pfad). Kein automatischer Upload. | SHOULD |
| LIB-13 | **Kein vollständiges Löschen:** Die App bietet keine Funktion, Songs zu löschen – weder lokal-only-Dateien noch Dateien in der Dropbox. Dropbox-Uploads überschreiben nur (mit `rev`-Prüfung), löschen nie. Einzige Löschoperation ist LIB-11 (lokale Kopie, wenn verifiziert identische Dropbox-Kopie existiert). | MUST |
| LIB-09 | Ausschlussliste (Ordner/Dateien ignorieren, Mindestdauer). | SHOULD |
| LIB-10 | Quellenmodus / Offline-Verhalten – siehe **2.13**. | MUST |

### 2.2 Tag-Modell (Multi-Value)

| ID | Req | Prio |
|---|---|---|
| TAG-01 | Mehrwertig: **Interpret, Album-Künstler, Komponist, Songtexter, Genre, Sammlung**. Trennzeichen (konfigurierbar, Default wie in Musicolet): `,` `;` `/` `|` `&` `ft.` `feat.`. **Nicht** angewendet auf Titel und Album (z. B. „Flowers for Vases / Descansos“ bleibt ganz). | MUST |
| TAG-02 | Leerzeichen trimmen, leere Segmente ignorieren (abschließendes `;`), Duplikate entfernen; native ID3v2.4-Mehrfachwerte (Null-Separator) ebenfalls lesen. | MUST |
| TAG-03 | **Ausnahmeliste** für Namen, die ein Trennzeichen enthalten – bei so vielen Trennzeichen zwingend: z. B. „AC/DC“, „Simon & Garfunkel“, „Earth, Wind & Fire“, „Tyler, the Creator“. Vorschlag beim Scan: Werte, die *ohne* Split häufig vorkommen, als Ausnahme anbieten. | MUST |
| TAG-04 | Beim **Schreiben** (Tag-Editor) werden Mehrfachwerte normalisiert als `A; B` geschrieben. | MUST |
| TAG-05 | **Fehlende Tags:** es wird nichts erfunden und nichts in Dateien geschrieben. Anzeige: fehlender Titel → Dateiname grau als Platzhalter (nur Anzeige), fehlendes Album/Interpret → Gruppe „Unbekannt“. | MUST |
| TAG-06 | Sortierfelder (`TSOP`, `TSO2`, `TSOA`) respektieren; „The …“ beim Sortieren ignorieren (Option). | COULD |

### 2.3 Browsen & Navigation

| ID | Req | Prio |
|---|---|---|
| NAV-01 | Tab-Leiste wie in 2.0; Reihenfolge änderbar, Tabs ausblendbar. | MUST |
| NAV-02 | Interpreten-Tab mit Chips `Interpreten | Album-Künstler | Komponisten`; Auswahl wird gemerkt. | MUST |
| NAV-02b | Jeder Listen-Tab: Filter-Suchfeld, Sortieren, Tab-Einstellungen. | MUST |
| NAV-03 | Genre → Songs/Alben des Genres; ein Song mit `Rock; Pop` erscheint in beiden. | MUST |
| NAV-04 | **Ordneransicht** als Baum, lokal + Dropbox über den relativen Pfad zusammengeführt. | MUST |
| NAV-05 | **Ordner-Sortierung:** natürliche Sortierung nach Ordnername (Default; `2008_…` vor `2010_…`, `2` vor `10`). Songs im Ordner nach Disc/Track-Nr., dann Dateiname. Pro Ordner abweichend wählbar und gemerkt. | MUST |
| NAV-05b | **Alben eines Interpreten/Album-Künstlers/Komponisten:** nach Jahr-Tag aufsteigend (Default), Fallback Albumname. | MUST |
| NAV-06 | Globale Suche (Titel, Interpret, Album, Komponist, Genre, Sammlung, Dateiname) Ergebnisse beim Tippen. Umsetzung zunächst per indizierter LIKE-Suche (bei ~1.300 Songs im Millisekundenbereich); FTS nur bei Bedarf. | MUST |
| NAV-07 | Album-Detail: Cover, Jahr, Disc-Gruppierung, Gesamtdauer. | MUST |
| NAV-08 | Fast-Scroll mit Buchstaben-Index. | SHOULD |
| NAV-09 | Mehrfachauswahl → abspielen, als nächstes, anhängen, zu Playlist, Tags bearbeiten, Favorit, aufs Handy laden, nur in Dropbox behalten. | MUST |

### 2.3b Sammlungen (neu)

Problem: Genre wird bisher für Zusammengehöriges wie „Marvel Cinematic Universe“ oder „Game of Thrones“ genutzt,
weil nichts Passenderes existierte. Lösung: eigenes Feld **Sammlung**, gespeichert im Standard-Tag
**„Grouping“ (ID3 `TIT1`, „Content group“)** – den lesen/schreiben auch andere Player und Tag-Editoren.

| ID | Req | Prio |
|---|---|---|
| COL-01 | Feld „Sammlung“ (mehrwertig) im Tag-Editor, gespeichert in `TIT1`. | MUST |
| COL-02 | Genres-Tab mit Chip `Sammlungen`: Liste der Sammlungen → Alben der Sammlung **chronologisch nach Jahr-Tag**, dann alle Songs. | MUST |
| COL-03 | **Migrationshilfe:** „Genre → Sammlung verschieben“: wählt man z. B. das Genre „Marvel Cinematic Universe“, werden alle betroffenen Songs per Batch umgeschrieben (Genre-Wert entfernt, Sammlung gesetzt; Dropbox-Write-back gemäß EDT-05). | SHOULD |
| COL-04 | „Sammlung abspielen“ erzeugt eine Queue in chronologischer Reihenfolge. | MUST |

### 2.4 Wiedergabe

| ID | Req | Prio |
|---|---|---|
| PLY-01 | Hintergrundwiedergabe, Media-Notification, Lockscreen, Bluetooth-/Headset-Tasten, Audio-Fokus. | MUST |
| PLY-02 | Gapless – kein Muss, kommt bei MP3 mit LAME-Header durch ExoPlayer ohne Zusatzaufwand. | COULD |
| PLY-03 | **Repeat**: aus → Queue → Song (ein Button, zyklisch). | MUST |
| PLY-03b | **Shuffle sichtbar**: Die Queue wird tatsächlich neu gemischt angezeigt (man sieht, was als nächstes kommt, und kann umsortieren); der aktuelle Song bleibt oben. **Unshuffle** stellt die Originalreihenfolge wieder her. | MUST |
| PLY-04 | Fortsetzen nach App-Neustart/Reboot (Queue, Song, Position). | MUST |
| PLY-05 | Pause beim Trennen des Kopfhörers. | MUST |
| PLY-06…11 | Sleep-Timer, ReplayGain, EQ, Geschwindigkeit, Headset-Mehrfachklick, Crossfade. | WONT |
| PLY-12 | **Chromecast** (Cast-Button im Now-Playing → Wiedergabe auf TV/Nest-Lautsprecher, Handy wird Fernbedienung). Media3 `CastPlayer`; Dropbox-Songs per temporärem Link direkt, lokale Songs brauchen einen kleinen HTTP-Server in der App. Aufwand ~6–10 h. | COULD (nach v1) |

### 2.5 Warteschlangen (Multi-Queue)

Queues entstehen automatisch beim Abspielen und werden nicht bewusst verwaltet.

| ID | Req | Prio |
|---|---|---|
| QUE-01 | Max. **5** Queues (konfigurierbar 1–10). | MUST |
| QUE-02 | Jede Queue speichert Songliste, Index, Position, Shuffle-/Repeat-Status, Originalreihenfolge, `last_played_at`. | MUST |
| QUE-03 | Umschalten im Warteschlangen-Dialog; die vorherige behält ihren Stand. | MUST |
| QUE-04 | **Antippen eines Songs** in einer Liste (Album, Ordner, Genre, Sammlung, Playlist, Interpret, Suchergebnis): Gibt es bereits eine Queue **aus genau dieser Quelle**, wird zu ihr gewechselt und zum Song gesprungen; sonst **neue Queue** aus der ganzen Liste, Start beim angetippten Song. „Als nächstes“/„Anhängen“ über Long-Press. | MUST |
| QUE-05 | Queue bearbeiten: Drag & Drop, Swipe-to-remove, Undo. | MUST |
| QUE-06 | Queue umbenennen, löschen, als Playlist speichern. | MUST |
| QUE-07 | Persistenz in Room. | MUST |
| QUE-08 | Warteschlangen-Dialog wie Musicolet: nummerierte Liste mit Name, Radio-Button (aktiv), ▶ (spielt), Stift, ✕, Drag-Handle, „Alle anderen Warteschlangen löschen“. | MUST |
| QUE-09 | **Automatische Benennung:** Album → Albumname, Ordner → Ordnername, Interpret → Name; Playlist und Genre mit Präfix: „Playlist: Metallica“, „Genre: Film Score“, „Sammlung: Game of Thrones“. | MUST |
| QUE-10 | Neue Queue bei vollem Kontingent ersetzt die **am längsten nicht gespielte**. | MUST |
| QUE-11 | Automatisches Bereinigen: Queues, die seit **7 Tagen** (einstellbar) nicht gespielt wurden, werden entfernt (außer der aktiven). | SHOULD |

### 2.6 Now-Playing-Screen

| ID | Req | Prio |
|---|---|---|
| NOW-01 | Großes Cover, Titel, Interpret(en), Album; Antippen navigiert zu Interpret/Album. | MUST |
| NOW-02 | Aktionsreihe Favorit, Info (Datei-/Tag-Details), Zu Playlist, Mehr (Tag-Editor, Lyrics, Zu Album/Interpret, Aufs Handy laden …); rechts Repeat, Shuffle. Seekbar. Steuerzeile `Lyrics · Prev · Play/Pause · Next · Queue`. | MUST |
| NOW-03 | Cover-basierter Farbverlauf im Hintergrund (dezent, bleibt dunkel). | SHOULD |
| NOW-04 | Swipe auf Cover = nächster/vorheriger Song. | SHOULD |
| NOW-05 | Info-Dialog: Bitrate, Samplerate, Dateigröße, Pfad, Quelle, Play-Count. | SHOULD |
| NOW-06 | Mini-Player in allen anderen Tabs. | MUST |

### 2.7 Lyrics

| ID | Req | Prio |
|---|---|---|
| LYR-01 | Eingebettete unsynchronisierte Lyrics (ID3 `USLT`) anzeigen, scrollbar. | MUST |
| LYR-02 | Synchronisierte Lyrics. Sollte eine Datei LRC-Zeitstempel enthalten, werden diese bei der Anzeige ausgeblendet. | WONT (v1) |
| LYR-03 | Lyrics-Editor (Vollbild): großes Textfeld, Buttons **Suche**, Alles markieren, Einfügen. Nur Modus „Einfach“. | MUST |

### 2.8 Playlists

| ID | Req | Prio |
|---|---|---|
| PLS-01 | Erstellen, umbenennen, löschen, manuell sortieren. | MUST |
| PLS-02 | Einträge referenzieren die **Song-Identität**; nicht verfügbare bleiben (ausgegraut) und werden wieder aktiv. | MUST |
| PLS-03 | Duplikate in einer Playlist verhindern (Hinweis „bereits enthalten“). | SHOULD |
| PLS-04 | M3U-Export / externe Playlists. | WONT |
| PLS-06 | Smart-Listen: Alle Titel, Favoriten, Zuletzt hinzugefügt, Zuletzt gespielt, Meistgespielt, Nicht gespielt. | MUST |

### 2.9 Favoriten & Statistik

| ID | Req | Prio |
|---|---|---|
| FAV-01 | **Ein** Favoriten-Flag (Herz) pro Song; Smart-Liste „Favoriten“. | MUST |
| FAV-02 | Kein separates „Like“. Das Datenmodell reserviert ein optionales Rating-Feld für später. | — |
| FAV-03 | Play-Count, Last-Played, Skip-Count pro Song-Identität. „Gespielt“ zählt ab 50 % bzw. 4 min. | MUST |
| FAV-04 | Alle Benutzerdaten überleben Löschen/Neu-Kopieren der Datei (Kap. 4). | MUST |
| FAV-05 | Favorit in den Datei-Tag schreiben. | WONT |

### 2.10 Tag-Editor

| ID | Req | Prio |
|---|---|---|
| EDT-01 | Felder: **Cover**, **Songtext**, Titel, Album, Interpret(en), Album-Künstler, Komponist(en), Genre(s), **Sammlung(en)**, Songtexter, Titel-Nr. (/Gesamt), CD-Nr. (/Gesamt), Jahr, Kommentar. Mehrwertfelder als Textfeld mit `;`, Autovervollständigung aus vorhandenen Werten (ab 2 Zeichen, Treffer auch mitten im Namen, für jeden Eintrag nach „;“). | MUST |
| EDT-03 | Batch-Bearbeitung mehrerer Songs („<mehrere Werte>“-Platzhalter, nur geänderte Felder schreiben). | MUST |
| EDT-04 | Lokale Datei: atomar schreiben (Kopie → schreiben → prüfen → ersetzen). | MUST |
| EDT-05 | Dropbox-Datei: (falls nötig) laden → lokal schreiben → Upload mit `mode=update(rev)` → Index/Cache aktualisieren. | MUST |
| EDT-06 | Song lokal **und** in Dropbox → **beide** Kopien aktualisieren (lokal sofort, Dropbox über Outbox). | MUST |
| EDT-07 | **Outbox:** Änderungen an Dropbox-Dateien werden auch offline gespeichert und automatisch hochgeladen, sobald die Netzwerk-Matrix es erlaubt. Status sichtbar („3 Änderungen warten auf Upload“). Konflikt (rev geändert) → Benutzer entscheidet; da nur noch am Handy bearbeitet wird, praktisch selten. | MUST |
| EDT-08 | Undo der letzten Tag-Änderung (Original-Tags in der DB gesichert). | COULD |
| EDT-09 | Datei nach Pattern umbenennen. Default aus. | COULD |
| EDT-10 | Beim Schreiben wird die Dropcrate-ID mitgeschrieben (Kap. 4.2, Stufe 2). | SHOULD |

### 2.11 Dropbox

| ID | Req | Prio |
|---|---|---|
| DBX-01 | OAuth 2 **PKCE**, Refresh-Token, verschlüsselt gespeichert. | MUST |
| DBX-02 | Metadaten-Indexierung per HTTP-Range (nur ID3-Bereich, siehe 5.3). | MUST |
| DBX-03 | Streaming per HTTP-Range. | MUST |
| DBX-04 | Rolling **LRU-Cache, Default 1 GB** (einstellbar 0,5–5 GB), stabile Cache-Keys (`file_id:rev`). | MUST |
| DBX-05 | Vorausladen der nächsten **2** Songs der aktiven Queue (einstellbar 0–5), gemäß Netzwerk-Matrix. | SHOULD |
| DBX-06 | Netzwerk-Matrix – siehe **2.13**. | MUST |
| DBX-07 | Sync beim App-Start und manuell („Jetzt synchronisieren“). Periodischer Hintergrund-Sync entfällt (Entscheidung v1.0: es ändert sich selten etwas). | MUST |
| DBX-08 | Fehlerbehandlung: 429 + `Retry-After`, Token-Refresh, Offline. | MUST |
| DBX-09 | **Wurzel-Schutz:** Jede schreibende Dropbox-Operation (Upload) wird zentral geprüft und abgelehnt, wenn der Zielpfad nicht unterhalb des konfigurierten Wurzelordners (bzw. des Backup-Ordners, BAK-01) liegt. Ersetzt den technischen Schutz eines „App Folder“, da beide Registrierungen „Full Dropbox“ nutzen. Unit-getestet. | MUST |

### 2.12 Einstellungen

| ID | Req | Prio |
|---|---|---|
| SET-01 | Theme AMOLED/Dunkelgrau, Akzentfarbe. | SHOULD |
| SET-02 | Trennzeichen + Ausnahmeliste, Tabs, Cache-Größe, Vorausladen, Netzwerk-Matrix, Queue-Anzahl. | MUST |
| SET-03 | Export/Import – siehe **2.15**. | MUST |
| SET-04 | Android Auto, Widget, Scrobbling. | WONT |

### 2.13 Quellenmodus & Netzwerk-Policy

**(1) Quellenmodus** (Einstellungen + Schnellschalter im Mini-Player-Menü):

| Modus | Bibliothek | Wiedergabe | Netzwerk |
|---|---|---|---|
| Nur lokal | Songs mit lokaler Datei | lokal | Dropbox aus |
| Lokal + Offline-Cache | lokal + vollständig gecachte | ohne Netz | nur Metadaten-Sync laut Matrix |
| **Lokal + Dropbox** (Default) | alles | lokal > Cache > Stream | laut Matrix |

**(2) Netzwerk-Matrix** (Defaults gemäß Antwort 36, alles änderbar):

| Aktion \ Verbindung | WLAN | WLAN getaktet (Hotspot) | Mobil Heimnetz | **Mobil Roaming** |
|---|---|---|---|---|
| Streamen | ✅ | ❔ einmal pro Verbindung fragen | ✅ | ❌ |
| Vorausladen | ✅ | ✅ nach Streaming-Freigabe | ✅ | ❌ |
| Aufs Handy laden (LIB-08) | ✅ | ✅ | ✅ | ❌ |
| Metadaten-Delta-Sync | ✅ | ✅ | ✅ | ❌ |
| Tag-Upload (Outbox), manueller Upload lokal-only | ✅ | ✅ | ✅ | ❌ (wartet) |
| Backup in Dropbox | ✅ | ✅ | ✅ | ❌ |
| Online-Suche Cover/Lyrics | ✅ | ✅ | ✅ | ❌ |

Im Roaming wird damit nur lokal abgespielt; bereits **vollständig gecachte** Songs kosten keine Daten
und sind im Roaming ebenfalls abspielbar.

| ID | Req | Prio |
|---|---|---|
| SRC-01 | Quellenmodus in Einstellungen + Schnellschalter. | MUST |
| SRC-02 | Netzwerk-Matrix mit obigen Defaults. | MUST |
| SRC-03 | Automatische Erkennung von Roaming und getakteten Netzen; Regeln greifen sofort. | MUST |
| SRC-04 | Einmaliger Hinweis bei Roaming-Beginn („Roaming – nur lokale Songs“). | SHOULD |
| SRC-05 | Nicht abspielbare Songs **ausgegraut**, Option „ausblenden“. | MUST |
| SRC-06 | Wird ein laufender Stream verboten (z. B. Wechsel ins Roaming): **sofort stoppen und zum nächsten abspielbaren Song der Queue springen**; ist keiner mehr vorhanden → stoppen. Gleiches beim Weiterschalten. | MUST |
| SRC-07 | Nur vollständig gecachte Songs gelten als offline verfügbar. | MUST |
| SRC-08 | „Für unterwegs vorbereiten“ = LIB-08 auf Queue/Playlist/Favoriten/Sammlung, mit Größenvorschau und Speicherprüfung. | SHOULD |
| SRC-09/11 | Datenbudget, Verbrauchsanzeige. | WONT |
| SRC-10 | **Quick-Settings-Kachel** im Schnelleinstellungs-Panel (wo auch WLAN/Bluetooth sind): Icon Wolke, Titel „Dropbox-Streaming“, Untertitel „An“/„Aus“/„Roaming – aus“; hervorgehoben = an, grau = aus. Antippen schaltet um, langes Drücken öffnet die Netzwerk-Einstellungen. Aufwand ~1 h. | COULD |

### 2.14 Cover- & Lyrics-Suche

Primär **integrierte Suche**, **Fallback** der Musicolet-Weg (Browser + Einfügen), wenn nichts oder Falsches gefunden wird.

| ID | Req | Prio |
|---|---|---|
| ART-01 | Dialog „Album-Cover ändern“: **Integrierte Suche** · **Vom Gerät** (Photo-Picker) · **Aus Zwischenablage** · **Im Browser suchen** (Fallback, vorbelegt `"<Album-Künstler> <Album> cover"`). | MUST |
| ART-02 | Integrierte Cover-Suche: Raster mit Auflösung je Treffer; Quellen ohne API-Key: iTunes Search API, MusicBrainz + Cover Art Archive. | MUST |
| ART-03 | Übernehmen: quadratisch zuschneiden, auf **max. 800 px** verkleinern (Optionen 500/600/800/1000), JPEG Qualität 85 → ca. 80–150 KB pro Song. Kleinere vorhandene Cover werden nie hochskaliert. | MUST |
| ART-04 | „Für ganzes Album übernehmen“ (Batch inkl. Dropbox-Write-back). **Keine** `cover.jpg`. | MUST |
| ART-05 | Cover entfernen. | MUST |
| LYR-05 | Integrierte Lyrics-Suche über **LRCLIB** (frei, ohne Key; Abfrage mit Interpret, Titel, Album, Dauer) → Trefferliste mit Vorschau → übernehmen (nur unsynchronisierte Variante). | MUST |
| LYR-06 | Fallback: Browser-Suche `"<Interpret> <Titel> lyrics"`, zurück in der App „Einfügen“. | MUST |
| SRCH-01 | „Fehlende Cover/Lyrics suchen“ für Album/Auswahl, jeder Vorschlag wird bestätigt. | COULD |
| SRCH-02 | Online-Suche global abschaltbar; sendet nur Interpret, Titel, Album, Dauer; Netzwerk-Matrix gilt. | MUST |

### 2.15 Export & Import

Anwendungsfälle: Sicherung, Handywechsel/Neuinstallation, Daten von Release in Debug übertragen (Testen mit echten Daten).

```
dropcrate-backup-<JJJJ-MM-TT_HHmm>.zip
├── manifest.json    Schema-Version, App-Version, Variante, Zeitpunkt, Bereiche, Prüfsummen
├── settings.json    alle Einstellungen
├── songs.json       Song-Identitäten + Favorit, Play-/Skip-Count, Last-Played, Identitätsmerkmale
├── playlists.json   Playlists (Verweis auf Song-Identität)
└── queues.json      Warteschlangen inkl. Position
```

| ID | Req | Prio |
|---|---|---|
| BAK-01 | Export mit Bereichsauswahl; Ziel: System-Dateidialog oder (später) Dropbox (`<Dropbox-Wurzel>/../Dropcrate-Backups/`, Pfad einstellbar). | MUST |
| BAK-02 | Import mit Vorschau und Bereichsauswahl. | MUST |
| BAK-03 | Modus **Zusammenführen** (Default, entschieden) oder **Ersetzen**. Beim Zusammenführen: Favoriten vereinigen, Play-Counts Maximum, **gleichnamige Playlist → Inhalte vereinigen** (bestehende Reihenfolge bleibt, neue Einträge hinten). Beim Ersetzen: Playlist wird durch die Backup-Version ersetzt. | MUST |
| BAK-04 | Zuordnung über Song-Identität (Kap. 4.2); Unzuordenbares bleibt als „Waise“. | MUST |
| BAK-05 | Import-Bericht. | SHOULD |
| BAK-06 | **Auto-Backup wöchentlich** (nur bei Änderungen) in lokalen Ordner `Documents/Dropcrate/Backups/` (außerhalb `/Musik`), letzte 8 behalten; Dropbox als Ziel später zuschaltbar. | SHOULD |
| BAK-07 | Dropbox-Tokens werden nie exportiert. | MUST |
| BAK-08 | Schema-Versionierung, Migration älterer Backups. | MUST |
| BAK-09 | Vor „Ersetzen“ automatisches Backup des aktuellen Stands. | SHOULD |
| BAK-10 | Musicolet-Import. | WONT |

### 2.16 Statistiken (neu)

Eintrag **„Statistiken“ ganz oben im Playlists-Tab**. Grundlage ist das **Wiedergabe-Protokoll** (`play_event`:
Song, Startzeit, gehörte Dauer, gezählt, übersprungen), das seit v0.3/M6 aufgezeichnet wird (nur lokal, später im Backup).

| ID | Req | Prio |
|---|---|---|
| STA-01 | **Überblick:** Hörzeit heute / Woche / Monat / Jahr / gesamt, Anzahl Wiedergaben, verschiedene Titel, Ø Hörzeit pro Tag, Serie „X Tage in Folge“. | SHOULD |
| STA-02 | **Top-Listen pro Zeitraum** (Woche, Monat, Jahr, gesamt): Titel, Interpreten, Alben, Genres, Sammlungen, Komponisten – nach Anzahl oder Hörzeit; Antippen öffnet die Ansicht bzw. spielt ab. | SHOULD |
| STA-03 | **Verlauf:** Hörzeit pro Tag/Woche (Balken), Heatmap Wochentag × Uhrzeit. | SHOULD |
| STA-04 | **Bibliothek:** Anzahl Titel/Alben/Interpreten, Gesamtspielzeit, Speicher lokal vs. Dropbox, Verteilung nach Genre und Jahrzehnt, Anteil nie gespielt. | SHOULD |
| STA-05 | **Tag-Qualität:** Anzahl Titel ohne Cover / Jahr / Genre / Songtext; Antippen → Liste → Tag-Editor. | SHOULD |
| STA-06 | **Zusätzliche automatische Listen:** „Lange nicht gehört“ (früher oft gespielt, > 3 Monate nicht mehr), „Oft übersprungen“, „Neu entdeckt“ (diesen Monat erstmals gehört). | SHOULD |
| STA-07 | Jahresrückblick „Mein Musikjahr“. | COULD |

---

## 3. Nicht-funktionale Requirements

| ID | Req |
|---|---|
| NFR-01 | Kaltstart bis bedienbare Bibliothek < 1 s (aus DB). Flüssiges Scrollen bei 120 Hz; ausgelegt auf 1.300 Songs, getestet mit 10.000. |
| NFR-02 | Initialer lokaler Scan von 1.300 MP3 < 30 s. Dropbox-Erstindexierung (~1.600 Dateien) im Hintergrund, fortsetzbar, < 10 min im WLAN. |
| NFR-03 | Wiedergabestart lokal < 300 ms; Dropbox (nicht gecacht, WLAN) < 2 s. |
| NFR-04 | Keine Wakelocks außerhalb Wiedergabe/aktiver Downloads; WorkManager mit Constraints. |
| NFR-05 | Tag-Schreiben atomar; Dropbox-Upload nie blind überschreiben; lokale Löschung nur nach Hash-Vergleich. |
| NFR-06 | Keine Telemetrie/Analytics; Netzwerk nur Dropbox + (opt-in) Cover-/Lyrics-Suche. |
| NFR-07 | Offline-First: alles außer Dropbox-Funktionen und Online-Suche geht ohne Netz. |
| NFR-08 | Unit-Tests: Tag-Parsing, Splitting/Ausnahmen, Song-Matching, natürliche Sortierung, Netzwerk-Policy, Backup-Roundtrip. |
| NFR-09 | Content-Descriptions, skalierbare Schrift, Touch-Targets ≥ 48 dp. |

---

## 4. Kernkonzept: Song-Identität

Favoriten, Playlists, Play-Counts dürfen **nicht** an Pfad, MediaStore-ID oder Dropbox-ID hängen.

### 4.1 Trennung `Song` ↔ `SongFile`

```
Song (logische Identität)            SongFile (physische Datei)
─────────────────────────            ──────────────────────────
song_id (UUID, stabil)   1 ───── n   file_id
dropcrate_id (aus Tag, optional)     song_id (FK)
audio_fingerprint                    source: LOCAL | DROPBOX
metadata_key                         relative_path, size, mtime
title, album, duration …             dropbox_id, rev, content_hash
                                     status (OK | MISSING), cache_state
UserSongState (1:1): favorite, rating (reserviert), play_count, skip_count, last_played
```

- Ein `Song` hat 0..n Dateien (0 = „Waise“: nicht verfügbar, Favorit/Playlist bleibt).
- Wiedergabe wählt: `LOCAL` > `DROPBOX gecacht` > `DROPBOX Stream` (wenn erlaubt).
- Waisen werden nie automatisch gelöscht (manuelles „Aufräumen“ in den Einstellungen).

### 4.2 Matching beim (Re-)Scan

1. **Bekannte Datei** (Pfad + Größe + mtime bzw. Dropbox-ID + rev) → nichts zu tun.
2. **Dropcrate-ID im Tag** (`TXXX:DROPCRATE_ID`) vorhanden → eindeutige Zuordnung.
3. **Audio-Fingerprint:** SHA-1 über die MP3-Audio-Frames ohne Tags (Bereich nach dem ID3v2-Tag, ohne ID3v1/APE am Ende; erste 256 KB + Länge des Audio-Bereichs). Ändert sich durch Tag-Edits **nicht** – robust gegen Umbenennen, Verschieben, Tag-Änderungen und Kopieren Dropbox ↔ Handy (byte-identische Kopie).
4. **Metadaten-Key** (Fallback): `title | primärer Album-Künstler | album | track | Dauer ±2 s`.
5. Kein Treffer → neuer `Song`; mehrdeutig → zur manuellen Zuordnung vormerken.

**Dropcrate-ID (Antwort 19) – Entscheidung:** Die ID wird **immer dann mitgeschrieben, wenn die Datei
ohnehin geschrieben wird** (Tag-Edit, Cover, Lyrics, Sammlung) – das kostet nichts extra. Ein **optionaler
Hintergrund-Job** kann sie zusätzlich in alle **lokalen** Dateien schreiben (einmalig, nur WLAN, mit Upload der
geänderten Dateien). Kosten-Einschätzung:

| Aspekt | Auswirkung |
|---|---|
| Speicher | ~60 Byte pro Datei – vernachlässigbar |
| Laufzeit in der App | keine (wird beim Tag-Lesen ohnehin mitgelesen) |
| Einmaliges Schreiben lokal | meist nur Tag-Bereich (ID3-Padding); sonst Neuschreiben der Datei (~6 MB) → für 1.300 Songs einige Minuten |
| Dropbox | jede geänderte Datei muss **neu hochgeladen** werden (~8 GB für alle lokalen Songs), Dropbox-only-Songs müssten dafür sogar erst heruntergeladen werden → deshalb nicht automatisch für alle |
| Cache | geänderte Dateien bekommen neue `rev` → betroffene Cache-Einträge werden einmalig ungültig |

Da der Audio-Fingerprint bei MP3 schon sehr robust ist, ist der Hintergrund-Job kein Muss.

### 4.3 Lokal vs. Dropbox – derselbe Song

Schnellpfad: **gleicher relativer Pfad** (`<lokale Wurzel>/…` ↔ `<Dropbox-Wurzel>/…`, z. B. `Avenged Sevenfold/2005_City of Evil/…`), danach Fingerprint.
Beide Dateien hängen am selben `Song`. Lokal-only-Dateien (noch nicht in Dropbox) werden als solche markiert (LIB-12).

### 4.4 Ordneransicht

Arbeitet auf `SongFile.relative_path` (virtueller Baum aus beiden Quellen), alle anderen Ansichten auf `Song`.

---

## 5. Architektur

### 5.1 Tech-Stack

| Bereich | Wahl |
|---|---|
| Sprache/UI | Kotlin 2.x, Jetpack Compose, Material 3 |
| Wiedergabe | Media3 `ExoPlayer` + `MediaSessionService` + `MediaSession` |
| Cache | Media3 `SimpleCache` + `LeastRecentlyUsedCacheEvictor` + `CacheDataSource`, eigener `CacheKeyFactory` |
| DB | Room + FTS4, Paging 3 |
| Tags | **Eigene ID3-Implementierung in Kotlin** (ID3v1, v2.2–v2.4 lesen; v2.4 schreiben ab M5). Statt TagLib, weil nur MP3 benötigt wird: kein NDK, vollständig unit-testbar, arbeitet direkt auf Byte-Bereichen (ideal für Dropbox-Range-Requests). |
| Dropbox | Dropbox Java SDK (Auth, Metadaten, Upload) + OkHttp (Range-Requests) |
| Online-Suche | OkHttp + kotlinx.serialization (iTunes, Cover Art Archive, LRCLIB) |
| DI | Hilt |
| Hintergrund | WorkManager (Scan, Sync, Outbox, Downloads, Backup) |
| Bilder | Coil 3 mit Fetcher für eingebettete Cover |
| Settings/Secrets | DataStore; Tokens verschlüsselt via Tink/Android Keystore |
| Async | Coroutines + Flow |
| Build | Gradle KTS, Version Catalog, GitHub Actions (Kap. 7.1) |

`targetSdk`/`compileSdk` = API-Level von Android 17 (sofern vom aktuellen Android Gradle Plugin stabil unterstützt,
sonst das höchste stabile), `minSdk` 34.

### 5.2 Struktur: ein Gradle-Modul

Ein **Gradle-Modul** ist ein separat kompiliertes Teilprojekt. Viele Module erzwingen saubere Grenzen und
beschleunigen große Builds, bedeuten aber mehr Konfiguration. Für ein Solo-Projekt dieser Größe:
**ein Modul `:app`** mit klarer Paketstruktur; Aufteilung ist später jederzeit möglich.

```
io.github.mario2712.dropcrate
├── ui/          theme, navigation, components
├── feature/     library, folders, nowplaying, queue, playlists, collections, search, tageditor, settings, backup
├── playback/    PlaybackService, QueueManager, SourceResolver, DataSources, Cache
├── data/
│   ├── db/      Room-Entities, DAOs, Migrationen
│   ├── repo/    Library-, Queue-, Playlist-, UserState-, TagEdit-, Backup-Repository
│   ├── local/   LocalScanner, FileOps (Download/Delete/Hash)
│   ├── dropbox/ Auth, Indexer, RangeReader, Uploader, Outbox
│   ├── tags/    ID3-Reader/-Writer, MP3-Analyse, MultiValueSplitter, Fingerprint
│   ├── lookup/  Cover-/Lyrics-Provider
│   └── network/ NetworkStateMonitor, NetworkPolicyEvaluator
└── work/        Worker (Scan, Sync, Outbox, Download, Backup, QueueCleanup)
```

```
┌──────────────── UI (Compose) + ViewModels (StateFlow) ────────────────┐
└───────────────┬───────────────────────────────────┬────────────────────┘
                │ Repositories                       │ MediaController
┌───────────────▼────────────────┐   ┌───────────────▼────────────────────┐
│ Room (Single Source of Truth)   │◄──┤ PlaybackService: ExoPlayer,        │
│ Library · Queues · Playlists ·  │   │ QueueManager, SourceResolver,      │
│ UserState · Outbox              │   │ DataSource: Local | Cache→Dropbox  │
└──────┬───────────────┬─────────┘   └────────────────────────────────────┘
       │               │
┌──────▼──────┐ ┌──────▼──────────────────────────────┐
│ LocalScanner│ │ Dropbox (Auth, Index, Range, Upload)│  ← NetworkPolicyEvaluator
│ ID3-Reader  │ │ Lookup (iTunes, CAA, LRCLIB)        │
└─────────────┘ └─────────────────────────────────────┘
```

### 5.3 Dropbox-Details

- **Registrierungen** (App Console, gleiches Konto): Release „Dropcrate“ und Debug „Dropcrate Dev“, beide
  *Full Dropbox* (die Testdaten liegen unter `/Medien/MusikDebug`, außerhalb eines App-Ordners).
  Eigene Registrierung je Variante bleibt nötig (Login-Rücksprung je App Key). Schutz vor Schreibzugriffen
  außerhalb der Wurzel über DBX-09. Scopes: `files.metadata.read`,
  `files.content.read`, `files.content.write`, `account_info.read`. Status „Development“ genügt.
- **Indexierung:** `list_folder(recursive)` → je neue/geänderte MP3: Range `bytes=0-65535`; ID3v2-Header
  (10 Byte) liefert die Tag-Größe → ggf. Rest nachladen (große Cover!); anschließend 256 KB Audio für den
  Fingerprint; optional `bytes=-128` für ID3v1. 4–8 parallele Requests, Backoff bei 429.
- **Streaming:** `ResolvingDataSource` mit `get_temporary_link` (4 h gültig, gecacht). Cache-Key `dbx:<file_id>:<rev>`.
- **Upload:** `files/upload`, `mode=update(<rev>)`, `strict_conflict=true`; danach Cache-Eintrag unter neuer rev übernehmen.
- **Lokal löschen (LIB-11):** Dropbox-`content_hash` (SHA-256 über 4-MB-Blöcke) lokal berechnen und mit dem Server-Wert vergleichen.

### 5.4 Lokaler Speicherzugriff

**Entschieden: `MANAGE_EXTERNAL_STORAGE`** (echte Pfade, schnelles Scannen, Schreiben/Löschen/Download
ohne Rückfragen). Scanner hinter einem Interface, Wechsel auf SAF bliebe möglich.

### 5.5 Multi-Queue mit Media3

Der `QueueManager` hält die aktive Queue im Player, die übrigen (max. 5) nur in Room. Wechsel: Position
sichern → `setMediaItems(queue, index, position)`. Player-Ereignisse werden debounced persistiert.
Shuffle mischt die gespeicherte Reihenfolge selbst (ExoPlayer-Shuffle bleibt aus), `original_position` erlaubt Unshuffle.

### 5.6 Datenbankschema (Auszug)

```
song(song_id PK, dropcrate_id, audio_fp, metadata_key, title, album_id FK, year,
     track_no, track_total, disc_no, disc_total, duration_ms, has_lyrics, date_added, cover_key)
song_file(file_id PK, song_id FK, source, relative_path, dropbox_id, rev, content_hash,
          size, mtime, bitrate, sample_rate, status, last_seen, cache_state[NONE|PARTIAL|COMPLETE])
album(album_id PK, title, album_artist_display, year, cover_key)
person(person_id PK, name, sort_name)
song_person(song_id, person_id, role[ARTIST|ALBUM_ARTIST|COMPOSER|LYRICIST], position)
genre(genre_id PK, name);           song_genre(song_id, genre_id)
collection(collection_id PK, name); song_collection(song_id, collection_id)
user_song_state(song_id PK, favorite, rating, play_count, skip_count, last_played)
playlist(playlist_id PK, name, created, updated)
playlist_entry(playlist_id, position, song_id)
queue(queue_id PK, name, source_type, source_ref, position_index, position_ms,
      shuffle, repeat, last_played_at, order_idx)
queue_entry(queue_id, position, song_id, original_position)
folder_sort_pref(relative_path PK, sort_mode)
split_exception(value PK)
tag_edit_outbox(id PK, file_id, payload_json, base_rev, state, attempts)
transfer_job(id PK, type[DOWNLOAD|UPLOAD|REMOVE_LOCAL_COPY], file_id, state, progress)
song_fts(title, artists, album, composers, genres, collections, filename)
```

### 5.7 Cover-Art

Eingebettete Cover werden beim Indexieren extrahiert, in zwei Größen (256 / 1024 px) im App-Speicher
abgelegt (`cover_key` = Hash → Dedup pro Album). Für Dropbox-Songs wird das große Cover lazy geladen.

### 5.8 Verfügbarkeit & Netzwerk-Policy

```
NetworkCallback ──► NetworkStateMonitor ──► {type, metered, roaming}
(NOT_ROAMING, NOT_METERED, VALIDATED)              │
DataStore: SourceMode, PolicyMatrix ───────────────┤
                                                   ▼
                       NetworkPolicyEvaluator → {canStream, canPrefetch, canDownload,
                                                 canSync, canUpload, canLookup, mustAsk}
                                                   │
song_file.cache_state ─────────────────────────────┤
                                                   ▼
                       AvailabilityResolver: isPlayableNow(song)
```

- Roaming via `NET_CAPABILITY_NOT_ROAMING`, getaktet via `NOT_METERED` (keine Zusatz-Permission).
- UI kombiniert Room-Flows mit dem Policy-Flow → Ausgrauen aktualisiert sich live.
- Dropbox-`DataSource` prüft `canStream` vor jedem Request; `QueueManager` setzt SRC-06 um.
- WorkManager-Constraints je nach Matrix (`UNMETERED`, `NOT_ROAMING`, `CONNECTED`).

---

## 6. Android-17-/Pixel-spezifische Voraussetzungen

- Foreground Service Typ `mediaPlayback`; Permissions `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`,
  `MANAGE_EXTERNAL_STORAGE`, `INTERNET`, `ACCESS_NETWORK_STATE`.
- Edge-to-Edge, Predictive Back.
- Notification/Lockscreen über `MediaSession`.
- Behavior-Changes von Android 17 vor Projektstart gegen die offizielle Doku prüfen.

---

## 7. Entwicklungsvoraussetzungen

- Entwicklung durch **Claude Code direkt im Repo**; Builds und Tests laufen in GitHub Actions, du testest die APK am Pixel.
- Für eigenes lokales Bauen (optional): Android Studio, JDK 21.
- Zwei Registrierungen in der Dropbox App Console (erst ab Phase M6, Anleitung folgt dann).
- **Test-Subset** in `/Medien/MusikDebug/` (gleiche Struktur wie `/Medien/Musik/`) (100–300 Songs mit Sonderfällen: viele Trennzeichen,
  Namen mit `&`/`/`, fehlende Tags, große Cover, Lyrics, `JJJJ_Titel`-Ordner, Sonderzeichen).
- **Lokaler Testordner für die Debug-App** `/MusikDebug`, damit Tag-Edits der Debug-App nicht deine echten lokalen Dateien verändern.
- Signatur-Keystores: siehe [`SIGNING.md`](SIGNING.md).

### 7.1 Builds über GitHub Actions, Debug- und Release-App

| | Debug | Release |
|---|---|---|
| `applicationId` | `<package>.debug` | `<package>` |
| Name / Icon | „Dropcrate Debug“, Icon mit Badge | „Dropcrate“ |
| Daten, Cache | eigene | eigene |
| Default-Musikordner | lokal `/MusikDebug`, Dropbox `/Medien/MusikDebug` | lokal `/Musik`, Dropbox `/Medien/Musik` |
| R8/Minify | aus | an |
| Debug-Menü | DB-Inspektor, Cache leeren, Netz simulieren (Roaming/getaktet), Logs | – |
| Dropbox-Registrierung | „Dropcrate Dev“ (Full Dropbox) | „Dropcrate“ (Full Dropbox) |
| Signatur | fester Debug-Keystore (Secret) | Release-Keystore (Secret) |

**Workflows:**

| Workflow | Auslöser | Ergebnis |
|---|---|---|
| `ci.yml` | jeder Push, Pull Requests | Lint, Unit-Tests, **Debug-APK als Workflow-Artefakt** (zum Download in GitHub einloggen; Aufbewahrung 30 Tage) |
| `release.yml` | Git-Tag `v*` | signierte Release-APK als **GitHub Release** (öffentlich ladbar, ideal für Obtainium) |

- `versionName` aus dem Tag, `versionCode` aus `GITHUB_RUN_NUMBER`.
- **Öffentliches Repo:** Keine Geheimnisse ins Repo – Keystores und Passwörter nur als GitHub Secrets,
  `keystore.properties`/`*.jks` in `.gitignore`. Dropbox-App-Keys sind unkritisch, kommen aber trotzdem als Secret/Build-Config.
  Keine urheberrechtlich geschützten Inhalte (Cover, Musik, Screenshots) ins Repo.
- Updates am Pixel: **Obtainium** auf das GitHub-Repo zeigen lassen.
- Dependabot für Gradle- und Actions-Versionen.

---

## 8. Roadmap & Aufwand (nach Scope-Anpassung)

| Phase | Inhalt | Schätzung |
|---|---|---|
| M0 | Projekt-Setup, Debug/Release, GitHub Actions, Signatur, Theme, Room-Grundschema | 4–7 h |
| M1 | Lokaler Scan, ID3-Reader, Multi-Value + Ausnahmen, Tabs, Ordneransicht, Sortierungen | 10–14 h |
| M2 | Playback-Service, Mini-/Now-Playing, Queue-Persistenz | 7–10 h |
| M3 | Multi-Queue (max. 5, Auto-Benennung, Ersetzen, Bereinigen), Shuffle/Unshuffle | 5–8 h |
| M4 | Song-Identität, Favoriten, Statistik, Smart-Listen, Playlists, Suche | 7–10 h |
| M5 | Tag-Editor (Batch, Cover, Lyrics, Sammlungen, Genre→Sammlung) | 7–10 h |
| M5b | Integrierte Cover-/Lyrics-Suche + Browser-Fallback | 4–6 h |
| M6 | Dropbox: Auth, Delta-Index, Streaming, Cache, Vorausladen | 12–18 h |
| M6b | Netzwerk-Matrix, Roaming, Verfügbarkeit, Aufs Handy laden / Nur Dropbox / Upload lokal-only | 7–10 h |
| M7 | Dropbox-Write-back, Outbox, Konflikte | 5–8 h |
| M7b | Export/Import, Auto-Backup | 4–6 h |
| M8 | Statistiken (2.16, STA-01 bis STA-06) | 7–11 h |
| M9 | Polish, Edge Cases, Performance | 4–8 h |
| **Σ** | | **≈ 75–115 h** |

Reihenfolge: **M0–M5 ergeben einen vollwertigen lokalen Player**, mit dem Musicolet bereits ersetzt werden kann; danach Dropbox.

---

**Stand:** M0–M9 umgesetzt, dazu Kompilationen, Gastmusiker (feat.), Einzeltitel-Hüllen („Non-Album Tracks“),
Start im Wiedergabe-Tab und Tab-Wechsel nur per Antippen. Nächster Schritt: Release-Kandidat **v1.0.0-rc.1**, danach **v1.0.0**.
Ideen für spätere Versionen: [`IDEAS.md`](IDEAS.md).

---

## 9. Offene Fragen

Keine.
