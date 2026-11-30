# Release-Ablauf

So werden neue Versionen von Dropcrate veröffentlicht (vereinbart mit dem Repository-Inhaber).

## Ablauf

1. **Claude** führt den Entwicklungsstand in `main` zusammen (CI muss grün sein, inkl. Release-Build mit R8).
2. **Claude** schreibt eine Kurzinfo „Neu in X.Y.Z“ (3–6 Punkte, aus Nutzersicht, auf Deutsch) und gibt dem Inhaber:
   - den vorausgefüllten Link
     `https://github.com/Mario2712/dropcrate/releases/new?tag=vX.Y.Z&target=main&title=Dropcrate+X.Y.Z`
   - die Schritte:
     1. Link öffnen (am Handy mit „Desktopwebsite“).
     2. Prüfen: Tag `vX.Y.Z` („Create new tag on publish“), Target `main`, Titel `Dropcrate X.Y.Z`.
     3. Optional die Kurzinfo als Beschreibung einfügen.
     4. **Publish release** (bei Release-Kandidaten wie `vX.Y.Z-rc.1` zusätzlich „Set as a pre-release“).
3. **Inhaber** veröffentlicht das Release. Dadurch entsteht der Tag und der Workflow `release.yml` startet.
4. **Claude** beobachtet den Lauf (Actions → „Release“), bis die signierte `dropcrate-X.Y.Z.apk` samt `.sha256`
   am Release hängt, und schickt dann den Download-Link
   `https://github.com/Mario2712/dropcrate/releases/download/vX.Y.Z/dropcrate-X.Y.Z.apk`.
5. Schlägt der Lauf fehl: Ursache beheben, in `main` übernehmen und den Workflow für den **bestehenden** Tag erneut
   starten (`release.yml` hat dafür einen manuellen Start mit Eingabe `tag`) – kein neues Release nötig.

## Hinweise

- Claude kann aus der Cloud-Sitzung keine Tags pushen (nur Branches); deshalb legt der Inhaber das Release an.
- Versionsnummern: Semantic Versioning (`MAJOR.MINOR.PATCH`); Fehlerbehebungen → PATCH, neue Funktionen → MINOR.
- `versionCode` ist die laufende Nummer des Release-Workflows, `versionName` kommt aus dem Tag.
- Secrets (Keystore, Dropbox-App-Key) liegen nur in GitHub; nie ins Repository.
