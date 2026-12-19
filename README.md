# VoLab

Vokabeltrainer für Kinder und Jugendliche (Android, Smartphone und Tablet). Mehrere Lernende pro Gerät, Lernen mit
Karteikarten, Tippen, Auswahl und Sprechen, Vokabel-Import per Foto mit KI (optional, mit Schwärzen auf dem Gerät),
Export als ZIP/CSV. Datenschutz zuerst: kein Server, kein Tracking, alles bleibt lokal – außer jemand schaltet die
Online-KI in den Einstellungen bewusst ein. Die Einstellungen sind ab Werk offen; eine PIN ist freiwillig.

Neu (Addendum 02): **Duell zu zweit** im selben WLAN oder Hotspot – sechs Spielarten, ohne Server, ohne Konto,
nichts geht ins Internet.

Neu: **Vokabeln teilen** – per QR-Code (ganz ohne Netz) oder im WLAN von einem Gerät an viele (z. B. Lehrkraft an
die Klasse). Nur Wörter und Listennamen, kein Lernstand.

Zwei Varianten (Build-Flavors):

- **full**: mit Online-KI (OpenRouter, EUrouter, …) und der Berechtigung `INTERNET`.
- **offline**: ohne Online-KI-Code und ohne HTTP-Bibliothek. Eigene App-ID `de.volab.app.offline`, lässt sich neben
  `full` installieren. Für das Duell hat sie `INTERNET` (nur für Verbindungen im lokalen Netz, im Code erzwungen).
  Ganz ohne Netz: `./gradlew :app:assembleOfflineRelease -Pvolab.offlineDuel=false` (ohne Duell, ohne `INTERNET`,
  nachprüfbar mit `aapt2 dump permissions`, z. B. für F-Droid).

- Entscheidungen und Begründungen: [docs/DECISIONS.md](docs/DECISIONS.md) (oben: offene Punkte)
- Datenschutz in einfachen Worten: [docs/PRIVACY.md](docs/PRIVACY.md)
- Play-Console-Notizen: [docs/PLAY_DATA_SAFETY.md](docs/PLAY_DATA_SAFETY.md)

## Voraussetzungen

- JDK 21 (`java -version`)
- Android SDK mit Platform **android-37.2** und Build-Tools **37.0.0**
  (`sdkmanager "platforms;android-37.2" "build-tools;37.0.0"`)
- `local.properties` mit `sdk.dir=/pfad/zum/Android/Sdk` (Android Studio legt sie an)

## Bauen

```bash
./gradlew :app:assembleFullDebug      # Debug-APK (app/build/outputs/apk/full/debug/app-full-debug.apk)
./gradlew :app:assembleOfflineDebug   # Debug-APK ohne Internet
./gradlew :app:installFullDebug       # auf verbundenes Gerät/Emulator
./gradlew :app:assembleFullRelease    # Release mit R8 (unsigniert ohne keystore.properties)
./gradlew :app:bundleFullRelease      # App Bundle für Play
```

Release signieren: `keystore.properties` im Projektwurzelverzeichnis anlegen (ist in `.gitignore`):

```properties
storeFile=/pfad/zu/upload.jks
storePassword=…
keyAlias=upload
keyPassword=…
```

## Prüfen

```bash
./gradlew :app:testFullDebugUnitTest :app:testOfflineDebugUnitTest   # Unit-Tests (JVM/Robolectric, kein Netz)
./gradlew :app:ktlintCheck            # Stil (ktlintFormat korrigiert automatisch)
./gradlew :app:lintFullDebug :app:lintOfflineDebug   # Android Lint (bricht bei Fehlern ab)
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedFullDebugAndroidTest   # UI-Tests NUR auf dem Emulator
```

**Achtung:** Die UI-Tests löschen zu Beginn alle App-Daten. Ist dein Handy angeschlossen, laufen sie ohne
`ANDROID_SERIAL` auch dort – dann sind Vokabeln und API-Schlüssel weg.

Emulator ohne Fenster starten (z. B. für die UI-Tests):

```bash
emulator -avd phone -no-window -no-audio -no-boot-anim &
adb wait-for-device
```

## Texte ändern

Alle UI-Texte stehen in `tools/strings_src.py` (Deutsch + Englisch nebeneinander). Danach:

```bash
python3 tools/gen_strings.py
```

