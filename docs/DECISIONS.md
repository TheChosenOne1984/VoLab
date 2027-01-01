# Entscheidungen

Dieses Dokument hält fest, welche Entscheidungen beim Bau von VoLab getroffen wurden und warum. Grundlage sind
`AGENT_INSTRUCTIONS.md` und Kais Vorgaben aus der Abstimmung (lokal vor Cloud, Cloud-Nutzung kurz und verständlich
erklären, „Mehr“ für Details, PIN-Reset löscht alles, gepflegte Bibliotheken statt Eigenbau-Krypto).

Jeder Eintrag: **Entscheidung** – Begründung – ggf. verworfene Alternative.

---

## Offene Punkte zur Prüfung durch Kai

Diese Punkte weichen von der Vorgabe ab oder brauchen eine Produktentscheidung:

1. **Zusätzliche Berechtigungen im fertigen Manifest.** Erlaubt sind nur `CAMERA`, `INTERNET`, `RECORD_AUDIO`.
   Bibliotheken fügen hinzu:
   - `USE_BIOMETRIC`, `USE_FINGERPRINT` (androidx.biometric). Nötig für die gewünschte Biometrie-Entsperrung;
     `USE_FINGERPRINT` deckt Android 8.x ab. Beides sind normale Berechtigungen ohne Rückfrage an den Nutzer.
   - `ACCESS_NETWORK_STATE` (ML Kit Telemetrie-Transport, außerdem CameraX → media3). **Bewusst behalten:** ML Kit
     plant seine Uploads mit einer Netzwerkbedingung im JobScheduler; ab Android 14 wirft das ohne diese Berechtigung
     eine `SecurityException`. Entfernen würde Abstürze riskieren. Normale Berechtigung, kein Zugriff auf persönliche
     Daten.
   - `de.volab.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (androidx.core). App-interne Signatur-Berechtigung,
     technisch unvermeidbar.
   - ~~`com.google.android.apps.aicore.service.BIND_SERVICE` (ML Kit GenAI, M4b)~~: mit der KI auf dem Gerät
     entfernt (siehe „Gemini Nano ausgebaut“).
   - `AD_ID` wird von Play-Services-Bibliotheken eingeschleust und per `tools:node="remove"` **entfernt**.
2. **ML Kit Telemetrie – jetzt abgeschaltet (Addendum 01, Kai: „Abschalten versuchen“).** ML Kit schickt seine
   Nutzungsstatistiken über Googles `datatransport`; der einzige Upload-Weg ist das Backend „CCT“. Das Manifest
   entfernt dessen Registrierung (`tools:node="remove"` am Meta-Eintrag von `TransportBackendDiscovery`), Dienst und
   Scheduler bleiben, damit nichts abstürzt. Geprüft auf dem Emulator: Texterkennung läuft, Logcat meldet
   „Transport backend 'cct' is not registered“, es wird kein Upload-Job geplant. `MlKitTelemetryTest` prüft das
   zusammengeführte Manifest. Risiko: Eine künftige ML-Kit-Version könnte einen anderen Weg nutzen – der Test fällt
   dann nicht zwingend auf; bei ML-Kit-Updates Logcat kurz prüfen. `ACCESS_NETWORK_STATE` bleibt (CameraX/media3,
   harmlos).
6. ~~**Familien-Richtlinie und offene Einstellungen.**~~ Erledigt: Vor allem, was aus der App führt, kommt jetzt die
   Eltern-Hürde (siehe „Datenschutz & Sicherheit“ → Eltern-Hürde).
3. ~~**applicationId `de.volab.app`** ist ein Platzhalter.~~ Erledigt: Kai hat `de.volab.app` in der Play Console
   angelegt; die ID bleibt damit dauerhaft.
4. **Standardmodell `openai/gpt-5-mini`** (OpenRouter) – günstig, kann Bilder und strukturierte Ausgabe. Modelle
   kommen und gehen; der Verbindungstest prüft, ob das Modell existiert. Bei Bedarf anderes Standardmodell wählen.
5. **APK-Größe.** Die gebündelten ML-Kit-Modelle (Text + Gesichter, alle CPU-Architekturen) machen das Universal-APK
   ~84 MB groß. Als App Bundle (AAB) liefert Play pro Gerät nur eine Architektur aus (~25 MB). Alternative wären die
   unbundled Varianten über Google Play Services – dann lädt das Gerät die Modelle nach, was der Vorgabe „lokal,
   ohne Nachladen“ widerspricht. Daher: gebündelt.

7. **`INTERNET` auch im `offline`-Flavor (Addendum 02).** Das Duell braucht Sockets, also `INTERNET`. Addendum 02
   verlangt das ausdrücklich; der Duell-Code spricht nur mit lokalen Adressen (`LocalAddressPolicy`, getestet). Wer
   eine Variante ganz ohne Netz braucht: `./gradlew assembleOfflineRelease -Pvolab.offlineDuel=false`
   – dann fehlen `INTERNET` und `ACCESS_LOCAL_NETWORK`, das Duell ist ausgeblendet. CI baut und prüft genau diese
   Variante mit aapt2.
8. **Neue Berechtigung `ACCESS_LOCAL_NETWORK` (Android 17).** Laufzeit-Berechtigung (Gruppe „Geräte in der Nähe“),
   ab targetSdk 37 Pflicht für TCP/UDP/NSD im lokalen Netz. Wird erst beim Tippen auf „Spiel erstellen“/„Spiel
   beitreten“ angefragt, mit kurzem Hinweis vorher. Eine Play-Richtlinie speziell zu dieser Berechtigung habe ich
   **nicht** gelesen – vor dem Release prüfen. Auf dem Pixel (Android 17) einmal echt testen: Ablehnen →
   verständlicher Hinweis mit „Einstellungen öffnen“.
9. **Familien-Richtlinie: Spieler interagieren miteinander.** Nur Gerätename und Bild-Nummer, kein Freitext, kein
   Chat; der Host muss jeden Mitspieler bestätigen. Der Gerätename kann trotzdem einen echten Namen enthalten
   („Pixel von Ella“) – die Lobby zeigt deshalb vorher, unter welchem Namen man zu sehen ist. In der Play-Console die
   Fragen zu „Nutzer können interagieren“ entsprechend beantworten.
10. **Zwei-Geräte-Test (Handy + Tablet) steht aus.** Automatisch getestet ist alles über Loopback; NSD im echten WLAN,
    Hotspot und Client-Isolation lassen sich nur von Hand prüfen (Ablauf in DEVELOPMENT.md).
11. **QR-Codes mit echter Kamera und über Messenger testen.** Erzeugen und Lesen der Codes ist automatisch geprüft (ZXing liest die
    gerenderten Codes im Unit-Test zurück), die Kamera nicht. Bitte einmal Handy → Tablet und Tablet → Handy
    probieren, auch mit vielen Wörtern (mehrere Codes). Liest das Tablet die dichten Codes schlecht, mache ich die
    Codes kleiner (weniger Zeichen pro Code, dafür mehr Codes) – eine Zahl in `QrTransfer.CHUNK`.
12. **KI-Schlüssel per QR-Code: bewusste Ausnahme von „der Schlüssel wird nie exportiert“** (von Kai freigegeben,
    Dez. 2026). Der *gespeicherte* Schlüssel verlässt das Gerät weiterhin nie: Die Weitergabe-Seite liest ihn nicht,
    sie zeigt nur einen Schlüssel, den die Eltern dort gerade einfügen. Details im Abschnitt „KI-Schlüssel per
    QR-Code“. Bitte einmal echt testen (Handy zeigt, Tablet scannt).
13. **Synchronisation mit echtem WebDAV testen.** Automatisch getestet ist alles gegen einen WebDAV-Server im
    Speicher (Engine mit drei simulierten Geräten) und den HTTP-Teil gegen einen lokalen Testserver. Mit Nextcloud und
    IServ habe ich nicht getestet (kein Zugang). Bei IServ ist offen, welche Adresse genau stimmt (vermutlich
    `https://SCHULE/webdav/Files/`) und ob Zwei-Faktor-Anmeldung WebDAV sperrt. Ablauf in DEVELOPMENT.md (Test 15).
14. **IServ-Passwort auf Kinder-Geräten.** IServ kennt nach meiner Recherche keine App-Passwörter. Wer IServ nutzt,
    speichert damit das Haupt-Passwort des Kontos (verschlüsselt) auf jedem verbundenen Gerät, und es steckt im
    Verbindungs-QR-Code. Der Hinweis unter „Mehr“ sagt das. Bitte entscheiden, ob das so reicht.

---

## Synchronisation über WebDAV (Dez. 2026)

Kai: „Könnte man es so bauen, dass es eher eine Benutzersynchronisation über WebDAV ist? […] Sprachen, Vokabeln und
Erfolge werden dann zwischen den Geräten synchronisiert. API Keys oder andere vertrauliche Daten werden aber nicht
synchronisiert.“ Rückfragen (Verschlüsselung Pflicht? Die zuletzt gelernte Wiederholung gewinnt? Alles bauen?) →
„Ja, ja und zieh durch.“

- **Pro Lernendem, eigener Speicher, kein VoLab-Server.** Jede lernende Person kann einen eigenen WebDAV-Ordner
  haben (Nextcloud, ownCloud, IServ, NAS …). Eingerichtet wird im Eltern-Bereich → Lernende → „Synchronisation“.
  Abgeglichen wird automatisch beim Öffnen der Person, nach jeder Lernrunde (Lernen, Paare, Blitz) und wenn die App in
  den Hintergrund geht, dazu „Jetzt abgleichen“. Ohne Netz passiert nichts außer einer Meldung auf der Sync-Seite.
  Verworfen: WorkManager für Abgleich im Hintergrund bei geschlossener App – neue Bibliothek, und die Auslöser oben
  decken das Lernen ab.
- **Ende-zu-Ende-verschlüsselt (Pflicht).** AES-256-GCM (Java-Krypto der Plattform, keine neue Bibliothek) mit einem
  zufälligen Schlüssel pro Sync-Ordner. Dateiformat `VLS1` + 12 Byte Nonce + Chiffrat von gzip(JSON); der Dateiname
  ist als zusätzliche Authentisierung eingebunden (vertauschte oder veränderte Dateien werden erkannt). Der Server
  sieht nur zufällige Ordner- und Dateinamen (`VoLab-XXXXXXXX/abcd….vls`), Größe und Änderungszeit. Der Schlüssel
  reist nur im Verbindungs-QR-Code und im Wiederherstellungscode.
- **Jedes Gerät schreibt nur seine eigene Datei.** So überschreibt nie ein Gerät die Daten eines anderen, und es
  braucht keine Sperren auf dem Server. Jedes Gerät liest die Dateien der anderen (nur geänderte, per ETag), führt
  zusammen und lädt seinen ganzen Stand als eigene Datei hoch.
- **Zusammenführen (CRDT pro Feld).** Jede synchronisierte Zeile hat eine gerätübergreifende `uid` und jedes Feld
  einen Zeitstempel (Zeit + Gerät). Pro Feld gewinnt der spätere Stempel; zwei Geräte, die verschiedene Felder ändern
  (z. B. Übersetzung hier, Notiz dort), behalten beide Änderungen. Die Zusammenführung ist kommutativ, assoziativ und
  idempotent (getestet mit Zufallsdaten) – Reihenfolge und Häufigkeit des Abgleichs spielen keine Rolle.
  - **Löschen ist endgültig:** Eine gelöschte Zeile bleibt gelöscht, auch wenn sie anderswo später bearbeitet wurde.
    Kinder einer gelöschten Liste/Sprache verschwinden mit (wie in der Datenbank).
  - **Lernstand: die zuletzt gelernte Wiederholung gewinnt** (wie mit Kai abgesprochen) – der ganze SM-2-Stand einer
    Vokabel pro Richtung ist ein Feld. Lernrunden und Spielergebnisse werden vereinigt, Sterne, Serie und Sticker
    ergeben sich daraus auf jedem Gerät gleich.
  - **Lokale Änderungen** erkennt VoLab durch Vergleich der Datenbank mit dem zuletzt zusammengeführten Stand
    (`filesDir/sync`). Der neue Stempel ist `max(Änderungszeit, alter Stempel + 1)`: Eine Änderung schlägt immer den
    Wert, den sie ersetzt hat, auch wenn die Uhr des Geräts nachgeht.
  - Ändert sich während des Abgleichs etwas (z. B. gerade gelernt), wird nichts überschrieben: der Abgleich startet
    mit den neuen Daten noch einmal.
- **Was synchronisiert wird:** Name und Bild der Person, Sprachen, Listen (inkl. Reihenfolge), Vokabeln mit
  Alternativen und Notizen, Lernstand, Lernrunden und Spielergebnisse. **Nicht:** PIN, KI-Schlüssel, Einstellungen,
  Sync-Anmeldung, die Schalter „Import anzeigen“/„Online-KI erlaubt“ (gelten pro Gerät), Duell-Verlauf.
- **Geräte verbinden:** Verbindungs-QR-Code (`VLSYNC1:` + Adresse, Benutzer, Passwort, Ordner, Schlüssel), 60 s,
  Bildschirmfotos gesperrt – wie beim KI-Schlüssel. Ohne zweites Gerät: Wiederherstellungscode (Ordner-ID + Schlüssel
  + Prüfsumme in Base32, 4er-Gruppen; Tippfehler werden erkannt, 0/O und 1/I verziehen) plus Anmeldedaten. Den Code
  zeigt VoLab nach dem Einrichten und jederzeit auf der Sync-Seite (Bildschirmfotos gesperrt). Auf Wunsch von Kai
  lässt er sich kopieren, z. B. für einen Passwort-Manager; die Kopie ist als vertraulich markiert
  (`EXTRA_IS_SENSITIVE`), damit Android ab Version 13 sie in der Vorschau und in Tastatur-Vorschlägen verbirgt. Der
  Code wird nicht automatisch aus der Zwischenablage gelöscht, weil man ihn sonst nicht in eine andere App einfügen kann.
- **Drei Wege:** „Neu einrichten“ (erstes Gerät), „Mit QR-Code/Wiederherstellungscode verbinden“ für eine Person, die
  schon auf dem Gerät ist (gleiche Sprachen, Listen und Wörter werden zusammengelegt statt doppelt angelegt: gleiche
  uid, sonst Sprachpaar + Name, Listenname, Wort + Übersetzung ohne Groß/Klein und Leerzeichen), und „Lernende von
  anderem Gerät holen“ (legt die Person neu an). Dieselbe Person zweimal auf ein Gerät holen wird abgelehnt.
- **Beenden und Löschen:** „Synchronisation beenden“ löscht auf diesem Gerät Anmeldung, Schlüssel und Zwischenstand
  und entfernt die eigene Datei vom Server; die Daten bleiben auf dem Gerät, die anderen Geräte gleichen weiter ab.
  Eine Person löschen beendet nur die Synchronisation auf diesem Gerät – auf den anderen bleibt sie. „Alle Daten
  löschen“ löscht auch alles zur Synchronisation.
- **Speicherung der Geheimnisse:** Passwort und Schlüssel liegen in `SecretStore` (Tink, Android-Keystore), eigener
  Präfix `sync_`, nie in Sicherungen oder Exporten, nie im Log. Die Sync-Tabelle (`sync_account`) hält nur Adresse,
  Benutzername, Ordner, eigenen Dateinamen und Status.
- **Netz:** OkHttp (schon da für die Online-KI), PROPFIND/GET/PUT/MKCOL/DELETE mit Basic-Auth, XML ohne DTD/Entities.
  Nur HTTPS, `http://` nur im lokalen Netz (dieselbe Regel wie beim KI-Server). Dateinamen vom Server werden nur
  genommen, wenn sie wie VoLab-Dateien aussehen (kein `../`). **Nur in `full`**; `offline` hat die Funktion nicht.
  Keine neue Bibliothek, keine neue Berechtigung.
- **Datenbank Version 3:** `uid` (eindeutig) und `updatedAt` für Lernende, Sprachen, Listen, Vokabeln und
  Lernrunden, `updatedAt` für den Lernstand, neue Tabelle `sync_account`. Die Migration gibt vorhandenen Zeilen
  zufällige uids. Sicherungen enthalten keine uids: Eine wiederhergestellte Sicherung ist für die Synchronisation
  neue Daten (Absicht: eine alte Sicherung soll neuere Lernstände anderer Geräte nicht überschreiben).
- **Sync-Verbindung in der lokalen Sicherung (Kai: „Variante 1 ohne Passwort und Schlüssel“).** Die Sicherung
  enthält pro synchronisierter Person Adresse, Benutzername und Ordner – nie Passwort oder Schlüssel. Beim
  Wiederherstellen wird daraus ein Hinweis (Tabelle `sync_hint`, Datenbank Version 4): In der Liste steht
  „Synchronisation: neu verbinden“, auf der Sync-Seite „Synchronisation wiederherstellen“ mit vorausgefüllter Adresse
  und Benutzer; einzugeben sind nur Passwort und Wiederherstellungscode (oder QR-Code von einem anderen Gerät). Danach
  verschwindet der Hinweis; scheitert die Verbindung, bleibt er. Begründung gegen den Schlüssel in der Sicherung: Die
  Datei liegt oft unverschlüsselt in „Downloads“ oder einer Cloud; mit Schlüssel wäre nur noch das WebDAV-Passwort
  zwischen einem Finder und allen künftigen Lerndaten. Das Feld ist optional, ältere VoLab-Versionen ignorieren es,
  daher kein neues Sicherungs-Schema. Unplausible Einträge (http außerhalb des Heimnetzes, fremder Ordnername)
  werden beim Einlesen verworfen. Eine Person, die auf dem Gerät schon synchronisiert, behält ihre Verbindung.
- **Falsche Adresse verständlich melden (nach Kais IServ-Test).** `https://SCHULE/iserv/webdav/Files` leitete auf
  die Anmeldeseite um; OkHttp folgte, und die Seite meldete sich als „Passwort falsch“. Jetzt folgt der WebDAV-Client
  keiner Umleitung mehr: eine Umleitung oder eine normale Webseite (200 statt 207 auf PROPFIND) heißt „Unter dieser
  Adresse ist kein WebDAV-Ordner“. IServ-WebDAV liegt laut Doku und Test unter `https://webdav.SCHULE.de/` (oder
  `https://SCHULE.de/webdav/`), mit den Ordnern „Home“ und „Groups“; das Beispiel im Formular zeigt jetzt
  `https://webdav.SCHULE.de/Home/`. Lässt sich unter der Adresse kein Ordner anlegen oder finden, listet VoLab deren
  Unterordner und bietet sie als „Ordner „Home“ verwenden“ an. Nach `MKCOL` prüft VoLab zusätzlich, ob der Ordner
  wirklich da ist (manche Server melden „gibt es schon“, wo man nichts anlegen darf).
