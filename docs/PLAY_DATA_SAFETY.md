# Notizen für die Play-Console

Vorlage für das Formular „Datensicherheit“ und die Familien-Richtlinie. **Vor dem Einreichen bitte gegen die aktuelle
Play-Console prüfen** – Google ändert Fragen und Kategorien regelmäßig. Grundsatz von Google: Daten, die nur auf dem
Gerät verarbeitet werden, gelten nicht als „erhoben“. Daten, die der Nutzer selbst an einen von ihm gewählten
Drittanbieter schickt, sind ein Grenzfall – hier ist die vorsichtige Angabe empfohlen.

## Erhebung und Weitergabe

| Frage | Antwort | Begründung |
|---|---|---|
| Erhebt oder teilt die App Nutzerdaten? | `offline`: **Nein**. `full`: **Ja** (vorsichtig) | Ab Werk geht nichts weg. `full` kann optional, vom Nutzer ausgelöst, an den selbst eingerichteten KI-Dienst senden |
| Werden alle Daten bei der Übertragung verschlüsselt? | **Ja** | HTTPS; `http://` nur für Server im eigenen lokalen Netz (Ollama/LM Studio), die Daten verlassen dann das Heimnetz nicht |
| Können Nutzer das Löschen ihrer Daten beantragen? | **Ja** | Alles liegt lokal: „Alle Daten löschen“ in den Einstellungen oder Deinstallation |

### Datentypen

| Datentyp (Play-Kategorie) | Erhoben / geteilt | Optional? | Zweck | Anmerkung |
|---|---|---|---|---|
| Fotos und Videos → Fotos | geteilt | optional | App-Funktionalität | nur Modus „Geschwärztes Foto“, an den vom Elternteil eingerichteten KI-Dienst; nicht gespeichert |
| App-Aktivität → Andere nutzergenerierte Inhalte | geteilt | optional | App-Funktionalität | erkannter Vokabeltext im Modus „Nur Text“ |
| Audio → Sprach- oder Tonaufnahmen | geteilt | optional | App-Funktionalität | nur wenn Online-Spracherkennung erlaubt; geht an den System-Spracherkennungsdienst, nicht an VoLab |
| Persönliche Daten → Name | geteilt (vorsichtig) | optional | App-Funktionalität | nur bei eingerichteter Synchronisation: Vor-/Spitzname der Person, Ende-zu-Ende-verschlüsselt im WebDAV-Speicher des Nutzers |
| App-Aktivität → Andere nutzergenerierte Inhalte / In-App-Aktionen | geteilt (vorsichtig) | optional | App-Funktionalität | Synchronisation: Vokabeln, Lernstand, Lernrunden – verschlüsselt, nur an den selbst angegebenen Speicher |

ML Kit: Der Upload-Weg für Googles Nutzungsstatistiken („datatransport“, Backend CCT) ist per Manifest entfernt; die
Statistiken werden auf dem Gerät verworfen (geprüft: Logcat meldet „Transport backend 'cct' is not registered“, ein
Unit-Test prüft das zusammengeführte Manifest). Daher keine Diagnosedaten-Angabe mehr. Das gilt auch für die
ML-Kit-GenAI-Bibliothek (KI auf dem Gerät, gleicher Transport).

Foto-Import in drei Stufen (für die Datenschutzerklärung und die Beschreibung im Store): 1. offline mit ML Kit,
2. offline mit der KI des Geräts (Gemini Nano über AICore), 3. optional Online-KI. **Stufe 1 und 2 übertragen nichts**
und sind daher keine Erhebung im Sinne von Play. Nur Stufe 3 (bzw. die Übergabe an eine KI-App) führt zu den
Angaben oben.

**Duell (Addendum 02):** Gerätename, Avatar-Nummer, Wörter und Antworten gehen nur direkt an das andere Gerät im
lokalen Netz – nicht an den Entwickler oder Dritte, kein Server. Nach Googles Definition ist das keine Erhebung
(nichts verlässt die Kontrolle der Nutzer in Richtung Entwickler/Dritte); vor dem Einreichen gegen die aktuelle
Hilfe prüfen. Für die Fragen zu „Nutzer können interagieren“: ja, eingeschränkt – zwei Geräte im selben WLAN, nur
nach Bestätigung des Gastgebers, ohne Chat und ohne Freitext.

