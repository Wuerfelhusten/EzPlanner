# Changelog

Every release needs a section `## <version>` here (the release workflow fails without one).
The section becomes the GitHub release text and is shown in the app after the update.

## 2.12.2

- Schulden zählen nicht mehr als „Gespart“: Zurückgezahltes und Verliehenes sowie Geliehenes und Zurückerhaltenes haben in Auswertung, Geldfluss und Aufträgen eigene Posten. Kontostand und „Übrig“ bleiben gleich, auch für ältere Buchungen gilt das sofort
- Buchen: „Schulden“ ist ein eigener Punkt hinter dem Plus und nicht mehr unter „Sparen“ versteckt. Im Verlauf gibt es einen passenden Filter
- Budget-Überzug: Lässt sich im Topf mit „Jetzt ausgleichen“ sofort begleichen, statt auf das Monatsende zu warten. Antippen des Eintrags macht es rückgängig
- Behoben: Die Auswertung hat einen Überzug aus Vormonaten nicht vom Budget abgezogen, die Übersicht schon. Beide zeigen ihn jetzt als Minus
- Schuldentöpfe: Im Verlauf ist eine Rückzahlung grün und neu Geliehenes rot, nicht mehr umgekehrt

## 2.12.1

- Geldfluss mit „Kategorien“: „Sparen & Töpfe“ wird jetzt auf die einzelnen Töpfe aufgeteilt
- Geldfluss: Beschriftungen überlappen nicht mehr. Bei vielen Einträgen wird das Diagramm höher, und Kategorien stehen neben dem Ausgabentyp, zu dem sie vor allem gehören
- Geldfluss: Investieren ohne Kategorie landet nicht mehr unter „Ohne Kategorie“

## 2.12.0

- Depot (BETA): Aktien, ETFs und Krypto mit Anzahl, Kaufpreis, Wert und Gewinn oder Verlust. Standardmäßig aus, einschalten unter Einstellungen → Depot. Das Depot zählt nicht zum Kontostand, Kursgewinne sind kein Einkommen
- Depot: Beim Buchen von „Investieren“ lässt sich eine Position auswählen, dann wächst sie mit. Verkäufe stehen in der Auswertung als „Aus Depot geholt“ und nicht als Einkommen
- Depot: Krypto-Kurse kommen automatisch von CoinGecko, Kurse für Aktien und ETFs mit eigenem kostenlosen Key von EODHD. Ohne Key trägst du sie von Hand ein. Abgefragt wird nur, wenn das Depot offen ist, und übertragen wird nur, um welche Position es geht, nie Anzahl oder Beträge

## 2.11.0

- Auswertung: „Aus Töpfen geholt“ hat eine eigene Zeile mit Plus. „Gespart“ zeigt, was in dem Monat investiert oder in Töpfe gelegt wurde, und wird durch eine Entnahme nicht mehr kleiner. An „Übrig“ ändert sich nichts
- Geldfluss, Ansicht „Jahr“: Zählt nur noch die Monate, in denen die App genutzt wurde, bis heute statt bis Dezember, und nennt den Zeitraum und den Durchschnitt pro Monat. Mit nur einem Monat entfällt die Ansicht
- Letzte Monate: Leere Monate vor der ersten Buchung werden nicht mehr angezeigt
- Von Topf zu Topf: Geld lässt sich direkt in einen anderen Spartopf umbuchen, beim Buchen unter „Sparen“ oder im Menü des Topfs. Das Konto, „Übrig“ und „Gespart“ bleiben dabei gleich
- Überziehen: Pro Spartopf und Konto einstellbar, auch beim Anlegen – erlauben, nachfragen oder nicht erlauben. Den Standard für neue legst du unter Einstellungen → Konten fest. Bestehende Töpfe und Konten bleiben auf „Erlauben“, Daueraufträge werden immer gebucht
- Einrichtung beim ersten Start: Kontostand und Währung, Gehalt, Monatsbudget und Überziehen in kurzen Schritten, dazu eine Seite, wie es weitergeht. Alles freiwillig und jederzeit überspringbar. Wer die App schon nutzt, sieht sie nicht
- Behoben: „Aus Übertrag vom Vormonat bezahlen“ konnte „Übrig in diesem Monat“ schönen, wenn vom Vormonat gar nicht so viel Geld da war. Jetzt zählt höchstens das, was wirklich da ist

## 2.10.0