Das erzeugt `app/src/main/res/values/strings.xml` (Englisch, für alle Gerätesprachen außer Deutsch) und
`values-de/strings.xml` (Deutsch) und meldet fehlende
Übersetzungen oder abweichende Platzhalter. Die XML-Dateien nicht von Hand bearbeiten.

## Datenbank ändern

Room exportiert Schemas nach `app/schemas/`. Bei Änderungen `VoLabDatabase.VERSION` erhöhen, eine Migration in
`VoLabDatabase.MIGRATIONS` ergänzen und das neue Schema einchecken. `MigrationCoverageTest` (Unit) und
`MigrationTest` (instrumentiert) schlagen fehl, wenn eine Migration fehlt. Das Backup-Format hat eine eigene
`schemaVersion` mit Migrationen in `BackupMigrator`.

## Manuell testen

Was die automatischen Tests nicht abdecken:

1. **Erster Start:** Willkommen → erste lernende Person → PIN-Hinweis („Los geht's“ oder „PIN festlegen“). Ohne PIN
   öffnen sich die Einstellungen direkt; PIN später unter Einstellungen → PIN & Sperre festlegen und wieder entfernen.
2. **Vokabeln anlegen:** Kind → „Sprache hinzufügen“ → „Neue Lektion“ → Vokabeln eintippen („Speichern & weiter“).
3. **Lernen:** alle Antwortarten (inkl. Buchstabensalat) und die Spiele „Paare finden“ und „Blitzrunde“
   durchprobieren; danach Garten (Blumen-Symbol) und Sticker-Album (Pokal-Symbol) ansehen. Bei „Hören & sprechen“: richtig → weiter, falsch → Antwort wird
   vorgelesen, nichts sagen → Pause, App in den Hintergrund → Pause.
   Außerdem prüfen, ob auf dem Gerät erkannt wird. Ohne
   Offline-Erkennung muss ein Hinweis kommen, Online-Erkennung erst nach Erlaubnis im Einstellungen.
4. **Foto-Import offline (Standard):** Kind → Sprache → Importieren → Foto einer echten Vokabelseite (zwei oder drei
   Spalten, mit Lautschrift, Überschrift und Seitenzahl). Prüfen: Spalten richtig zugeordnet (sonst „Spalten“
   antippen), Lautschrift und Seitenzahl weg, mehrzeilige Einträge zusammengefasst, unsichere Zeilen gelb markiert.
   Im Flugmodus muss das genauso gehen.
   **Mit Gemini Nano (z. B. Pixel 10):** Einstellungen → KI-Import → „KI auf dem Gerät“: Status „Bereit“ (sonst
   „KI herunterladen“). Dann Foto-Import: kurz „Die KI auf dem Gerät liest …“, im Prüfen-Schritt „Erkannt auf dem
   Gerät mit KI (offline)“. Mit „Überspringen“ und mit ausgeschaltetem Schalter vergleichen.
5. **KI-Import** (eigener Schlüssel von OpenRouter/EUrouter oder eine KI-App wie ChatGPT mit Abo):
   - Einstellungen → KI-Import → Hinweise lesen („Mehr“) → erlauben → Dienst wählen → Schlüssel für diesen Dienst
     eintragen → „Verbindung testen“. Zweiten Dienst wählen, Schlüssel eintragen, hin- und herwechseln.
   - „Eigene KI-App (Abo)“: Import → Vorschau → „Weiter zur KI-App“ → (PIN, falls gesetzt) → App wählen → in der App abschicken →
     Antwort kopieren → in VoLab einfügen. Prüfen, ob die App Foto und Anweisung übernimmt.
   - Einstellungen → Lernende → „Online-KI erlaubt“ einschalten (ab Werk aus; „Import anzeigen“ ist ab Werk an).
   - Kind → Sprache → Importieren → „Online-KI (genauer)“ wählen (wird pro Person gemerkt) → Kamera: Zuschneiden ist Pflicht, Vorschau zeigt Schwärzung, eigenes Schwärzen
     mit „Selbst schwärzen“ (Rechteck ziehen, Zeile antippen, mit zwei Fingern zoomen), erst dann „Senden“. Testfoto mit Name/Telefonnummer/Gesicht verwenden.
   - Beide Modi testen („Nur Text“ und „Geschwärztes Foto“). Ohne Netz: verständliche Fehlermeldung.
6. **Export/Import:** Einstellungen → Daten → Export als ZIP, dann Import mit „Zusammenführen“ und „Ersetzen“.
   CSV-Datei in einer Tabellenkalkulation öffnen (Umlaute korrekt?).
7. **PIN vergessen:** PIN-Abfrage → „PIN vergessen?“ → zweimal bestätigen → alles ist gelöscht.
8. **Tablet:** Sprache öffnen → Lektionsliste links, Vokabeln rechts.
9. **Barrierefreiheit:** Schriftgröße auf Maximum, TalkBack einschalten, App einmal durchgehen.
10. **Duell mit zwei Geräten** (z. B. Handy + Tablet, beide im selben WLAN):
    - Gerät A: Kind → Controller-Symbol → „Spiel erstellen“ → (Android 17: Erlaubnis „Geräte im lokalen Netzwerk“)
      → Wörter, Spielart, Einstellungen → „Spiel starten“.
    - Gerät B: Kind → Controller-Symbol → „Spiel beitreten“ → Gerät A antippen. Auf A erscheint „… möchte
      mitspielen“ → „Annehmen“. Countdown muss auf beiden gleichzeitig laufen.
    - Alle sechs Spielarten einmal spielen, einmal mit Ausgleich (z. B. „Mehr Zeit“ für den Gast).
    - WLAN auf B kurz aus- und wieder einschalten: „Verbindung unterbrochen“, Spiel pausiert, nach dem Wiederverbinden
      geht es weiter. Länger als 30 s weg: Spiel endet mit Hinweis.
    - Ergebnis: Revanche (A), „Neues Spiel“ (A), „Vokabeln speichern“ (B, Wörter landen ohne Doppelte in einer Liste).
    - Erlaubnis ablehnen: verständlicher Hinweis mit „Einstellungen öffnen“.
    - **Schul-WLAN / Client-Isolation:** Findet B nichts, kommt nach 10 s der Hotspot-Hinweis. Test: A macht den
      mobilen Hotspot an, B verbindet sich damit – das Duell muss dann gehen (ohne Datenvolumen).
11. **Vokabeln teilen** (zwei Geräte):
    - QR: A → Sprache → Teilen-Symbol → Listen wählen → „QR-Code zeigen“. B → Kind → Empfangen-Symbol (Pfeil nach
      unten) → „QR-Code scannen“ → Kamera auf A halten. Mit vielen Wörtern (mehrere Codes) wiederholen; die Codes
      wechseln alle 2 s, B zeigt „x von n Codes gelesen“. Danach Vorschau → „Vokabeln speichern“ → Wörter prüfen.
    - Umgekehrte Sprache: B hat „Englisch → Deutsch“, A sendet „Deutsch → Englisch“: Wörter müssen richtig herum
      ankommen.
    - WLAN: A → „An Geräte im WLAN senden“. B (und am besten C) → „Im WLAN suchen“ → A antippen. A sieht beide als
      „wartet“ → „An alle senden“ → B speichert, C verwirft → A zeigt „gespeichert“ / „nicht gespeichert“.
    - Als Bild: A → „Als Bild teilen“ → per E-Mail **und** per Messenger (z. B. Signal/WhatsApp) an B schicken. B
      speichert die Bilder → „Aus Bildern lesen“ → alle auswählen → Vorschau. Nur einen Teil auswählen: Anzeige
      „x von n“, Rest nachwählen oder scannen. Messenger verkleinern Bilder – prüfen, dass sie trotzdem lesbar sind.
    - Kind ohne „Import anzeigen“: Empfangen-Symbol fehlt.
12. **KI-Vorschläge:** Sprache → Import → „Online“ → „KI-Vorschläge (Thema, Klasse)“ → Klasse 6, 30 Wörter,
    Thema „Schule“ → Hinweis zeigt genau die vier Angaben → „Vorschläge holen“ → Prüfen → Speichern (neue Liste
    „Schule“). Dann: Thema „Zoo Tiere“ (abgelehnt: ein Wort), ein unpassendes Thema (keine Wörter, Hinweis), 100 Wörter
    (dauert länger). Auf dem Pixel zusätzlich „Offline“ (KI auf dem Gerät): Fortschritt „x von n Wörtern“.
13. **KI-Schlüssel per QR-Code:** Handy → Einstellungen → KI → „Schlüssel als QR-Code zeigen“ → Schlüssel einfügen →
    QR-Code. Bildschirmfoto versuchen (muss gesperrt sein). Tablet → Einstellungen → KI → „Schlüssel per QR-Code
    holen“ → scannen → Anfang/Ende stimmen → speichern → „Verbindung testen“. Außerdem: Code läuft nach 60 s ab;
    App in den Hintergrund → Code weg; Vokabel-Code scannen → „Das ist kein Schlüssel-Code“.
14. **Sprache der App:** Einstellungen → „Sprache der App“ → English → alles englisch; App schließen und neu öffnen
    → bleibt englisch. Zurück auf „Wie am Gerät“. Auf dem Tablet (vor Android 13 speichert AppCompat die Wahl)
    dasselbe, inkl. Neustart des Tablets. Auf dem Pixel zusätzlich: Android-Einstellungen → Apps → VoLab → Sprache
    zeigt dieselbe Wahl.
15. **Synchronisation** (braucht einen echten WebDAV-Zugang, am besten Nextcloud mit App-Passwort; IServ wenn
    vorhanden): Handy → Einstellungen → Lernende → bei einer Person „Einrichten“ → „Neu einrichten“ → Adresse
    (Nextcloud: `https://…/remote.php/dav/files/NAME/`, IServ: `https://webdav.SCHULE.de/Home/`), Benutzer,
    App-Passwort → Wiederherstellungscode erscheint
    (Bildschirmfoto muss gesperrt sein). Im Speicher liegt jetzt ein Ordner `VoLab-…` mit einer `.vls`-Datei (nicht
    lesbar). Tablet → Lernende → „Lernende von anderem Gerät holen“ → „Mit QR-Code verbinden“ → Handy: „Gerät
    verbinden (QR-Code)“ → scannen → „Verbinden“ → Person mit allen Wörtern da. Dann: auf dem Tablet ein Wort
    ändern und eine Runde lernen, auf dem Handy die Person öffnen → Änderung und Lernstand sind da. Auf beiden Geräten
    gleichzeitig dasselbe Wort ändern (Handy: Übersetzung, Tablet: Notiz) → beide Änderungen bleiben. Flugmodus →
    „Jetzt abgleichen“ → verständliche Meldung. Falsches Passwort → „Benutzername oder Passwort stimmt nicht“.
    „Synchronisation beenden“ auf dem Tablet → Daten bleiben, Datei des Tablets ist vom Speicher weg.
    Sicherung: Handy → Daten → exportieren → „Alle Daten löschen“ → Sicherung einlesen → bei der Person steht
    „Synchronisation: neu verbinden“ → „Synchronisation wiederherstellen“ → Adresse und Benutzer stehen schon da →
    Passwort und Wiederherstellungscode eingeben → verbunden, keine doppelten Wörter.
    Falsche Adressen: `https://SCHULE.de/iserv/` → „kein WebDAV-Ordner“; `https://webdav.SCHULE.de/` → Vorschläge
    „Home“/„Groups“ → antippen → „Verbinden“ klappt. Bei IServ: `https://SCHULE.de/iserv/` eingeben → VoLab schlägt
    „webdav.SCHULE.de verwenden“ vor → antippen → „Verbinden“ → Vorschläge „Home“/„Groups“ → „Home“ → „Verbinden“.

## Projektstruktur

```
app/src/main/java/de/volab/app/
  data/       Room (db), DataStore (settings), Verschlüsselung (secure), Repositories (repo)
  domain/     SM-2 (srs), Antwortprüfung (match), Sitzungsplanung (learn), Offline-Spaltenerkennung (offline),
              KI-Client (ai), CSV, Backup, Synchronisation (sync)
  ocr/        ML-Kit-Texterkennung und Spracherkennung (Adapter)
  privacy/    PII-Erkennung, Schwärzen mit ML Kit, Bildwerkzeuge
  speech/ tts/  Spracheingabe und Vorlesen
  ui/         Compose-Bildschirme (home, library, learn, importflow, parent, onboarding, common, nav)
  di/         Hilt-Module
tools/        Strings-Generator, OCR-Testdaten (ocr_fixtures.py)
docs/         Entscheidungen, Datenschutz, Play-Notizen
```

## Lizenz

VoLab ist freie Software unter der [GNU General Public License v3.0 oder später](LICENSE). Weil VoLab Google ML Kit
nutzt (nicht frei), gibt es dafür eine Zusatzerlaubnis nach Abschnitt 7 der GPL: siehe [NOTICE.md](NOTICE.md).
