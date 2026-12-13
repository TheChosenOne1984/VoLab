# VoLab

Vokabeltrainer für Kinder und Jugendliche (Android, Smartphone und Tablet). Mehrere Lernende pro Gerät, Lernen mit
Karteikarten, Tippen, Auswahl und Sprechen, Vokabel-Import per Foto mit KI (optional, mit Schwärzen auf dem Gerät),
Export als ZIP/CSV. Datenschutz zuerst: kein Server, kein Tracking, alles bleibt lokal – außer ein Elternteil schaltet
den KI-Import bewusst ein.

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
./gradlew :app:assembleDebug          # Debug-APK
./gradlew :app:installDebug           # auf verbundenes Gerät/Emulator
./gradlew :app:assembleRelease        # Release mit R8 (unsigniert ohne keystore.properties)
./gradlew :app:bundleRelease          # App Bundle für Play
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
./gradlew :app:testDebugUnitTest      # Unit-Tests (JVM/Robolectric, kein Netz)
./gradlew :app:ktlintCheck            # Stil (ktlintFormat korrigiert automatisch)
./gradlew :app:lintDebug              # Android Lint (bricht bei Fehlern ab)
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest   # UI-Tests NUR auf dem Emulator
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

Das erzeugt `app/src/main/res/values/strings.xml` (Deutsch, Standard) und `values-en/strings.xml` und meldet fehlende
Übersetzungen oder abweichende Platzhalter. Die XML-Dateien nicht von Hand bearbeiten.

## Datenbank ändern

Room exportiert Schemas nach `app/schemas/`. Bei Änderungen `VoLabDatabase.VERSION` erhöhen, eine Migration in
`VoLabDatabase.MIGRATIONS` ergänzen und das neue Schema einchecken. `MigrationCoverageTest` (Unit) und
`MigrationTest` (instrumentiert) schlagen fehl, wenn eine Migration fehlt. Das Backup-Format hat eine eigene
`schemaVersion` mit Migrationen in `BackupMigrator`.

## Manuell testen

Was die automatischen Tests nicht abdecken:

1. **Erster Start:** Willkommen → PIN zweimal eingeben (rote Warnung lesen) → ggf. Fingerabdruck → erstes Kind.
2. **Vokabeln anlegen:** Kind → „Sprache hinzufügen“ → „Neue Lektion“ → Vokabeln eintippen („Speichern & weiter“).
3. **Lernen:** alle Antwortarten (inkl. Buchstabensalat) und die Spiele „Paare finden“ und „Blitzrunde“
   durchprobieren; danach Garten (Blumen-Symbol) und Sticker-Album (Pokal-Symbol) ansehen. Bei „Hören & sprechen“: richtig → weiter, falsch → Antwort wird
   vorgelesen, nichts sagen → Pause, App in den Hintergrund → Pause.
   Außerdem prüfen, ob auf dem Gerät erkannt wird. Ohne
   Offline-Erkennung muss ein Hinweis kommen, Online-Erkennung erst nach Erlaubnis im Elternbereich.
4. **KI-Import** (eigener Schlüssel von OpenRouter/EUrouter oder eine KI-App wie ChatGPT mit Abo):
   - Elternbereich → KI-Import → Hinweise lesen („Mehr“) → erlauben → Dienst wählen → Schlüssel für diesen Dienst
     eintragen → „Verbindung testen“. Zweiten Dienst wählen, Schlüssel eintragen, hin- und herwechseln.
   - „Eigene KI-App (Abo)“: Import → Vorschau → „Weiter zur KI-App“ → PIN → App wählen → in der App abschicken →
     Antwort kopieren → in VoLab einfügen. Prüfen, ob die App Foto und Anweisung übernimmt.
   - Elternbereich → Lernende → Kind → Import erlauben.
   - Kind → Sprache → Importieren → Kamera: Zuschneiden ist Pflicht, Vorschau zeigt Schwärzung, eigenes Schwärzen
     mit „Selbst schwärzen“ (Rechteck ziehen, Zeile antippen, mit zwei Fingern zoomen), erst dann „Senden“. Testfoto mit Name/Telefonnummer/Gesicht verwenden.
   - Beide Modi testen („Nur Text“ und „Geschwärztes Foto“). Ohne Netz: verständliche Fehlermeldung.
5. **Export/Import:** Elternbereich → Daten → Export als ZIP, dann Import mit „Zusammenführen“ und „Ersetzen“.
   CSV-Datei in einer Tabellenkalkulation öffnen (Umlaute korrekt?).
6. **PIN vergessen:** PIN-Abfrage → „PIN vergessen?“ → zweimal bestätigen → alles ist gelöscht.
7. **Tablet:** Sprache öffnen → Lektionsliste links, Vokabeln rechts.
8. **Barrierefreiheit:** Schriftgröße auf Maximum, TalkBack einschalten, App einmal durchgehen.

## Projektstruktur

```
app/src/main/java/de/volab/app/
  data/       Room (db), DataStore (settings), Verschlüsselung (secure), Repositories (repo)
  domain/     SM-2 (srs), Antwortprüfung (match), Sitzungsplanung (learn), KI-Client (ai), CSV, Backup
  privacy/    PII-Erkennung, Schwärzen mit ML Kit, Bildwerkzeuge
  speech/ tts/  Spracheingabe und Vorlesen
  ui/         Compose-Bildschirme (home, library, learn, importflow, parent, onboarding, common, nav)
  di/         Hilt-Module
tools/        Strings-Generator
docs/         Entscheidungen, Datenschutz, Play-Notizen
```
