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

Die PIN für die Einstellungen (optional, nur als Hash), der API-Schlüssel für den KI-Dienst und – falls eingerichtet –
Passwort und Schlüssel der Synchronisation sind verschlüsselt gespeichert. Der Schlüssel
dafür liegt im geschützten Schlüsselspeicher von Android.

Fotos werden nicht gespeichert. Android-Cloud-Backups sind für VoLab ausgeschaltet.

## Wie VoLab Fotos von Vokabellisten liest

Es gibt drei Stufen. Die ersten beiden senden **nie** etwas:

1. **Offline (Standard):** Texterkennung und Spaltenerkennung laufen mit Google ML Kit auf dem Gerät. Das geht
   auch im Flugmodus.
2. **Offline mit KI auf dem Gerät:** Hat das Handy eine eingebaute KI (Gemini Nano), liest sie die Seite noch einmal.
   Auch das läuft nur auf dem Gerät. Abschaltbar in den Einstellungen.
3. **Online-KI (freiwillig):** Nur wenn sie in den Einstellungen erlaubt und eingerichtet ist, für die Person
   freigeschaltet ist und beim Import „Online-KI (genauer)“ gewählt wird. Was dann gesendet wird, steht im nächsten
   Abschnitt.

Im Prüfen-Schritt steht immer, welche Stufe die Vokabeln erkannt hat.

## Was kann das Gerät verlassen?

Ab Werk **nichts**. Nur diese Dinge, und nur wenn sie jemand bewusst einschaltet oder startet:

1. **Online-KI beim Import.** Ab Werk ist sie aus. Sie muss in den Einstellungen erlaubt werden (mit Erklärung zur
   Einwilligung), es braucht einen eigenen API-Schlüssel, und sie muss pro Lernendem freigeschaltet sein. Danach gilt:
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
   - Mit **„Eigene KI-App (Abo)“** sendet VoLab selbst nichts. Du gibst das geschwärzte
     Foto (oder nur den Text) und eine Anweisung an eine installierte KI-App weiter (ChatGPT, Claude, Gemini, Le Chat,
     Perplexity) und fügt die Antwort wieder ein. Es gelten die Bedingungen des eigenen Kontos bei dieser App. Das
     geteilte Foto liegt nur kurz im App-Cache und wird beim Schließen des Imports gelöscht. Ist eine PIN gesetzt,
     wird sie vorher abgefragt.
   - Alternativ lässt sich **EUrouter** (EUrouter B.V., Niederlande) wählen. EUrouter leitet nur an Anbieter mit
     Servern in der EU weiter und speichert nach eigenen Angaben keine Anfragen und Antworten. Auch hier bittet VoLab
     zusätzlich um Anbieter ohne Speicherung und ohne Training. Es gelten die Bedingungen von EUrouter
     (eurouter.ai/terms, eurouter.ai/privacy) und vom Modellanbieter.
   - **KI-Vorschläge** (eine KI schlägt Übungswörter vor): Gesendet werden nur die beiden Sprachen, die Klasse
     (1–10), die Anzahl und ein Thema-Wort (ein Wort, nur Buchstaben, höchstens 20 Zeichen) – kein Foto, nichts über
     das Kind. Dieselben Schalter wie beim Foto-Import gelten. Mit der KI auf dem Gerät geht dabei gar nichts weg.
   - **Wort melden:** Bei KI-Vorschlägen kann man unpassende Wörter melden. VoLab sendet dabei selbst nichts, sondern
     öffnet dein E-Mail-Programm mit einer fertigen Nachricht an den Entwickler: die gemeldeten Wörter, Sprachen,
     Klasse, Thema, welche KI sie vorgeschlagen hat und die App-Version. Du siehst die Nachricht vor dem Senden. Ist
     eine PIN gesetzt, wird sie vorher abgefragt.
   - Pro Lernendem lässt sich festlegen, ob Online-KI erlaubt ist (ab Werk: nein).
   - In der Version **„offline“** (z. B. für F-Droid) ist Online-KI gar nicht eingebaut, und die App hat keine
     Internet-Berechtigung. Die Übergabe an eine KI-App gibt es dort weiterhin, weil sie keine Internet-Berechtigung
     braucht.