- Buchen: Das Plus unten in der Mitte ersetzt den Reiter „Buchen“ und die Knöpfe über den Listen. Gedrückt halten erfasst direkt eine Ausgabe
- Buchungsformular: Der Betrag steht oben und ist sofort zum Tippen bereit, „Buchen“ bleibt immer sichtbar. Titel, Notiz und die Übertrag-Schalter sind unter „Mehr“
- Auswertung: Zuerst kommt das Ergebnis auf einen Blick, Einkommen, Ausgaben, Gespart und Kontostand klappen beim Antippen auf. Die Diagramme haben einen eigenen Reiter, „Geplante Daueraufträge einrechnen“ steht jetzt unten
- Verlauf: Suche über alle Monate nach Titel, Notiz, Kategorie, Topf oder Betrag
- Aufträge: Die Summen zeigen jetzt den gewählten Monat mit den echten Abbuchungen – eine jährliche Zahlung steht einmal in voller Höhe in ihrem Monat. Mit „Durchschnitt“ wird wie bisher alles auf den Monat umgerechnet; die App merkt sich die Auswahl
- Aufträge: Pro Gruppe gibt es nur noch eine Summe
- Töpfe: Einzahlen und Entnehmen stehen im Vordergrund, alles andere ist oben rechts im Menü. Beglichene Schulden sind in der Übersicht eingeklappt
- Geldfluss-Diagramm: Aus dem Übertrag bezahltes Geld hat eine eigene Quelle „Übertrag“ und geht nicht mehr vom Einkommen ab. „Übrig“ stimmt jetzt mit der Auswertung überein
- Nach einem Update zeigt die App, was neu ist und was jetzt woanders zu finden ist. Später erreichbar unter Einstellungen → App

## 2.9.1

- Geld für den nächsten Monat: Beim Entnehmen aus einem Topf gibt es den Schalter „Für Januar verwenden“ (der jeweils nächste Monat). Das Geld ist sofort auf dem Konto, zählt in der Auswertung aber erst dann
- Umgekehrt geht es bei Ausgaben, Investitionen und Einzahlungen in Töpfe: „Aus Übertrag vom Vormonat bezahlen“ verringert „Übrig in diesem Monat“ nicht
- Das Monatsbudget wird jetzt pro Monat gespeichert: Eine Änderung gilt ab dem gewählten Monat, frühere Monate behalten in der Auswertung und beim Budget-Überzug ihr Budget. Unter Einstellungen → Monatsbudget lässt sich der Monat wählen, auch um vergangene Monate einzeln zu korrigieren
- Auswertung, Karte „Kontostand“: „Übrig in diesem Monat“ steht für sich, „Übernommen vom Vormonat“ ist klar davon getrennt

## 2.8.0

- Auswertung: neue Karte „Kontostand“ – „Übernommen vom Vormonat“ plus das, was im Monat übrig bleibt, ergibt den Stand am Monatsende. So passt die Auswertung zum Kontostand in der Übersicht; manuelle Kontostand-Anpassungen und Kursdifferenzen stehen als eigene Zeile dabei

## 2.7.1

- Darstellung: Ausgewählte Knöpfe und Chips sind bei dunklen Hintergründen (vor allem Schwarz) jetzt deutlich in der Akzentfarbe zu erkennen statt fast schwarz

## 2.7.0

- Sprachen: Deutsch, Englisch und Französisch – standardmäßig wie das System, unter Einstellungen → Sprache & Region wählbar
- Mitgelieferte Namen (Ausgabentypen, Kategorien, Girokonto, Budget-Überzug …) wechseln mit der Sprache, solange sie nicht umbenannt wurden
- Datums- und Zahlenformat richten sich nach der Sprache und lassen sich einzeln einstellen
- Währungen: Jedes Konto hat eine feste Währung, auch Fremdwährungen. Budget, Töpfe, Auswertung und Gesamtstand laufen in der Hauptwährung; umgerechnet wird mit den täglichen Referenzkursen der Europäischen Zentralbank (jede Buchung zum Kurs ihres Tages)
- Umbuchungen zwischen Konten verschiedener Währungen: Gutschrift wird zum Tageskurs vorgeschlagen und kann angepasst werden
- Dauerauftrag bearbeiten ändert nur noch künftige Termine – bereits gebuchte Einträge bleiben unverändert. „Diese Buchung auch anpassen“ ist nicht mehr vorausgewählt, sondern muss bewusst eingeschaltet werden
- Neue Standard-Darstellung: hell oder dunkel wie das System, mit Material-You-Farben (eigene Einstellungen bleiben erhalten)

## 2.6.0

- Mehrere Konten: z. B. Girokonto, Tagesgeld und ein Urlaubskonto, mit Umbuchungen zwischen den Konten (auch als Dauerauftrag). Mit nur einem Konto bleibt alles wie gewohnt
- Überzogenes Monatsbudget wird automatisch als Schuldentopf „Budget-Überzug“ geführt und mit nicht genutztem Budget der Folgemonate ausgeglichen (abschaltbar)
- Spartöpfe zeigen „Ziel erreicht“ und bleiben stehen; optional werden sie bei erreichtem Ziel automatisch archiviert
- Archivieren eines Topfs fragt jetzt vorher nach
- Rückzahlungs-Daueraufträge enden automatisch, sobald die Schuld beglichen ist; bei „schuldet mir“ ist „Rückzahlung erhalten“ vorausgewählt
- Darstellung: Hell, Dunkel oder wie das System, Material You oder eigene Hintergrund-, Akzent- und Schriftfarben
- Übersicht anpassen: Bausteine ein- und ausblenden und verschieben, Reihenfolge von Konten, Töpfen, Ausgabentypen und Kategorien festlegen
- Einstellungen in übersichtliche Bereiche aufgeteilt

