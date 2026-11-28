# Dropcrate – Spezifikation (Entwurf v0.1)

> Schlanker, werbefreier Offline-First-Musikplayer für Android (Google Pixel, Android 17),
> orientiert an Musicolet, mit lokaler Bibliothek **und** Dropbox als zweiter Quelle.
>
> Status: **Entwurf zur gemeinsamen Abstimmung.** Alle mit ❓ markierten Punkte sind offene Fragen
> (gesammelt in Kapitel 9). Prioritäten: **MUST** = MVP, **SHOULD** = v1.0, **COULD** = später/optional.

---

## 1. Ziele & Nicht-Ziele

### Ziele
- Musicolet-ähnliche Bedienung für die tatsächlich genutzten Funktionen – schnell, offline, ohne Werbung/Tracking.
- **Zwei Quellen, eine Bibliothek:** lokaler Ordner am Handy + Dropbox-Ordner, zusammengeführt; **lokal hat Vorrang**.
- **Benutzerdaten sind vom Datei-Lebenszyklus entkoppelt:** Favoriten, Likes, Playlists, Play-Counts überleben Löschen, Verschieben und erneutes Kopieren einer Datei.
- Tag-Bearbeitung direkt in der App, mit Rückschreiben in die Dropbox.

### Nicht-Ziele (bewusst weggelassen)
- Kein Play-Store-Release, keine Multi-User-Fähigkeit (Single-User, Sideload).
- Keine Online-Dienste außer Dropbox – **Ausnahme:** Cover- und Lyrics-Suche, nur auf Knopfdruck und abschaltbar (siehe 2.14). Kein Last.fm, kein automatisches Nachladen im Hintergrund.
- Kein Video, keine Podcasts, kein Chromecast (❓), kein Desktop-Client.
- Kein vollwertiger Dropbox-Sync-Client (die App synchronisiert nur Musik-Metadaten und einzelne Dateien bei Bedarf).

---

## 2. Funktionale Requirements

### 2.0 UI-Referenz (aus Musicolet-Screenshots abgeleitet)

Die Musicolet-Screenshots dienen als Vorbild für Bedienung und Informationsdichte, nicht als Pixel-Vorlage.

- **Look:** AMOLED-Schwarz, eine Akzentfarbe (Grün) für aktive Tabs, Chips und Buttons, schlichte Listen ohne Karten.
- **Navigation:** untere Tab-Leiste mit Icons, per Swipe wechselbar, Indikator über dem aktiven Tab:
  `Warteschlangen · Wiedergabe · Ordner · Alben · Interpreten · Genres · Playlists · Suche · ⋮ Mehr`.
  **Now Playing ist ein eigener Tab**, kein reines Overlay.
- **Listen-Tabs** (Interpreten, Genres …) haben oben ein eigenes Suchfeld („… suchen“) zum Filtern innerhalb des Tabs, einen Sortieren-Button und ein Zahnrad für die Tab-Einstellungen.
- **Interpreten-Tab:** Chips `Interpreten | Album-Künstler | Komponisten` oben (ein Tab mit Umschalter).
- **Genres:** sehr feingliedrige Genres (z. B. „Acoustic Folk Punk“). Genres werden auch als Sammlungs-Tag genutzt („Marvel Cinematic Universe; Film Score;“) → Suche im Tab ist wichtig.
- **Ordner** folgen dem Schema `JJJJ_Titel` (z. B. `2008_The Incredible Hulk`, `2010_Iron Man 2`) → chronologisch = Sortierung nach Ordnername (natürliche Sortierung), siehe NAV-05.
- **Now Playing:** großes Cover; darunter Titel, Interpret, Album; Aktionsreihe `♥ Favorit · ⓘ Info · Zu Playlist · ⋯ Mehr` links, `Repeat-Modus · Shuffle` rechts; Seekbar mit Zeiten; unten `Lautstärke · ⏮ · ⏯ · ⏭ · Equalizer`.
- **Warteschlangen-Dialog:** siehe QUE-08.
- **Playlists-Tab:** Smart-Listen oben (Alle Titel, Favoriten, Zuletzt hinzugefügt, Zuletzt gespielt, Meistgespielt, Nicht gespielt), darunter eigene Playlists, „+ Neue Wiedergabeliste“, „Externe Wiedergabelisten“ (M3U-Dateien auf dem Gerät).
- **Tag-Editor:** Cover oben mit Overlay-Buttons „Bearbeiten“ und „Löschen“, darunter „Eingebetteten Songtext bearbeiten“, dann ein Formular mit einfachen Textfeldern (siehe EDT-01).

### 2.1 Bibliothek & Quellen

| ID | Req | Prio |
|---|---|---|
| LIB-01 | Benutzer wählt einen (❓ oder mehrere) lokale Musikordner. Nur diese werden indexiert. | MUST |
| LIB-02 | Benutzer verbindet ein Dropbox-Konto und wählt einen Dropbox-Wurzelordner (z. B. `/Musik`). | MUST |
| LIB-03 | Unterstützte Formate: MP3, FLAC, M4A/AAC, OGG/Opus (❓ ALAC, WAV, WMA?). | MUST |
| LIB-04 | Inkrementeller Rescan: lokal per Dateisystem-Änderungsdatum/Größe, Dropbox per `list_folder`-Cursor (Delta). Kein Vollscan bei jedem Start. | MUST |
| LIB-05 | Gleicher Song lokal **und** in Dropbox → **ein** Bibliothekseintrag; Wiedergabe immer aus der lokalen Datei, Dropbox als Fallback. | MUST |
| LIB-06 | Dateien, die verschwinden, werden als „nicht verfügbar" markiert, nicht gelöscht (Benutzerdaten bleiben erhalten). Optional ausblendbar. | MUST |
| LIB-07 | Anzeige der Quelle pro Song (Icon: lokal / Dropbox gecacht / nur Dropbox). | SHOULD |
| LIB-08 | „Offline verfügbar machen" (Pin): Dropbox-Song / Album / Ordner dauerhaft herunterladen – wahlweise in den **LRU-Cache (gepinnt, nicht evictable)** oder **physisch in den lokalen Musikordner** (dann wird er regulär „lokal"). ❓ | SHOULD |
| LIB-09 | Ausschlussliste (Ordner/Dateien ignorieren, z. B. Hörbücher, Sprachmemos, Dateien < 30 s). | SHOULD |
| LIB-10 | Offline-Modus / Quellenmodus – siehe ausführlich **2.13**. | MUST |

### 2.2 Tag-Modell (Multi-Value)

| ID | Req | Prio |
|---|---|---|
| TAG-01 | Felder Artist, Album Artist, Composer, Lyricist, Genre sind **mehrwertig**. Trennung im Tag per `;` (konfigurierbar: zusätzlich ` / `, `, `, ` feat. `, ` & ` ❓). Beim Lesen werden Leerzeichen getrimmt und leere Segmente ignoriert (z. B. ein abschließendes `;` in „Marvel Cinematic Universe; Film Score;“). Beim Speichern wird normalisiert als `A; B` geschrieben (❓ oder Originalschreibweise beibehalten). | MUST |
| TAG-02 | Native Mehrfachwerte werden ebenfalls gelesen (ID3v2.4 Null-Separator, Vorbis-Comments mit mehreren `ARTIST=`-Feldern, MP4 mehrere Atoms). | MUST |
| TAG-03 | Ausnahmeliste für Künstlernamen, die ein Trennzeichen enthalten (z. B. „AC/DC", „Simon & Garfunkel"). | SHOULD |
| TAG-04 | Fehlt Album Artist → Fallback auf (ersten) Artist. Fehlt Album → Ordnername (❓). | MUST |
| TAG-05 | Sortierfelder (`TSOP`, `TSO2`, `TSOA`, `ALBUMARTISTSORT` …) werden respektiert; „The …" Präfix-Ignorieren als Option. | COULD |

### 2.3 Browsen & Navigation