2. **Online-Spracherkennung.** Im Sprechen-Modus erkennt VoLab die Antwort am liebsten direkt auf dem Gerät. Geht
   das nicht, kann man in den Einstellungen die Online-Erkennung des Systems erlauben. Dann wird die gesprochene Antwort an den
   Spracherkennungsdienst des Geräts gesendet (meist Google). VoLab speichert keine Aufnahmen.
3. **Export.** Eine Sicherungsdatei wird nur dorthin geschrieben, wo du sie selbst ablegst. Der API-Schlüssel ist
   nie enthalten, ebenso wenig Passwort und Schlüssel der Synchronisation. Bei synchronisierten Lernenden stehen
   Adresse, Benutzername und Ordner des Speichers darin, damit man die Synchronisation nach dem Wiederherstellen
   leichter neu verbinden kann. Einen Schlüssel kannst du aber selbst als QR-Code an ein anderes Gerät geben: Du fügst ihn dafür
   ein, VoLab zeigt ihn 60 Sekunden lang (Bildschirmfotos gesperrt) und speichert ihn auf dem zeigenden Gerät nicht.
   Gesendet wird dabei nichts – das andere Gerät liest den Code mit der Kamera.
4. **Duell zu zweit.** Nur wenn zwei Kinder ein Duell starten, und nur an das andere Gerät im selben WLAN oder
   Hotspot – nie ins Internet, es gibt keinen Server und kein Konto. VoLab verbindet sich dabei nur mit Adressen im
   lokalen Netz. Gesendet werden:
   - der **Gerätename** (z. B. „Pixel von Mama“) – nicht der Name des Kindes; die App zeigt vorher an, unter welchem
     Namen man zu sehen ist,
   - die **Nummer des Bildes** (Avatar),
   - die **Wörter des Spiels** (nur die Texte, kein Lernstand) und die **Antworten** während des Spiels.

   Es gibt keinen Chat und keine freien Texte. Wer ein Spiel erstellt, muss jeden Mitspieler bestätigen. Das andere
   Gerät hält die Wörter nur im Speicher; gespeichert werden sie dort nur, wenn jemand nach dem Spiel „Vokabeln
   speichern“ wählt. Der Verlauf (Gegner-Gerät, Datum, Spielart, Punkte) bleibt auf dem Gerät und lässt sich
   löschen.
5. **Vokabeln teilen.** Nur wenn jemand Vokabeln an ein anderes Gerät gibt:
   - **Per QR-Code:** Das Gerät zeigt Codes auf dem Bildschirm, das andere liest sie mit der Kamera. Dabei geht gar
     nichts über ein Netz. Die Kamerabilder werden nur auf dem Gerät gelesen und nicht gespeichert.
   - **Als Bild (E-Mail, Messenger):** Nur wenn du „Als Bild teilen“ tippst. Android gibt die QR-Bilder an die App,
     die du auswählst; ab da gelten deren Regeln (sie schickt die Bilder meist über ihre Server). VoLab selbst sendet
     nichts. Wer die Bilder hat, kann die Wörter lesen.
   - **Im WLAN:** direkt an Geräte im selben WLAN oder Hotspot, nie ins Internet. Andere Geräte sehen den
     **Gerätenamen** und die **Namen der Listen**; die Wörter bekommen sie erst, wenn der Sender „Senden“ tippt.

   Geteilt werden nur die **Wörter mit Übersetzungen** und die **Namen der Listen** – Notizen nur, wenn man es
   einschaltet. Kein Lernstand, kein Name des Kindes. Wer empfängt, sieht vorher, was ankommt, und kann es
   verwerfen. Empfangen geht nur, wenn für das Kind „Import“ eingeschaltet ist.