- **WebDAV-Adresse automatisch suchen (Kais Wunsch, wie die Fehlersuche von Hand).** Ist unter der Adresse kein
  WebDAV (Anmeldeseite, nicht gefunden, Serverfehler, nicht erreichbar) und hat sie keine passenden Unterordner,
  probiert VoLab die üblichen Adressen: `webdav.DOMAIN/` (IServ; bei `iserv.schule.de` auch `webdav.schule.de`),
  `/remote.php/dav/files/BENUTZER/` und `/remote.php/webdav/` (Nextcloud/ownCloud), `/webdav/`, `/dav/` – höchstens
  acht, gleichzeitig, 6 s Zeitlimit. **Nur derselbe Host oder `webdav.` auf derselben Domain**, damit nichts an fremde
  Server geht. Die Proben sind ein PROPFIND **ohne Passwort**; als WebDAV zählt 207 oder 401 mit Anmeldeaufforderung
  (Umleitung, 200 oder 404 nicht). Die gefundenen Adressen (max. 3) erscheinen als Knöpfe „webdav.schule.de
  verwenden“; das Passwort geht erst an eine neue Adresse, wenn man sie antippt und „Verbinden“ drückt. Bei falschem
  Passwort wird nicht gesucht (die Adresse stimmt dann ja). Verworfen: die gefundene Adresse sofort mit Passwort
  ausprobieren – bequemer, aber das Passwort ginge ungefragt an eine andere Adresse.
- **Verworfen:** eine gemeinsame Datei für alle Geräte (Überschreiben bei gleichzeitigem Abgleich, ETag-Sperren
  funktionieren nicht überall); Sicherungs-ZIP hochladen (kein echtes Zusammenführen); Verschlüsselung mit einem
  Passwort statt Zufallsschlüssel (schwache Passwörter wären offline zu erraten).

## Sprache der App: Deutsch oder Englisch (Dez. 2026)

Kai: „Wenn die Systemsprache Deutsch ist, soll default deutsch sein, sonst immer Englisch. Die Sprache soll in den
Einstellungen umgestellt werden können.“ Das ersetzt die ursprüngliche Vorgabe „Deutsch ist Standard“.

- **Rückfall Englisch:** `values/` ist jetzt Englisch, `values-de/` Deutsch (`unqualifiedResLocale=en`). So wählt
  Android ohne eigenen Code: Gerät auf Deutsch (auch Österreich/Schweiz) → Deutsch, jede andere Sprache → Englisch.
  Vorher fiel z. B. ein französisches Gerät auf Deutsch zurück. Randfall: Steht Deutsch in der Sprachliste des
  Geräts nur an zweiter Stelle hinter einer Sprache, die VoLab nicht hat (z. B. Französisch, Deutsch), nimmt
  Android Deutsch – das ist Androids normales Verhalten und passt zur Absicht.
- **Umschalten:** Einstellungen → „Sprache der App“: „Wie am Gerät“, „Deutsch“, „English“. Die Sprachnamen stehen
  immer in ihrer eigenen Sprache, damit man zurückfindet. Gilt sofort (Android baut den Bildschirm neu auf, die
  PIN-Freigabe bleibt bestehen). Wie alle Einstellungen hinter der optionalen PIN.
- **Technik: Androids App-Sprache** (`AppCompatDelegate.setApplicationLocales`). Ab Android 13 speichert das System
  die Wahl und zeigt sie auch unter Einstellungen → Apps → VoLab → Sprache (`generateLocaleConfig` liefert die
  Liste en/de). Vor Android 13 speichert AppCompat sie in den App-Dateien (`autoStoreLocales`). Dafür ist
  `MainActivity` jetzt eine `AppCompatActivity` (weiterhin eine `FragmentActivity` für die Biometrie) mit
  AppCompat-Theme; AppCompat war schon eingebunden, keine neue Bibliothek, keine neue Berechtigung. Verworfen:
  eigene Speicherung in DataStore plus `attachBaseContext` – mehr Code und auf Android 13+ nicht im Einklang mit
  der Systemeinstellung.
- **Sprachnamen und Zahlen** (z. B. „Englisch“ im Sprachpaar, „1,5 s“ im Duell, Vorlese-Probe) folgen jetzt der
  App-Sprache statt der Gerätesprache (`AppLanguage.uiLocale`, gelesen aus der gerade geladenen Ressource).
- **„Alles löschen“ behält die App-Sprache.** Sie ist eine Bedienungs-Einstellung, keine persönliche Angabe, und wer
  nach dem Zurücksetzen neu einrichtet, soll die Texte weiter lesen können.

## KI-Schlüssel per QR-Code (Dez. 2026)

Kai: „Was auch immer nervig ist, den API key für ein KI model auf einem Kinderhandy einzugeben. […] Wie könnte man den
API key sicher und komfortabel übertragen?“ Vorschlag QR-Code mit Schutzmaßnahmen → „Ja, baue es so bitte.“

- **Ablauf:** Eltern-Handy → Einstellungen (PIN) → KI → „Schlüssel als QR-Code zeigen“ → Dienst wählen, Schlüssel
  einfügen (z. B. aus dem Passwortmanager) → ein QR-Code. Kinder-Gerät → Einstellungen → KI → beim Dienst
  „Schlüssel per QR-Code holen“ → scannen → Dienst und Anfang/Ende des Schlüssels (`sk-or-…a3F9`) werden gezeigt →
  „Schlüssel speichern“. Der Dienst aus dem Code wird gleich ausgewählt.
- **Eingefügt statt gespeichert:** Die Weitergabe-Seite liest nie einen in VoLab gespeicherten Schlüssel. So bleibt
  die Regel „der gespeicherte Schlüssel wird nie exportiert“ wahr, und das Eltern-Handy braucht weder Einwilligung
  noch eigenen Schlüssel. Verworfen: „gespeicherten Schlüssel zeigen“ – dann könnte jeder mit der PIN den Schlüssel
  vom Kinder-Gerät abgreifen.
- **Nur kurz sichtbar:** Der Schlüssel liegt nur im Speicher (`remember`, nicht `rememberSaveable`, damit er nicht im
  gesicherten Zustand der Activity landet). Er wird verworfen nach 60 Sekunden, bei „Fertig“/„Abbrechen“, wenn die
  App in den Hintergrund geht und beim Verlassen der Seite. `FLAG_SECURE` sperrt Bildschirmfotos, Aufnahmen und die
  Vorschau in „Zuletzt verwendet“. Kein „Als Bild teilen“.
- **Format `VLKEY1:<DIENST>:<schlüssel>`, unverschlüsselt.** Nur Dienste, die einen Schlüssel brauchen (OpenRouter,
  EUrouter, OpenAI); „Eigener Server“ hat Adresse statt Pflicht-Schlüssel und wird weiter von Hand eingerichtet.
  Schlüssel: 8–512 druckbare ASCII-Zeichen. Eigener Präfix: Der Vokabel-Scanner lehnt Schlüssel-Codes ab und
  umgekehrt (Unit-Test). Verworfen: Verschlüsselung mit einem Code, den man am Kinder-Gerät abtippt – ein kurzer Code
  ist offline schnell erraten, ein langer macht das Abtippen wieder nötig. Restrisiko (jemand fotografiert den Code
  in den 60 Sekunden) steht unter „Mehr“ auf der Seite.
- **Wichtigster Schutz: Ausgabelimit.** Bei der Schlüssel-Eingabe und auf der Weitergabe-Seite steht der Tipp, pro
  Gerät einen eigenen Schlüssel mit Ausgabelimit anzulegen. Geht er verloren, kostet das höchstens das Limit, und
  man sperrt nur ihn.
- **Verworfen:** OpenRouter-Anmeldung in der App (OAuth/PKCE) – man müsste sich auf dem Kinder-Gerät anmelden (dasselbe
  Passwort-Problem) und es gäbe es nur für OpenRouter. Übertragung im WLAN – für einen einmaligen Vorgang zu viel
  Aufwand. Quick Share (Text ans andere Gerät, dann einfügen) geht schon heute ohne neue Funktion.
- **Nur `full`:** Die `offline`-Variante hat keine Online-KI und zeigt die Funktion nicht. Keine neue Berechtigung,
  keine neue Bibliothek (Kamera-Scanner und QR-Erzeugung vom Teilen).

## KI-Vorschläge: Übungswörter für Klasse und Thema (Dez. 2026)

Kai: „bau die KI-Vorschläge so wie vorgeschlagen. Man soll die Anzahl der erzeugten Vokabeln setzen können: 20, 30,
50, 70, 100. Klassenstufe soll wählbar sein (1 bis 10). Das Thema soll frei eingegeben werden können, aber es darf nur
ein Wort mit einer Zeichenbegrenzung erlaubt sein. Zusätzlich muss die KI eine fest codierte Anweisung erhalten nur
Vokabeln zu erzeugen und keine unpassenden wörter auszugeben.“

- **Einstieg:** dritte Import-Quelle „KI-Vorschläge (Thema, Klasse)“ im Import-Dialog der Sprache. Damit gilt
  automatisch alles, was für den Import gilt: nur mit „Import anzeigen“, Online nur mit allen Online-Schaltern
  (Datenschutz-Modus, Erlaubnis pro Kind, Einwilligung, Dienst eingerichtet). Der Schalter „Offline/Online“ im Dialog
  entscheidet: online = Online-KI (oder „Eigene KI-App“). Offline gibt es keine Vorschläge (die Option ist dann
  ausgegraut, mit Hinweis auf „Online-KI“); die KI auf dem Gerät ist ausgebaut (siehe „Gemini Nano ausgebaut“).
- **Formular:** Klasse 1–10 (Vorauswahl 5), Anzahl 20/30/50/70/100 (Vorauswahl 20), Thema freiwillig. Ohne Thema:
  gemischte Alltagswörter für die Klasse.
- **Thema (`TopicPolicy`):** genau ein Wort, 2–20 Zeichen, nur Buchstaben (jede Schrift, also auch Russisch o. Ä.),
  ein Bindestrich in der Mitte erlaubt („T-Shirt“). Keine Leerzeichen, Ziffern, Satzzeichen. Damit kann das Thema
  weder eine Anweisung an die KI („ignoriere …“) noch persönliche Angaben (Telefonnummer, Adresse) enthalten. Im
  Prompt steht es zusätzlich in «…» mit dem Hinweis, es nur als Themennamen zu behandeln. Eingabe stoppt nach 21
  Zeichen, Fehler wird sofort angezeigt, gesendet wird erst nach erneuter Prüfung.
- **Feste Anweisung (`SuggestPrompts.system`)**, im Code, nicht änderbar: nur Vokabeln (Wörter/kurze Wendungen),
  passend für Kinder der Klasse (Alter Klasse+5/+6); ausdrücklich verboten: Schimpfwörter, Beleidigungen, sexuelle
  Wörter, Gewalt, Waffen, Drogen, Alkohol, Tabak, Glücksspiel, Horror, Diskriminierung, Namen echter Personen,
  Marken, Webseiten, Persönliches. Unpassendes oder unklares Thema → leere Liste (die App sagt dann „Versuche ein
  anderes Thema“). Dazu das bekannte JSON-Schema (strukturierte Ausgabe) und die übliche Privatsphäre-Weiterleitung.
- **Zweite Sicherung nach der KI (`SuggestFilter`):** höchstens die gewählte Anzahl, keine Doppelten, keine Ziffern,
  Links oder Sonderzeichen, höchstens 60 Zeichen, Rechtschreib-Korrekturvorschläge werden verworfen. Eine **kleine
  Sperrliste** (ganze Wörter, ohne Akzente, de/en/fr/es/it) fängt die gröbsten Ausrutscher ab. Sie ist bewusst kurz
  und vergleicht ganze Wörter, damit harmlose Wörter („Schwanz“ beim Tier, „Pain“ im Französischen) bleiben – ein
  vollständiger Filter ist sie nicht. Die eigentliche Sicherung sind die Anweisung und die Prüfung vor dem Speichern.
- **Prüfen vor dem Speichern** wie bei jedem Import, mit gut sichtbarem Hinweis „Bitte prüfen – KI kann Fehler
  machen“. Ziel ist eine neue Liste mit dem Thema als Namen (änderbar). Wörter, die es schon gibt, sind wie immer
  markiert.
- **Ehrliche Benennung:** Die KI kennt weder Lehrplan noch Schulbuch; die App spricht deshalb von „Übungswörtern“,
  nicht von „den Wörtern deiner Klasse“.
- ~~**KI auf dem Gerät**~~ (Vorschläge in Runden zu 10 Wörtern mit Gemini Nano): ausgebaut, siehe „Gemini Nano
  ausgebaut“.
- **Online:** eine Anfrage für die ganze Anzahl (100 Wörter ≈ 5000 Token Antwort, im bestehenden Zeitlimit).
- **Eigene KI-App:** geht auch – die feste Anweisung wird wie beim Foto weitergegeben, die Antwort eingefügt und
  ebenso gefiltert.
- Gesendet werden nur: beide Sprachen, Klasse, Anzahl, Thema-Wort. Das zeigt die App vor dem Senden genau so an
  (Hinweis mit „Mehr“, Nutzungsbedingungen von Dienst und Modellanbieter).
- **Wort melden (Google-Play-Richtlinie „KI-generierte Inhalte“, Dez. 2026).** Die Richtlinie verlangt, anstößige
  KI-Inhalte in der App an den Entwickler melden zu können. Ob Wortvorschläge darunter fallen, ist offen; für eine
  Kinder-App baut VoLab es trotzdem ein (Kai: „Ja, bau den Melde-Knopf“). Ohne Server ist die Meldung eine E-Mail:
  „Unpassendes Wort melden“ in der Prüfliste → Wörter ankreuzen → (PIN, falls gesetzt, wie bei der Übergabe an eine
  KI-App; öffnet eine andere App) → Mail-App mit Betreff und Text an `BuildConfig.CONTACT_EMAIL`
  (`volab.contactEmail` in `gradle.properties`; leer = Empfänger selbst wählen). Inhalt: Wörter, Sprachen, Klasse,
  Thema, Dienst und Modell bzw. „eigene KI-App“, App-Version – nichts über das Kind. Die
  gemeldeten Wörter werden aus der Liste genommen. Foto-Import mit KI ist nicht gemeldet: die KI schreibt dort nur ab.

---

## Vokabeln teilen: QR-Code und WLAN (Dez. 2026)

Kai: „Ich finde die Übertragung in einem QR Code sehr charmant. Das hätte ich gern. Neben Lehrkraft an viele
Kinder. Beides soll möglich sein.“

### Was geteilt wird

- **Nur Texte und Listennamen:** Wort, Übersetzung, weitere Übersetzungen, Name der Liste, Sprachcodes und der Name
  der Sprache beim Absender. Kein Lernstand, keine IDs, kein Name des Kindes. Format `SharePackage` (kurze
  JSON-Feldnamen, Version 1), höchstens 2000 Wörter / 50 Listen.
- **Notizen sind aus**, bis man „Notizen mitschicken“ einschaltet – Notizen sind oft persönlich („kann ich nie“).
- **Senden geht immer** (Symbol „Teilen“ oben in der Sprache), auch für Kinder ohne Import-Erlaubnis: Es verlässt
  nichts das Gerät, ohne dass jemand es auf dem anderen Gerät aktiv holt.
- **Empfangen nur mit „Import anzeigen“:** Das Empfangen-Symbol beim Kind erscheint nur, wenn der Import für dieses
  Kind eingeschaltet ist. Empfangen ist ein Import und folgt deshalb derselben Einstellung (kein neuer Schalter).
- **Vor dem Speichern** zeigt die App, was ankommt (Listen, Anzahl, neue Wörter, schon vorhandene), mit „Verwerfen“.
  Der Empfänger prüft alles wie beim Duell (`ShareValidator`: Version, Sprachcode-Muster, Längen, Steuerzeichen).
- **Wohin:** eine Sprache des Kindes mit demselben Sprachpaar (in beiden Richtungen – bei umgekehrter Richtung
  werden Wort und Übersetzung getauscht, die weiteren Übersetzungen fallen dann weg, weil sie zur anderen Seite
  gehören) oder eine neue Sprache mit dem Namen des Absenders. Listen behalten ihren Namen; gibt es dort schon eine
  Liste mit gleichem Namen, wird sie **ergänzt** statt verdoppelt. Wörter, die es in der Sprache schon gibt, werden
  übersprungen (wie beim Duell).

### QR-Code (geht immer offline, in jeder Variante)

- **Format:** JSON → zlib (Deflater, stärkste Stufe) → **Base45** (RFC 9285) → Stücke zu 800 Zeichen mit Kopf
  `VL1:<ID>:<i>:<n>:`. Base45 nutzt nur Zeichen aus dem QR-„Alphanumerisch“-Modus (5,5 Bit pro Zeichen statt 8 im
  Byte-Modus) – dasselbe Verfahren wie beim EU-Impfzertifikat. Ein Code bleibt so bei Version ≤ 20 mit
  Fehlerkorrektur M (im Unit-Test geprüft), höchstens 30 Codes. Zum Entpacken höchstens 600 KB (Schutz gegen
  „Zip-Bomben“).
- **Mehrere Codes:** wechseln automatisch alle 2 s (anhalten, vor, zurück möglich). Der Empfänger sammelt in
  beliebiger Reihenfolge, Doppelte stören nicht, ein Code aus einer anderen Übertragung beginnt neu. Anzeige
  „3 von 5 Codes gelesen“, „Es fehlen noch: 2, 4“.
- **Als Bild teilen (E-Mail, Messenger):** zuerst verworfen, dann auf Kais Wunsch eingebaut („Es soll auch möglich
  sein die QR Codes über die teilen funktion von Android per E-Mail oder Messenger zu senden“). Ein Bild pro Code
  (10 px pro Modul, ~1000 px; Messenger verkleinern Bilder, mehrere dichte Codes auf einem Bild würden unlesbar),
  darunter „VoLab · Code 1 von 3“. Die PNGs liegen nur im Cache-Ordner `qr_share/` (einzige zusätzliche
  FileProvider-Freigabe) und werden beim nächsten Teilen ersetzt. Dazu ein kurzer Begleittext mit Anleitung.
  Weil die Wörter damit über eine fremde App (und deren Server) gehen, steht direkt am Knopf ein kurzer Hinweis mit
  „Mehr“ (welche Daten, dass dort deren Regeln gelten, sparsamere Alternative) – wie Kais Vorgabe für alles, was das
  Gerät verlässt. VoLab selbst sendet nichts; das geht deshalb auch im Build ohne Netz.