| ID | Req | Prio |
|---|---|---|
| NAV-01 | Untere Tab-Leiste, swipebar, Reihenfolge änderbar und Tabs ausblendbar: **Warteschlangen, Wiedergabe, Ordner, Alben, Interpreten, Genres, Playlists, Suche, Mehr** (siehe 2.0). | MUST |
| NAV-02 | Interpreten-Tab mit Chips `Interpreten | Album-Künstler | Komponisten`; gewählter Chip wird gemerkt. | MUST |
| NAV-02b | Jeder Listen-Tab hat ein Filter-Suchfeld, einen Sortieren-Button und eigene Tab-Einstellungen (Zahnrad). | MUST |
| NAV-03 | Genre → Liste der Interpreten/Alben/Songs des Genres. Ein Song mit `Rock;Pop` erscheint in beiden. | MUST |
| NAV-04 | **Ordneransicht** als echte Baumstruktur (lokal + Dropbox zusammengeführt über relativen Pfad, ❓). | MUST |
| NAV-05 | **Chronologische Sortierung in Ordnern:** Ordner heißen `JJJJ_Titel` → **natürliche Sortierung nach Ordnername** als Default (❓ bestätigen). Alternativ: Jahr-Tag, Änderungsdatum, Track-Nr. Sortierung pro Ansicht wählbar und **pro Ordner gemerkt**. | MUST |
| NAV-06 | Globale Suche (Titel, Interpret, Album, Komponist, Genre, Dateiname, optional Lyrics) mit Volltextindex, Ergebnis während des Tippens. | MUST |
| NAV-07 | Album-Detail: Cover, Jahr, Disc-Gruppierung, Gesamtdauer. | MUST |
| NAV-08 | Fast-Scroll mit Buchstaben-Index in langen Listen. | SHOULD |
| NAV-09 | Mehrfachauswahl (Long-Press) → Aktionen: abspielen, an Queue anhängen, als nächstes, zu Playlist, Tags bearbeiten, Favorit, offline pinnen. | MUST |
| NAV-10 | Smart-Ansichten: Zuletzt hinzugefügt, Meistgespielt, Zuletzt gespielt, Nie gespielt. | SHOULD |

### 2.4 Wiedergabe

| ID | Req | Prio |
|---|---|---|
| PLY-01 | Hintergrundwiedergabe mit Media-Notification, Lockscreen-Steuerung, Bluetooth/Headset-Tasten, Audio-Fokus-Handling (Pause bei Anruf, Ducking). | MUST |
| PLY-02 | **Gapless Playback**. | MUST |
| PLY-03 | Shuffle, Repeat (aus / Queue / Song). Shuffle ändert die Queue-Reihenfolge sichtbar (Musicolet-Stil) mit „Unshuffle"-Möglichkeit ❓. | MUST |
| PLY-04 | Fortsetzen nach App-Neustart / Reboot (Queue, Song, Position). | MUST |
| PLY-05 | Pause beim Trennen des Kopfhörers (`ACTION_AUDIO_BECOMING_NOISY`). Optional Auto-Resume bei Bluetooth-Verbindung. | MUST / COULD |
| PLY-06 | Sleep-Timer (Minuten oder „nach aktuellem Song"/„nach Queue"), sanftes Ausblenden. | SHOULD |
| PLY-07 | ReplayGain (Track/Album) aus Tags. | SHOULD |
| PLY-08 | Equalizer (System-`AudioEffect` oder Link zum System-EQ). | COULD |
| PLY-09 | Wiedergabegeschwindigkeit/Pitch. | COULD |
| PLY-10 | Headset-Mehrfachklick (2× = nächster, 3× = vorheriger) wie Musicolet. | COULD |
| PLY-11 | Crossfade. | COULD (kollidiert mit Gapless-Einfachheit) |

### 2.5 Mehrere Warteschlangen (Multi-Queue)

