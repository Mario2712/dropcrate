# Signatur-Keystores erzeugen und in GitHub hinterlegen

Android installiert ein Update nur, wenn es mit **demselben Schlüssel** signiert ist wie die installierte App.
Deshalb brauchen wir zwei feste Schlüssel (Keystores), die GitHub Actions beim Bauen verwendet:

| Keystore | Zweck | Wie wertvoll? |
|---|---|---|
| `dropcrate-release.jks` | signiert die Release-App | **sehr** – geht er verloren, sind keine Updates mehr möglich (nur Deinstallieren → App-Daten weg) |
| `app/debug.keystore` | signiert die Debug-App | keiner – liegt bewusst **öffentlich im Repository**, damit Debug-Builds ohne Secrets updatefähig sind |

> Der Release-Keystore und sein Passwort kommen **niemals** ins Repository (es ist öffentlich). Sie liegen nur
> bei dir (Backup) und als verschlüsselte **GitHub Secrets**.
> Der Debug-Schlüssel ist dagegen absichtlich öffentlich: Er schützt nichts Wertvolles, sorgt aber dafür,
> dass sich jede neue Debug-APK über die vorhandene installieren lässt.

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

### Variante: nur mit dem Android-Smartphone (Termux)

Alles geht auch am Pixel, mit der Terminal-App **Termux**:

1. **Termux** aus **F-Droid** installieren (die Play-Store-Version ist veraltet), optional zusätzlich **Termux:API** (für die Zwischenablage).
2. In Termux:
   ```bash
   pkg update && pkg install openjdk-21 termux-api
   termux-setup-storage          # Zugriff auf "Downloads" erlauben
   cd ~/storage/downloads
   ```
3. Die Befehle aus Schritt 2 (Release-Keystore) unten genauso ausführen – `keytool` ist jetzt vorhanden.
4. Base64 erzeugen und direkt in die Zwischenablage kopieren:
   ```bash
   base64 -w0 dropcrate-release.jks | termux-clipboard-set
   ```
   (Ohne Termux:API: `base64 -w0 dropcrate-release.jks > dropcrate-release.b64` und die Datei mit einem Texteditor öffnen und alles kopieren.)
5. Die GitHub Secrets (Schritt 5) im **Browser** anlegen: github.com öffnen, im Browser-Menü **„Desktopwebsite“** aktivieren, dann Repository → Settings → Secrets and variables → Actions. (Die GitHub-App kann keine Secrets verwalten.)
6. Die `.jks`-Datei aus „Downloads“ sichern (Passwort-Manager-Anhang / USB-Stick, **nicht** öffentlich teilen) und danach `dropcrate-release.b64` sowie die Zwischenablage leeren.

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

## 3. Debug-Keystore

Nichts zu tun – `app/debug.keystore` liegt bereits im Repository (Passwort `android`, Alias `dropcrate-debug`).

## 4. Release-Keystore in Base64 umwandeln

GitHub Secrets können nur Text speichern, daher wandeln wir die Dateien in Base64-Text um.

**macOS / Linux:**

```bash
base64 -i dropcrate-release.jks -o dropcrate-release.b64   # macOS
base64 -w0 dropcrate-release.jks > dropcrate-release.b64   # Linux
```

**Windows PowerShell:**

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("dropcrate-release.jks")) | Set-Content -NoNewline dropcrate-release.b64
```


## 5. GitHub Secrets anlegen

Im Browser: Repository **mario2712/dropcrate** → **Settings** → **Secrets and variables** → **Actions** →
**New repository secret**. Für jede Zeile ein eigenes Secret anlegen:

| Name | Wert |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | gesamter Inhalt von `dropcrate-release.b64` |
| `RELEASE_KEYSTORE_PASSWORD` | dein Release-Passwort |
| `RELEASE_KEY_ALIAS` | `dropcrate` |
| `RELEASE_KEY_PASSWORD` | dein Release-Passwort (dasselbe) |

Tipp: Die `.b64`-Datei in einem Texteditor öffnen, alles markieren, kopieren, einfügen. Es ist eine
einzige sehr lange Zeile.

Die Dropbox-App-Keys (`DROPBOX_APP_KEY_RELEASE`, `DROPBOX_APP_KEY_DEBUG`) kommen erst in Phase M6 dazu.

## 6. Sichern und aufräumen

1. `dropcrate-release.jks` **an mindestens zwei Orten sichern** (z. B. Passwort-Manager als Dateianhang + USB-Stick).
   Nicht ungeschützt in die Dropbox legen.
2. Das Passwort steht im Passwort-Manager.
3. Die `.b64`-Dateien löschen – sie werden nicht mehr gebraucht.

## 7. Prüfen (optional)

```bash
keytool -list -v -keystore dropcrate-release.jks
```

zeigt Alias und SHA-256-Fingerabdruck. Nach dem ersten Release-Build kann man vergleichen, ob die APK
mit diesem Schlüssel signiert wurde.

---

Sobald die Secrets angelegt sind, gib mir kurz Bescheid. `release.yml` liest sie automatisch aus.
Für Debug-Builds (`ci.yml`) sind keine Secrets nötig.