- **Aus Bildern lesen:** Empfänger speichert die Bilder und wählt sie im Foto-Auswahldialog (keine Berechtigung
  nötig) aus; ML Kit liest sie auf dem Gerät. Fehlende Codes können nachgewählt oder mit der Kamera gescannt werden –
  der Sammler behält, was er schon hat. Verworfen: VoLab als Teilen-Ziel im System anmelden (Bild aus dem Messenger
  direkt „an VoLab“) – braucht eine Auswahl des Kindes außerhalb der normalen Navigation; bei Bedarf später.
- Verworfen: **Nearby Connections** (Play-Dienste, Bluetooth/Standort-Berechtigungen).

### WLAN: einer sendet, viele empfangen (z. B. Lehrkraft → Klasse)

- Gleiches Grundgerüst wie das Duell: NSD-Dienst `_vokabelduell._tcp` mit TXT `kind=share`, Titel (Listennamen) und
  Wortzahl; dieselbe Rahmung, Herzschlag, Nur-lokal-Regel und Erlaubnis `ACCESS_LOCAL_NETWORK`. Die Duell-Suche
  zeigt nur `kind=duel`, die Teilen-Suche nur `kind=share`. Neue Nachrichten `share_ask`, `share_data`,
  `share_thanks`; Protokollversion bleibt 1 (alte Duell-Nachrichten unverändert).
- **Ablauf:** Der Sender wartet; jedes Gerät, das „Im WLAN suchen“ wählt und ihn antippt, erscheint in seiner Liste
  („wartet“). Erst „An alle senden“ (oder „Senden“ je Gerät) schickt die Wörter. Danach zeigt die Liste „gespeichert“
  oder „nicht gespeichert“. Kein Bestätigen jedes Kindes wie beim Duell, weil nichts zurückkommt außer „gespeichert
  ja/nein“; höchstens 40 Empfänger gleichzeitig.
- Nur wenn das Duell eingebaut ist (`Features.WIFI_SHARE = Features.DUEL`); im Build ohne Netz bleibt der QR-Code.

### Bibliotheken

- **ML Kit Barcode Scanning 17.3.0 (gebündelt)** liest die Codes aus dem Kamerabild – auf dem Gerät, Modell in der
  App, kein Download über Play-Dienste. Passt zu den anderen ML-Kit-Teilen; der Telemetrie-Versand ist schon für
  alle ML-Kit-Teile abgeschaltet (Manifest). Keine neue Berechtigung (Kamera gab es schon). Verworfen: ZXing auch zum
  Lesen (schwächer bei schrägen, unscharfen Bildschirm-Fotos), die „Code Scanner“-API der Play-Dienste (lädt das
  Modell nach, eigenes UI).
- **ZXing core 3.5.4** (Apache 2.0, reines Java, ~550 KB) erzeugt die QR-Bilder. Es gibt in Android keinen
  QR-Erzeuger; ZXing ist der Standard. Im Unit-Test liest ZXing die Codes außerdem zurück.

---

## Addendum 02: Lokales Duell (M7 + M7b, Dez. 2026)

Kai: „fang mit Addendum 02 an und baue es bis zuende“. M7 und M7b sind **in einem Commit** entstanden: Protokoll,
Spiel-Engine und UI sind für alle sechs Modi gemeinsam (Protokollversion 1 deckt alles ab), eine Aufteilung hätte
einen Zwischenstand mit halben Dateien bedeutet.

### Ablauf und Architektur

- **Host entscheidet alles.** Nur der Host hat die Spiellogik (`DuelMode` je Modus: `setup`, `onAnswer`, `onTick`,
  `isFinished`, `result`, plus `view`). Er schickt dem Gast nach jeder Änderung dessen **komplette Sicht**
  (`ViewUpdate`). Der Gast zeigt nur an und schickt Antworten bzw. Memory-Züge. – Begründung: eine Nachricht für
  alle sechs Modi, der Gast kann nichts falsch nachrechnen, verdeckte Memory-Karten verlassen den Host nie.
  Abweichung von der Protokoll-Skizze: `QuestionStart`/`QuestionResult` gehen in `ViewUpdate` auf.
- **Zeit.** Jeder Modus rechnet auf der Spieluhr des Hosts (monoton, steht bei Verbindungsabbruch still – so läuft
  während des Wartens keine Frage ab). Zeiten in einer Sicht werden pro Empfänger in dessen Uhr umgerechnet.
  Uhrenabgleich NTP-artig, Median aus 5 Messungen. Der Countdown (3 s) startet so auf beiden Geräten gleichzeitig.
- **Reaktionszeit** misst jedes Gerät selbst (ab Sichtbarwerden der Frage). Der Host deckelt die gemeldete Zeit
  auf das, was er selbst gesehen hat (+500 ms Toleranz) – gegen Messfehler und Schummeln.
- **Schnelles Duell, wer war zuerst?** Nach der ersten richtigen Antwort wartet der Host 400 ms auf eine schnellere
  von der anderen Seite; entschieden wird nach Reaktionszeit, nicht nach Ankunft. So entscheidet nie das Netz.
  Falsche Antwort: 2 s Sperre. Keiner weiß es: Lösung für beide, Wort auf beiden Übungslisten.
- **Antwortprüfung** wie im Einzelspiel (`AnswerMatcher`, Tippfehler und Artikel tolerant); Auswahl exakt.
- **Modi:** Tauziehen (Seil 3/5/7 Schritte, bei Zeitende gewinnt die Seite, zu der das Seil hängt, Mitte =
  unentschieden); Wettlauf (gleiche Liste, jeder im eigenen Tempo, Zeitlimit je Wort, bei Punktgleichstand gewinnt,
  wer früher fertig war); Sudden Death (abwechselnd, Zeit ×0,9 pro Runde, mindestens 3 s, der Zuschauer sieht die
  Frage ohne Antwortknöpfe); Memory (höchstens 8 Paare, ein Paar behält den Zug, falsches Paar 1,5 s sichtbar);
  Koop (Liste aufgeteilt in gerade/ungerade Positionen, damit niemand wartet; Teamziel gegen die Uhr).
- **Ausgleich (M7b)** pro Spieler: mehr Zeit (×1,5), Auswahl statt Tippen, leichtere Richtung (Antwort in der
  Ausgangssprache). Memory hat keinen Ausgleich (kein Zeitdruck, keine Eingabe).
- **Revanche / Neues Spiel** startet nur der Host (er entscheidet alles); die Verbindung bleibt dabei bestehen. Der
  Gast sieht „… kann eine Revanche oder ein neues Spiel starten“. Jede Partie hat eine `gameId`, Nachrichten
  einer alten Partie werden verworfen.
- **Kein Chat, keine Bestenlisten, keine Serien.** Spracheingabe im Duell aus; Vorlesen pro Gerät, ab Werk aus
  (Latein nie).

### Netzwerk

- **Finden:** `NsdManager`, Dienst `_vokabelduell._tcp`, TXT `proto`, `app`, `dev`. Ab Android 14
  `registerServiceInfoCallback`, darunter `resolveService` nacheinander (nur einer gleichzeitig erlaubt) mit
  Wiederholung. Kein Multicast-Lock (bräuchte eine weitere Berechtigung), kein Standort, kein Bluetooth.
- **Zweites Spiel wurde nicht gefunden (Kais Test, bis zum Neustart der App).** Zwei Ursachen behoben:
  (1) Vor Android 14 bricht das System eine hängende Auflösung nicht ab; danach scheitert jede weitere der App mit
  `FAILURE_ALREADY_ACTIVE`. Jetzt 5 s pro Versuch; bei Zeitüberschreitung oder „schon aktiv“ löst VoLab mit einem
  neuen `NsdManager` weiter auf (neuer Context → neuer Client des Systemdienstes). Der hängende Client bleibt zurück
  (ein Thread, nur in diesem Fehlerfall). (2) Wird ein Spiel oder Teilen beendet, während die Ankündigung noch
  startet, wurde sie danach gespeichert und nie zurückgenommen; jetzt wird sie sofort geschlossen.
  Ob (1) die Ursache auf Kais Tablet war, zeigt erst der Test auf den Geräten; sonst Systemlog beim Nachstellen.
- **Verbinden:** TCP auf einem freien Port, JSON mit 4-Byte-Längenpräfix (kotlinx.serialization, Typfeld `t`),
  höchstens 1 MB pro Nachricht, Protokollversion im `Hello` beider Seiten. Unbekannte Felder werden ignoriert,
  unbekannte Typen und kaputte Daten beenden die Verbindung.
- **Nur lokal:** Der Gast verbindet sich nur mit Loopback, RFC 1918, Link-Local und IPv6-ULA
  (`LocalAddressPolicy`, Test mit Internet-Adressen). Der Host lauscht auf allen Schnittstellen (WLAN und Hotspot
  wechseln ihre Adressen) und schließt Verbindungen von anderen Adressen sofort. Verworfen: Binden an einzelne
  Adressen – bricht, wenn das Gerät während des Wartens das Netz wechselt.
- **Ein Gast pro Spiel:** Beitrittsanfrage mit Dialog beim Host; weitere Anfragen bekommen „besetzt“. Nach dem
  Annehmen wird die Ankündigung abgemeldet und der Server-Socket geschlossen.
- **Abbruch:** Herzschlag alle 2 s, nach 6 s ohne Nachricht gilt die Verbindung als weg. Der Host pausiert und
  öffnet denselben Port für 30 s wieder; der Gast versucht es alle 1,5 s direkt (ohne NSD, mit Token aus
  `JoinAccepted`). Dialog „Verbindung unterbrochen“ mit „Erneut verbinden“ (Gast) und „Beenden“.
- **Client-Isolation:** Findet der Gast nach 10 s nichts (oder wartet der Host 10 s), erklärt ein Hinweis, dass
  Schul-WLANs Geräte oft trennen, und schlägt einen Handy-Hotspot vor.
- **Berechtigung:** `ACCESS_LOCAL_NETWORK` (Android 17, targetSdk 37), Ablauf nach
  https://developer.android.com/privacy-and-security/local-network-permission: `checkSelfPermission`, dann
  `RequestPermission`. Ohne sie meldet NSD `FAILURE_PERMISSION_DENIED` (7) – die App zeigt dann einen Hinweis.
- **Gerätename:** `Settings.Global.DEVICE_NAME`, sonst `Build.MODEL` – nie der Name des Kindes. Bereinigt
  (höchstens 40 Zeichen, keine Steuerzeichen). Dazu nur die Bild-Nummer des Avatars.

### Inhalte und Daten

- `GameSetup` enthält nur Texte (Wort, Übersetzung, Alternativen) und Sprachcodes – keine IDs, kein Lernstand.
  Der Gast prüft alles (höchstens 2000 Wörter, je 200 Zeichen, Steuerzeichen entfernt, Sprachcode-Muster,
  Zahlenbereiche) und hält die Wörter nur im Speicher.
- **„Vokabeln speichern“ (Gast):** Sprache des Kindes mit demselben Sprachpaar (auch umgekehrt; dann werden die
  Texte getauscht) oder neue Sprache; neue oder bestehende Liste. Wörter, die es in der Sprache schon gibt
  (Wort + Übersetzung, Groß-/Kleinschreibung egal), werden übersprungen.
- **Verlauf:** Gerätename des Gegners, Datum, Modus, Punkte, Ausgang – als kurze JSON-Liste im Einstellungsspeicher
  (höchstens 50, pro Kind löschbar, weg mit „Alle Daten löschen“). Keine Datenbank-Migration nötig.
- **Schalter:** `Features.DUEL` (`BuildConfig.DUEL_ENABLED`): `full` immer, `offline` außer mit
  `-Pvolab.offlineDuel=false` (siehe offene Punkte).

Nebenbei gefunden: Eine neue Gemini-Version nennt ihr Teilen-Ziel „Add to Chat“. Die Auswahl „Welche KI-App?“
zeigt deshalb jetzt den **App-Namen** statt der Bezeichnung des Teilen-Ziels.

---

## Addendum 01: Offline zuerst, Einstellungen statt Elternbereich (Dez. 2026)

Vorgabe: `docs/AGENT_INSTRUCTIONS_ADDENDUM_01.md`. Kais Antworten: alle Meilensteine durchziehen; die Übergabe an
eine KI-App zählt als Online-KI; ML-Kit-Telemetrie abschalten versuchen.

### M3 – Einstellungen, optionale PIN, Lernenden-Schalter, Flavors

- **„Elternbereich“ heißt jetzt „Einstellungen“** und ist ohne PIN offen. Texte sprechen nicht mehr von „ein
  Elternteil“, sondern neutral von den Einstellungen – die App soll auch ohne Eltern nutzbar sein. Klassennamen
  (`Parent*`) bleiben, um den Umbau klein zu halten.
- **PIN freiwillig.** `PinManager.isOpen()` = keine PIN oder entsperrt; `ParentGate` zeigt die PIN-Abfrage nur mit
  PIN. Unter „PIN & Sperre“: PIN festlegen, ändern, entfernen (Bestätigung). Beim Entfernen wird die
  Biometrie-Entsperrung mit ausgeschaltet – ohne PIN schützt sie nichts. „PIN vergessen = alles löschen“ bleibt.
- **Erster Start ohne PIN:** Willkommen → erste lernende Person → kurzer Hinweis „Einstellungen schützen?“ mit
  „Los geht's“ (Standard) oder „PIN festlegen“. Ob die Einrichtung fertig ist, steht jetzt in `onboardingDone`
  (Einstellungen); bestehende Installationen hatten immer eine PIN und gelten daher als eingerichtet.
- **Lernende:** `importPermission (OFF | TEXT_ONLY | IMAGE)` → `importEnabled` (Standard an) +
  `onlineImportAllowed` (Standard aus) + `lastImportOnline` (letzte Wahl Offline/Online, für M4c gleich mit
  angelegt, um nicht zweimal zu migrieren). Migration 1→2: alle behalten den Import (CSV war nie gesperrt),
  Online bleibt erlaubt für alle, die vorher irgendeine KI-Erlaubnis hatten. „Nur Text“ vs. „Foto“ regelt künftig
  allein der globale Datenschutz-Modus. Die Tabelle wird neu aufgebaut (SQLite < 3.35 kann keine Spalten löschen);
  der Migrationstest prüft, dass verknüpfte Sprachen erhalten bleiben. Backup-Format: Schema 2 mit Migration.
- **„Import anzeigen“ aus** blendet den Import-Knopf für diese Person ganz aus (auch CSV).
- **Flavors** `full` und `offline`. In `offline` fehlen `OpenAiCompatibleExtractor`, OkHttp (nur
  `fullImplementation`) und `INTERNET` (`tools:node="remove"`, falls eine Bibliothek sie einschleust). Eine
  DI-Bindung (`NoOnlineExtractor`) hält den gemeinsamen Code kompilierbar; `Features.ONLINE_AI` blendet die
  Online-Teile der Oberfläche aus. Die Übergabe an eine KI-App bleibt in beiden (braucht kein Internet). Eigene
  App-ID `.offline`, damit beide parallel installierbar sind. Geprüft: Das
  offline-APK fordert kein `INTERNET` an und enthält kein OkHttp (CI prüft das mit `aapt2`, Robolectric-Test prüft
  das zusammengeführte Manifest).
- **Netz-Wächter (nur Debug, `full`):** `OnlineAiGuard` als OkHttp-Interceptor. Ohne eingerichtete Online-KI
  (aktiver Dienst nutzt die API und hat einen Schlüssel bzw. braucht keinen) wirft jede Anfrage einen
  `AssertionError`. Bewusst kein `Exception`, damit kein Fehler-Handler ihn verschluckt.
- **CI:** `.github/workflows/build.yml` baut und prüft beide Flavors (es gibt noch kein Remote; die Datei liegt
  bereit).

### M4a – Offline-Erkennung (Stufe 1)

- **Offline ist der Standard beim Foto-Import.** Kamera/Galerie → Zuschnitt → ML-Kit-Texterkennung → Layout-Analyse
  → ML-Kit-Spracherkennung je Spalte → Prüfen. Kein Netz, keine Vorschau „das wird gesendet“, kein PIN. Das
  Import-Fenster bietet „Offline“ / „Online-KI (genauer)“ nur an, wenn Online-KI für diese Person erlaubt und
  eingerichtet ist; die letzte Wahl wird pro Person gemerkt (beim Tippen auf Kamera/Galerie, CSV zählt nicht).
  Ist Online-KI halb eingerichtet (Person nicht freigeschaltet, keine Einwilligung, kein Schlüssel), steht dort ein
  kurzer Hinweis, was fehlt. Im Standardzustand („alles lokal“) kein Hinweis – niemand soll zur Cloud gedrängt werden.
- **Layout-Heuristik statt Tabellenmodell** (`domain/offline/LayoutAnalyzer`, reines Kotlin, ohne Android):
  1. Schräglage: Median der Zeilenwinkel von ML Kit, alle Kästen zurückdrehen (die echte Worthöhe wird aus dem
     achsenparallelen Rahmen zurückgerechnet).
  2. Zellen: Eine Zeile wird an großen Lücken (> 1,6 × Schrifthöhe) und an Trennern (`–`, `-`, `=`, `:`, `→`, `|`, …)
     geteilt.
  3. Reihen: Zellen, deren Mitten weniger als 0,55 Zeilenhöhen auseinanderliegen, bilden eine Reihe.
  4. Spalten: freie Streifen („Gassen“), die von höchstens 12 % der Reihen überdeckt werden. Listen mit Trennern
     („dog – Hund“) haben keine sauberen Spalten; dann entscheidet die Position in der Reihe.
  5. Spaltenart: Lautschrift (IPA-Zeichen, `[…]`/`/…/`), Beispielsätze (lang, Satzzeichen am Ende), Nummern.
  6. Weg fallen Seitenzahlen, „Unit 3“/„Lektion 4“-Titel, Kopfzeilen („Englisch | Deutsch“) und Nummern vor dem Wort.
  7. Mehrzeilige Einträge: Eine Reihe ohne Eintrag in der ersten Wortspalte, oder eine, die klein beginnt und dicht
     unter der vorigen steht, wird angehängt.
  Verworfen: ein Machine-Learning-Tabellenmodell (zusätzliches Modell, groß, nicht vorgegeben) und Tesseract
  (nativ, größer, schlechter als ML Kit v2 bei Fotos; laut Addendum nur Erweiterungspunkt: `TextScanner` liefert ein
  neutrales `OcrPage`, ein zweiter Scanner kann es genauso liefern).
