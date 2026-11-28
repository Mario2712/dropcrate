# Signatur-Keystores erzeugen und in GitHub hinterlegen

Android installiert ein Update nur, wenn es mit **demselben Schlüssel** signiert ist wie die installierte App.
Deshalb brauchen wir zwei feste Schlüssel (Keystores), die GitHub Actions beim Bauen verwendet:

| Keystore | Zweck | Wie wertvoll? |
|---|---|---|
| `dropcrate-release.jks` | signiert die Release-App | **sehr** – geht er verloren, sind keine Updates mehr möglich (nur Deinstallieren → App-Daten weg) |
| `dropcrate-debug.jks` | signiert die Debug-App | gering – verhindert nur, dass jeder CI-Build einen neuen Zufallsschlüssel bekommt |

> Die Dateien und Passwörter kommen **niemals** ins Repository (es ist öffentlich). Sie liegen nur
> bei dir (Backup) und als verschlüsselte **GitHub Secrets**.

---

## 1. Voraussetzung: `keytool`

`keytool` ist Teil jedes Java-JDK.

- **Android Studio installiert?** Dann ist ein JDK dabei:
  - Windows: `C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe`
  - macOS: `/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool`
- **Sonst:** ein JDK installieren, z. B. „Eclipse Temurin 21“ von adoptium.net.

Prüfen im Terminal (Windows: PowerShell):

```bash
keytool -help
```

(Unter Windows ggf. den vollen Pfad von oben in Anführungszeichen statt `keytool` verwenden.)

---

## 2. Release-Keystore erzeugen

In einem Ordner **außerhalb** des Repos (z. B. `Dokumente/dropcrate-keys`) ausführen:

```bash
keytool -genkeypair -v \
  -keystore dropcrate-release.jks \
  -alias dropcrate \
  -keyalg RSA -keysize 4096 \
  -validity 10000
```

(Windows PowerShell: alles in eine Zeile schreiben und die `\` weglassen.)

- Du wirst nach einem **Passwort** gefragt → ein starkes Passwort wählen und **sofort im Passwort-Manager speichern**.
- Danach Fragen nach Name, Organisation, Ort … → beliebig ausfüllen (z. B. nur Name „Dropcrate“, Rest leer lassen). Diese Angaben sind in der APK sichtbar, also nichts Privates eintragen, wenn du das nicht möchtest.
- Am Ende mit `ja`/`yes` bestätigen.
- Wird nach einem separaten Schlüssel-Passwort gefragt: **dasselbe Passwort** verwenden (das moderne PKCS12-Format nutzt ohnehin nur eines).

## 3. Debug-Keystore erzeugen

Hier ist ein einfaches Passwort ok:

```bash
keytool -genkeypair -v \
  -keystore dropcrate-debug.jks \
  -alias dropcrate-debug \
  -keyalg RSA -keysize 2048 \
  -validity 10000 \
  -storepass android -keypass android \
  -dname "CN=Dropcrate Debug"
```

## 4. Keystores in Base64 umwandeln

GitHub Secrets können nur Text speichern, daher wandeln wir die Dateien in Base64-Text um.

**macOS / Linux:**

```bash
base64 -i dropcrate-release.jks -o dropcrate-release.b64   # macOS
base64 -w0 dropcrate-release.jks > dropcrate-release.b64   # Linux
```

**Windows PowerShell:**

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("dropcrate-release.jks")) | Set-Content -NoNewline dropcrate-release.b64
[Convert]::ToBase64String([IO.File]::ReadAllBytes("dropcrate-debug.jks"))   | Set-Content -NoNewline dropcrate-debug.b64
```

(Für den Debug-Keystore unter macOS/Linux entsprechend.)

## 5. GitHub Secrets anlegen

Im Browser: Repository **mario2712/dropcrate** → **Settings** → **Secrets and variables** → **Actions** →
**New repository secret**. Für jede Zeile ein eigenes Secret anlegen:

| Name | Wert |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | gesamter Inhalt von `dropcrate-release.b64` |
| `RELEASE_KEYSTORE_PASSWORD` | dein Release-Passwort |
| `RELEASE_KEY_ALIAS` | `dropcrate` |
| `RELEASE_KEY_PASSWORD` | dein Release-Passwort (dasselbe) |
| `DEBUG_KEYSTORE_BASE64` | gesamter Inhalt von `dropcrate-debug.b64` |
| `DEBUG_KEYSTORE_PASSWORD` | `android` |
| `DEBUG_KEY_ALIAS` | `dropcrate-debug` |

Tipp: Die `.b64`-Datei in einem Texteditor öffnen, alles markieren, kopieren, einfügen. Es ist eine
einzige sehr lange Zeile.

Die Dropbox-App-Keys (`DROPBOX_APP_KEY_RELEASE`, `DROPBOX_APP_KEY_DEBUG`) kommen erst in Phase M6 dazu.

## 6. Sichern und aufräumen

1. `dropcrate-release.jks` **an mindestens zwei Orten sichern** (z. B. Passwort-Manager als Dateianhang + USB-Stick).
   Nicht ungeschützt in die Dropbox legen.
2. Das Passwort steht im Passwort-Manager.
3. Die `.b64`-Dateien löschen – sie werden nicht mehr gebraucht.
4. Den Debug-Keystore kannst du ebenfalls aufheben, er ist aber verzichtbar (notfalls neu erzeugen → Debug-App einmal neu installieren).

## 7. Prüfen (optional)

```bash
keytool -list -v -keystore dropcrate-release.jks
```

zeigt Alias und SHA-256-Fingerabdruck. Nach dem ersten Release-Build kann man vergleichen, ob die APK
mit diesem Schlüssel signiert wurde.

---

Sobald die Secrets angelegt sind, gib mir kurz Bescheid. Die Workflows (`ci.yml`, `release.yml`) lesen sie
dann automatisch aus. Fehlen sie, baut `ci.yml` trotzdem, aber mit einem zufälligen Debug-Schlüssel.