| ID | Req | Prio |
|---|---|---|
| QUE-01 | Bis zu **N Warteschlangen** gleichzeitig (Musicolet: 20; Vorschlag: konfigurierbar, Default 10). | MUST |
| QUE-02 | Jede Queue speichert eigenständig: Songliste, aktuellen Index, Position im Song, Shuffle/Repeat-Status. | MUST |
| QUE-03 | Umschalten zwischen Queues per Swipe/Chips im Queue-Screen; die vorherige Queue pausiert und behält ihren Stand. | MUST |
| QUE-04 | Neue Queue erzeugen beim Abspielen („In neuer Queue abspielen") – Verhalten bei Antippen eines Songs konfigurierbar (aktuelle Queue ersetzen / neue Queue). ❓ | MUST |
| QUE-05 | Queue bearbeiten: Drag & Drop, Swipe-to-remove, „als nächstes", Undo. | MUST |
| QUE-06 | Queue umbenennen, löschen, als Playlist speichern, leeren. | MUST |
| QUE-08 | **Warteschlangen-Dialog** (wie Musicolet): nummerierte Liste aller Queues mit Name, Radio-Button für die aktive Queue, ▶-Indikator für die gerade spielende, Stift (umbenennen), ✕ (löschen), Drag-Handle zum Umsortieren, Button „Alle anderen Warteschlangen löschen“. | MUST |
| QUE-09 | **Automatische Benennung** nach der Quelle: Album-, Ordner-, Interpreten- oder Playlist-Name (z. B. „2012_The Avengers“, „Rammstein“). | MUST |
| QUE-10 | Ist das Maximum (Default 20) erreicht, ersetzt eine neue Queue die **älteste nicht aktive** (❓ oder nachfragen). | MUST |
| QUE-07 | Persistenz aller Queues in der DB (überlebt Neustart). | MUST |

### 2.6 Now-Playing-Screen (Titelbildschirm)

| ID | Req | Prio |
|---|---|---|
| NOW-01 | Großes Cover, Titel, Artist(s), Album; Antippen von Artist/Album navigiert dorthin. | MUST |
| NOW-02 | Aktionsreihe: Favorit (♥), Info (Datei-/Tag-Details), Zu Playlist hinzufügen, Mehr (Tag-Editor, Lyrics, Zu Album/Interpret gehen, Teilen …); rechts Repeat-Modus und Shuffle. Seekbar mit Zeiten; Steuerzeile Lautstärke · Prev · Play/Pause · Next · Equalizer. | MUST |
| NOW-03 | Dynamisches Farbschema aus dem Cover (Palette / Material You), optional unscharfes Cover als Hintergrund. | SHOULD |
| NOW-04 | Swipe auf Cover = nächster/vorheriger Song; Swipe nach oben = Queue; Lyrics-Toggle. | SHOULD |
| NOW-05 | Anzeige: Format/Bitrate/Samplerate, Quelle (lokal/Dropbox/Cache), Play-Count. | COULD |
| NOW-06 | Mini-Player in allen Screens, aufziehbar zum Now-Playing-Screen. | MUST |
| NOW-07 | Homescreen-Widget. | COULD |

### 2.7 Lyrics

| ID | Req | Prio |
|---|---|---|
| LYR-01 | Eingebettete unsynchronisierte Lyrics anzeigen (ID3 `USLT`, Vorbis `LYRICS`/`UNSYNCEDLYRICS`, MP4 `©lyr`). | MUST |
| LYR-02 | Synchronisierte Lyrics (LRC-Format im Tag oder `.lrc`-Datei neben dem Song, ID3 `SYLT`) mit Auto-Scroll & Tap-to-Seek. | SHOULD ❓ |
| LYR-03 | **Lyrics-Editor** als Vollbild mit Umschalter `Einfach | Synchronisiert`, großem Textfeld und Buttons Suche, Alles markieren, Aus Zwischenablage einfügen (siehe 2.14). | MUST |
| LYR-04 | Synchronisiert-Modus: LRC-Zeitstempel bearbeiten; Hilfe zum „Antippen im Takt“ (Zeile während der Wiedergabe antippen → Zeitstempel setzen). | COULD |

### 2.8 Playlists

| ID | Req | Prio |
|---|---|---|
| PLS-01 | Playlists erstellen, umbenennen, löschen, sortieren (manuell per Drag & Drop). | MUST |
| PLS-02 | Playlist-Einträge referenzieren die **Song-Identität**, nicht die Datei (siehe Kap. 4). Nicht verfügbare Einträge bleiben sichtbar (ausgegraut) und werden wieder aktiv, sobald die Datei auftaucht. | MUST |
| PLS-03 | Duplikate in einer Playlist erlaubt/verhindert (konfigurierbar). | SHOULD |
| PLS-04 | Import/Export als M3U8 (relative Pfade); „Externe Wiedergabelisten“: M3U-Dateien im Musikordner werden erkannt und lassen sich abspielen oder importieren. | SHOULD |
| PLS-06 | Smart-Listen im Playlists-Tab: Alle Titel, Favoriten, Zuletzt hinzugefügt, Zuletzt gespielt, Meistgespielt, Nicht gespielt. | MUST |
| PLS-05 | Smart Playlists (Regeln: Genre = X und Jahr > Y …). | COULD |

### 2.9 Favoriten / Likes / Statistik

| ID | Req | Prio |
|---|---|---|
| FAV-01 | Song als **Favorit** markieren; eigene Favoriten-Ansicht. | MUST |
| FAV-02 | **Like** ❓ (Abgrenzung zu Favorit klären – evtl. Sterne-Rating 1–5 statt zwei Flags). | MUST |
| FAV-03 | Play-Count, Last-Played, Skip-Count pro Song-Identität. | SHOULD |
| FAV-04 | Alle Benutzerdaten sind an die Song-Identität gebunden und überleben Löschen/Neu-Kopieren der Datei (Kap. 4). | MUST |
| FAV-05 | Optional: Rating/Favorit zusätzlich in den Tag schreiben (`POPM` / `RATING` / `FMPS_Rating`) – macht die Info dateiportabel. ❓ | COULD |

### 2.10 Tag-Editor

| ID | Req | Prio |
|---|---|---|
| EDT-01 | Felder (Reihenfolge wie Musicolet): **Cover** (Overlay „Bearbeiten“ und „Löschen“), **Songtext** (eigener Editor), Titel, Album, Interpret(en), Album-Künstler, Komponist(en), Genre(s), **Songtexter (Lyricist)**, Titel-Nr. (/Gesamt), CD-Nr. (/Gesamt), Jahr, Kommentar. Mehrwertfelder als Textfeld mit `;` (wie Musicolet), optional als Chips. | MUST |
| EDT-02 | Mehrwertfelder als Chip-Eingabe (Autovervollständigung aus vorhandenen Werten). | SHOULD |
| EDT-03 | **Batch-Bearbeitung** mehrerer Songs (nur geänderte Felder werden geschrieben, „<mehrere Werte>"-Platzhalter). | MUST |
| EDT-04 | Lokale Datei: direkt schreiben (atomar: temporäre Kopie → schreiben → ersetzen). | MUST |
| EDT-05 | Dropbox-Datei: herunterladen (falls nicht im Cache) → lokal schreiben → **Upload mit `mode=update(rev)`** (optimistisches Locking) → Index & Cache aktualisieren. | MUST |
| EDT-06 | Song existiert lokal **und** in Dropbox → beide Kopien aktualisieren (❓ oder nur lokal + Hinweis). | MUST |
| EDT-07 | Offline-Bearbeitung von Dropbox-Songs: Änderung in eine **Outbox** einreihen, Upload sobald online (WorkManager). Konfliktfall (rev geändert) → Benutzer entscheidet. | SHOULD |
| EDT-08 | Undo der letzten Tag-Änderung (Backup der Original-Tags in der DB). | COULD |
| EDT-09 | Dateiname aus Tags umbenennen (Pattern `%track% - %title%`). | COULD |

### 2.11 Dropbox

| ID | Req | Prio |
|---|---|---|
| DBX-01 | Login per OAuth 2 **PKCE** (kein App-Secret in der APK), Refresh-Token, sichere Speicherung (Keystore-verschlüsselt). | MUST |
| DBX-02 | Metadaten-Indexierung **ohne Volldownload**: per HTTP-Range nur den Tag-Bereich laden (siehe 5.3). | MUST |
| DBX-03 | Streaming per HTTP-Range-Requests (Seeking ohne Komplett-Download). | MUST |
| DBX-04 | **Rolling LRU-Cache** (Default 2,5 GB, einstellbar), stabile Cache-Keys (Dropbox-File-ID + rev), überlebt App-Neustarts. | MUST |
| DBX-05 | **Vorausladen** der nächsten N Songs der aktiven Queue (Default 3, nur WLAN optional). | SHOULD |
| DBX-06 | Netzwerk-Policy pro Verbindungsart (WLAN / Mobil / Roaming) – siehe **2.13**. | MUST |
| DBX-07 | Delta-Sync über `list_folder/continue`; optional `longpoll` während App im Vordergrund; periodisch via WorkManager. | MUST |
| DBX-08 | Rate-Limit-/Fehlerbehandlung (429 + `Retry-After`, Token-Refresh, Offline). | MUST |
| DBX-09 | Automatisches Backup in die Dropbox (Kap. 4.5 / 2.15). | SHOULD |

### 2.12 Einstellungen, Backup, Sonstiges

| ID | Req | Prio |
|---|---|---|
| SET-01 | Theme: System/Hell/Dunkel/AMOLED-Schwarz, Material-You-Farben. | SHOULD |
| SET-02 | Trennzeichen-Konfiguration, Tab-Reihenfolge, Cache-Größe, Netzwerk-Policy, Queue-Verhalten. | MUST |
| SET-03 | Export/Import aller Benutzerdaten und Einstellungen – siehe ausführlich **2.15**. | MUST |
| SET-04 | Android Auto (über `MediaLibraryService` fast gratis). | COULD ❓ |
| SET-05 | Scrobbling / Statistik-Export. | COULD |

### 2.13 Quellenmodus & Netzwerk-Policy (z. B. Roaming)

Szenario: Im Ausland mit knappem Roaming-Volumen soll nur lokal (und bereits Gecachtes) gespielt werden,
Dropbox-Streaming nur im WLAN. Lösung in drei Bausteinen: **(1) Quellenmodus**, **(2) Netzwerk-Regeln je
Verbindungsart mit automatischer Erkennung**, **(3) Vorbereitung vor der Reise + Datenbudget**.

#### (1) Quellenmodus – was wird verwendet?

| Modus | Bibliothek zeigt | Wiedergabe | Netzwerk |
|---|---|---|---|
| **Nur lokal** | nur Songs mit lokaler Datei | nur lokal | Dropbox komplett aus (kein Sync, kein Stream) |
| **Lokal + Offline-Cache** | lokal + vollständig gecachte/gepinnte Dropbox-Songs | ohne Netz | Dropbox nur für Metadaten-Sync, wenn die Regeln es erlauben |
| **Lokal + Dropbox** (Default) | alles | lokal > Cache > Stream | gemäß Regeln (2) |

Die Benutzerdaten (Favoriten, Playlists …) sind davon nie betroffen – im Modus „Nur lokal“ werden
Dropbox-Songs nur ausgeblendet oder ausgegraut (einstellbar), nicht entfernt.

#### (2) Netzwerk-Regeln je Verbindungsart

Die App erkennt die aktuelle Verbindung laufend und wendet eine konfigurierbare Matrix an:

| Aktion \ Verbindung | WLAN | WLAN getaktet (Hotspot) | Mobil (Heimnetz) | **Mobil Roaming** |
|---|---|---|---|---|
| Streamen | ✅ | ❓ fragen | ✅ (Default) | ❌ (Default) |
| Vorausladen nächste N Songs | ✅ | ❌ | ❌ | ❌ |
| Pins/Offline-Downloads | ✅ | ❌ | ❌ | ❌ |
| Metadaten-Delta-Sync | ✅ | ✅ | ✅ | ❌ (Default) |
| Tag-Edit-Upload (Outbox) | ✅ | ✅ | ✅ | ❌ → wartet auf WLAN |
| Backup-JSON | ✅ | ✅ | ✅ | ❌ |
| Online-Suche Cover/Lyrics (2.14) | ✅ | ✅ | ✅ | ❌ (Default) |

| ID | Req | Prio |
|---|---|---|
| SRC-01 | Quellenmodus (Nur lokal / Lokal + Cache / Lokal + Dropbox) in den Einstellungen **und** als Schnellschalter (Bibliotheks-Toolbar / Mini-Player-Menü). | MUST |
| SRC-02 | Konfigurierbare Netzwerk-Matrix wie oben mit sinnvollen Defaults. | MUST |
| SRC-03 | Automatische Erkennung von Roaming und getakteten Netzen; Regeln greifen sofort bei Netzwechsel (auch mitten in der Queue). | MUST |
| SRC-04 | Bei erstem Roaming-Erkennen: einmaliger Hinweis „Roaming erkannt – Dropbox-Streaming pausiert“ mit Aktion „Trotzdem erlauben (bis WLAN / für heute)“. | SHOULD |
| SRC-05 | **Verfügbarkeit live in der UI:** Songs, die *jetzt* nicht abspielbar sind, werden ausgegraut (oder per Filter „nur jetzt abspielbare“ ausgeblendet); Badge für „gecacht“ vs. „nur Stream“. | MUST |
| SRC-06 | **Queue-Verhalten** bei nicht abspielbaren Songs: überspringen (Default) / anhalten und fragen. Ein gerade laufender Stream darf zu Ende spielen, wenn er bereits gepuffert ist (einstellbar). | MUST |
| SRC-07 | Teilweise gecachte Songs zählen **nicht** als offline verfügbar – nur vollständig gecachte (Prüfung über die Cache-Span-Abdeckung). | MUST |
| SRC-08 | **„Für unterwegs vorbereiten“**: Favoriten / Playlists / Queues / Ordner im WLAN vollständig herunterladen (pinnen), mit Größenvorschau und Prüfung gegen Cache-Limit (Angebot, Limit temporär zu erhöhen). | SHOULD |
| SRC-09 | **Datenbudget** für mobile Daten (getrennt Heim/Roaming, z. B. 200 MB/Tag): App zählt selbst verbrauchte Bytes; bei Erreichen → Streaming stoppt automatisch, Hinweis. | SHOULD |
| SRC-10 | Quick-Settings-Kachel „Dropbox-Streaming“ (an/aus) für schnelles Umschalten ohne App zu öffnen. | COULD |
| SRC-11 | Anzeige des verbrauchten mobilen Datenvolumens (heute / diese Reise) in den Einstellungen. | COULD |

> Einschränkung: Dropbox liefert die Originaldatei – es gibt **kein serverseitiges Transcoding**. Eine
> „niedrige Streaming-Qualität“ (wie bei Spotify) ist daher nicht möglich; FLAC kostet beim Streamen ca.
> 25–40 MB pro Song. Datenbudget und Vorab-Pinnen sind deshalb die eigentlichen Hebel.

### 2.14 Cover- & Lyrics-Suche

Musicolet bietet „Album-Cover ändern“ mit zwei Wegen: *vom Gerät auswählen* oder *Suche* (öffnet eine Websuche,
das Bild wird heruntergeladen und dann ausgewählt). Lyrics laufen ähnlich: Suche im Browser, Text kopieren,
per Button einfügen. Vorschlag: denselben einfachen Weg als Basis, plus eine **integrierte Suche** als Komfortstufe.

| ID | Req | Prio |
|---|---|---|
| ART-01 | Dialog „Album-Cover ändern“: (a) **vom Gerät auswählen** (System-Photo-Picker, keine Berechtigung nötig), (b) **aus Zwischenablage** (Bild), (c) **Websuche im Browser** mit vorbelegter Anfrage `"<Album-Künstler> <Album> cover"`, (d) **integrierte Suche** (ART-02). | MUST (a, c) / SHOULD (b, d) |
| ART-02 | Integrierte Cover-Suche: Ergebnisraster mit Auflösung je Treffer. Quellen ohne API-Key: **iTunes Search API** (Cover bis ca. 3000 px), **MusicBrainz + Cover Art Archive**. Vorschau, dann übernehmen. | SHOULD |
| ART-03 | Beim Übernehmen: quadratisch zuschneiden (Crop-Ansicht), auf eine maximale Kantenlänge verkleinern (Default 1000 px, einstellbar), als JPEG (Qualität ~90) einbetten. | SHOULD |
| ART-04 | „Für ganzes Album übernehmen“: Cover in alle Songs des Albums bzw. Ordners schreiben (Batch, Dropbox-Write-back gemäß EDT-05). Optional zusätzlich `cover.jpg` in den Ordner legen. | SHOULD |
| ART-05 | Cover entfernen (Mülleimer-Overlay). | MUST |
| LYR-05 | Lyrics-**Suche im Browser** mit vorbelegter Anfrage `"<Interpret> <Titel> lyrics"`; zurück in der App fügt „Einfügen“ den Text aus der Zwischenablage ein. | MUST |
| LYR-06 | **Integrierte Lyrics-Suche über LRCLIB** (`lrclib.net`, frei, ohne API-Key, liefert *unsynchronisierte und synchronisierte* Lyrics). Abfrage mit Interpret, Titel, Album und Dauer; Trefferliste mit Vorschau; übernehmen in den Modus `Einfach` oder `Synchronisiert`. | SHOULD |
| LYR-07 | Speicherformat synchronisierter Lyrics: LRC-Text im normalen Lyrics-Tag (USLT / `LYRICS` / `©lyr`, maximale Kompatibilität, wie Musicolet). Optional als `.lrc`-Datei neben dem Song. ❓ | SHOULD |
| SRCH-01 | „Fehlende Cover/Lyrics suchen“ für ein Album oder eine Auswahl: halbautomatisch, jeder Vorschlag wird bestätigt, nie ungefragt überschrieben. | COULD |
| SRCH-02 | Online-Suchen sind **opt-in** (global abschaltbar), senden nur Interpret, Titel, Album und Dauer und unterliegen der Netzwerk-Matrix aus 2.13 (zusätzliche Zeile „Online-Suche“, im Roaming standardmäßig aus). | MUST |

Technisch: eine `MetadataLookupService`-Schnittstelle mit Implementierungen `ItunesCoverProvider`,
`CoverArtArchiveProvider` und `LrclibLyricsProvider` (OkHttp + kotlinx.serialization, eigener
User-Agent ohne persönliche Daten, wie von MusicBrainz verlangt). Die Ergebnisse fließen in denselben
Tag-Schreibpfad wie manuelle Änderungen (lokal oder Dropbox-Write-back).

### 2.15 Export & Import (Backup, Umzug, Debug ↔ Release)

Anwendungsfälle: Sicherung, Handywechsel/Neuinstallation, **Übertragen echter Daten von der Release- in
die Debug-App zum Testen** (und zurück), Wiederherstellen nach einem Fehler.

**Format:** eine einzelne Datei `dropcrate-backup-<JJJJ-MM-TT_HHmm>.zip` mit:

```
manifest.json        Schema-Version, App-Version, Build-Variante, Zeitpunkt, enthaltene Bereiche, Prüfsummen
settings.json        alle Einstellungen (Tabs, Sortierungen pro Ordner, Trennzeichen, Netzwerk-Matrix, Theme …)
songs.json           Song-Identitäten + Benutzerdaten: Favorit, Like/Rating, Play-/Skip-Count, Last-Played,
                     Identitätsmerkmale (Audio-Fingerprint, Metadaten-Key, letzte bekannte relative Pfade)
playlists.json       Playlists mit Reihenfolge (Verweis auf Song-Identität)
playlists/*.m3u8     zusätzlich lesbare M3U8-Kopien (für andere Player, relative Pfade)
queues.json          alle Warteschlangen inkl. Position
```

| ID | Req | Prio |
|---|---|---|
| BAK-01 | **Export** mit Auswahl der Bereiche (Einstellungen, Favoriten/Likes, Statistik, Playlists, Queues); Ziel über den System-Dateidialog (Downloads, Google Drive …) **oder direkt in die Dropbox** (`/Apps/Dropcrate/backups/`). | MUST |
| BAK-02 | **Import** aus Datei oder Dropbox-Backup-Liste, mit Vorschau (Datum, Variante, Anzahl Playlists/Favoriten) und Auswahl der Bereiche. | MUST |
| BAK-03 | Import-Modus pro Bereich: **Zusammenführen** (Default; Favoriten vereinigen, Play-Counts: Maximum, Playlists gleichen Namens: ❓ ersetzen oder „(2)“ anlegen) oder **Ersetzen**. | MUST |
| BAK-04 | Songs werden beim Import über die Song-Identität zugeordnet (Fingerprint → Metadaten-Key → relativer Pfad, Kap. 4.2). Nicht zuordenbare Einträge werden als „Waisen“ übernommen und tauchen auf, sobald die Datei auftaucht. | MUST |
| BAK-05 | Import-Bericht: X zugeordnet, Y verwaist, Z Playlists, Konflikte. | SHOULD |
| BAK-06 | **Automatisches Backup** (täglich/wöchentlich, nur bei Änderungen) in die Dropbox und/oder in einen lokalen Ordner, Rotation (z. B. letzte 10 behalten). Gilt nach der Netzwerk-Matrix (2.13). | SHOULD |
| BAK-07 | **Keine Geheimnisse im Export:** Dropbox-Tokens werden nie exportiert; nach Import in eine frische Installation muss man sich neu verbinden. | MUST |
| BAK-08 | Abwärtskompatibel: Ältere Schema-Versionen werden beim Import migriert; neuere werden mit klarer Meldung abgelehnt. | MUST |
| BAK-09 | Vor jedem „Ersetzen“-Import wird automatisch ein Backup des aktuellen Stands angelegt. | SHOULD |
| BAK-10 | Import eines Musicolet-Backups bzw. Musicolet-M3U-Playlists (❓ siehe Frage 20). | COULD |

Technisch: `BackupService` mit kotlinx.serialization; DTOs getrennt von den Room-Entities (eigenes,
versioniertes Schema), damit DB-Migrationen das Backup-Format nicht brechen. Unit-Tests: Roundtrip
Export → Import, Zusammenführen, alte Schema-Versionen.

---

## 3. Nicht-funktionale Requirements

| ID | Req |
|---|---|
| NFR-01 | **Performance:** Kaltstart bis bedienbare Bibliothek < 1 s (aus DB, nicht aus Scan). Flüssiges Scrollen (120 Hz Pixel) bei ≥ 20.000 Songs. |
| NFR-02 | **Scan:** Initialer lokaler Scan ~10.000 Songs in < 2 min; Dropbox-Erstindexierung läuft im Hintergrund, fortsetzbar, mit Fortschrittsanzeige. |
| NFR-03 | **Wiedergabestart:** lokal < 300 ms; Dropbox (nicht gecacht, WLAN) < 2 s. |
| NFR-04 | **Akku:** Keine Wakelocks außerhalb der Wiedergabe/aktiver Downloads; Hintergrundarbeit über WorkManager mit Constraints. |
| NFR-05 | **Datenintegrität:** Tag-Schreiben atomar; nie eine Datei korrupt hinterlassen; Dropbox-Upload nie blind überschreiben (`rev`). |
| NFR-06 | **Privatsphäre:** Keine Telemetrie, keine Analytics, kein Netzwerkzugriff außer Dropbox-API. |
| NFR-07 | **Offline-First:** Alle Funktionen außer Dropbox-Streaming/-Sync funktionieren ohne Netz. |
| NFR-08 | **Wartbarkeit:** Unit-Tests für Tag-Parsing, Multi-Value-Splitting, Song-Matching, Cache-Logik; Room-Migrationen getestet. |
| NFR-09 | **Barrierefreiheit:** Content-Descriptions, skalierbare Schrift, Touch-Targets ≥ 48 dp. |

---

## 4. Kernkonzept: Song-Identität (Benutzerdaten überleben die Datei)

Das ist der wichtigste Architekturpunkt. Favoriten, Likes, Playlists, Play-Counts dürfen **nicht** an
Dateipfad, MediaStore-ID oder Dropbox-ID hängen, denn all das ändert sich beim Löschen/Verschieben/Neu-Kopieren.

### 4.1 Trennung `Song` ↔ `SongFile`

```
Song (logische Identität)            SongFile (physische Datei)
─────────────────────────            ──────────────────────────
song_id (UUID, stabil)   1 ───── n   file_id
identity_key                         song_id (FK, nullable bis gematcht)
audio_fingerprint                    source: LOCAL | DROPBOX
title, album, duration …             path / relative_path
                                     dropbox_id, rev, content_hash
UserSongState (1:1)                  size, mtime, last_seen, status (OK | MISSING)
favorite, like/rating,
play_count, last_played
```

- Ein `Song` kann **0..n** Dateien haben (0 = „Waise": nicht verfügbar, aber Favorit/Playlist bleibt).
- Bei Wiedergabe wird die beste Datei gewählt: `LOCAL (OK)` > `DROPBOX gecacht` > `DROPBOX Stream`.
- Waisen werden nie automatisch gelöscht (optional manuelles „Aufräumen" in den Einstellungen).

### 4.2 Matching-Strategie beim (Re-)Scan – mehrstufig

1. **Bekannte Datei** (gleicher Pfad + Größe + mtime bzw. gleiche Dropbox-ID + rev) → nichts zu tun.
2. **Audio-Fingerprint (exakt):** Hash über die **reinen Audiodaten ohne Tags** (z. B. SHA-1 über die ersten 256 KB Audio-Payload nach dem Tag-Block + Dateilänge der Payload). Ändert sich durch Tag-Edits **nicht** → robust gegen Umbenennen, Verschieben, Tag-Änderungen, Kopie Dropbox → Handy.
3. **Metadaten-Key (Fallback):** normalisiert `lower(trim(title)) | primärer AlbumArtist | album | track | duration ±2 s`. Fängt z. B. neu encodierte Dateien ab.
4. **Embedded-ID (optional, ❓):** Die App schreibt beim ersten Indexieren einen eigenen Tag (`TXXX:DROPCRATE_ID` / Vorbis `DROPCRATE_ID`) mit der `song_id`. Maximal robust (sogar über Re-Encoding nicht, aber über alles andere), verändert aber **jede Datei** (und löst damit einen Dropbox-Re-Upload aller Dateien aus) → nur als Option.
5. Kein Treffer → neuer `Song`. Mehrdeutige Treffer → zur manuellen Zuordnung vormerken (selten).

Empfehlung: **Stufe 1–3 als Default**, Stufe 4 als opt-in.

> Hinweis zum Fingerprint: Für Dropbox-Dateien kostet Stufe 2 einen zusätzlichen Range-Request
> (Tag-Ende bis +256 KB). Das wird in der Indexierung mit dem Tag-Request kombiniert (siehe 5.3).

### 4.3 Lokal vs. Dropbox – derselbe Song

- Matching wie oben; zusätzlich schneller Pfad: **gleicher relativer Pfad** unterhalb der jeweiligen Wurzel
  (`<lokal>/Pink Floyd/1973 - DSOTM/01.flac` ↔ `/Musik/Pink Floyd/1973 - DSOTM/01.flac`) ❓.
- Beide Dateien hängen am selben `Song` → keine Duplikate in der Bibliothek.

### 4.4 Ordneransicht trotz Identitätsmodell

Die Ordneransicht arbeitet auf `SongFile.relative_path` (zusammengeführter virtueller Baum aus beiden
Quellen), alle anderen Ansichten auf `Song`.

### 4.5 Benutzerdaten-Backup

Benutzerdaten und Einstellungen werden über den Export-Mechanismus aus **2.15** gesichert (manuell oder
automatisch, z. B. nach `/Apps/Dropcrate/backups/`) – inklusive Identitätsmerkmale (Fingerprint,
Metadaten-Key, letzter bekannter Pfad). Damit überleben die Daten auch **Neuinstallation/Handywechsel**.

---

## 5. Architektur

### 5.1 Tech-Stack

| Bereich | Wahl | Begründung |
|---|---|---|
| Sprache/UI | Kotlin 2.x, Jetpack Compose, Material 3 (Expressive) | Vorgabe; modern, schnell zu entwickeln |
| Wiedergabe | **Media3** `ExoPlayer` + `MediaLibraryService` + `MediaSession` | Notification, Lockscreen, Bluetooth, Android Auto inklusive |
| Cache | Media3 `SimpleCache` + `LeastRecentlyUsedCacheEvictor` + `CacheDataSource`, eigener `CacheKeyFactory` | LRU, Range-fähig, Teil-Caching |
| DB | **Room** (SQLite) + FTS4 für Suche, Paging 3 für große Listen | Vorgabe |
| Tags | **TagLib** (C++ via JNI, z. B. Binding `Kyant0/taglib` oder eigener NDK-Build), arbeitet mit File-Deskriptoren | Breiteste Format-Unterstützung, schreibt korrekt Multi-Value |
| Dropbox | Dropbox Java SDK (`com.dropbox.core:dropbox-core-sdk`) für Auth/Metadaten/Upload; **OkHttp** für Range-Requests | SDK für Komfort, OkHttp für Streaming |
| DI | Hilt (oder Koin, ❓ egal) | Standard |
| Hintergrund | WorkManager (Scan, Dropbox-Sync, Outbox-Uploads, Prefetch) | Akku-/Doze-konform |
| Bilder | Coil 3 mit eigenem Fetcher für eingebettete Cover | Caching, Compose-Integration |
| Settings | DataStore (Preferences); Tokens verschlüsselt via Tink/Keystore | `EncryptedSharedPreferences` ist deprecated |
| Async | Coroutines + Flow | Reaktive UI aus Room-Flows |
| Build | Gradle KTS, Version Catalog, **GitHub Actions** → signierte Debug- und Release-APKs (Kap. 7.1) | Sideload, reproduzierbar |

**SDK-Level:** `targetSdk` = API von Android 17, `minSdk` 33 oder höher (nur ein Gerät → kein Kompatibilitätsballast) ❓.

### 5.2 Schichten & Module

```
┌──────────────────────── UI (Compose) ───────────────────────────┐
│ feature: library · nowplaying · queue · playlists · tageditor ·  │
│          search · settings                ViewModels (StateFlow) │
└───────────────┬──────────────────────────────────┬──────────────┘
                │ Use Cases / Repositories          │ MediaController
┌───────────────▼─────────────────┐   ┌────────────▼──────────────┐
│ domain / data                    │   │ playback (Service-Prozess)│
│ LibraryRepository                │   │ MediaLibraryService       │
│ QueueRepository  (Multi-Queue)   │◄──┤ ExoPlayer                 │
│ PlaylistRepository               │   │ QueueManager ↔ Player     │
│ UserStateRepository              │   │ SourceResolver            │
│ TagEditRepository                │   │ DataSource: Local |       │
└──────┬──────────────┬───────────┘   │   Cache→Dropbox(OkHttp)   │
       │              │               └───────────────────────────┘
┌──────▼─────┐ ┌──────▼──────────────────────────┐
│ Room DB    │ │ sources                          │
│ (Single    │ │ LocalSource (Scanner, FileIO)    │
│  Source of │ │ DropboxSource (Auth, Index,      │
│  Truth)    │ │   Range-Reader, Upload, Delta)   │
└────────────┘ │ TagLib (JNI)                     │
               └──────────────────────────────────┘
```

Vorschlag Gradle-Module (leichtgewichtig, für ein Solo-Projekt ausreichend):
`:app`, `:core:model`, `:core:database`, `:core:tags` (TagLib-Wrapper), `:source:local`, `:source:dropbox`,
`:playback`, `:feature:*` – alternativ zunächst **ein Modul mit sauberer Paketstruktur** und spätere Aufteilung ❓.

### 5.3 Dropbox-Details

- **App-Typ:** „Full Dropbox"-Zugriff (Musik liegt vermutlich nicht in `/Apps/…`) oder „App Folder" ❓.
  Scopes: `files.metadata.read`, `files.content.read`, `files.content.write`, `account_info.read`.
  Für Eigennutzung bleibt die App im „Development"-Status – keine Review nötig.
- **Indexierung (DBX-02):**
  1. `list_folder(recursive=true)` → alle Audiodateien mit `id`, `rev`, `size`, `content_hash`, `server_modified`.
  2. Pro neuer/geänderter Datei: Range `bytes=0-65535` laden.
     - MP3: ID3v2-Header (10 Byte) enthält die Tag-Größe → ggf. Rest nachladen; danach 256 KB Audio für Fingerprint.
     - FLAC: Metadatenblöcke am Anfang (PICTURE-Block kann groß sein → Cover lazy nachladen).
     - M4A: `moov`-Atom kann **am Dateiende** liegen → Atom-Struktur ablaufen, gezielt nachladen.
     - ID3v1/APE am Dateiende: optional letzter Range `bytes=-128`.
  3. Die geladenen Bytes werden TagLib über einen **In-Memory/Sparse-Stream** übergeben.
  4. Parallelität 4–8 Requests, Backoff bei 429.
- **Streaming:** `ResolvingDataSource` holt pro Datei ein `get_temporary_link` (4 h gültig, gecacht) **oder**
  nutzt `content.dropboxapi.com/2/files/download` mit `Range`- und Auth-Header. Cache-Key =
  `dbx:<file_id>:<rev>` → Link-Wechsel invalidiert den Cache nicht, eine neue rev schon.
- **Vorausladen:** Media3 `PreCacheHelper`/`CacheWriter` für die nächsten N Queue-Einträge.
- **Upload (Tag-Edit):** `files/upload` mit `mode=update(<rev>)`, `autorename=false`, `strict_conflict=true`. Bei Konflikt: Benutzerdialog.
  Nach Upload: neue rev → Cache-Eintrag der lokal geschriebenen Datei unter neuem Key übernehmen (kein Re-Download).

### 5.4 Lokaler Speicherzugriff – Entscheidung nötig ❓

| Option | Pro | Contra |
|---|---|---|
| **A) `MANAGE_EXTERNAL_STORAGE` („Zugriff auf alle Dateien")** | Echte Dateipfade, schnellstes Scannen (java.io / FileObserver), TagLib per Pfad/FD, Schreiben ohne Rückfragen, einfachstes Kopieren Dropbox → Musikordner | Für Play Store problematisch – bei Sideload egal |
| B) SAF-Tree (`OPEN_DOCUMENT_TREE`, persistente Berechtigung) | Sauber, kein Sonderrecht, Schreibzugriff im gewählten Ordner | DocumentFile-Scans langsam bei großen Bibliotheken; mehr Code |
| C) MediaStore + `READ_MEDIA_AUDIO` | Systemindex gratis | Ordner-/Multi-Value-Infos unzuverlässig; jedes Schreiben braucht `createWriteRequest`-Dialog |

**Empfehlung: A** (privates Sideload-Projekt, maximale Einfachheit und Geschwindigkeit), Scanner trotzdem
hinter einem Interface, um später auf B wechseln zu können.

### 5.5 Multi-Queue mit Media3

ExoPlayer kennt nur eine Playlist. Der `QueueManager` im Service hält die aktive Queue im Player,
alle anderen nur in Room. Beim Wechsel: Position der alten Queue speichern →
`player.setMediaItems(neueQueue, index, position)`. Änderungen im Player
(`onMediaItemTransition`, `onTimelineChanged`, periodisch Position) werden debounced in Room persistiert.
Sehr lange Queues (>1.000 Songs) werden in Fenstern geladen.

### 5.6 Datenbankschema (Auszug)

```
song(song_id PK, identity_key, audio_fp, title, sort_title, album_id FK, year, date,
     track_no, track_total, disc_no, disc_total, duration_ms, has_lyrics, replaygain_*,
     date_added, cover_key)
song_file(file_id PK, song_id FK?, source, root_id, relative_path, dropbox_id, rev,
          content_hash, size, mtime, format, bitrate, sample_rate, status, last_seen,
          cache_state[NONE|PARTIAL|COMPLETE|PINNED])
album(album_id PK, title, album_artist_display, year, cover_key)
person(person_id PK, name, sort_name)                  -- Artist/AlbumArtist/Composer gemeinsam
song_person(song_id, person_id, role[ARTIST|ALBUM_ARTIST|COMPOSER], position)
genre(genre_id PK, name);  song_genre(song_id, genre_id)
user_song_state(song_id PK, favorite, liked, rating, play_count, skip_count, last_played)
playlist(playlist_id PK, name, created, updated, sort_mode)
playlist_entry(playlist_id, position, song_id)         -- referenziert Song, nicht Datei!
queue(queue_id PK, name, position_index, position_ms, shuffle, repeat, is_active, order_idx)
queue_entry(queue_id, position, song_id, original_position)   -- original_position für Unshuffle
folder_sort_pref(relative_path PK, sort_mode)
data_usage(day, network_class[MOBILE|ROAMING|METERED_WIFI], bytes)
tag_edit_outbox(id PK, file_id, payload_json, base_rev, state, attempts)
song_fts(title, artists, album, composers, genres, filename)  -- FTS4
```

### 5.7 Cover-Art

Eingebettete Cover werden beim Indexieren extrahiert, auf zwei Größen (z. B. 256 px / 1024 px) skaliert und
im App-Speicher abgelegt (`cover_key` = Hash der Bilddaten → Dedup pro Album). Fallback: `cover.jpg`/`folder.jpg`
im Ordner. Für Dropbox-Songs wird das große Cover lazy nachgeladen.

### 5.8 Verfügbarkeit & Netzwerk-Policy (zu 2.13)

```
ConnectivityManager.NetworkCallback ──► NetworkStateMonitor ──► StateFlow<NetworkState>
   (NET_CAPABILITY_NOT_ROAMING,                                 {type, metered, roaming}
    NOT_METERED, TEMPORARILY_NOT_METERED, VALIDATED)                    │
DataStore: SourceMode, PolicyMatrix, Budgets ───────────────────────────┤
DataUsageTracker (OkHttp-Interceptor zählt Bytes je NetworkState) ──────┤
                                                                        ▼
                                     NetworkPolicyEvaluator  →  StateFlow<Permissions>
                                     {canStream, canPrefetch, canSync, canUpload}
                                                                        │
CacheIndex (song_file.cache_state: NONE|PARTIAL|COMPLETE|PINNED) ───────┤
                                                                        ▼
                                     AvailabilityResolver
                                     isPlayableNow(song) = local OK
                                                        ∨ cache COMPLETE/PINNED
                                                        ∨ (dropbox ∧ canStream)
```

- **Roaming-Erkennung** über `NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING` – keine Zusatz-Permission nötig.
  Getaktet über `NOT_METERED` (berücksichtigt auch vom Benutzer als getaktet markierte WLANs/Hotspots).
- **UI:** Room-Queries joinen `cache_state`; die Netzwerk-Permissions kommen als Flow dazu → Listen
  aktualisieren sich bei Netzwechsel automatisch (`combine`).
- **Player:** Die Dropbox-`DataSource` prüft vor jedem Netzwerk-Request `canStream`; ist es verboten, wird
  nur aus dem Cache gelesen (Upstream liefert dann einen definierten Fehler). Der `QueueManager`
  überspringt nicht abspielbare Einträge gemäß SRC-06.
- **WorkManager-Constraints:** Prefetch/Pins → `NetworkType.UNMETERED`; Sync/Uploads → `NetworkType.NOT_ROAMING`
  bzw. `CONNECTED`, je nach Matrix. Bei Regeländerung werden die Worker neu eingereiht.
- `cache_state` wird über einen Listener auf den `SimpleCache` (bzw. nach abgeschlossenem `CacheWriter`)
  in Room aktualisiert, damit Filter in SQL statt im Speicher laufen.

---

## 6. Android-17-/Pixel-spezifische Voraussetzungen

- Foreground Service Typ `mediaPlayback`, Permissions `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`.
- Edge-to-Edge ist erzwungen, Predictive Back unterstützen.
- Media-Notification/Lockscreen kommen aus `MediaSession` – keine eigene Notification bauen.
- Akku: App von Optimierung ausnehmen ist **nicht** nötig, solange WorkManager + Foreground Service korrekt genutzt werden.
- Aktuelle Behavior-Changes von Android 17 vor Projektstart in der offiziellen Doku gegenprüfen (insb. Storage-, Hintergrund- und Foreground-Service-Regeln).

---

## 7. Entwicklungsvoraussetzungen

- Android Studio (aktuelle stabile Version) mit NDK + CMake (für TagLib-JNI, falls kein fertiges Binding genutzt wird).
- JDK 21, Gradle Version Catalog.
- Dropbox-Developer-App unter dropbox.com/developers anlegen → **App Key** (kein Secret nötig bei PKCE), Redirect-URI `db-<APP_KEY>://`.
- Pixel im Entwicklermodus mit USB-/WLAN-Debugging.
- Test-Bibliothek mit Grenzfällen: Multi-Artist-Tags, fehlende Tags, große Cover, M4A mit `moov` am Ende, Sonderzeichen im Pfad, sehr lange Alben.
- Signatur-Keystore für Release-APK (sicher aufbewahren – sonst kein Update ohne Neuinstallation → Datenverlust ohne Backup!).

### 7.1 Builds über GitHub Actions, Debug- und Release-App

**Zwei getrennte Apps** (parallel installierbar, getrennte Daten):

| | Debug | Release |
|---|---|---|
| `applicationId` | `<package>.debug` | `<package>` |
| App-Name / Icon | „Dropcrate Debug“, Icon mit Badge/anderer Farbe | „Dropcrate“ |
| Datenbank, Einstellungen, Cache | eigene (durch die andere ID automatisch getrennt) | eigene |
| Minify/R8 | aus (schneller Build, lesbare Stacktraces) | an (inkl. Regeln für TagLib-JNI, Dropbox-SDK, kotlinx.serialization) |
| Debug-Werkzeuge | StrictMode, LeakCanary, Log-Ausgabe, Debug-Menü (DB-Inspektor, Cache leeren, Netzwerk simulieren: Roaming/getaktet) | keine |
| Dropbox-App-Registrierung (gleiches Dropbox-Konto) | **„Dropcrate Dev“**, Zugriffstyp **App Folder** → sieht nur `/Apps/Dropcrate Dev/` (darin ein Test-Subset der Musik) | **„Dropcrate“**, Zugriffstyp **Full Dropbox** → echter Musikordner |
| Signatur | fester Debug-Keystore (aus GitHub Secret) | Release-Keystore (aus GitHub Secret) |

Begründungen:
- **Zwei App-Registrierungen in der Dropbox App Console** (dropbox.com/developers, kostenlos, je ~5 Min.):
  Gemeint ist *nicht* ein zweites Dropbox-Konto und *nicht* die Dropbox-App am Handy, sondern nur der
  Eintrag, der unserer App einen „App Key“ gibt. Beide Registrierungen nutzen dein **eines** Dropbox-Konto.
  - Grund 1: Der Login-Rücksprung `db-<APP_KEY>://` würde bei zwei installierten Apps mit gleichem Key in der falschen App landen bzw. einen Auswahldialog auslösen.
  - Grund 2 (Sicherheit): Die Debug-Registrierung mit Zugriffstyp **App Folder** kann technisch nur
    `/Apps/Dropcrate Dev/` sehen und beschreiben. Tag-Editor-Tests, Uploads und Bugs in der Debug-App
    können die echte Musiksammlung damit **nicht beschädigen**. In diesen Ordner kommt eine Kopie eines
    Test-Subsets (z. B. 100–300 Songs mit möglichst vielen Sonderfällen). Achtung: Kopien zählen zum Dropbox-Speicherkontingent.
- **Fester Debug-Keystore:** CI-Runner erzeugen sonst bei jedem Build einen neuen Debug-Schlüssel →
  Updates der Debug-App scheitern („App nicht installiert“) und erfordern Deinstallation (= Datenverlust).
- Daten lassen sich zwischen beiden Apps per Export/Import (2.15) übertragen.

**Workflows (`.github/workflows/`):**

| Workflow | Auslöser | Schritte | Ergebnis |
|---|---|---|---|
| `ci.yml` | Push auf jeden Branch, Pull Requests | Checkout → JDK 21 → Gradle-Cache (`gradle/actions/setup-gradle`) → `lint`, `testDebugUnitTest` → `assembleDebug` | Debug-APK als Workflow-Artefakt, Test-/Lint-Berichte |
| `debug-prerelease.yml` ❓ | Push auf `main` | wie oben, signiert mit festem Debug-Keystore | GitHub **Pre-Release** `debug-<run>` mit APK (bequem am Handy ladbar) |
| `release.yml` | Tag `v*` (z. B. `v1.2.0`) | Tests → `assembleRelease` signiert → Checksumme | GitHub **Release** mit APK + automatisch erzeugten Release Notes |

- **Versionierung:** `versionName` aus dem Git-Tag (`v1.2.0` → `1.2.0`), `versionCode` aus
  `GITHUB_RUN_NUMBER` bzw. Git-Commit-Anzahl → jeder Build ist eindeutig und aufsteigend.
- **Secrets:** `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`,
  `RELEASE_KEY_PASSWORD`, `DEBUG_KEYSTORE_BASE64`, `DROPBOX_APP_KEY_RELEASE`, `DROPBOX_APP_KEY_DEBUG`
  (App-Keys sind nicht geheim, aber so bleiben sie aus dem Repo). Lokal: `local.properties` / `keystore.properties` (in `.gitignore`).
- **Installation & Updates am Pixel:** APK aus dem GitHub-Release laden, oder **Obtainium** (Open-Source-App,
  die GitHub-Releases überwacht und Updates installiert – unterstützt auch private Repos per Token).
- **Release-Keystore** zusätzlich offline sichern (Passwort-Manager): Ohne ihn sind keine Updates der Release-App möglich.
- **Abhängigkeiten aktuell halten:** Dependabot oder Renovate für Gradle- und Actions-Versionen.
- Optional später: Instrumentierte Tests auf einem Emulator in CI (`reactivecircus/android-emulator-runner`) – langsam, daher nur nightly ❓.

---

## 8. Roadmap & realistische Aufwandsschätzung

| Phase | Inhalt | Schätzung (mit KI-Unterstützung) |
|---|---|---|
| M0 | Projekt-Setup, Module, DI, Room-Grundschema, Theme; Debug/Release-Varianten, GitHub-Actions-Workflows, Signatur | 4–7 h |
| M1 | Lokaler Scan + TagLib-Lesen + Multi-Value + Bibliotheks-Tabs + Ordneransicht | 10–15 h |
| M2 | Media3-Service, Mini-/Now-Playing-Screen, eine Queue, Persistenz | 8–12 h |
| M3 | Multi-Queue, Queue-Editor | 6–10 h |
| M4 | Song-Identität, Favoriten/Likes, Playlists, Statistik, Suche (FTS) | 8–12 h |
| M5 | Tag-Editor lokal (inkl. Batch, Cover, Lyrics-Editor einfach/synchronisiert) | 6–10 h |
| M5b | Cover- & Lyrics-Suche: Browser-Weg + integriert (iTunes/CAA, LRCLIB), Crop, „für ganzes Album“ | 4–7 h |
| M6 | Dropbox: Auth, Delta-Index mit Range-Reads, Streaming, LRU-Cache, Prefetch | 12–20 h |
| M6b | Quellenmodus, Netzwerk-Matrix, Roaming-Erkennung, Verfügbarkeit in der UI, Datenbudget, „Für unterwegs vorbereiten“ | 6–10 h |
| M7 | Dropbox-Tag-Write-back, Outbox, Konflikte | 5–8 h |
| M7b | Export/Import (Auswahl, Zusammenführen, Bericht), Auto-Backup in die Dropbox | 4–7 h |
| M8 | Polish: Sleep-Timer, ReplayGain, Synced Lyrics, Einstellungen, Edge Cases | 6–10 h |
| **Σ** | | **≈ 80–125 h** |

Die ursprünglichen 25–40 h sind für **M0–M3 plus einfache Favoriten** realistisch (ein lokal sehr guter
Player). Der volle Umfang inkl. Dropbox-Streaming, Identitäts-Matching und Write-back liegt eher beim
2–3-fachen. Vorschlag: **MVP = M0–M5 (nur lokal), danach Dropbox** – so ist früh etwas Nutzbares am Handy.

---

## 9. Offene Fragen ❓

### A. Bibliothek & Quellen
1. Wie groß ist die Bibliothek ungefähr (Anzahl Songs, GB) – lokal und in der Dropbox?
2. Welche Formate kommen vor (MP3, FLAC, M4A/ALAC, Opus, WAV …)? Gibt es Hi-Res-FLAC (24 bit/96 kHz+)?
3. Ist der lokale Ordner eine **Teilmenge/Spiegelung** der Dropbox-Struktur (gleiche relativen Pfade)? Oder völlig unabhängig?
4. Wie kommen Dateien heute aufs Handy (manuell kopieren, Dropbox-App „offline", Syncthing …)? Soll die App das **Verschieben Dropbox → lokaler Ordner selbst** übernehmen können (Pin, LIB-08)?
5. Ein lokaler Ordner oder mehrere? Ein Dropbox-Wurzelordner oder mehrere?
6. Ist „Zugriff auf alle Dateien" (Option A in 5.4) für dich ok?
7. Liegt die Musik in der Dropbox in einem beliebigen Ordner (→ Full-Dropbox-Zugriff) oder wäre `/Apps/Dropcrate/` akzeptabel?

### B. Tags & Sortierung
8. Welche Trennzeichen stehen in deinen Tags tatsächlich? Nur `;` oder auch `/`, `,`, `feat.`, `&`? Wie schreibt Musicolet sie bei dir aktuell?
9. **„Ordnerbasierte chronologische Sortierung"** – was genau? (a) Ordner nach Jahr im Tag sortiert, (b) nach Jahr im Ordnernamen (`1973 - Album`), (c) nach Datei-Änderungs-/Hinzufügedatum, (d) Songs innerhalb eines Ordners nach Track-Nr./Dateiname? Soll ein Interpret seine Alben chronologisch zeigen?
10. Fehlende Tags: Ordnername als Album / Dateiname als Titel als Fallback ok?
11. Sollen Album-Interpret und Interpret als **getrennte Tabs** oder als ein Tab mit Umschalter erscheinen? Komponisten eigener Tab?

### C. Queues & Wiedergabe
12. Wie nutzt du Multi-Queues in Musicolet konkret (z. B. je Queue ein Album/eine Stimmung)? Wie viele gleichzeitig?
13. Was soll beim Antippen eines Songs in einer Liste passieren: aktuelle Queue ersetzen, neue Queue anlegen, oder fragen? (Musicolet-Verhalten übernehmen?)
14. Shuffle: Queue sichtbar mischen (mit Unshuffle) oder nur zufällige Abspielreihenfolge?
15. Brauchst du Gapless, ReplayGain, Equalizer, Crossfade, Sleep-Timer, Wiedergabegeschwindigkeit? Welche davon sind Pflicht?
16. Android Auto, Wear OS, Homescreen-Widget, Chromecast – irgendwas davon relevant?

### D. Favoriten, Likes, Playlists
17. Was ist für dich der Unterschied zwischen **Favorit** und **Like**? Zwei unabhängige Flags, oder eher Favorit + Sterne-Rating (1–5)?
18. Sollen Favorit/Rating optional auch **in den Tag** geschrieben werden (dateiportabel, z. B. für andere Player)?
19. Ist das optionale Schreiben einer eigenen ID in jede Datei (4.2, Stufe 4) akzeptabel, oder sollen Dateien nur bei expliziter Tag-Bearbeitung verändert werden?
20. Gibt es bestehende Musicolet-Daten (Playlists, Favoriten, Play-Counts), die migriert werden sollen? (Musicolet exportiert Backups / M3U.)
21. Playlist-Export als M3U8 für andere Player nötig?

### E. Tag-Editor & Dropbox-Sync
22. Wenn ein Song lokal **und** in Dropbox liegt: beim Tag-Edit beide Kopien aktualisieren (Empfehlung) – einverstanden?
23. Offline-Edit von Dropbox-Songs mit späterem Upload (Outbox) gewünscht oder reicht „nur online bearbeitbar"?
24. Werden Dateien parallel auch am PC (z. B. mp3tag) bearbeitet? → Konfliktwahrscheinlichkeit, Häufigkeit des Delta-Syncs.
25. Soll der Editor auch Dateien umbenennen/verschieben können (Pattern)?

### F. Lyrics & Cover
26. Hast du synchronisierte Lyrics (LRC) – eingebettet oder als `.lrc`-Datei – oder nur unsynchronisierte?
27. Cover nur eingebettet, oder auch `cover.jpg`/`folder.jpg` im Ordner?
28. ~~Online-Quellen ausgeschlossen?~~ → Nein, Cover- und Lyrics-Suche ist gewünscht (2.14). Reicht dir der Musicolet-Weg (Browser + Einfügen), oder soll die integrierte Suche (iTunes/Cover Art Archive, LRCLIB) schon in v1 dabei sein?

### G. Netzwerk & Cache
29. 2,5 GB Cache als Default ok? Streaming über Mobilfunk erlaubt? Wie viele Songs vorausladen?
30. Soll der Cache bevorzugt ganze Alben/Queues halten („Queue offline machen"-Button)?

### G2. Quellenmodus & Roaming (2.13)
36. Passen die Default-Werte der Netzwerk-Matrix (v. a. Mobil-Heimnetz: Streamen erlaubt, Roaming: alles aus)?
37. Nicht abspielbare Songs: ausgrauen (Default) oder ausblenden?
38. Läuft ein Dropbox-Song beim Wechsel ins Roaming: zu Ende spielen, soweit gepuffert, oder sofort stoppen bzw. überspringen?
39. Datenbudget gewünscht? Wenn ja: welche Grenzen (Heimnetz / Roaming, pro Tag oder pro Reise)?
40. Reicht der Schnellschalter in der App, oder auch eine Quick-Settings-Kachel?

### H. Projekt & Entwicklung
31. Welche IDE: Android Studio mit Claude (Plugin) oder Claude Code im Terminal? Soll ich das Projektgerüst hier im Repo anlegen?
32. Kotlin-Erfahrung / Compose-Erfahrung vorhanden? (Beeinflusst, wie viel Erklärung in den Code soll.)
33. Single-Modul zum Start oder gleich Multi-Modul?
34. App-Name „Dropcrate" final? Package-Name (z. B. `at.<name>.dropcrate`)?
35. UI-Stil: Die Screenshots legen nahe: **eng an Musicolet** (AMOLED-Schwarz, grüner Akzent, untere Icon-Tab-Leiste, kompakte Listen). Passt das, oder soll Material You (Farben aus dem Wallpaper/Cover) erlaubt sein?

### I. Nachfragen zu den Screenshots
41. Ordner `JJJJ_Titel`: Ist „chronologisch“ damit einfach die natürliche Sortierung nach Ordnername? Gilt das auch für die Alben eines Interpreten (dann nach Jahr-Tag)?
42. Queues: Was soll passieren, wenn 20 Queues voll sind – älteste ersetzen oder nachfragen? Wird die Queue immer automatisch nach Album/Ordner benannt?
43. Cover: Welche maximale Auflösung soll eingebettet werden (Default-Vorschlag 1000 px)? Soll zusätzlich eine `cover.jpg` im Ordner landen?
44. Synchronisierte Lyrics: im Tag (wie Musicolet) oder als `.lrc`-Datei – oder beides?
45. Genre als Sammlungs-Tag („Marvel Cinematic Universe“): Brauchst du dafür eine eigene Ansicht (z. B. „Sammlungen“), oder reicht der Genre-Tab?
46. Die Icons rechts im Now-Playing-Screen („1→“ und Shuffle): Welche Repeat- bzw. Wiedergabemodi nutzt du (aus, Queue wiederholen, Song wiederholen, nach Song stoppen, nach Queue stoppen)?

### J. Build, Varianten & Backup
47. Ist das Repo `dropcrate` privat? (Beeinflusst den APK-Download am Handy: Bei privaten Repos braucht man ein Login bzw. ein Token für Obtainium.)
48. Sollen Debug-Builds automatisch als Pre-Release bei jedem Push auf `main` erscheinen, oder reicht das Workflow-Artefakt?
49. Releases per Git-Tag (`v1.0.0`) auslösen – oder lieber manuell per Button („workflow_dispatch“)?
50. Hast du schon einen Signatur-Keystore, oder soll ich die Schritte zum Erzeugen und Hinterlegen als GitHub Secret beschreiben?
51. Import-Konflikt bei Playlists gleichen Namens: ersetzen, zusammenführen oder als Kopie „(2)“ anlegen?
52. Automatisches Backup: wie oft (täglich/wöchentlich), wohin (Dropbox, lokal, beides) und wie viele Versionen behalten?