**Vokabeln teilen:** QR-Codes gehen von Bildschirm zu Kamera (kein Netz). Im WLAN gehen Gerätename, Avatar-Nummer,
Listennamen und Wörter (Notizen nur auf Wunsch) direkt an Geräte im lokalen Netz, die aktiv empfangen – nicht an den
Entwickler oder Dritte. Gleiche Einordnung wie das Duell. „Als Bild teilen“ ist eine vom Nutzer ausgelöste Weitergabe über den
System-Teilen-Dialog an eine App seiner Wahl – nach unserem Verständnis von der Angabepflicht ausgenommen
(nutzerinitiiert, erwartet); vor dem Einreichen gegen die aktuelle Play-Hilfe prüfen. Empfangene Wörter werden vor dem Speichern angezeigt; kein
Freitext außer Wörtern und Listennamen, der Empfang ist an die Import-Erlaubnis des Kindes gebunden.

**Synchronisation (`full`):** Die Daten gehen verschlüsselt an einen WebDAV-Speicher, den der Nutzer selbst angibt
und betreibt bzw. gewählt hat (Nextcloud, IServ …); weder Entwickler noch Dritte können sie lesen (Schlüssel nur auf
den Geräten). Nach Googles Definition ist Ende-zu-Ende-verschlüsselte Übertragung, die niemand außer dem Nutzer lesen
kann, ggf. keine „Erhebung“ – vorsichtig trotzdem oben angegeben; vor dem Einreichen gegen die aktuelle Hilfe prüfen.

Nicht erhoben: Name (bleibt lokal, außer bei Synchronisation verschlüsselt im eigenen Speicher), Standort, Kontakte, Geräte-IDs, Werbe-ID (entfernt), Finanzdaten, Gesundheit,
Nachrichten, Dateien, Kalender, Web-Verlauf.

## Familien-Richtlinie

- Zielgruppe Kinder: keine Werbung, keine Werbe-ID (`AD_ID` per Manifest entfernt), kein Standort, keine
  Geräte-Kennungen.
- Externe Links (Nutzungsbedingungen/Datenschutz der KI-Anbieter, TTS-Einstellungen) nur in den Einstellungen. Seit
  Addendum 01 ist die PIN davor freiwillig – siehe offene Punkte in `docs/DECISIONS.md`. Ausnahme laut Vorgabe: Der Hinweis auf fehlende Sprachdaten darf direkt in die System-TTS-Einstellungen führen.
- Keine In-App-Käufe, keine Benachrichtigungen.
- Duell: Interaktion nur zwischen zwei Geräten im selben lokalen Netz, Beitritt nur nach Bestätigung, kein Chat,
  kein Freitext, keine Bestenlisten. Sichtbar ist nur der Gerätename und ein Avatar.
- SDKs: Google ML Kit ist kein „Families Self-Certified SDK“ für Werbung; es dient nur der Texterkennung auf dem
  Gerät. Vor dem Release prüfen, ob ML Kit in der aktuellen Liste zulässiger SDKs für Familien-Apps steht.

## Berechtigungen im fertigen Manifest

`CAMERA`, `INTERNET` (`full`; `offline` nur für das Duell im lokalen Netz, fehlt mit `-Pvolab.offlineDuel=false`),
`ACCESS_LOCAL_NETWORK` (Duell und Teilen im WLAN, Android 17+), `RECORD_AUDIO`, `USE_BIOMETRIC`, `USE_FINGERPRINT`, `ACCESS_NETWORK_STATE`,
`com.google.android.apps.aicore.service.BIND_SERVICE` (KI auf dem Gerät), App-interne
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Begründungen in `docs/DECISIONS.md`.

## Vor dem ersten Release

- applicationId `de.volab.app` durch die endgültige ID ersetzen.
- Upload-Schlüssel anlegen, `keystore.properties` lokal hinterlegen (nicht einchecken), `./gradlew bundleRelease`.
- Datenschutzerklärung öffentlich hosten (`docs/PRIVACY_POLICY.md` + `.en.md`, Platzhalter ausfüllen) und in der Play-Console verlinken.
