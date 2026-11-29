# Dropbox einrichten (App Console + GitHub Secrets)

Dropcrate braucht pro App-Variante eine **Registrierung in der Dropbox App Console**. Das ist kein zweites
Konto – beide Registrierungen gehören zu deinem normalen Dropbox-Konto. Sie liefern nur den **App Key**,
mit dem sich die App anmeldet (OAuth 2 mit PKCE, ein App-Secret wird nicht benötigt).

Alles geht auch am Handy im Browser (bei Bedarf im Browser-Menü „Desktopwebsite“ aktivieren).

## 1. Registrierung für die Debug-App

1. <https://www.dropbox.com/developers/apps> öffnen und mit deinem Dropbox-Konto anmelden.
2. **„Create app“** antippen.
3. **Choose an API:** „Scoped access“.
4. **Choose the type of access:** **„Full Dropbox“** (die Musik liegt unter `/Medien/…`, nicht in einem App-Ordner).
5. **Name your app:** z. B. `Crate Player Dev`. **Wichtig:** Dropbox lehnt Namen mit „drop“ ab (Branding-Richtlinien),
   daher nicht „Dropcrate“. Der Name muss weltweit eindeutig sein; ist er vergeben, etwas anhängen (z. B. `Crate Player Dev MS`).
   Er erscheint nur in der Konsole und einmalig im Login-Dialog – die App heißt weiterhin Dropcrate.
6. **„Create app“**.
7. Reiter **„Permissions“**: diese vier Häkchen setzen und unten **„Submit“** tippen:
   - `account_info.read`
   - `files.metadata.read`
   - `files.content.read`
   - `files.content.write` (wird erst für das Zurückschreiben bearbeiteter Tags in M7 benötigt)
8. Reiter **„Settings“**:
   - **App key** kopieren (kurze Zeichenfolge). Das **App secret wird nicht benötigt** – nicht kopieren, nirgends eintragen.
   - „Allow public clients (Implicit Grant & PKCE)“ muss auf **„Allow“** stehen (Standard).
   - Redirect URIs: nichts eintragen (die Android-App nutzt den Rücksprung `db-<App key>://` automatisch).
   - Status bleibt **„Development“** – für dich allein reicht das dauerhaft.

## 2. Registrierung für die Release-App

Dieselben Schritte noch einmal, Name z. B. `Crate Player` (bzw. mit Zusatz), ebenfalls „Full Dropbox“ und dieselben
vier Berechtigungen. App key kopieren.

> Warum zwei? Der Login springt über `db-<App key>://` in die App zurück. Hätten Debug- und Release-App denselben
> Key, landet der Login bei installierten beiden Apps in der falschen App bzw. Android fragt jedes Mal nach.

## 3. App Keys als GitHub Secrets hinterlegen

Repository → **Settings** → **Secrets and variables** → **Actions** → **New repository secret**:

| Name | Wert |
|---|---|
| `DROPBOX_APP_KEY_DEBUG` | App key der Debug-Registrierung (z. B. „Crate Player Dev“) |
| `DROPBOX_APP_KEY_RELEASE` | App key der Release-Registrierung (z. B. „Crate Player“) |

Danach muss die App neu gebaut werden (der Key wird beim Build eingebaut): entweder Claude Bescheid geben oder
unter **Actions → CI → „Run workflow“** einen neuen Build starten.

## 4. In der App verbinden

1. Neue Debug-APK installieren.
2. **Mehr → Dropbox → „Mit Dropbox verbinden“** → in der Dropbox-App bzw. im Browser anmelden und „Zulassen“.
3. Zurück in Dropcrate startet die erste Synchronisation von `/Medien/MusikDebug` automatisch
   (Fortschritt unter Mehr → Dropbox → Status).

**Hinweise**
- Werden später Berechtigungen in der App Console geändert, muss man sich in Dropcrate einmal trennen und neu verbinden.
- Der Zugang lässt sich jederzeit unter Mehr → Dropbox → „Trennen“ entfernen, zusätzlich auch unter
  dropbox.com → Einstellungen → Verbundene Apps.
- Dropcrate liest nur im eingestellten Musikordner und schreibt (ab M7) ausschließlich dort hinein.
