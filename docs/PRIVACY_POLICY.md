# Datenschutzerklärung für die App VoLab

*Stand: 19.12.2026. English version: [PRIVACY_POLICY.en.md](PRIVACY_POLICY.en.md)*

## 1. Wer ist verantwortlich?

VoLab ist ein Vokabeltrainer für Kinder, entwickelt von:

Kai Wiechers
E-Mail: play.dev@mailbox.org

Bei Fragen zum Datenschutz schreib an diese Adresse.

## 2. Kurz gesagt

- VoLab hat **keinen Server**, **kein Konto**, **keine Werbung**, **kein Tracking**, **keine Analyse** und **keine
  Absturzberichte**.
- Alles, was du in VoLab eingibst, bleibt **auf deinem Gerät**.
- Der Entwickler erhält **keine** Daten von dir oder deinem Kind.
- Einige Funktionen senden Daten an andere Geräte oder Dienste. Das passiert **nur, wenn du sie selbst einschaltest
  oder startest**. Sie sind unten einzeln beschrieben. Ab Werk sind alle Funktionen, die Daten ins Internet senden,
  ausgeschaltet.

## 3. Daten auf dem Gerät

VoLab speichert nur auf dem Gerät:

- Namen der Lernenden (ein Vorname oder Spitzname reicht) und ein ausgewähltes Bild (Avatar)
- Sprachen, Listen und Vokabeln
- Lernstand, Lernrunden und Spielergebnisse
- Einstellungen

Die PIN für die Einstellungen (nur als Hash), ein API-Schlüssel für einen KI-Dienst und die Zugangsdaten der
Synchronisation werden verschlüsselt gespeichert. Der Schlüssel dafür liegt im geschützten Schlüsselspeicher von
Android. Fotos von Vokabellisten werden nicht dauerhaft gespeichert. Die Android-Cloud-Sicherung ist für VoLab
ausgeschaltet.

Du kannst alle Daten jederzeit in der App löschen (Einstellungen → Daten → „Alle Daten löschen“). Wenn du die App
deinstallierst, löscht Android alle Daten von VoLab.

## 4. Funktionen, bei denen Daten das Gerät verlassen

### 4.1 Online-KI beim Einlesen von Vokabeln und für Wortvorschläge (freiwillig)

Ab Werk aus. Um sie zu nutzen, musst du sie in den Einstellungen erlauben, einen **eigenen** API-Schlüssel eines
KI-Dienstes eintragen und sie für die lernende Person freischalten.

- **Empfänger:** der von dir gewählte Dienst, also **OpenRouter** (OpenRouter, Inc., USA) oder **EUrouter**
  (EUrouter B.V., Niederlande). Der Dienst leitet die Anfrage an den Anbieter des gewählten KI-Modells weiter.
  VoLab bittet die Dienste, nur Anbieter zu nutzen, die die Daten nicht speichern und nicht zum Training verwenden.
- **Was gesendet wird:**
  - Beim Einlesen einer Vokabelliste wird je nach Einstellung entweder nur der erkannte Text oder ein verkleinertes Foto
    ohne Metadaten gesendet. Vorher schwärzt VoLab auf dem Gerät Gesichter und erkennbare persönliche Angaben, zum
    Beispiel Namen, Klasse, Telefonnummer oder E-Mail-Adresse.
  - Bei Wortvorschlägen werden nur die beiden Sprachen, die Klassenstufe, die Anzahl und ein Thema-Wort gesendet.
  - Vor jedem Senden zeigt VoLab, was gesendet wird.
- **Es gelten** die Nutzungsbedingungen und Datenschutzbestimmungen des gewählten Dienstes und des Modellanbieters.
  Bei OpenRouter und manchen Modellanbietern werden die Daten in den USA verarbeitet. Den Vertrag mit dem Dienst
  schließt du selbst ab, wenn du den API-Schlüssel anlegst.

**Wort melden:** Bei Wortvorschlägen kannst du unpassende Wörter melden. VoLab öffnet dann dein E-Mail-Programm mit
einer fertigen Nachricht an den Entwickler (die gemeldeten Wörter, Sprachen, Klasse, Thema, welche KI sie
vorgeschlagen hat, App-Version). Gesendet wird nur, wenn du die E-Mail selbst abschickst. Der Entwickler nutzt die
Meldung nur, um die Wortvorschläge zu verbessern, und löscht sie danach.

Bei „Eigene KI-App“ sendet VoLab selbst nichts. Du gibst den Text oder das geschwärzte Foto über die Teilen-Funktion
von Android an eine KI-App, die auf deinem Gerät installiert ist. Dann gelten die Bedingungen dieser App.

### 4.2 Online-Spracherkennung (freiwillig)

Im Sprechen-Modus erkennt VoLab die gesprochene Antwort nach Möglichkeit auf dem Gerät. Wenn du in den Einstellungen
die Online-Erkennung erlaubst, wird die gesprochene Antwort an den Spracherkennungsdienst deines Geräts gesendet,
meist an Google. VoLab speichert keine Aufnahmen.

