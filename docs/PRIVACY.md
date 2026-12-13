# Datenschutz bei VoLab

*Stand: Dezember 2026. Dieser Text entspricht dem Bildschirm „Über VoLab & Datenschutz“ in der App.*

## Kurz gesagt

VoLab sammelt keine Daten. Es gibt keine Werbung, kein Tracking, keine Analyse, keine Absturzberichte und keinen
VoLab-Server. Es gibt kein Konto.

## Was wird gespeichert – und wo?

Nur auf diesem Gerät:

- Namen der Lernenden (ein Vorname oder Spitzname reicht)
- Sprachen, Lektionen und Vokabeln
- Lernstand (wann welche Vokabel wieder dran ist) und Lernsitzungen
- Einstellungen

Die Eltern-PIN (nur als Hash) und der API-Schlüssel für den KI-Dienst sind verschlüsselt gespeichert. Der Schlüssel
dafür liegt im geschützten Schlüsselspeicher von Android.

Fotos werden nicht gespeichert. Android-Cloud-Backups sind für VoLab ausgeschaltet.

## Was kann das Gerät verlassen?

Nur diese drei Dinge, und nur wenn ein Elternteil sie einschaltet:

1. **KI-Import.** Ab Werk ist er aus. Ein Elternteil muss ihn erlauben und einen eigenen API-Schlüssel eintragen.
   Danach gilt:
   - Vorher schwärzt die App auf dem Gerät Gesichter und persönliche Angaben (z. B. Name, Klasse, Telefonnummer,
     E-Mail, Adresse).
   - Im Modus **„Nur Text“** (empfohlen) geht nur der erkannte, geschwärzte Text an den KI-Dienst. Das Foto bleibt
     auf dem Gerät.
   - Im Modus **„Geschwärztes Foto“** geht das geschwärzte, verkleinerte Foto ohne Metadaten (EXIF) an den
     KI-Dienst.
   - Vor jedem Senden zeigt die App genau an, was gesendet wird, und fragt nach.
   - Empfänger ist der eingerichtete Dienst, standardmäßig **OpenRouter**. OpenRouter leitet die Anfrage an den
     Anbieter des gewählten Modells weiter. Es gelten die Nutzungsbedingungen und Datenschutzbestimmungen von
     OpenRouter und vom Modellanbieter. VoLab bittet OpenRouter, nur Anbieter zu nutzen, die die Daten nicht
     speichern und nicht zum Training verwenden.
   - Mit **„Eigene KI-App (Abo)“** sendet VoLab selbst nichts. Ein Elternteil gibt nach PIN-Eingabe das geschwärzte
     Foto (oder nur den Text) und eine Anweisung an eine installierte KI-App weiter (ChatGPT, Claude, Gemini, Le Chat,
     Perplexity) und fügt die Antwort wieder ein. Es gelten die Bedingungen des eigenen Kontos bei dieser App. Das
     geteilte Foto liegt nur kurz im App-Cache und wird beim Schließen des Imports gelöscht.
   - Alternativ lässt sich **EUrouter** (EUrouter B.V., Niederlande) wählen. EUrouter leitet nur an Anbieter mit
     Servern in der EU weiter und speichert nach eigenen Angaben keine Anfragen und Antworten. Auch hier bittet VoLab
     zusätzlich um Anbieter ohne Speicherung und ohne Training. Es gelten die Bedingungen von EUrouter
     (eurouter.ai/terms, eurouter.ai/privacy) und vom Modellanbieter.
   - Pro Kind lässt sich der Import zusätzlich ausschalten oder auf „Nur Text“ beschränken. Es gilt immer die
     strengere Einstellung.
2. **Online-Spracherkennung.** Im Sprechen-Modus erkennt VoLab die Antwort am liebsten direkt auf dem Gerät. Geht
   das nicht, kann ein Elternteil die Online-Erkennung des Systems erlauben. Dann wird die gesprochene Antwort an den
   Spracherkennungsdienst des Geräts gesendet (meist Google). VoLab speichert keine Aufnahmen.
3. **Export.** Eine Sicherungsdatei wird nur dorthin geschrieben, wo du sie selbst ablegst. Der API-Schlüssel ist
   nie enthalten.

## Google ML Kit

Text- und Gesichtserkennung für das Schwärzen laufen auf dem Gerät mit Google ML Kit. Die Modelle sind in der App
enthalten, es wird nichts nachgeladen. Laut Google kann ML Kit anonyme Nutzungs- und Diagnosedaten an Google senden
(z. B. wie lange eine Erkennung gedauert hat), aber keine Bilder und keine erkannten Texte.

## Was VoLab nicht macht

Keine Werbung, keine In-App-Käufe, keine Benachrichtigungen, kein Standort, keine Geräte-Kennungen, keine
Cloud-Backups.

## Berechtigungen

| Berechtigung | Wofür | Wann gefragt |
|---|---|---|
| Kamera | Vokabeln abfotografieren | erst beim ersten Foto |
| Mikrofon | Sprechen-Modus | erst beim ersten Sprechen |
| Internet | nur KI-Import (und ggf. Online-Spracherkennung) | – |
| Biometrie | Elternbereich per Fingerabdruck öffnen (optional) | – |

## Deine Kontrolle

Du kannst jederzeit alles exportieren oder löschen (Elternbereich → Daten). Wer die PIN vergisst, kann sie
zurücksetzen. Das löscht **alle** Daten, damit ein Kind die PIN nicht einfach umgehen kann. Wenn du die App
deinstallierst, werden alle Daten gelöscht.
