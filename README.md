# EzPlanner

Einfache Android-App für die eigene Finanzplanung – alles wird manuell gepflegt, keine Bankanbindung, alle Daten bleiben auf dem Gerät.

- Kontostand aus allen Buchungen (Gehalt rein, Fixkosten raus), jederzeit per „Kontostand setzen“ korrigierbar
- Monatsbudget mit Warnschwelle – belastet nur durch Ausgaben vom Typ „Budget“, nicht durch Fixkosten oder Sonderausgaben
- Daueraufträge: monatlich, vierteljährlich, halbjährlich, jährlich; gebucht am Fälligkeitstag ab 0 Uhr
- Spartöpfe (z. B. Notgroschen) und Schuldentöpfe pro Person
- Auswertungen pro Monat mit Diagrammen, Verlauf mit Bearbeiten/Löschen
- Backup (JSON) und CSV-Export
- Deutsch, Englisch, Französisch; Datums- und Zahlenformat einstellbar
- Konten in verschiedenen Währungen, umgerechnet mit den täglichen Referenzkursen der EZB
- Depot (BETA) für Aktien, ETFs und Krypto, Kurse von Hand, von CoinGecko oder mit eigenem Key von EODHD

**Download:** die aktuelle APK (`EzPlanner-<version>.apk`) liegt unter [Releases](https://github.com/Wuerfelhusten/EzPlanner/releases/latest). Einmal installiert, aktualisiert sich die App selbst.

## Build

Voraussetzungen: JDK 17+ und Android SDK.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/
./gradlew assembleRelease      # signiert mit keystore.properties, falls vorhanden
./gradlew testDebugUnitTest
```

`keystore.properties` (nicht in git): `storeFile`, `storePassword`, `keyAlias`, `keyPassword`.

## Release

1. Version in `gradle.properties` erhöhen (`ezplanner.versionName=MAJOR.MINOR.PATCH`).
2. Abschnitt `## <version>` in `CHANGELOG.md` ergänzen. Neue Funktionen, die man leicht übersieht, und alles, was umgezogen ist, zusätzlich in `ui/Highlights.kt` eintragen (mit Texten in allen Sprachen) – das zeigt die App nach dem Update zuerst.
3. Committen, Tag `v<version>` pushen – der Workflow `.github/workflows/release.yml` testet, baut die signierte APK, prüft Signatur, Version und Paketname und veröffentlicht das GitHub-Release.

## Übersetzungen (Weblate)

Alle Texte liegen in Standard-Android-Ressourcen, eine Datei pro Sprache:

- `app/src/main/res/values/strings.xml`: Englisch, Quellsprache und Rückfall
- `app/src/main/res/values-de/strings.xml`, `values-fr/strings.xml`, …: Übersetzungen

Weblate-Komponente anlegen mit:

| Einstellung | Wert |
|---|---|
| Dateiformat | Android String Resource |
| Dateimaske | `app/src/main/res/values-*/strings.xml` |
| Einsprachige Basisdatei | `app/src/main/res/values/strings.xml` |
| Vorlage für neue Übersetzungen | `app/src/main/res/values/strings.xml` |
| Quellsprache | Englisch |

Neue Sprache: Weblate legt `values-xx/strings.xml` an; zusätzlich den Sprachcode in
`AppLanguage.supported` (`ui/i18n/Localization.kt`) eintragen, damit sie in den Einstellungen
auswählbar ist. Die Sprachliste fürs System (`localeConfig`) erzeugt der Build automatisch.

Hinweise für Texte: Schlüssel nicht umbenennen, Platzhalter (`%s`, `%1$s`, `%d`) übernehmen,
`'` als `\'` schreiben. Mitgelieferte Namen (`builtin_*`) werden in allen Sprachen erkannt:
ein gespeicherter Name, der einer Übersetzung entspricht, wird in der aktuellen Sprache angezeigt.

Einmalig: Signing-Secrets mit `tools\release\set-github-secrets.ps1` setzen.
`tools\release\show-signing-key.ps1` zeigt die Signing-Daten zum Ablegen im Passwortmanager.