6. **Synchronisation (nur in der Version mit Internet).** Nur wenn du sie für eine lernende Person einrichtest. Dann
   legt VoLab die Lerndaten dieser Person **verschlüsselt** in einem WebDAV-Speicher ab, den du selbst angibst (z. B.
   Nextcloud oder IServ), damit deine anderen Geräte sie bekommen. Es gibt keinen VoLab-Server.
   - Gesendet werden: Name und Bild der Person, Sprachen, Listen, Wörter mit Übersetzungen und Notizen, Lernstand,
     Lernrunden und Spielergebnisse. Nie: PIN, KI-Schlüssel, Einstellungen, die Import-Schalter.
   - Verschlüsselt wird auf dem Gerät (AES-256). Den Schlüssel haben nur deine Geräte – im Verbindungs-QR-Code
     (60 Sekunden, Bildschirmfotos gesperrt) und im Wiederherstellungscode. Der Speicher-Anbieter sieht nur
     verschlüsselte Dateien mit zufälligen Namen, ihre Größe, wann sie sich ändern, deine IP-Adresse und deinen
     Benutzernamen. Es gelten seine Nutzungsbedingungen.
   - Das Passwort für den Speicher liegt verschlüsselt auf jedem verbundenen Gerät und steckt im Verbindungs-QR-Code.
     Nutze ein App-Passwort, wenn dein Anbieter das kann.
   - Klappt die Adresse nicht, fragt VoLab ohne Passwort bei üblichen WebDAV-Adressen derselben Domain nach (z. B.
     `webdav.schule.de`) und schlägt gefundene vor. Das Passwort geht nur an die Adresse, die du auswählst.
   - „Synchronisation beenden“ löscht Anmeldung und Schlüssel auf dem Gerät und die eigene Datei auf dem Speicher.

## Google ML Kit

Texterkennung, die Erkennung der Sprache je Spalte und die Gesichtserkennung für das Schwärzen laufen auf dem Gerät
mit Google ML Kit. Damit liest VoLab Vokabellisten von Fotos ganz ohne Internet (Standard beim Import). Die Modelle
sind in der App enthalten, es wird nichts nachgeladen.

Manche Handys (z. B. neuere Pixel) haben eine **KI auf dem Gerät** eingebaut (Gemini Nano, Android-Dienst
„AICore“). Ist sie vorhanden und in den Einstellungen eingeschaltet, liest sie beim Foto-Import den erkannten Text
(und das Foto) noch einmal, um Spalten und Zeilen besser zuzuordnen. Auch das passiert nur auf dem Gerät; VoLab sendet
dabei nichts. Das Modell lädt Android selbst herunter, wenn man in den Einstellungen „KI herunterladen“ antippt. ML Kit würde anonyme Nutzungsstatistiken an Google senden (z. B. wie lange eine
Erkennung gedauert hat, keine Bilder und keine Texte). VoLab schaltet diesen Versand ab: Der Upload-Weg ist aus der
App entfernt, die Statistiken werden auf dem Gerät verworfen.

## Was VoLab nicht macht

Keine Werbung, keine In-App-Käufe, keine Benachrichtigungen, kein Standort, keine Geräte-Kennungen, keine
Cloud-Backups.

## Berechtigungen

| Berechtigung | Wofür | Wann gefragt |
|---|---|---|
| Kamera | Vokabeln abfotografieren, QR-Codes beim Teilen lesen | erst beim ersten Foto oder Scan |
| Mikrofon | Sprechen-Modus | erst beim ersten Sprechen |
| Internet | Online-KI beim Import und Synchronisation (`full`), Duell und Teilen im lokalen Netz (beide Versionen; fehlt in „offline“ ohne Duell) | – |
| Geräte im lokalen Netzwerk (Android 17+) | Duell und Teilen im WLAN: andere Geräte finden und verbinden | erst beim ersten Duell oder Teilen im WLAN |
| Biometrie | Einstellungen per Fingerabdruck öffnen (optional, nur mit PIN) | – |

## Deine Kontrolle

Du kannst jederzeit alles exportieren oder löschen (Einstellungen → Daten). Die PIN ist freiwillig. Wer sie vergisst,
kann sie zurücksetzen. Das löscht **alle** Daten, damit niemand die PIN einfach umgehen kann. Wenn du die App
deinstallierst, werden alle Daten gelöscht.