- **Spaltenzuordnung:** Für jede Wortspalte die Sprachwahrscheinlichkeiten von ML Kit Language ID (Text der Spalte
  zusammengefügt – einzelne Wörter sind zu kurz). Bewertet werden alle Paare (Quelle, Ziel); kleiner Bonus für
  „Quelle links“, weil das in Schulbüchern üblich ist. Ohne verwertbares Signal (z. B. zwei ähnliche Sprachen):
  links = Wort, rechts = Übersetzung, Sicherheit 0,85 → Zeilen eher gelb. Der Nutzer kann im Prüfen-Schritt unter
  „Spalten“ jede Spalte als Wort/Übersetzung/Ignorieren festlegen (Chips statt Segment-Knöpfen, weil
  „Übersetzung“ sonst abgeschnitten wird).
- **Sicherheit pro Zeile** = Mittel der ML-Kit-Konfidenz der Wörter × Abzüge (zusammengefügte Zeilen × 0,85, an
  Trennern geteilt × 0,9) × Sicherheit der Spaltenzuordnung. Unter 0,6 wird die Zeile gelb hinterlegt (mit
  TalkBack-Beschreibung) und oben steht ein Hinweis. Bearbeiten einer Zeile nimmt die Markierung weg.
- **Neue Bibliothek `com.google.mlkit:language-id` 17.0.6** (gebündelt, ~1 MB Modell, keine Downloads). Wofür:
  Spalten den Sprachen zuordnen. Warum: gleiche Familie wie die schon genutzte Texterkennung (gleiche Telemetrie-
  Abschaltung greift), offline, klein. Verworfen: eigene Heuristik über Buchstabenhäufigkeiten (bei
  Englisch/Deutsch machbar, bei Latein/Französisch/Spanisch unzuverlässig).
- **Tests:** Synthetische OCR-Daten als JSON (`tools/ocr_fixtures.py` erzeugt sie, `src/test/resources/ocr/`):
  zwei Spalten, drei Spalten mit Lautschrift, Trenner, mehrzeilig, schräg (7°), Beispielsätze, nummeriert. Dazu
  ein End-to-End-Test auf dem Emulator mit echtem ML Kit (gezeichnetes Bild „Hund – dog“ … mit Überschrift).

### M4b – KI auf dem Gerät (Stufe 2, Gemini Nano)

> **Ausgebaut (Dez. 2026), siehe „Gemini Nano ausgebaut“.** Der folgende Abschnitt beschreibt den früheren Stand.

- **ML Kit GenAI Prompt API (`com.google.mlkit:genai-prompt` 1.0.0)** hinter dem Interface `OnDeviceLlm`
  (`domain/offline`). Die Bibliothek ist neu (vorher alpha/beta), daher: eigener Build-Schalter
  `BuildConfig.ON_DEVICE_AI`, jeder Aufruf im Adapter `MlKitOnDeviceLlm` abgefangen, auf Geräten ohne AICore
  meldet er „nicht verfügbar“. Eigenes Hilt-Modul, damit UI-Tests einen Fake einsetzen (der Emulator hat kein
  AICore). Begründung der Bibliothek: vom Addendum vorgegeben; die Alternative (eigenes Modell mit MediaPipe/LiteRT)
  hieße ein Modell von 1–2 GB in die App packen.
- **Ablauf:** Stufe 1 läuft immer zuerst. Ist die KI auf dem Gerät eingeschaltet und das Modell schon da, bekommt
  sie die OCR-Zeilen mit Positionen (gleiches JSON wie der Online-„Nur Text“-Modus) und dieselbe Anweisung wie die
  Online-KI. Die Antwort wird mit dem Online-Parser gelesen (gleiches Schema). Das Foto geht nur mit, wenn die Seite in
  einem Stück passt, und nur, wenn das Modell Bilder kann (sonst automatisch ohne Bild).
- **Stilles Zurückfallen auf Stufe 1**, wenn: kein gültiges JSON, ein Fehler, länger als 90 s, mehr als ein Drittel
  der Paare steht so nicht im erkannten Text (erfunden), oder weniger als halb so viele Paare wie die Regeln
  gefunden haben. Einzelne erfundene Paare werden still entfernt. Grund: kleine Modelle erfinden gern Wörter; ein
  Kind soll nie Vokabeln lernen, die nicht im Buch stehen.
- **Abschnitte:** Gemini Nano hat ein kleines Kontextfenster (die Grenzen sind nicht dokumentiert). Lange Seiten
  gehen daher in Abschnitten zu je höchstens 24 OCR-Zeilen (8–12 Vokabeln) an das Modell, geschnitten nur zwischen
  Zeilen, die sich nicht überlappen.
- **„Überspringen“:** Während die KI liest, zeigt die App das an, mit Knopf „Überspringen“ → sofort das Ergebnis
  von Stufe 1. Im Prüfen-Schritt steht „Erkannt auf dem Gerät mit KI (offline)“; „Spalten“ wechselt zurück zur
  Regel-Erkennung.
- **Einstellungen → KI-Import → „KI auf dem Gerät“:** Status (nicht vorhanden / herunterladbar / lädt / bereit),
  Schalter „Beim Foto-Import nutzen“ (Standard an, weil lokal) und „KI herunterladen“. Den Download macht Android
  (AICore), nicht VoLab – daher geht er auch in der `offline`-Version ohne INTERNET-Berechtigung. Kein automatischer
  Download: das Modell ist groß, das soll eine bewusste Entscheidung sein. Keine Einwilligung nötig, weil nichts das
  Gerät verlässt.
- **Datenschutz:** Die Verarbeitung findet in AICore auf dem Gerät statt. Die Telemetrie der ML-Kit-Bibliothek ist
  wie bei der Texterkennung abgeschaltet (gleicher Weg, `MlKitTelemetryTest`). Was das System-AICore selbst an
  Google meldet, liegt außerhalb der App (Android-Systemdienst wie die Spracherkennung).
- **Nebenbei:** `SwitchRow` in den Einstellungen reagiert jetzt auf die ganze Zeile (größere Tippfläche, TalkBack
  liest Titel und Zustand zusammen).
- **Nicht getestet auf echter Hardware mit Gemini Nano** (der Emulator hat es nicht, auf Kais Handy laufen keine
  Tests, weil sie App-Daten löschen). Manuell prüfen, siehe DEVELOPMENT.md.

### M4c – Online-KI (Stufe 3)

- **Die bestehende Online-KI ist Stufe 3** und bleibt, wie sie war (Schwärzen, Vorschau, „Nur Text“/„Foto“,
  Anbieter ohne Datenspeicherung). Neu: Sie kommt nur zum Zug, wenn (a) Einwilligung und Schlüssel da sind bzw. die
  KI-App gewählt ist, (b) die Person „Online-KI erlaubt“ hat und (c) beim Import „Online-KI (genauer)“ gewählt wurde.
  Die Wahl wird pro Person gemerkt (seit M4a).
- **Doppelte Absicherung:** Der Import beginnt mit „gesperrt“, bis die Regeln geprüft sind; ist Online-KI zum
  Zeitpunkt des Zuschnitts nicht (mehr) erlaubt, liest die App das Foto einfach offline. Ein Senden ohne gültige
  Regeln ist damit auch bei einem veralteten Navigationsziel ausgeschlossen.
- **Texte:** „KI-Import erlauben?“ heißt jetzt „Online-KI erlauben?“, weil es auch KI auf dem Gerät gibt.
  „Ohne Online-KI geht es auch“ nennt den Offline-Foto-Import. In der `offline`-Version erklärt die Einwilligung
  nur die Übergabe an eine KI-App (VoLab sendet nichts, die gewählte App schon) statt OpenRouter.
- **Datenschutztexte** (App „Über VoLab & Datenschutz“, `PRIVACY.md`, Play-Notizen) beschreiben die drei Stufen und
  sagen ausdrücklich, dass Stufe 1 und 2 nichts übertragen (Addendum §6).

## Architektur & Projekt

- **Ein Gradle-Modul (`app`).** Paketstruktur `data/ domain/ privacy/ ui/ di/` trennt die Schichten. Mehrere Module
  lohnen sich erst bei mehreren Apps oder sehr langen Buildzeiten. Verworfen: Feature-Module (mehr Build-Konfiguration
  ohne echten Nutzen in dieser Größe).
- **Single-Activity, MVVM, StateFlow, Hilt** – wie vorgegeben. `MainActivity` ist eine `AppCompatActivity` (also auch
  die `FragmentActivity`, die `BiometricPrompt` braucht; AppCompat für die App-Sprache).
- **Logo (Dez. 2026, von Kai: `image/VoLab_Logo.png` und `VoLab_Logo_Text.png`).** `tools/make_icons.sh` erzeugt
  daraus alle Größen (ImageMagick), damit ein neues Logo nur ein Skriptlauf ist:
  - App-Symbol: Logo ohne Text auf cremefarbenem Grund (Hintergrundfarbe der App; das bisherige Petrol hätte sich mit
    den petrolfarbenen Buchstaben gebissen), 68 von 108 dp hoch – passt in runde und eckige Masken (geprüft).
  - Symbol im Systemstil (Android 13+, „monochrome“): die dunklen Umrisse des Logos als Strichzeichnung; eine
    gefüllte Silhouette war nur ein Fleck.
  - In der App: Logo mit Text auf dem Willkommensbildschirm (statt Doktorhut) und unter „Über VoLab“; kleines Logo
    neben „VoLab“ in der Startleiste. WebP in `drawable-nodpi`, zusammen ca. 140 KB.
  - Play-Store-Symbol (512 px): `app/src/main/ic_launcher-playstore.png`, wird nicht in die App gepackt.
- **Tastatur: `imePadding()` einmal um die ganze App** (Dez. 2026, Kai: „die Tastatur hat den Bildschirm verdeckt ohne
  dass ich scrollen konnte“). Die App zeichnet randlos (`enableEdgeToEdge`); dann verkleinert Android das Fenster für
  die Tastatur nicht mehr, `adjustResize` allein wirkt nicht. Die Tastaturhöhe wird deshalb in `MainActivity` als
  Abstand unten gesetzt; scrollbare Bildschirme holen das Eingabefeld dann selbst ins Bild, und der Abstand der
  Navigationsleiste wird nicht doppelt gezählt. Verworfen: `imePadding` pro Bildschirm (leicht zu vergessen). Geprüft
  mit Bildschirmfotos bei offener Tastatur (KI-Schlüssel, KI-Vorschläge, Antwort tippen).
- **Typsichere Navigation** (Navigation Compose 2.10, `@Serializable`-Routen). Alle Elternbildschirme laufen über einen
  gemeinsamen `ParentGate`-Wrapper; so kann kein Elternbildschirm versehentlich ungeschützt erreichbar sein.
- **compileSdk 37.2.** Compose 1.13 (BOM 2026.12) verlangt mindestens 37.1. targetSdk 37, minSdk 26.
- **ktlint statt detekt.** detekt 2.x ist für Kotlin 2.5 nur als Alpha verfügbar; die Vorgabe erlaubt „detekt/ktlint“.
  ktlint läuft im `android_studio`-Stil, max. 140 Zeichen pro Zeile.
- **Android Lint mit `abortOnError`.** Einzige Unterdrückung: `ObsoleteSdkInt` für `mipmap-anydpi-v26` – AAPT2
  versioniert `<adaptive-icon>` intern auf v26; ohne den Qualifier findet der Build das Launcher-Icon nicht
  (ausprobiert).
- **Strings aus einer Quelle.** `tools/strings_src.py` enthält jeden Text auf Deutsch und Englisch;
  `tools/gen_strings.py` erzeugt `values/` (Englisch, Rückfall für alle Sprachen außer Deutsch) und `values-de/`
  (siehe „Sprache der App“) und prüft, dass Platzhalter in beiden
  Sprachen übereinstimmen. So fehlt nie eine Übersetzung. Mengenangaben mit einer Zahl sind echte Plurals; Texte mit
  mehreren Zahlen sind als „Label: Zahl“ formuliert, damit sie grammatisch immer stimmen.
- **Ansprache „du“** in der ganzen App – für Kinder natürlich, und für Eltern in einer Familien-App üblich.

## Bibliotheken (jeweils mit Begründung)

| Bibliothek | Wofür | Warum diese |
|---|---|---|
| Jetpack (Compose, M3, Adaptive, Navigation, Room, DataStore, Lifecycle, Hilt) | Grundgerüst | Vorgabe |
| OkHttp 5 | HTTP | Vorgabe; Standard auf Android |
| kotlinx.serialization | JSON, Routen, Backup | Vorgabe; kein Reflection, R8-freundlich |
| **Tink 1.24** (Google) | Verschlüsselung von API-Schlüssel und PIN-Hash | Gepflegte Google-Bibliothek, Keystore-gestützter Master-Key (`AndroidKeysetManager`, AES-256-GCM). Vorgabe nennt Tink; Kai wollte eine gepflegte Bibliothek statt Eigenbau. |
| **Bouncy Castle (bcprov-jdk18on 1.87)** | Argon2id für den PIN-Hash | Android hat kein Argon2 eingebaut. Bouncy Castle ist die verbreitetste, aktiv gepflegte Java-Krypto-Bibliothek, reines Java (keine nativen Libs). Verworfen: PBKDF2 (eingebaut, aber bei kurzen PINs deutlich schwächer gegen GPU-Angriffe); argon2-jvm/libsodium (native Abhängigkeiten). |
| androidx.biometric | Fingerabdruck/Gesicht für den Elternbereich | Kai: „wenn möglich biometrische Authentifizierung anbieten“ |
| CameraX | Kamera | Vorgabe |
| ML Kit Text Recognition v2 + Face Detection (gebündelt) | Schwärzen und Offline-Erkennung auf dem Gerät | Vorgabe; gebündelt = keine Modell-Downloads |
| ML Kit Language ID (gebündelt) | Offline-Import: welche Spalte welche Sprache ist | Addendum 01; siehe M4a |
| ML Kit Barcode Scanning (gebündelt) | QR-Codes beim Vokabeln-Teilen lesen | siehe „Vokabeln teilen“ |
| ZXing core | QR-Codes erzeugen | siehe „Vokabeln teilen“ |
| Robolectric, Truth, Turbine, MockWebServer, espresso-intents | nur Tests | Standardwerkzeuge; espresso-intents stubbt den System-Dateiauswahldialog im Import-Test |

## Datenschutz & Sicherheit

- **Gemini Nano ausgebaut (Dez. 2026).** Die Zusatzbedingungen der ML Kit GenAI APIs (Stand 14.05.2025) erlauben die
  Nutzung nicht in Apps, die sich an unter 18-Jährige richten oder wahrscheinlich von ihnen genutzt werden (Kai hat
  sie nachgelesen). VoLab ist eine Kinder-App. Deshalb ist die KI auf dem Gerät vollständig entfernt:
  `com.google.mlkit:genai-prompt`, `OnDeviceLlm`/`OnDeviceRefiner`/`OnDeviceSuggester`, der Build-Schalter
  `ON_DEVICE_AI`, die Einstellung „KI auf dem Gerät“ (Download, Schalter) und damit die AICore-Berechtigung im
  Manifest. Folgen:
  - Foto-Import offline liest nur noch mit ML Kit Texterkennung und VoLabs eigenen Regeln (Stufe 1) – das war schon
    vorher der Standard und funktioniert gut (Kai).
  - KI-Vorschläge gibt es nur noch mit Online-KI oder über eine KI-App. Im Import-Dialog ist die Option bei „Offline“
    ausgegraut, mit dem Hinweis „Dafür oben „Online-KI“ wählen.“
  - Der gespeicherte Schalter `on_device_ai` alter Installationen wird nicht mehr gelesen (harmlos, keine Daten).
  - Texte (Über VoLab, PRIVACY.md, Datenschutzerklärung, Play-Notizen) nennen Gemini Nano nur noch als „nicht
    genutzt“. Die Bibliothek ist in keinem Build mehr enthalten (Abhängigkeitsbaum geprüft).
  - Unberührt: ML Kit Texterkennung, Gesichtserkennung, Sprach-ID und Barcode (andere Bedingungen, gebündelte
    Modelle) und die Übergabe an eine KI-App wie die Gemini-App (eine fremde App, hinter der Eltern-Hürde).
  - Tests: Die Tests der KI auf dem Gerät entfallen; `SuggestTest` läuft jetzt mit der (gefälschten) Online-KI und
    prüft, dass Vorschläge offline ausgegraut sind.
- **Eltern-Hürde vor allem, was aus der App führt** (Familien-Richtlinie von Google Play, vor dem Release).
  Betroffen: Links zu Nutzungsbedingungen/Datenschutz der KI-Dienste, „Eigene KI-App“, „Unpassendes Wort melden“
  (E-Mail), „Als Bild teilen“ (Teilen-Menü), „Stimmen installieren“ (System-Einstellungen, ggf. Play Store) und
  „Einstellungen öffnen“ bei fehlender WLAN-Berechtigung. Ein gemeinsamer Baustein (`rememberParentHurdle`):
  - **Mit PIN:** PIN-Abfrage, gilt nur für diese eine Aktion (die Einstellungen bleiben gesperrt). Sind die
    Einstellungen gerade entsperrt, wird nicht erneut gefragt.
  - **Ohne PIN** (die PIN ist freiwillig, Addendum 01): eine dreistellige Zufallszahl in Worten
    („dreihundertvierundfünfzig“) muss in Ziffern eingetippt werden; falsch → neue Zahl. Der Dialog sagt, dass eine
    PIN besser schützt.
  - Begründung: Leicht für Erwachsene, eine echte Hürde für jüngere Kinder; ältere Kinder hält das nicht zuverlässig
    ab – dafür gibt es die PIN. Verworfen: Rechenaufgabe (ältere Grundschulkinder lösen sie), „3 Sekunden
    gedrückt halten“ (keine Hürde), Pflicht-PIN (widerspricht Addendum 01).
  - Nicht betroffen: Kamera, Foto- und Dateiauswahl, Sicherung speichern – das sind System-Dialoge, die nur zur App
    zurückführen.
  - Tests: `NumberWordsTest` (Deutsch/Englisch, alle Zahlen 1–999 eindeutig), `ParentHurdleTest` (ohne PIN: falsche
    Zahl öffnet nichts, Abbrechen öffnet nichts, richtige Zahl öffnet das Teilen-Menü; mit PIN: falsche PIN öffnet
    nichts, richtige öffnet, Einstellungen bleiben gesperrt; Einstellungen entsperrt: keine Frage). Im Test ist die
    Zahl fest (`TestHurdleModule`).
