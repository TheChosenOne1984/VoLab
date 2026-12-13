# Notizen für die Play-Console

Vorlage für das Formular „Datensicherheit“ und die Familien-Richtlinie. **Vor dem Einreichen bitte gegen die aktuelle
Play-Console prüfen** – Google ändert Fragen und Kategorien regelmäßig. Grundsatz von Google: Daten, die nur auf dem
Gerät verarbeitet werden, gelten nicht als „erhoben“. Daten, die der Nutzer selbst an einen von ihm gewählten
Drittanbieter schickt, sind ein Grenzfall – hier ist die vorsichtige Angabe empfohlen.

## Erhebung und Weitergabe

| Frage | Antwort | Begründung |
|---|---|---|
| Erhebt oder teilt die App Nutzerdaten? | **Ja** (vorsichtig) | KI-Import und ML-Kit-Telemetrie, siehe unten |
| Werden alle Daten bei der Übertragung verschlüsselt? | **Ja** | HTTPS; `http://` nur für Server im eigenen lokalen Netz (Ollama/LM Studio), die Daten verlassen dann das Heimnetz nicht |
| Können Nutzer das Löschen ihrer Daten beantragen? | **Ja** | Alles liegt lokal: „Alle Daten löschen“ im Elternbereich oder Deinstallation |

### Datentypen

| Datentyp (Play-Kategorie) | Erhoben / geteilt | Optional? | Zweck | Anmerkung |
|---|---|---|---|---|
| Fotos und Videos → Fotos | geteilt | optional | App-Funktionalität | nur Modus „Geschwärztes Foto“, an den vom Elternteil eingerichteten KI-Dienst; nicht gespeichert |
| App-Aktivität → Andere nutzergenerierte Inhalte | geteilt | optional | App-Funktionalität | erkannter Vokabeltext im Modus „Nur Text“ |
| Audio → Sprach- oder Tonaufnahmen | geteilt | optional | App-Funktionalität | nur wenn Online-Spracherkennung erlaubt; geht an den System-Spracherkennungsdienst, nicht an VoLab |
| App-Info und -Leistung → Diagnosedaten | erhoben (durch ML Kit) | nicht abschaltbar | Analyse/Diagnose (durch Google) | laut Google anonym, keine Bilder/Texte; prüfen, ob Googles eigene SDK-Angaben für ML Kit das so abdecken |

Nicht erhoben: Name (bleibt lokal), Standort, Kontakte, Geräte-IDs, Werbe-ID (entfernt), Finanzdaten, Gesundheit,
Nachrichten, Dateien, Kalender, Web-Verlauf.

## Familien-Richtlinie

- Zielgruppe Kinder: keine Werbung, keine Werbe-ID (`AD_ID` per Manifest entfernt), kein Standort, keine
  Geräte-Kennungen.
- Externe Links (Nutzungsbedingungen/Datenschutz der KI-Anbieter, TTS-Einstellungen) nur im Elternbereich hinter der
  PIN. Ausnahme laut Vorgabe: Der Hinweis auf fehlende Sprachdaten darf direkt in die System-TTS-Einstellungen führen.
- Keine In-App-Käufe, keine Benachrichtigungen.
- SDKs: Google ML Kit ist kein „Families Self-Certified SDK“ für Werbung; es dient nur der Texterkennung auf dem
  Gerät. Vor dem Release prüfen, ob ML Kit in der aktuellen Liste zulässiger SDKs für Familien-Apps steht.

## Berechtigungen im fertigen Manifest

`CAMERA`, `INTERNET`, `RECORD_AUDIO`, `USE_BIOMETRIC`, `USE_FINGERPRINT`, `ACCESS_NETWORK_STATE`, App-interne
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Begründungen in `docs/DECISIONS.md`.

## Vor dem ersten Release

- applicationId `de.volab.app` durch die endgültige ID ersetzen.
- Upload-Schlüssel anlegen, `keystore.properties` lokal hinterlegen (nicht einchecken), `./gradlew bundleRelease`.
- Datenschutzerklärung öffentlich hosten (Inhalt: `docs/PRIVACY.md`) und in der Play-Console verlinken.