## 2.5.0

- „Investieren“ zählt jetzt als Sparen und nicht mehr als Ausgabe – in Auswertungen, Geldfluss, Aufträgen und Verlauf, auch für bereits erfasste Buchungen
- Einstellungen: Für jeden Ausgabentyp lässt sich festlegen, ob er zum Budget oder als Sparen zählt

## 2.4.1

- Geldfluss: Ein- und Auszahlungen desselben Topfs werden im gewählten Zeitraum verrechnet – Geld, das nur durch einen Topf läuft, zählt nicht mehr mehrfach
- Geldfluss: Der mittlere Balken heißt jetzt „Gesamt“, Beschriftungen am rechten Rand werden nicht mehr abgeschnitten

## 2.4.0

- Topf bearbeiten: Der aktuelle Stand lässt sich direkt ändern – nur der Topf wird angepasst, ohne Einzahlung, Entnahme, Einkommen oder Ausgabe

## 2.3.0

- Neuer Ausgabentyp „Investieren“ neben Sonderausgaben – Geld für ETF oder Aktien wird in Auswertung, Geldfluss und Aufträgen gesondert aufgelistet und zählt nicht zum Monatsbudget
- Aufträge: Ausgaben sind nach Ausgabentyp gegliedert (Fixkosten, Budget, Sonderausgaben, Investieren …), jeweils mit Summe pro Monat
- Aufträge: neuer Bereich „Geplante Einzelbuchungen“ – einmalige Buchungen mit Datum in der Zukunft (z. B. Sonderausgaben) anzeigen, antippen und bearbeiten, oder direkt neu planen

## 2.2.0

- Dauerauftrag bearbeiten: neue Option „Diese Buchung auch anpassen“ – korrigiert die letzte bereits gebuchte Buchung mit (z. B. falsch eingetragenes Gehalt); bei geändertem Datum wird sie zum neuen Termin neu gebucht
- Wird nur das Datum eines Dauerauftrags verschoben, wird derselbe Monat nicht mehr ein zweites Mal gebucht
- Daueraufträge direkt in Spartöpfe: Art „Sparen“ im Dauerauftrag, und im Topf gibt es „Dauerauftrag einrichten“ samt Liste der Daueraufträge dieses Topfs
- Ein neu angelegter Spartopf wird im Formular automatisch ausgewählt
- Behoben: Buchungen mit Datum in der Zukunft wurden sofort vom Kontostand abgezogen – sie zählen jetzt erst ab ihrem Datum und sind im Verlauf als „geplant“ markiert
- Übersicht zeigt zusätzlich den voraussichtlichen Kontostand am Monatsende (inkl. geplanter Buchungen und Daueraufträge)

## 2.1.0

- Neues Sankey-Diagramm „Geldfluss“ in den Auswertungen: Einkommen → Ausgabentypen, Sparen und Übrig, wahlweise für Monat oder Jahr und aufgeschlüsselt nach Kategorien; lässt sich als Bild teilen
- Sparen ist jetzt ein eigener Bereich: Geld in Spar- und Schuldentöpfe zählt nicht mehr als Ausgabe, Entnahmen nicht mehr als Einkommen
- Auswertungen rechnen geplante Daueraufträge mit ein (z. B. Gehalt am Monatsende) – abschaltbar
- Daueraufträge sind nach Einkommen, Ausgaben und Sparen gruppiert, darin nach Intervall (monatlich, vierteljährlich, halbjährlich, jährlich); sortierbar nach Betrag, Name oder Fälligkeit
- „Demnächst fällig“ aus der Übersicht entfernt
- Behoben: Tippen auf ein Datumsfeld öffnete keinen Kalender

## 2.0.0

Komplett neu entwickelte Version von EzPlanner.

- Ausgabentypen: Fixkosten, Budget und Sonderausgaben (z. B. Werkstatt, Urlaub) – nur „Budget“ wird vom Monatsbudget abgezogen; eigene Typen lassen sich anlegen
- Daueraufträge werden am Fälligkeitstag ab 0 Uhr gebucht, nicht mehr erst zur Uhrzeit, zu der sie angelegt wurden; verpasste Termine werden nachgebucht
- Beim Dauerauftrag ist „Ausgabe“ vorausgewählt
- Fälligkeit monatlich, vierteljährlich, halbjährlich oder jährlich, optional mit Enddatum, pausierbar
- Spartöpfe mit Sparziel und Schuldentöpfe pro Person („schuldet mir“ / „ich schulde“) mit Teilrückzahlungen und Verlauf
- Kategorien mit Diagrammen: Ausgaben nach Kategorie und Einnahmen/Ausgaben der letzten 6 Monate
- Buchungen im Verlauf bearbeiten oder per Wischen löschen (mit Rückgängig)
- Backup und Wiederherstellung als JSON-Datei, Export aller Buchungen als CSV
- Automatische Updates direkt in der App