- **Standard ist „Nur auf dem Gerät“.** Der KI-Import ist ab Werk aus. Damit er läuft, müssen *alle* zustimmen:
  Eltern-Einwilligung (eigener Erklärbildschirm), globaler Datenschutzmodus ≠ „nur lokal“, API-Schlüssel gesetzt und
  Import-Erlaubnis für das jeweilige Kind. Es gilt immer die strengere Einstellung (`ImportPolicy`, getestet).
- **Mit der Einwilligung wird „Nur Text“ vorausgewählt** (empfohlen): Fotos bleiben auf dem Gerät, nur der lokal
  erkannte und geschwärzte Text geht raus. „Geschwärztes Foto“ muss bewusst gewählt werden.
- **Cloud-Hinweise nach Kais Muster:** kurzer Satz in einfachen Worten, Wolken-Symbol, darunter „Mehr“ mit den
  Details, welche Daten wohin gehen. Beim API-Schlüssel steht klar, dass Daten an OpenRouter und den Modellanbieter
  gehen und deren Nutzungsbedingungen gelten (mit Links). Hinweisfarben: Info (grün), Cloud (gelb),
  Warnung/Datenverlust (rot).
- **Vorschau vor jedem Senden.** Der Nutzer sieht genau das, was gesendet wird (geschwärztes Bild oder Text), und
  kann selbst weitere Bereiche schwärzen.
- **Entity Extraction ersetzt durch lokale Regeln.** Die Vorgabe nennt ML Kit Entity Extraction. Diese Bibliothek
  lädt ihr Modell aus dem Netz nach und bringt WorkManager mit (zusätzlich `WAKE_LOCK`,
  `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`). Stattdessen erkennt `PiiDetector` E-Mail, URL, IBAN,
  Telefonnummer, Datum, Straße, PLZ+Ort sowie Werte hinter Labels wie „Name:“, „Klasse:“, „Schule:“ per Regeln –
  komplett offline, getestet. Nachteil: weniger robust bei ungewöhnlichen Formaten; die Vorschau mit manuellem
  Schwärzen fängt das ab.
- **Fotos werden nie auf den Speicher geschrieben.** Kamera-Aufnahmen bleiben im Arbeitsspeicher; der Upload ist ein
  neu kodiertes JPEG (≤ 1600 px, Qualität 85) ohne EXIF.
- **PIN:** 4–8 Ziffern, Argon2id (3 Iterationen, 19 MiB, Salt 16 Byte; Parameter stehen im gespeicherten Hash, damit
  sie später erhöht werden können). Nach 5 Fehlversuchen Sperre ab 30 s, verdoppelt bis max. 1 h. Der Elternbereich
  sperrt sich nach 60 s im Hintergrund und beim Verlassen.
- **PIN-Reset löscht alles** (Kai). Sonst könnte ein Kind die PIN zurücksetzen und mit der neuen PIN den KI-Import
  einschalten. Der Reset ist zweistufig bestätigt, beim Anlegen der PIN steht eine rote Warnung.
- **Biometrie nur `BIOMETRIC_STRONG`, ohne Geräte-PIN als Ausweichweg.** Kinder kennen oft die Bildschirmsperre des
  Familien-Tablets; die darf nicht in den Elternbereich führen. Beim Einschalten wird gewarnt, dass *jeder*
  registrierte Fingerabdruck entsperrt.
- **Secrets:** Tink-AEAD mit Keystore-Master-Key, Ablage in einer eigenen SharedPreferences-Datei, Schlüsselname als
  Associated Data. Kein `EncryptedSharedPreferences`. Der API-Schlüssel wird nie exportiert, nie geloggt; Release-Builds
  entfernen zusätzlich `Log.v/d/i` per R8.
- **Unverschlüsseltes `http://` nur im lokalen Netz** (localhost, private IP-Bereiche, `.local`, `.lan`) – für Ollama/
  LM Studio. Alles andere muss `https://` sein.
- **Backups:** `allowBackup=false`, `dataExtractionRules` schließen alles aus. Sichern nur über Export (SAF).

## KI-Anbindung (OpenRouter, gegen die Doku geprüft)

- **„Eigene KI-App (Abo)“ statt API (Kai, Dez. 2026).** Abos wie ChatGPT Plus oder Claude Pro enthalten keinen
  API-Zugang. Sich mit Abo-Zugangsdaten in die Web-Oberfläche einzuklinken verstößt gegen die Bedingungen der Anbieter
  und würde VoLab Passwörter verarbeiten lassen – ausgeschlossen. Stattdessen ein erlaubter Umweg:
  - Fünfter Dienst `AiProfile.APP`: kein Schlüssel, keine Adresse, kein Modell. VoLab baut selbst keine Verbindung
    auf. Vorschau und Schwärzung laufen wie immer; danach heißt der Knopf „Weiter zur KI-App“.
  - Schritt 1: Ein Elternteil gibt die PIN ein und wählt eine KI-App. Sie bekommt per `ACTION_SEND` das geschwärzte
    JPEG (über einen `FileProvider`, nur Lesezugriff für genau diese App, Ordner `cache/ai_share`, wird beim
    Schließen des Imports gelöscht) bzw. im Modus „Nur Text“ nur den erkannten Text – plus dieselben Regeln wie beim
    API-Prompt und die Bitte, JSON in einem Codeblock zu liefern. Die Anweisung liegt zusätzlich in der
    Zwischenablage, weil manche Apps beim Teilen eines Bildes den Text ignorieren.
    Kais Test zeigte: Das ist eher die Regel als die Ausnahme. Deshalb ist der Schritt jetzt nicht mehr zu übersehen:
    ein farbiger Kasten „Wichtig: Anweisung einfügen“ mit drei kurzen Schritten (lange tippen → Einfügen →
    Absenden), ein Toast über der geöffneten KI-App und nach der Übergabe „Anweisung nochmal kopieren“ (erst nach
    der PIN, weil die Anweisung im Text-Modus den erkannten Text enthält).
  - Schritt 2: Antwort kopieren und einfügen („Aus Zwischenablage einfügen“). `LlmJsonParser` liest auch Antworten
    mit Text um den Codeblock; danach die normale Prüf-Tabelle. Unlesbare Antwort → klare Meldung, nichts geht verloren.
  - **Nur KI-Apps:** ChatGPT, Claude, Gemini, Le Chat (Mistral), Perplexity – Paketnamen gegen Google Play
    geprüft. VoLab sieht nur diese Pakete (`<queries><package>` im Manifest, kein `QUERY_ALL_PACKAGES`) und zeigt eine
    eigene Auswahl statt des System-Teilen-Menüs; Messenger o. ä. sind so ausgeschlossen. Nicht aufgenommen:
    DeepSeek (kein Abo-Modell, Verarbeitung in China) und Microsoft Copilot (kein eigenes, stabiles Paket).
  - **Eltern-PIN:** Die meisten KI-Apps sind erst ab 13 bzw. 18 Jahren erlaubt, und eine Kinder-App soll Inhalte
    nur nach Elternsperre an fremde Apps geben. Die PIN entsperrt nur diese Übergabe, nicht den Elternbereich
    (`PinManager.lock()` direkt danach); Fehlversuche zählen für die normale Sperre.
  - Keine neue Berechtigung, keine neue Bibliothek (`FileProvider` ist Teil von androidx.core).

- **Ein Schlüssel pro KI-Dienst, Wechsel mit einem Tipp (Kai, Dez. 2026).** Anlass: Kai hat auf EUrouter
  umgestellt und einen Schlüssel gespeichert, aber den Dienst-Wechsel nicht extra gespeichert – der EUrouter-Schlüssel
  ging an OpenRouter und wurde abgelehnt. Zwei getrennte „Speichern“ für zusammengehörige Dinge waren irreführend.
  - Vier feste Dienste (`AiProfile`): OpenRouter, EUrouter, OpenAI, eigener Server. Jeder hat eigene Einstellungen
    (Modell, Datenschutz-Schalter; Adresse nur beim eigenen Server änderbar) und einen eigenen Schlüssel im
    `SecretStore` (`api_key_<dienst>`, verschlüsselt wie bisher, nie exportiert).
  - Die Auswahl ist eine Liste mit Radio-Knöpfen und gilt **sofort** (kein Speichern-Knopf). Jede Zeile zeigt, ob
    für den Dienst ein Schlüssel da ist. Darunter eine Karte „<Dienst> einrichten“ mit Hinweisen, Schlüssel und
    Verbindungstest – alles bezieht sich sichtbar auf genau diesen Dienst.
  - Modell (und Adresse) sind eingeklappt („Modell ändern“), weil die Voreinstellungen passen; dort gibt es einen
    eigenen „Übernehmen“-Knopf direkt bei den Feldern und den Hinweis „Noch nicht übernommen“. Der Datenschutz-Schalter
    bleibt immer sichtbar und gilt sofort.
  - Eigener Server braucht keinen Schlüssel mehr (lokale Server wie Ollama haben meist keinen); der Foto-Import ist
    dann ohne Schlüssel möglich. Bei den anderen Diensten bleibt der Schlüssel Pflicht.
  - Übernahme alter Einstellungen ohne Migration: Die alten Felder (`provider_base_url` …) und der alte Schlüssel
    (`api_key`) gehören dem Dienst, auf den die alte Adresse zeigt. Sie werden nur gelesen; beim nächsten Ändern des
    Schlüssels wandert er in den Platz des Dienstes.
  - „KI-Import ausschalten“ löscht alle gespeicherten Schlüssel.

- **EUrouter als zweiter Vermittler (Kai, Dez. 2026).** EUrouter (EUrouter B.V., Amsterdam) ist OpenAI-kompatibel
  wie OpenRouter, leitet aber nur an Anbieter mit Servern in der EU weiter. Geprüft gegen die Doku auf eurouter.ai
  (Quickstart, API-Referenz, Routing, AGB, Datenschutz, AV-Vertrag):
  - Base-URL `https://api.eurouter.ai/api/v1`, `Authorization: Bearer eur_…`. Erkennung wie bei OpenRouter über
    den Host (`eurouter.ai` und Subdomains, keine Look-alikes) → keine zusätzliche Einstellung, bestehende
    Konfigurationen bleiben gültig, keine Migration.
  - Eigener Dienst im Elternbereich mit eigenem Hinweis „Wohin gehen die Daten?“ (kurz + „Mehr“) und
    Links zu AGB/Datenschutz von EUrouter. Der Hinweis nennt offen, dass bei manchen Modellen die EU-Niederlassung
    einer US-Firma rechnet (GPT über Microsoft, Claude über Amazon).
  - Standardmodell `mistral-small-4`: Mistral (Frankreich), nur EU-Anbieter (Mistral, Aki, Regolo), liest Bilder,
    unterstützt strukturierte Ausgabe, günstig. Geprüft über die öffentliche Modell-Liste `GET /models`.
  - `provider: { data_collection: "deny", zdr: true }` wird auch an EUrouter geschickt (beide Felder dokumentiert).
    `require_parameters` **nicht**: EUrouter beantwortet unbekannte `provider`-Felder mit HTTP 400, und dieses Feld
    ist dort nicht dokumentiert. Unterstützt ein Modell kein JSON-Schema, greift der bestehende Zweitversuch.
  - Verbindungstest: `GET /key` (prüft den Schlüssel ohne Kosten) und `GET /models`.
  - Standard bleibt OpenRouter (frühere Vorgabe); EUrouter ist eine gleichwertige Wahl.
  - Nicht mit echtem Schlüssel getestet (keiner vorhanden). Unit-Tests gegen MockWebServer decken Anfrage und
    Verbindungstest ab.

- Die KI bekommt das Sprachpaar der Liste mit („source is in German, target is in Latin“). Neu im Prompt: Stehen
  nach dem Stichwort weitere Formen (Latein „amicus, -i m.“, „laudare, laudo, laudavi, laudatum“), kommt nur das
  Stichwort ins Wortfeld und der Rest unverändert in „Notizen“. So prüft die App beim Lernen das Stichwort, und
  die Formen bleiben sichtbar. Längenzeichen bleiben wie geschrieben.

- `provider: { data_collection: "deny", zdr: true }` ist Standard (abschaltbar in den Einstellungen, bei
  OpenRouter und EUrouter angezeigt). Bei strukturierter Ausgabe zusätzlich `require_parameters: true`, damit nur Anbieter
  gewählt werden, die das JSON-Schema wirklich unterstützen.
- Strukturierte Ausgabe über `response_format: { type: "json_schema", json_schema: { name, strict: true, schema } }`.
  Lehnt ein Endpunkt das ab, folgt automatisch ein zweiter Versuch mit reinem JSON-Prompting; der Parser ist
  tolerant (Code-Fences, nackte Arrays, abgeschnittenes JSON wird repariert).
- **Kein `temperature`-Parameter.** Reasoning-Modelle wie `gpt-5-mini` lehnen ihn ab. Zusammen mit
  `require_parameters: true` fand OpenRouter dann gar keinen Anbieter (HTTP 404 „No endpoints found that can handle
  the requested parameters“). Das war der Fehler beim ersten Test auf einem echten Gerät; der Verbindungstest hatte
  ihn nicht gezeigt, weil er keine echte Anfrage stellt. Schema und Prompt reichen für stabile Ausgabe.
- „No endpoints found … requested parameters“ führt jetzt zum Zweitversuch ohne strukturierte Ausgabe;
  „… data policy / ZDR“ zur Meldung „kein Anbieter erfüllt die Datenschutz-Anforderungen“.
- **Netzwerk komplett im Hintergrund.** Anfrage *und* Lesen der Antwort laufen auf dem IO-Thread, JPEG/Base64/JSON
  auf dem Default-Thread. Vorher wurde die Antwort auf dem UI-Thread gelesen; OpenRouter schickt die Kopfzeilen
  sofort und den Inhalt erst, wenn das Modell fertig ist → eingefrorene Anzeige und „App reagiert nicht“ (gefunden
  beim ersten Gerätetest, Regressionstest vorhanden).
- **Prompt: nichts hinzudichten.** Das Modell soll exakt abschreiben, nichts ergänzen oder vervollständigen und auch
  Rechtschreibfehler übernehmen (Anlass: aus „to experiance“ wurde „to experiance pleasure“). Ganz ausschließen
  lässt sich das bei KI nicht – deshalb gibt es immer den Prüfbildschirm vor dem Speichern.
- **Keine Lautschrift (Kai, Dez. 2026).** Zwei Ebenen: Der Prompt sagt der KI, Lautschrift (IPA in `/…/` oder
  `[…]`, Aussprache-Spalten) ganz wegzulassen. Weil sich Modelle nicht immer daran halten, filtert `Phonetics.strip`
  sie zusätzlich lokal aus Quelle, Ziel, Alternativen und Notizen. Entfernt wird nur eine Klammer bzw. ein
  Schrägstrich-Paar, das typische IPA-Zeichen enthält (ə, ɪ, ʃ, ˈ, ː …). „he/she“, „[informal]“ oder lateinische
  Längen wie „rēx“ bleiben stehen. Ein Eintrag, der danach leer ist (nur Lautschrift), wird verworfen.
- **Rechtschreibvorschläge (Kai).** Die KI schreibt exakt ab und liefert *zusätzlich* `sourceCorrection` /
  `targetCorrection`. Die App prüft jeden Vorschlag lokal (`SpellingGuard`): gleiche Wortzahl und jedes Wort nur
  wenige Buchstaben anders – sonst wird er verworfen. So kann ein Vorschlag nie Wörter hinzudichten. Vorschläge
  werden in der Prüf-Tabelle markiert und nur übernommen, wenn man auf „Übernehmen“ tippt (einzeln oder alle).
- **Technische Details unter „Mehr“.** Bei unbekannten Fehlern zeigen Import und Verbindungstest den HTTP-Code und
  die Fehlermeldung des Servers (max. 300 Zeichen, markierbar zum Kopieren). Es wird nichts geloggt und nie der
  Schlüssel oder Anfrageinhalt angezeigt.
- OpenRouter meldet Fehler teils mit HTTP 200 (`error` im Body oder in `choices[0]`) – wird erkannt.
- Fehlerzuordnung: 401 → Schlüssel ungültig, 402 → Guthaben, 403 → Schlüssel ungültig bzw. vom Anbieter blockiert,
  404 mit „model“ → Modell nicht gefunden, 429 → Ratenlimit (oder Guthaben, wenn „quota“ im Text), 408/504/524 →
  Zeitüberschreitung, 503 mit Routing-Hinweis → kein Anbieter erfüllt die Datenschutz-Anforderungen (mit Hinweis). Wiederholung bei
  Zeitüberschreitung/Ratenlimit/Serverfehler: 3 Versuche mit exponentiellem Backoff.
- **Verbindungstest ohne Nutzerdaten:** `GET /key` (OpenRouter und EUrouter, kostet kein Guthaben) und `GET /models` mit
  Prüfung, ob das Modell existiert.
- `HTTP-Referer`/`X-Title` werden nicht gesendet (optional, würden nur App-Infos an OpenRouter geben).
- **Abweichung von der Vorgabe:** `extract()` liefert `Result<Extraction>` statt `Result<List<VocabCandidate>>`, weil
  die erkannten Sprachen (`sourceLocale`/`targetLocale`) mitkommen müssen, um vertauschte Spalten zu erkennen.

## Lernen

- **Lern-Einstellung kompakt, „Los!“ immer sichtbar** (Kai): Der Start-Knopf (mit Anzahl der Wörter) sitzt in
  einer festen Leiste unten. So ist er ohne Scrollen erreichbar, egal was gewählt ist – auch bei vielen Lektionen
  oder großer Schrift (dann scrollen nur die Optionen). Reihenfolge und Richtung sind einzeilige Segment-Schalter,
  die Antwortarten Kacheln mit Symbol (zwei Reihen). Hinweise stehen klein darunter.
