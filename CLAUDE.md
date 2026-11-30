# Hinweise für Claude

- Kommunikation mit dem Inhaber auf **Deutsch**.
- Spezifikation: [docs/SPEC.md](docs/SPEC.md), Ideen für später: [docs/IDEAS.md](docs/IDEAS.md).
- Builds laufen nur über GitHub Actions (`ci.yml`); der Inhaber testet die Debug-APK (Artefakt) am Handy.
- **Releases** immer nach [docs/RELEASE.md](docs/RELEASE.md): Claude führt in `main` zusammen, gibt den vorausgefüllten
  Release-Link samt Schritten und eine Kurzinfo „Neu in X.Y.Z“, der Inhaber veröffentlicht, Claude meldet danach den
  Download-Link der signierten APK.
- Datenbank-Änderungen immer mit Migration und Migrations-Test; Nutzerdaten (Favoriten, Playlists, Zähler) dürfen nie verloren gehen.
- Die App löscht nie Songs vollständig (LIB-13); geschrieben wird in der Dropbox nur unterhalb des Musikordners (DBX-09).