### 4.3 Synchronisation über WebDAV (freiwillig)

Nur wenn du sie für eine lernende Person einrichtest. VoLab legt dann die Lerndaten dieser Person in einem
WebDAV-Speicher ab, den du selbst angibst, zum Beispiel Nextcloud oder IServ.

- Die Daten werden **auf dem Gerät verschlüsselt** (AES-256). Den Schlüssel haben nur deine Geräte, der Anbieter des
  Speichers kann die Inhalte nicht lesen.
- Der Anbieter sieht verschlüsselte Dateien, ihre Größe, wann sie sich ändern, deine IP-Adresse und deinen
  Benutzernamen. Es gelten seine Bedingungen.
- Wenn eine eingegebene Adresse nicht funktioniert, fragt VoLab bei üblichen WebDAV-Adressen derselben Domain nach,
  ohne dabei dein Passwort zu senden.
- PIN, API-Schlüssel und Einstellungen werden nicht synchronisiert.

### 4.4 Duell und Teilen im WLAN

Nur wenn ihr ein Duell startet oder Vokabeln im WLAN teilt. Die Daten gehen direkt an das andere Gerät im selben
WLAN oder Hotspot, nicht ins Internet. Gesendet werden der Gerätename, die Nummer des Avatars, die Wörter des Spiels
oder der geteilten Listen und die Antworten im Spiel. Der Name des Kindes wird nicht gesendet. Es gibt keinen Chat.

### 4.5 Teilen per QR-Code, als Bild oder als Datei

- **QR-Codes auf dem Bildschirm** liest das andere Gerät mit der Kamera. Dabei geht nichts über ein Netz.
- **Als Bild teilen oder Sicherung exportieren:** Android gibt die Datei an die App oder den Ort, den du auswählst.
  Ab da gelten deren Regeln. Eine Sicherung enthält keine PIN, keinen API-Schlüssel und kein Passwort.

## 5. Erkennung auf dem Gerät (Google ML Kit, Gemini Nano)

Texterkennung, die Erkennung der Sprache je Spalte und die Gesichtserkennung zum Schwärzen laufen mit Google ML Kit
**auf dem Gerät**. Hat das Gerät eine eingebaute KI (Gemini Nano), kann sie die Erkennung verbessern. Auch das läuft
nur auf dem Gerät. ML Kit würde von sich aus anonyme Nutzungsstatistiken an Google senden. VoLab hat diesen Versand
abgeschaltet.

## 6. Berechtigungen

| Berechtigung | Wofür |
|---|---|
| Kamera | Vokabellisten fotografieren, QR-Codes lesen. Wird erst beim ersten Foto gefragt. |
| Mikrofon | Sprechen-Modus. Wird erst beim ersten Sprechen gefragt. |
| Internet | Online-KI, Synchronisation, Duell und Teilen im lokalen Netz |
| Geräte im lokalen Netzwerk | Duell und Teilen im WLAN |

VoLab nutzt keinen Standort, keine Kontakte und keine Geräte-Kennungen wie die Werbe-ID.

## 7. Kinder

VoLab ist für Kinder gemacht. Wir erheben keine Daten von Kindern. Funktionen, die Daten ins Internet senden, sind
ab Werk aus und lassen sich nur in den Einstellungen einschalten. Die Einstellungen kannst du mit einer PIN schützen.
Für den Namen der lernenden Person reicht ein Vorname oder Spitzname.

## 8. Deine Rechte

Nach der Datenschutz-Grundverordnung (DSGVO) hast du das Recht auf Auskunft, Berichtigung, Löschung, Einschränkung
der Verarbeitung, Datenübertragbarkeit und Widerspruch. Da der Entwickler keine Daten über dich speichert, verwaltest
du deine Daten direkt in der App: Du kannst sie ansehen, exportieren und löschen. Für Daten bei OpenRouter, EUrouter,
deinem WebDAV-Anbieter oder deinem Spracherkennungsdienst wende dich an den jeweiligen Anbieter.

Du kannst dich bei einer Datenschutz-Aufsichtsbehörde beschweren, zum Beispiel bei der Behörde deines Bundeslandes.

## 9. Google Play

Wenn du VoLab über Google Play lädst, verarbeitet Google dabei Daten nach seinen eigenen Datenschutzbestimmungen.
Der Entwickler erhält von Google nur zusammengefasste Statistiken, zum Beispiel die Zahl der Installationen. Hast du
in Android erlaubt, Diagnosedaten an Google zu senden, bekommt er über Google Play außerdem anonyme Berichte über
Abstürze der App. Daten, mit denen sich einzelne Personen erkennen lassen, erhält er nicht.

## 10. Änderungen

Wenn sich die App so ändert, dass diese Erklärung nicht mehr stimmt, passen wir sie an. Das Datum oben zeigt den
aktuellen Stand.