- **Karteikarte mit Wischgesten** (Kai):
  - Antippen oder seitlich wischen dreht die Karte um (3D-Drehung). Beim Wischen dreht sich die Karte direkt unter
    dem Finger mit (statt erst zur Seite zu rutschen und dann zu drehen – das sah nach Kais Test „hängend“ aus).
    Loslassen: ab 70° oder bei schnellem Wisch dreht sie fertig, sonst federt sie zurück. Danach: nach rechts wischen = „Ja!“, nach
    links = „Nein“. Die Karte kippt beim Ziehen, ein „Ja!“/„Nein“-Stempel und ein farbiger Rand blenden ein. Ab
    ~28 % der Breite fliegt sie raus, sonst federt sie zurück. Darunter ein kleiner Stapel für die nächsten Karten.
  - „Fast“ gibt es nur als Knopf. Ein dritter Wisch-Weg (nach oben) wäre schwer zu entdecken und würde mit dem
    Scrollen langer Karten kollidieren. Die drei Knöpfe bleiben als sichtbare und barrierefreie Alternative
    (zusätzlich Bedienhilfen-Aktionen für TalkBack).
  - Die Gesten liegen außerhalb der Dreh-Transformation, sonst wäre die Wischrichtung auf der Rückseite
    gespiegelt (im Test aufgefallen).

- **SM-2** hinter dem Interface `SrsScheduler` (FSRS später möglich). Noten: Nochmal/Schwer/Gut/Leicht.
- **Antwortprüfung** (`AnswerMatcher`): Groß/Klein, Satzzeichen, Akzente, ß→ss werden normalisiert; Artikel optional
  ignorierbar (auch englisches „to“); Alternativen in Klammern werden *vorher* entfernt, sodass bei „to go (went, gone)“
  nicht „gone“ als richtig zählt; Tippfehler-Toleranz nach Wortlänge (≤3: 0, ≤6: 1, ≤10: 2, sonst 3). Bei Sprache
  werden alle N-best-Ergebnisse geprüft; „Als richtig zählen“ ist immer möglich.
- **Kein Zeitdruck, keine Streaks, keine Benachrichtigungen.**

## Prüfen vor dem Speichern

- **Kompakte Tabelle** (Kai): Häkchen | Quellwort | Zielwort (Alternativen klein darunter), eine Zeile pro Vokabel.
  Antippen öffnet einen Dialog zum Bearbeiten, Verbinden mit der nächsten Zeile oder Löschen. „Spalten tauschen“
  sitzt als Symbol im Tabellenkopf. Duplikate und Rechtschreibvorschläge stehen klein unter dem Wort.

## Bildausschnitt

- **Ecken folgen dem Finger direkt** (Kai: „hakelig“). Vorher lief die Geste über `detectDragGestures`. Die Ecke
  bewegte sich erst nach der Touch-Schwelle (~8 dp) und wurde aus aufsummierten Schritten berechnet; nach einem
  Anschlag am Rand lag der Finger dann neben der Ecke. Jetzt: Reaktion schon beim Aufsetzen, absolute Position
  (Finger + fester Greif-Abstand, `moveHandle`, Unit-getestet), und nur die Rahmen-Ebene wird neu gezeichnet
  (eigener `graphicsLayer`), nicht das Foto.
- **Lupe:** Beim Ziehen einer Ecke zeigt ein Kreis über dem Finger den Bereich darunter 2,5-fach vergrößert, mit
  Rahmen und Fadenkreuz. Der Finger verdeckt sonst genau die Stelle, die man treffen will.
- **Fehler „nur das erste Verschieben klappt“ (Kai, Dez. 2026):** Der Rahmen lag in `remember(rect) { … }`. Nach
  jedem Loslassen meldet der Editor den Rahmen nach außen, dadurch entstand ein *neuer* Zustand. Die Gesten-Coroutine
  (nur am Layout geschlüsselt) schrieb aber weiter in den alten: Ab dem zweiten Ziehen bewegte sich ein unsichtbarer
  Rahmen, der sichtbare sprang erst beim Loslassen. Jetzt gibt es einen Zustand für die ganze Lebensdauer des Editors;
  Änderungen von außen (neues Foto, Drehen) werden nur übernommen, wenn kein Finger unten ist. Der UI-Test prüft
  den *gezeichneten* Rahmen während des zweiten Ziehens und beim zweimaligen Verschieben (der alte Test prüfte nur
  das Ergebnis nach dem Loslassen und konnte den Fehler deshalb nicht sehen).

## Selbst schwärzen

- **Eigener Vollbild-Editor (Kai: „Bild sehr klein, schwärzen schlecht und ungenau“).** Vorher wurde direkt auf der
  kleinen Vorschau gezeichnet, über `detectDragGestures`: Das Rechteck begann erst nach der Touch-Schwelle, also
  neben der Stelle, an der der Finger aufgesetzt hatte. Jetzt öffnet „Selbst schwärzen“ einen Editor, der den ganzen
  Platz nutzt:
  - Ein Finger zieht ein Rechteck. Es beginnt genau am Aufsetzpunkt, ohne Schwelle und ohne Verzögerung.
  - Eine Lupe über dem Finger zeigt die Ecke, die man gerade zieht (wie beim Zuschneiden).
  - Zwei Finger vergrößern (bis 6-fach) und verschieben. Kommt der zweite Finger während eines Rechtecks dazu, wird
    das Rechteck verworfen statt halb gezeichnet. „Ganzes Bild“ setzt den Zoom zurück.
  - Antippen einer erkannten Textzeile (dünn umrandet) schwärzt die ganze Zeile. Das ist genauer als jedes
    Zeichnen, denn die Zeilen-Box kommt aus der Texterkennung auf dem Gerät.
  - Rückgängig und Zurück/„Fertig“ führen zur Vorschau, die das Ergebnis zeigt, das gesendet wird.
- **Fehler beim ersten Versuch:** Beim Zoomen kamen mehrere Touch-Ereignisse vor der nächsten Neuzeichnung an, und
  jedes rechnete vom alten Zoom aus. Deshalb sammelt die Geste den Zoom jetzt lokal. Der UI-Test zoomt per Pinch
  und prüft, dass ein danach gezeichnetes Rechteck auf den richtigen Bildpunkten landet.

## Sprache (STT/TTS)

- **Latein** (Kai): Android hat weder eine Latein-Stimme noch eine Latein-Spracherkennung.
  - **Latein wird nicht vorgelesen** (`LanguageSupport.canSpeak`). Zuerst gab es die italienische Stimme als Ersatz;
    Kai hat das getestet und verworfen (Dez. 2026): Eine falsche Aussprache lehrt das Falsche, keine ist besser.
    Lautsprecher-Knöpfe fehlen bei lateinischen Wörtern (Vokabelliste, Karteikarte, Lernen), automatisches
    Vorlesen überspringt sie, die Lern-Einstellung sagt kurz, warum. Unter „Sprachpakete“ taucht Latein nicht auf.
  - Spracherkennung: Ein italienischer Erkenner macht aus Latein italienische Wörter, das ist unbrauchbar.
    Deshalb gibt es „Sprechen“ nur, wenn die Antwort in einer erkennbaren Sprache ist (also „Latein → Deutsch“), mit
    einem Hinweis, warum. „Hören & sprechen“ liest zusätzlich die Frage vor und fehlt deshalb bei Latein ganz.
    Eine gemerkte Sprech-Auswahl wird sonst auf Tippen/Karteikarte zurückgesetzt.
  - Längenzeichen (ā, ē …) zählen beim Prüfen nicht (war schon so, jetzt mit Test).

- **Spracherkennung zuerst auf dem Gerät** (API 31+ `createOnDeviceSpeechRecognizer`, ab 33 mit Modell-Check über
  das System). **Online-Erkennung nur nach ausdrücklicher Erlaubnis im Elternbereich** (Kai);
  während sie läuft, zeigt die App ein Wolken-Symbol. Tippen ist immer als Ausweg da.
- **Fehlerbehebung nach Test auf dem Pixel 10 Pro (Kai: Zuhören brach sofort ab):**
  - `EXTRA_PREFER_OFFLINE` wurde auch an den Online-Erkenner gegeben. Ohne installiertes Offline-Paket bricht der
    Dienst dann sofort ab. Jetzt nur noch beim Erkenner auf dem Gerät.
  - Statt „en“/„de“ bekommt der Erkenner volle Sprach-Tags („en-US“, „de-DE“). Gewählt wird bevorzugt aus der
    Liste, die der Dienst selbst meldet (Region des Geräts → übliche Region → irgendeine), sonst eine feste
    Standard-Region (`SpeechLocales`, Unit-getestet).
  - **Kein stilles Laden von Sprachpaketen mehr.** Vorher hat die App beim Üben heimlich `triggerModelDownload`
    angestoßen. Jetzt zeigt der Elternbereich (Datenschutz → Spracherkennung) je benutzter Sprache den Stand
    (bereit / fehlt – kann geladen werden / wird geladen / nicht möglich / keine Offline-Erkennung) und einen
    Knopf „Sprachpaket laden“. Begründung: Der Download kommt vom System (meist Google) und braucht Datenvolumen –
    das soll ein Elternteil bewusst auslösen, nicht das Kind nebenbei.
  - Fehlt nur das Paket und ist Online nicht erlaubt, sagt die App dem Kind genau das („Ein Elternteil kann es im
    Elternbereich laden“) statt einer allgemeinen Meldung.
  - Bei „Das hat nicht geklappt“ steht klein der Fehlercode mit Namen darunter (z. B. „Fehlercode 13
    (LANGUAGE_UNAVAILABLE)“), damit sich Probleme auf echten Geräten eingrenzen lassen.
- **Modus „Hören & sprechen“** (Kai): Das Gerät liest die Vokabel vor, hört danach automatisch zu und prüft die
  Antwort tolerant (wie im Sprechen-Modus). Richtig → nach 1,2 s nächste Karte. Falsch → die richtige Antwort wird
  vorgelesen, 2 s Zeit zum Lesen (und für „Als richtig zählen“), dann weiter.
  „Fast richtig“ (gelb) zählt als richtig, aber die richtige Antwort wird wie bei „falsch“ vorgelesen (Kai), damit
  das Kind die korrekte Form hört.
  Entscheidungen dazu:
  - Hört die App zweimal nichts, **pausiert** sie, statt die ganze Liste ohne Kind durchzulaufen.
  - Beim Verlassen der App (Hintergrund) pausiert sie ebenfalls – sie spricht und lauscht nie unsichtbar.
  - Pause-Knopf immer sichtbar; „Tippen statt Sprechen“ für die aktuelle Karte.
  - **Bildschirm bleibt an**, solange der Modus läuft (niemand tippt aufs Display). Sobald er pausiert, gilt wieder
    die normale Bildschirm-Zeit – liegt das Handy unbeachtet, geht es also trotzdem aus. Umgesetzt mit
    `View.keepScreenOn` (keine Berechtigung nötig, endet automatisch beim Verlassen des Bildschirms).
  - Geht Spracherkennung auf dem Gerät gar nicht, wechselt die Sitzung auf Tippen (wie im Sprechen-Modus).
  - Online-Erkennung gilt wie überall nur mit Eltern-Erlaubnis, mit Wolken-Symbol.
  - Vorlesen und Zuhören laufen über die Interfaces `Speaker` / `AnswerListener`, damit der Ablauf im UI-Test mit
    Fakes geprüft werden kann (kein echtes Mikrofon, kein Netz).
- **Vorlesen nur mit Offline-Stimmen.** Fehlt eine Stimme, gibt es einen Hinweis mit Link zu den
  System-Einstellungen.

## Spiele & Belohnungen

Ziel: Motivation ohne Druck (Families-Richtlinie, Kinder). Keine Bestenlisten, kein Vergleich mit anderen, nichts
geht verloren, keine Käufe, keine Benachrichtigungen.

- **Buchstabensalat** ist eine normale Antwortart: Buchstaben-Kacheln in die richtige Reihenfolge tippen (Tippen auf
  einen gesetzten Buchstaben nimmt ihn zurück). Zählt für das Lernsystem (SM-2). „Hilfe“ entfernt falsche Buchstaben
  ab dem ersten Fehler und setzt den nächsten richtigen; mit Hilfe zählt die Antwort als „fast richtig“. Wörter unter
  2 oder über 24 Buchstaben passen nicht als Salat → automatisch Tippen. Die Mischung ist nie die Originalreihenfolge.
- **Paare finden** und **Blitzrunde** sind *Spiele* und ändern das Lernsystem **nicht**. Begründung: Bei Zuordnen
  und Multiple Choice unter Zeitdruck wird Wiedererkennen geprüft, nicht Erinnern. Würden sie SM-2 bewerten, wüchsen
  Intervalle zu schnell. Gespielt werden darf immer, auch wenn nichts fällig ist. Sie werden trotzdem als Sitzung
  gespeichert (Modus `MATCH`/`BLITZ`) und zählen für Sterne, Serie und Sticker.
  - Paare finden: Runden mit 6 Paaren; in einer Runde kommt kein Wort und keine Antwort doppelt vor (sonst wäre die
    Zuordnung mehrdeutig). Fehlversuch = kurzes Wackeln, kein Punktabzug sichtbar.
  - Blitzrunde: 3-2-1, dann 60 s, 4 Antworten. Pausiert beim Verlassen der App. Verglichen wird nur mit dem eigenen
    Rekord. Am Ende eine Liste der verpassten Wörter.
- **Belohnungen werden berechnet, nicht gespeichert:** Sterne, Serie, Sticker und Garten ergeben sich aus den
  Sitzungen und dem Lernstand. Begründung: keine DB-Migration, nichts kann inkonsistent werden, und Backups
  enthalten alles automatisch.
- **Sterne pro Runde:** ≥ 90 % richtig → 3, ≥ 70 % → 2, sonst 1 (für jede Runde gibt es mindestens einen Stern).
  **Kurze Runden bringen weniger** (Kai, Dez. 2026: „Auszeichnungen verdient man sich zu leicht, besonders mit
  wenigen Wörtern“): unter 5 Antworten höchstens 1 Stern, unter 10 höchstens 2. Blitzrunde: ≥ 15 → 3, ≥ 10 → 2,
  ≥ 5 → 1. Verworfen: Tageslimit für Sterne – fühlt sich nach Strafe an.
- **Lernen vor der Zeit lässt Wörter nicht wachsen:** Eine richtige Antwort, bevor ein Wort fällig ist (z. B. die
  gleiche Lektion dreimal hintereinander), verlängert das SM-2-Intervall nicht mehr. Vorher wuchs ein Wort bei vier
  Runden am Stück auf 38 Tage – im Garten eine Blume nach fünf Minuten, und das Wort kam erst nach Wochen wieder,
  obwohl es nicht sitzt. Eine falsche Antwort setzt weiter zurück (das ist echte Information). Üben ist trotzdem
  jederzeit erlaubt und zählt für Sterne und Runden. Eine Blume braucht damit mindestens etwa drei Wochen.
- **Serie** (Tage in Folge) zählt, solange heute oder gestern gelernt wurde. Die längste Serie bleibt gespeichert,
  einmal erreichte Sticker bleiben für immer. Kein „Serie verloren!“-Hinweis, um keine Verlustangst zu erzeugen.
- **44 Sticker in 10 Familien** mit steigenden Zielen (Sticker-Album über das Pokal-Symbol beim Kind): Runden
  1/25/100/250; Sterne 25/100/300/750/1500; Tage in Folge 3/7/14/30/100/365; Lerntage 10/30/100/200/365;
  fehlerfreie Runden mit mind. 10 Wörtern 1/10/50; Blumen 1/10/25/100/250/500; richtige Antworten insgesamt
  100/500/1000/2500/5000/10 000; Blitzrunde 10/20/30; Paare finden 1/10/50; Buchstabensalat 1/10/50. Die großen
  Ziele dauern bei täglichem Lernen Monate bis ein Jahr – gewollt, damit es immer etwas zu erreichen gibt. Gesperrte
  Sticker zeigen den Fortschritt („72 von 100“). Ein Sticker = Familie + Ziel; der Beschreibungstext kommt als
  Plural aus der Familie, so braucht ein neuer Sticker nur Name, Symbol und Farbe. Neue Sticker erscheinen in der
  Zusammenfassung. Da Belohnungen berechnet werden, gelten die neuen Regeln auch rückwirkend: Wer vorher viele kurze
  Runden gespielt hat, hat jetzt weniger Sterne und evtl. einen Sticker weniger (vor dem Play-Release unkritisch).
- **Vokabel-Garten** (Blumen-Symbol auf der Sprachseite): jedes Wort ist eine Pflanze. Stufe nach SM-2-Intervall:
  nie geübt → Samen, ≤ 1 Tag → Keimling, ≤ 6 Tage → Pflänzchen, ≤ 20 Tage → Knospe, darüber → Blume. Ein Tropfen
  heißt „fällig“; „Jetzt gießen“ startet das Lernen. Gezeichnet mit Canvas, keine Bild-Bibliothek.
- **„?“-Knopf in Garten und Sticker-Album** (Kai, Dez. 2026: „wird eigentlich irgendwo erklärt, wie die
  Auszeichnungen und der Vokabelgarten funktionieren?“ – bisher nicht). Ein Dialog mit zwei Ebenen, wie bei den
  Cloud-Hinweisen: oben ein paar kurze Sätze für Kinder, darunter „Mehr“ mit den genauen Regeln für Eltern
  (Stufen-Grenzen, Wiederholabstände 1 → 6 → wachsend, was nicht zählt: Paare finden, Blitzrunde und Duell ändern
  den Garten nicht; vorzeitiges Üben verlängert nicht; nur verlassene Runden zählen nicht, „Beenden“ mittendrin
  schon; Sterne-Grenzen; Serie). Die Grenzen für Rundengröße und „fehlerfrei“ kommen als Formatargumente aus
  `Rewards`, damit Text und Regel nicht auseinanderlaufen. Verworfen: eine eigene Hilfeseite im Menü – dort sucht ein Kind nicht; das „?“ steht
  genau da, wo die Frage entsteht.

## Export / Import

- **ZIP mit `data.json`** (`schemaVersion`, migrierbar) plus eine CSV pro Lektion (mit BOM, damit Excel Umlaute
  richtig liest). Import mit Vorschau, „Zusammenführen“ (Duplikate per normalisiertem Quell- + Zielwort) oder
  „Ersetzen“ (ersetzt nur Lernende, nie Einstellungen oder Schlüssel). 50-MB-Grenze gegen Zip-Bomben.
- **CSV:** Semikolon, Kopfzeile `source;target;alternatives;notes` (deutsche Spaltennamen werden beim Import auch
  erkannt), Alternativen mit ` | ` getrennt, RFC-4180-Quoting. Felder werden beim Import getrimmt.

## Tests

- **Unit-Tests (304 `full`, 274 `offline`):** SM-2, Antwortprüfung, LLM-JSON-Parser (inkl. kaputtem/abgeschnittenem JSON), OpenAI-Client
  mit MockWebServer (DNS umgebogen auf localhost, kein echtes Netz), ImportPolicy, BaseUrlPolicy, CSV, PII-Erkennung,
  Review-Logik, PIN-Sperrlogik, Backup-Roundtrip (Robolectric + In-Memory-Room), Backup-Migration,
  Migrations-Abdeckung, Sterne/Serie/Sticker, Buchstabensalat, Paare-Runden, Lautschrift-Filter, Zoom-Umrechnung
  des Schwärz-Editors, Layout-Analyse und Spaltenzuordnung (OCR-Fixtures), Flavor-Prüfungen (kein INTERNET, kein
  OkHttp im `offline`-Build), Netz-Wächter. Duell (Addendum 02): jeder Modus (Punkte, Gleichstand, Ende,
  Sperre, Fairness-Fenster, Zeitablauf, verdeckte Memory-Karten), Ausgleich, Protokoll (Roundtrip, fremde Version,
  kaputt, zu groß, abgeschnitten, falsche Reihenfolge), Prüfung empfangener Daten, Nur-lokal-Regel (Internet-Adressen
  werden abgelehnt), Uhrenabgleich, und Host + Gast über echte Sockets auf 127.0.0.1 (ganzes Spiel, Revanche,
  Abbruch + Wiederverbinden, Gast kommt nicht zurück, Verlassen, Ablehnen, besetzt). Teilen: Base45 (RFC-Beispiele),
  QR-Stücke in beliebiger Reihenfolge, fremde/kaputte Codes, Zip-Bombe, zu groß, echte QR-Bilder (ZXing schreibt und
  liest zurück, Version ≤ 20), Prüfung empfangener Pakete, Speicherplan (Tausch, Doppelte, gleichnamige Listen) und
  ein Sender mit zwei Empfängern über Loopback (an alle, an einen, Sender geht, falsche Version). KI-Vorschläge:
  Themen-Regeln (ein Wort, Länge, nur Buchstaben, Anweisungsversuch), feste Anweisung, Filter (Sperrliste ganze Wörter,
  Doppelte, Ziffern/Links, Obergrenze), Runden auf dem Gerät (10er-Schritte, Abbruch ohne Neues, kaputte Antworten)
  und die Online-Anfrage (nur Anweisung + vier Werte, strukturierte Ausgabe, Privatsphäre-Weiterleitung).
  KI-Schlüssel per QR: Hin und zurück, nur Dienste mit Schlüssel, kaputte/fremde Codes, Vokabel- und
  Schlüssel-Codes getrennt, Maskierung (auch `toString` verrät den Schlüssel nicht).
  App-Sprache (Robolectric): Gerät Deutsch/Österreich → Deutsch, Französisch/Englisch → Englisch.
  Synchronisation: Zusammenführen (kommutativ/assoziativ/idempotent mit Zufallsdaten, späterer Stempel gewinnt,
  Löschen endgültig, Kinder gelöschter Eltern), lokale Änderungen (Uhr geht nach, unveränderte Felder behalten ihren
  Stempel), Verschlüsselung (falscher Schlüssel, veränderte Bytes, vertauschter Dateiname, fremde Datei),
  Wiederherstellungscode (Tippfehler) und Verbindungs-Code (`toString` ohne Passwort); Engine mit 2–3 simulierten
  Geräten (Robolectric-Room + WebDAV im Speicher): zweites Gerät holen, Änderungen in beide Richtungen, Löschen
  gegen Bearbeiten, neueste Wiederholung, Zusammenlegen beim Verbinden, drei Geräte gleich, kein Upload ohne
  Änderung, Fehler (Schlüssel, Passwort, Ordner, http, kein Netz) ohne Reste, dieselbe Person nicht doppelt, keine
  Geheimnisse und keine Geräte-Schalter in den Dateien, Beenden; WebDAV-Client gegen MockWebServer (PROPFIND,
  Anmeldung, Fehlercodes, kaputtes XML, http außerhalb des Heimnetzes, `../`, Umleitung auf eine Anmeldeseite wird nicht verfolgt, Unterordner-Liste),
  IServ-ähnlicher Server (Unterordner werden vorgeschlagen, der gewählte funktioniert). Sicherung: Sync-Adresse, Benutzer und
  Ordner reisen mit (nie Passwort/Schlüssel), werden zum Hinweis, unplausible Einträge verworfen; Wiederherstellen
  mit Code nach Sicherung ohne Doppelte, gescheitertes Wiederherstellen behält den Hinweis.
- **Instrumentierte Tests (59):** Room-Migration gegen exportierte Schemas; UI: Onboarding (PIN + erstes Kind,
  PIN-Abweichung), PIN-Sperre (falsch → Meldung, richtig → Elternbereich), Lernsitzung (Tippen → richtig →
  Zusammenfassung), Import-Review per CSV (Duplikat wird ausgeschlossen, nur neue Wörter gespeichert),
  Offline als Standard und Online-Wahl beim Import (3 Fälle), Offline-Foto-Import mit echtem ML Kit (Bild →
  Spalten → Prüfen → Speichern), Onboarding ohne PIN, PIN entfernen, Zeile in der Prüf-Tabelle bearbeiten, „Hören & sprechen“ (richtig/falsch/
  fast richtig/nichts gehört/Sprachpaket fehlt), Sprachpaket-Status und -Download im Elternbereich, Latein in der
  Lern-Einstellung, Bildausschnitt (Ecke folgt dem Finger, auch bei kleinsten Bewegungen), Schwärz-Editor (Rechteck ab Aufsetzpunkt,
  Zeile antippen, Pinch-Zoom), Karteikarte per Wischen, „Los!“ ohne
  Scrollen sichtbar, Buchstabensalat, Paare finden, Blitzrunde, Garten + Sticker-Album, ein Schlüssel pro KI-Dienst (speichern, wechseln, beide bleiben erhalten), „Eigene KI-App“ (falsche PIN →
  nichts passiert, richtige PIN → Übergabe an Gemini abgefangen, Antwort einfügen → Prüfen → Speichern; braucht
  ein Emulator-Image mit Gemini), Duell als Host (Anfrage annehmen, spielen, gewinnen, Revanche, Verlauf) und als Gast
  (Spiel in der Liste, spielen, Vokabeln speichern) – das andere Gerät läuft dabei im Test über Loopback. Teilen:
  QR-Code wird angezeigt, Empfangen ist ohne Import-Erlaubnis versteckt, mehrere QR-Codes über eine Fake-Kamera
  (umgedrehte Richtung, Doppelte, gleichnamige Liste), Empfang vom „Lehrer-Tablet“ im WLAN (neue Sprache), Senden an
  zwei Geräte, „Als Bild teilen“ (Teilen-Dialog bekommt alle PNGs; echtes ML Kit liest sie zurück) und „Aus Bildern
  lesen“ (Foto-Auswahl gestubbt, echte PNGs, echtes ML Kit, gespeichert). KI-Vorschläge mit Fake-Online-KI:
  offline ausgegraut, Thema mit Leerzeichen abgelehnt, zu lang abgelehnt (nichts gesendet), Anfrage mit Klasse, Anzahl
  und Thema übergeben, Schimpfwort herausgefiltert, vorhandenes Wort markiert, Speichern in neue Liste „Bauernhof“.
  KI-Schlüssel per QR: Weitergeben ohne Einwilligung zeigt den Code und speichert nichts; Empfangen lehnt einen
  Vokabel-Code ab, speichert den Schlüssel für EUrouter und wählt den Dienst aus. App-Sprache umschalten:
  Deutsch → Texte deutsch, English → englisch, „Wie am Gerät“ → keine eigene Sprache mehr gespeichert.
  Synchronisation: Migration 2 → 3 (eindeutige uids, Daten bleiben) und 3 → 4 (Sync-Hinweis); neu einrichten →
  Wiederherstellungscode → Status; Lernende per Verbindungs-QR-Code von einem „anderen Gerät“ holen (fremder Code
  abgelehnt, Wörter da); nach einer Sicherung wiederherstellen (Adresse und Benutzer vorausgefüllt).
  Hilt-Testmodule ersetzen DB (in-memory), KI (Fake), die Duell-Suche (im Speicher statt NSD), den QR-Scanner und
  den WebDAV-Server (im Speicher).
- **Nicht automatisiert:** Kamera-Import und echte Schulbuchfotos (System-UI, Kamera-Hardware) – manuell testen, siehe
  DEVELOPMENT.md.

## Audit Dez. 2026

Ein externes Code-Audit (nur gelesen, nicht ausgeführt) fand 2 schwere, 13 mittlere und gut 30 leichte Punkte. Alle
schweren und mittleren wurden im Code nachvollzogen; Kai hat am 23.12.2026 die Behebung in sieben Paketen
freigegeben. Hier steht, was wie behoben wurde und warum.

### Paket 1 – Import und KI-Vorschläge

- **Bearbeiten behält die Kennzeichnung (S2).** Dubletten-Prüfung und Spaltentausch bauten den Prüf-Schritt neu und
  verloren dabei, woher die Wörter kamen (KI-Vorschlag, Offline-Scan, Spaltenzuordnung). Damit verschwanden Warnhinweis
  und „Wort melden“. Jetzt ändern sie nur die Zeilen; beim Tausch wird die Spaltenzuordnung mitgetauscht.
- **Wortfilter pro Sprache (M13).** Die Sperrliste galt für alle Sprachen gleichzeitig und warf normale Wörter raus
  („dick“ = deutsch, „sex“ = lateinisch sechs, „retard“ = französisch Verspätung). Jetzt wird jede Seite nur mit der
  Liste ihrer Sprache geprüft; wenige Schimpfwörter gelten überall. Im Prüf-Schritt steht, wie viele Vorschläge der
  Filter aussortiert hat – vorher verschwanden sie ohne Hinweis.
- **Keine Weiterleitungen beim KI-Dienst (L2).** OkHttp entfernt bei einer Weiterleitung zu einem anderen Server zwar
  den Schlüssel, schickt Foto oder Text aber mit. Weiterleitungen werden nicht mehr befolgt (wie schon bei WebDAV).
- **Retry-After wird beachtet.** Verlangt der Dienst bei 429 eine Wartezeit, wartet VoLab so lange (statt der eigenen
  kurzen Pause); bei mehr als 20 Sekunden gibt es gleich die Meldung „zu viele Anfragen“.
- Abbrechen zeigt keinen Fehler mehr (L20); ein laufender Verbindungstest wird beim Wechsel von Dienst, Einstellung
  oder Schlüssel abgebrochen, sein Ergebnis erscheint nicht mehr beim falschen Dienst (L23).

### Paket 2 – Lokale Server über http (S1, L1)

- **Problem:** Ollama, LM Studio und WebDAV im Heimnetz über http:// waren erlaubt und beworben, aber Android blockiert
  unverschlüsselten Verkehr ohne Freigabe im Manifest. Die Eltern sahen nur „kein Netz“.
- **Lösung in zwei Stufen:** `network_security_config.xml` erlaubt http für die App (Android kann das nicht auf
  private IP-Bereiche beschränken). Die Beschränkung macht VoLab selbst:
  1. `BaseUrlPolicy` prüft die Adresse als Text. Korrigiert (L1): `192.168.0.1.evil.com` galt als lokal, weil
     Nicht-Zahlen-Teile ignoriert wurden; jetzt müssen alle vier Teile Zahlen sein. Neu: IPv6 `::1`, `fe80::/10`,
     `fc00::/7`.
  2. `CleartextGuard` (OkHttp-Netzwerk-Interceptor, KI und WebDAV) prüft beim Verbinden die wirklich verwendete
     IP-Adresse, also nach DNS. Ist sie nicht privat, wird abgebrochen, bevor etwas gesendet wird. Damit fallen auch
     Namen wie „nas.local“, die auf einen öffentlichen Server zeigen, und DNS-Rebinding.
- **Hinweis unter dem Adressfeld** (Kai): Bei http:// steht in Rot, dass Daten unverschlüsselt übertragen werden –
  bei der KI Fotos, Texte und Schlüssel, bei WebDAV Benutzername und Passwort (die Lerndaten bleiben
  Ende-zu-Ende-verschlüsselt).
- Verworfen: http ganz streichen – Ollama und LM Studio bieten von sich aus kein HTTPS, das wäre für Eltern mit
  eigenem Rechner das Aus der lokalen KI.

### Paket 3 – Duell und Teilen

- **Ergebnis und Ansicht vom Host werden geprüft (M1).** Das Spiel-Setup wurde schon geprüft, Spielansicht und Ergebnis
  nicht: Ein Ergebnis ohne Spieler ließ die App des Gastes abstürzen. `SetupValidator.validResult/validView` verlangen
  genau zwei Spieler, halten Zahlen und Listen in Grenzen und bereinigen Texte; was nicht darstellbar ist, beendet das
  Spiel sauber mit „Protokollfehler“.
- **Kein Speicher-Fluten aus dem WLAN (M2).** Pro Verbindung höchstens 256 wartende Nachrichten, sonst wird getrennt.
  Wer sich mit einem Host (Duell, Teilen) verbindet, darf nur Nachrichten bis 16 KB schicken – Gäste senden nur kurze
  Nachrichten. 1 MB gilt weiter in die andere Richtung, also nur von einem Host, den das Kind selbst gewählt hat.
- **Ergebnis bleibt, wenn die Gegenseite geht (M9).** Punktestand und „Vokabeln speichern“ bleiben stehen, darüber
  „X hat das Spiel beendet“; Revanche und neues Spiel verschwinden.
- **Abgebrochene Anfragen (M10).** Bricht der Gast während der Anfrage ab, wird die Verbindung jetzt geschlossen (sie war
  noch nicht als Spielverbindung gespeichert). Verlässt der Host das Spiel während einer offenen Anfrage, verabschiedet
  er sich; der Gast sieht „hat das Spiel beendet“ statt endlos zu warten.
- **Abschied beim Schließen (L14, L15).** Beim Schließen des Bildschirms war die Coroutine zum Senden schon beendet;
  die Gegenseite wartete bis zu 30 s. Jetzt schickt die Verbindung ein letztes „Tschüss“ aus einem eigenen Scope
  (höchstens 1 s). Beim Teilen wird ein Empfänger, der ohne Antwort geht, auch nach dem Senden als „gegangen“
  angezeigt.
- Zu große Auswahl fürs WLAN wird vorher gemeldet (L16); „zu wenige verschiedene Wörter“ statt eines Start-Knopfs ohne
  Wirkung (L19); Eingaben überstehen das Drehen (L25); das Display bleibt im Duell und während der QR-Codes an (L26);
  TalkBack-Texte im Duell übersetzt, die Zahlwörter der Eltern-Hürde in der App-Sprache (L28).

### Paket 4 – Sync

- **Ältere Versionen löschen keine neueren Daten (M7).** Konnte diese Version einen Lernstand oder eine Sitzung nicht
  lesen (eine neuere VoLab schreibt andere Werte), fehlte er lokal und galt beim nächsten Abgleich als gelöscht –
  endgültig, auf allen Geräten. Jetzt zählt `SyncCodec.foreign` solche Datensätze und `withLocal` lässt sie stehen.
  Unbekannte Unterwerte in einem Feld (z. B. ein neues Feld im Lernstand) bleiben erhalten, wenn diese Version das
  Feld schreibt. Unbekannte Datensatzarten waren schon sicher (sie sind nie „live“), eine neuere Dateiformat-Version
  wird schon abgelehnt („bitte aktualisieren“). Damit darf eine künftige Version neue Werte einführen.
- **„Synchronisation beenden“ (M6).** Vorher wird noch einmal abgeglichen; klappt das nicht, ändert sich nichts und es
  gibt „Trotzdem beenden“. **Geändert:** Die Datei dieses Geräts bleibt im Speicher (verschlüsselt). Jedes Gerät
  schreibt nur seine eigene Datei; wird sie gelöscht, gehen Änderungen verloren, die die anderen noch nicht abgeholt
  haben – ein letzter Abgleich hilft dagegen nicht. Erneutes Einlesen der Datei ändert später nichts mehr.
- **Halber Beitritt (L17).** Klappt beim Verbinden eines vorhandenen Lernenden der erste Abgleich nicht (Netz weg),
  bleibt die Anmeldung mit Fehlermeldung bestehen und der nächste Abgleich macht weiter. Vorher blieben die
  übernommenen Kennungen ohne Anmeldung zurück.
- **Nur beendete Runden werden abgeglichen (L21).** Laufende oder verlassene Runden gehören nicht in den Lernverlauf;
  ein Abgleich löscht eine laufende Runde auch nicht mehr. Beim App-Start werden verlassene Runden (älter als 6 h)
  gelöscht – sie zählten ohnehin für nichts.
- **Löschen erklärt den Sync (M5).** „Lernende löschen“ und „Alle Daten löschen“ sagen bei Synchronisation, dass die
  anderen Geräte und der Speicher (verschlüsselt) ihre Daten behalten. Automatisch auf dem Server löschen wäre falsch:
  die anderen Geräte sollen weiterlernen können.

### Paket 5 – Elternschutz

- **Fingerabdruck an einen Schlüssel gebunden (M3).** Vorher reichte jeder auf dem Gerät gespeicherte Finger; ein
  Kind, das die Displaysperre kennt, konnte den eigenen Finger hinzufügen. Jetzt hängt das Entsperren an einem
  Keystore-Schlüssel, den Android beim Hinzufügen eines Fingers/Gesichts ungültig macht
  (`setInvalidatedByBiometricEnrollment`). Dann ist das Entsperren per Fingerabdruck aus, der PIN-Bildschirm sagt
  warum, und Eltern schalten es mit der PIN wieder ein.
- **PIN vor Kopplungs-QR und Wiederherstellungscode (M4).** Beide zeigen Zugangsdaten und Schlüssel (oft den
  Schul-Login). Die PIN wird auch bei offenem Elternbereich noch einmal abgefragt (`rememberParentHurdle(always =
  true)`); ohne PIN die Zahlen-Prüfung. Die Hürde lässt einen offenen Elternbereich dabei offen.
- **Sperrzeit unabhängig von der Uhr (L3).** Innerhalb desselben Gerätestarts zählt die Zeit seit dem Start
  (`elapsedRealtime`), die man nicht verstellen kann. Nach einem Neustart bleibt nur die Uhrzeit – bewusst
  hingenommen (Neustart plus Uhr verstellen ist Aufwand, und Wartezeiten sind höchstens 1 h).
- **Unlesbare PIN (L4).** Verliert der Keystore den Schlüssel, passt keine PIN mehr. Statt „falsche PIN“ und
  wachsender Wartezeit sagt VoLab das und verweist auf Fingerabdruck oder „PIN vergessen“.
- **Sperre bei Inaktivität (L5).** Nach 5 Minuten ohne Berührung sperrt sich der Elternbereich (im Hintergrund wie
  bisher nach 1 Minute).
- **Geheimnisse nicht im gespeicherten Bildschirmzustand (L6).** PIN-Eingaben und der KI-Schlüssel stehen nur im
  Speicher (`remember` statt `rememberSaveable`); beim Drehen sind sie neu einzugeben. Die Eingabe des
  Wiederherstellungscodes ist gegen Bildschirmfotos gesperrt.
- **Löschen durch Kinder** (Kai): Sprachen und Listen löschen nur nach der Eltern-Hürde – mit Sync ist das auf allen
  Geräten endgültig. Einzelne Wörter bleiben frei löschbar (Tippfehler korrigieren gehört zum Lernen).
- **Duellwörter speichern** (Kai) ist ein Import: Der Knopf erscheint nur, wenn der Import für das Kind erlaubt ist.

### Paket 6 – Robustheit und Kleinigkeiten
- **Doppeltipp (M8).** Speichern (Import, Empfangen, Duellwörter), „Weiter“ in der Lernrunde und „Spiel anlegen“ im
  Duell laufen je nur einmal, auch bei schnellem Doppeltipp. Sonst entstanden doppelte Wörter oder doppelte Runden.
- **Garten im Dunkelmodus (M11).** Die Pflanzenkarten bleiben hell (die Pflanzen sind dafür gezeichnet), die Schrift
  darauf ist jetzt fest dunkel statt der hellen Dunkelmodus-Schrift.
- **Duell mit großer Schrift (M12).** Der Frage- und Antwortbereich scrollt, statt die Antworten abzuschneiden.
- **Export nach Prozessende (L12).** Welches Kind exportiert wird, steht im gespeicherten Zustand. Beendet Android
  die App, während die Dateiauswahl offen ist, wird sonst „alle“ exportiert.
- **Bilder teilen bei vollem Speicher (L13)** zeigt einen Hinweis statt abzustürzen.
- **Blitz-Countdown (L18).** Verlässt man die App während des Countdowns, wartet er und beginnt bei der Rückkehr
  wieder bei 3. Ein Pause-Knopf im Countdown wäre nötig gewesen, wenn er einfach angehalten hätte; so bleibt der
  Countdown-Bildschirm wie er ist.
- **Kind löschen (L22)** entfernt auch seine Einträge in der Duell-Liste.
- **Sprache verschwindet (L24).** Wird die offene Sprache anderswo gelöscht (z. B. durch Sync), geht die Seite
  zurück statt leer zu bleiben; eine neue Liste in eine gelöschte Sprache stürzt nicht ab.
- **Einrichtung nur einmal (L27).** Nach dem Kind-Schritt gilt die Einrichtung als erledigt. Beendet Android die App
  während der (freiwilligen) PIN-Schritte, startet sie nicht noch einmal von vorn und legt das Kind nicht doppelt an.
- **Kamerafoto (L29)** wird zuerst verkleinert und dann gedreht, beides nicht im Hauptthread (kein Ruckeln).
- **Größengrenzen (L8).** CSV höchstens 5 MB (und Einlesen außerhalb des Hauptthreads). Antworten vom KI-Anbieter
  höchstens 2 MB, WebDAV-Ordnerlisten 2 MB, Sync-Dateien wie bisher 32 MB – jetzt auch ohne Content-Length-Angabe.
- **Cache aufräumen (L10).** Beim Start werden Dateien im App-Cache gelöscht, die älter als 1 Stunde sind (QR-Bilder,
  geschwärztes Foto für die KI-App). Neuere bleiben, damit ein laufendes Teilen nicht abbricht.
- **Schwärzen: zweiteilige Feldnamen.** „First name:“, „Last name :“ usw. werden jetzt erkannt (die Texterkennung
  liefert einzelne Wörter).

### Paket 7 – Aufräumen und CI
- **Toter Code entfernt:** ungenutzte Repository- und DAO-Funktionen (`disableAllOnlineImports`, `observeBatch`,
  `getBatch`, `getVocab`, `observeRecentSessions`), `SyncState.latest()`, `PinManager.isOpen()`,
  `cardColorsElevated`, `learnerIdFlow`, `ImportSource.TEXT`, `peerName()`, `correctCount`, `Handicap.any`,
  `DuelConnection.remoteAddress`, `ClockSync.Sample.rtt`, `MatchResult.matchedExpected`, `QrImages.clear()` und die
  Texte `key_title`, `learn_did_you_know`, `review_merge`. Ungenutzte Felder im Duell-Protokoll bleiben: Sie zu
  entfernen würde ältere Geräte im Duell inkompatibel machen, und sie kosten nichts.
- **Bibliotheken entfernt:** turbine und room-testing (nur Unit-Tests, dort ungenutzt; die Gerätetests behalten
  room-testing für den Migrationstest), hilt-navigation-compose (`hiltViewModel` kommt aus
  hilt-lifecycle-viewmodel-compose), compose-ui-tooling/-preview (keine `@Preview`), und der ungenutzte Katalogeintrag
  material-icons-core. Weniger Code im APK und weniger Abhängigkeiten, die man prüfen muss.
- **Veraltete Kommentare** in `Features.kt` und `build.gradle.kts`: Auch die Offline-Variante hat INTERNET (für Duell
  und WLAN-Teilen im Heimnetz).
- **CI (L30–L32):** Actions sind auf Commits festgelegt (Kommentar mit Version), `permissions: contents: read`, die
  Gradle-Verteilung wird per SHA-256 geprüft, ein unsignierter Release-Build prüft R8 mit, und die aapt2-Prüfung der
  Offline-Variante schlägt fehl, wenn aapt2 selbst scheitert.

### Bewusst nicht behoben
- **L7 – Gerätenamen im WLAN.** Ein Gerät im WLAN kann sich jeden Namen geben und so einen anderen Eintrag nachahmen.
  Ohne Konten oder Server lässt sich das nicht verhindern. Gefundene Namen werden jetzt bereinigt (keine Steuer- und
  Richtungszeichen, höchstens 40 Zeichen), und Duell wie Teilen bestätigt man auf beiden Geräten. Dass Gerätename und Listentitel im WLAN sichtbar sind, steht in der
  Datenschutzerklärung.
- **L9 – Formeln im CSV-Export.** Ein Schutz müsste Zellen, die mit `=`, `+`, `-` oder `@` beginnen, verändern. Das
  träfe echte Vokabeln wie „-heit“ oder „+1“, und beim Wiedereinlesen käme etwas anderes heraus. Das Risiko ist bei
  Vokabellisten klein (Tabellenprogramme fragen vor externen Inhalten nach).
- **L8 – Zeichensatz.** CSV wird weiter nur als UTF-8 gelesen (so schreibt VoLab sie auch). Die Größengrenze aus
  Paket 6 gilt.

## Release-Fehler: ML Kit im verkleinerten Build (Dez. 2026, 1.0.3)
Auf einem Pixel 9a meldete die lokale Texterkennung „Das Foto konnte nicht gelesen werden“, und der QR-Scanner
stürzte ab (Vokabeln empfangen, Kind übertragen). Ursache: ML Kit findet seine Komponenten über das Manifest und
legt sie per Reflection an. R8 hat im Release-Build deren leere Konstruktoren entfernt; Debug-Builds werden nicht
verkleinert, darum fiel es auf den Testgeräten (Debug) nicht auf. Betroffen waren alle bisherigen Release-Builds
(Play und GitHub-APKs).
- **Behebung:** Keep-Regel für alle `com.google.firebase.components.ComponentRegistrar` mit Konstruktor
  (`proguard-rules.pro`). Geprüft mit dem signierten Release-APK auf dem Emulator: QR-Scanner öffnet, ein Testbild
  mit vier Wortpaaren wird offline richtig erkannt.
- **Damit es nicht wiederkommt:** Die CI prüft nach dem Release-Build, dass jeder ML-Kit-Registrar aus dem Manifest
  in `seeds.txt` mit Konstruktor steht.

## Anleitung im Elternbereich (Dez. 2026)
Kai wollte eine vollständige Hilfe für Eltern, die keine Technik-Erfahrung haben, als letzten Eintrag im Elternbereich.
- **In der App, ohne Internet**, Deutsch und Englisch wie alle Texte (`manual_*` in `tools/strings_src.py`). Eltern
  werden mit „Sie“ angesprochen (die Kinder-Oberfläche bleibt beim „du“). Keine Fachwörter; wo sie nötig sind
  (API-Schlüssel, WLAN, WebDAV), erklärt ein Halbsatz sie.
- **Kapitel zum Aufklappen**, immer nur eines offen: So bleibt die Seite kurz, und man findet das Thema über die
  Überschriften. Jedes Kapitel beginnt mit dem Zweck, dann folgen Schritte („So geht's“).
- **Passend zur Variante:** Ohne Sync fehlt das Sync-Kapitel, ohne Duell das Duell-Kapitel; in der Offline-Variante
  erklärt das KI-Kapitel nur den Weg über eine KI-App (dort gibt es keinen API-Schlüssel).
- **Fragen für Erwachsene** hat ein eigenes Kapitel (Kai): wann PIN, Fingerabdruck oder Zahl abgefragt werden und
  warum – Kinder sollen allein lernen können, ohne versehentlich Daten zu senden, Geld auszugeben, zu löschen oder
  die App zu verlassen; Letzteres verlangt auch Google Play für Kinder-Apps.
- **Bezeichnungen stimmen mit der App überein:** Beim Schreiben wurde jede Bezeichnung in Anführungszeichen gegen die
  echten App-Texte geprüft.

## Sticker als Abzeichen auf dem Avatar (Dez. 2026)

Kai: Ein Kind soll eine seiner Auszeichnungen als Abzeichen auf seinen Avatar setzen können, auch im Duell sichtbar.

- **Bedienung:** Im Sticker-Album auf einen eigenen Sticker tippen → Dialog mit Vorschau des Avatars → „Auf meinen
  Avatar“ bzw. „Vom Avatar nehmen“. Gesperrte Sticker lassen sich nicht antippen. Immer nur ein Abzeichen. Keine Frage
  für Erwachsene: Es verlässt nichts das Gerät (außer im Duell, s. u.) und kostet nichts.
- **Anzeige:** Kleiner Kreis unten rechts am Avatar (40 % der Avatargröße, weißer Ring, Farbe und Symbol des Stickers),
  überall, wo der Avatar des Kindes erscheint. Rein dekorativ wie der Avatar selbst (keine Ansage für Bildschirmleser);
  im Album sagt die Zelle „Auf deinem Avatar“.
- **Speicher:** Neue Spalte `learner.badge` (Name des Stickers, NULL = keins), Datenbank-Version 5, MIGRATION_4_5 fügt nur
  die Spalte hinzu. Gespeichert wird der Name, nicht die Position im Enum, damit neue Sticker die Zuordnung nicht verschieben.
- **Sicherung und Sync:** Das Abzeichen reist mit (optionales Feld `badge`, ältere Versionen ignorieren es, kein
  Schema-Wechsel). Im Sync wird auch „kein Abzeichen“ übertragen, damit das Abnehmen ankommt. Ein Name, den diese
  Version nicht kennt (von einer neueren VoLab), wird unverändert gespeichert und nur nicht gezeichnet – würde er
  verworfen, schickte der Sync die Änderung zurück und überschriebe die Wahl auf dem neueren Gerät.
- **Duell und Teilen im WLAN:** `Hello` hat das optionale Feld `badge` (nur der Sticker-Name, kein Text, nichts
  Persönliches). Ältere Versionen senden und lesen es nicht, daher keine Protokollversion. Empfangene Namen werden nur
  angezeigt, wenn diese Version den Sticker kennt.
- **Nicht mehr erreicht:** Sticker für Blumen können verschwinden, wenn Wörter gelöscht werden. Öffnet das Kind das
  Album und das getragene Abzeichen ist nicht mehr erreicht, wird es abgenommen.
- **Bekannte Kleinigkeit:** Beim allerersten Sync nach dem Update meldet ein Gerät „kein Abzeichen“ mit der Zeit seiner
  letzten Änderung am Kind. Hat ein anderes Gerät früher ein Abzeichen gesetzt, aber dieses Gerät das Kind danach
  geändert (z. B. umbenannt), gewinnt „kein Abzeichen“. Sehr selten und mit einem Tippen behoben; dafür bleibt der
  Sync ohne Sonderfall.
- **Tests:** MigrationTest 4→5, BackupRoundTripTest, SyncEngineTest (Setzen und Abnehmen), ProtocolTest (alte Hello ohne
  Abzeichen, unbekannter Name), LoopbackDuelTest (Gast sieht das Abzeichen des Hosts), GamesTest (Auswählen, gesperrter
  Sticker, Anzeige am Avatar, Abnehmen).

## Duell: Spiel nicht gefunden, wenn der Bildschirm ausgeht (Dez. 2026)

Kai: Ein Galaxy S25 findet immer mal wieder kein Spiel oder wird nicht gefunden. Test mit Pixel 10 Pro und S25 im
selben WLAN: Mit eingeschalteten Bildschirmen wurde das Spiel in 15 von 15 Runden gefunden (beide Richtungen, meist in
1–3 s). Die Logs zeigten die Ursache: Beide Geräte haben 30 s Bildschirm-Zeitsperre, und VoLab ließ den Bildschirm nur
im laufenden Spiel an. Etwa eine Minute nach dem Ausgehen friert Samsungs „Freecess“ die App ein (`FZ … reason: LEV`,
beim Einschalten `UFZ … TopApp-ScreenOn`). Das System kündigt das Spiel weiter an, aber die eingefrorene App nimmt
niemanden an („Die Verbindung ist abgebrochen.“); eine suchende, eingefrorene App bekommt keine neuen Spiele mit und
zeigt danach veraltete Einträge.

- **Bildschirm an**, solange Kinder aufeinander warten: Duell (Warten auf Mitspieler, Beitrittsanfrage, Frage an den
  Gastgeber, Ergebnis mit Revanche) und Suche; beim Teilen im WLAN Senden, Suche und Warten. View.keepScreenOn, keine
  Berechtigung. Gezählt, damit der Spielbildschirm beim Verlassen den Halt des umgebenden Bildschirms nicht aufhebt.
- **Suche neu starten**, wenn die App aus dem Hintergrund zurückkommt (Taste, anderes Programm): alte Einträge weg,
  neue Spiele werden gefunden.
- Nicht gemacht: eine Ausnahme von der Akku-Optimierung (bräuchte eine Berechtigung und Einstellungen beim Nutzer) und
  ein Vordergrund-Dienst (zu viel für das Warten auf einen Mitspieler).
- Test: DuelTest prüft, dass der Bildschirm beim Warten, in der Suche und im Ergebnis an bleibt und danach wieder frei ist.

## Sprachpaket fehlt: Knopf direkt im Hinweis (Dez. 2026)

Ein Tester mit englischem Gerät kam bei „Sprechen“ und „Hören & sprechen“ nicht weiter: Das Offline-Sprachpaket für die Antwortsprache fehlte, und der Hinweis sagte nur „in den Einstellungen laden“. Kinder kommen dort nicht hin, und der Weg war auch für Erwachsene unklar.

Entscheidung: Der Hinweis zeigt jetzt den Knopf „Sprachpaket laden (Erwachsene)“ mit Schloss-Symbol. Er öffnet die Seite Datenschutz hinter der normalen Elternabfrage (PIN, Fingerabdruck oder Rechenaufgabe). Nach der Abfrage startet der Download der fehlenden Sprache sofort, und die Seite springt zum Abschnitt Spracherkennung. „Zurück“ (Pfeil oder System-Zurück) führt in die Übung zurück und sperrt den Elternbereich wieder, damit er nicht offen hinter der Übung bleibt.

Begründung: Die Elternabfrage bleibt der einzige Weg zu Einstellungen. Das Laden eines Sprachpakets lädt Daten vom System (meist Google) herunter, das soll ein Erwachsener auslösen. Die Online-Erkennung bleibt bewusst ein eigener Schalter auf derselben Seite und wird nicht automatisch erlaubt.

## Garten durstig, aber „nichts zu wiederholen“ (Jan. 2027)

Beobachtet bei Finn (Latein): Der Garten zeigte 135 durstige Pflanzen, „Schlau wiederholen“ meldete aber „Gerade ist nichts zu wiederholen“. Grund: Der Garten gibt einen Tropfen, sobald eine der beiden Richtungen fällig ist. „Schlau wiederholen“ schaut nur auf die gewählte Richtung, hier „Deutsch → Latein“. Fällig war aber „Latein → Deutsch“. „Jetzt gießen“ öffnete bisher nur den Lernen-Bildschirm mit der zuletzt gewählten Richtung und führte damit genau in dieselbe Sackgasse.

Entscheidungen:
- „Jetzt gießen“ startet direkt eine Runde mit genau den durstigen Wörtern, in der Richtung „Gemischt“ und mit „Schlau wiederholen“. Die zuletzt gewählte Antwortart wird übernommen. Sprechen, „Hören & sprechen“ und Spiele werden zur Karteikarte, weil sie nicht für jede Sprache und Richtung passen (z. B. Latein) und der Garten ums Wiederholen geht.
- „Gemischt“ nimmt pro Wort jetzt zuerst die fällige Richtung, dann eine neue, sonst zufällig. Vorher wurde eine neue Richtung einer fälligen vorgezogen, und ein durstiges Wort wäre in der falschen Richtung gekommen.
- Der Lernen-Bildschirm zählt bei „Schlau wiederholen“ für die gewählten Lektionen, was in jeder Richtung dran ist (fällig oder neu). Ist in der gewählten Richtung nichts dran, in der anderen aber schon, steht unter der Richtung ein Hinweis mit der Anzahl und der Knopf „Zu … wechseln“. „Gemischt“ und die Spiele „Paare finden“ und „Blitzrunde“ brauchen den Hinweis nicht.

Die Garten-Hilfe für Eltern nennt jetzt, was „Jetzt gießen“ übt.
