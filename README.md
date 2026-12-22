<p align="center"><img src="docs/store/icon_512.png" width="256" alt="VoLab"></p>

# VoLab – Vokabeltrainer für Kinder

VoLab hilft Kindern und Jugendlichen, die Vokabeln aus dem Schulbuch zu lernen – auf dem Handy und auf dem Tablet,
für mehrere Kinder auf einem Gerät. Ohne Werbung, ohne Tracking, ohne Konto. Alles bleibt auf dem Gerät.

*English summary below.*

<p align="center">
  <img src="docs/store/screenshots/de/phone/de_phone_1_home.png" width="23%" alt="Wer lernt heute?">
  <img src="docs/store/screenshots/de/phone/de_phone_3_choice.png" width="23%" alt="Lernen mit Auswahl">
  <img src="docs/store/screenshots/de/phone/de_phone_4_match.png" width="23%" alt="Paare finden">
  <img src="docs/store/screenshots/de/phone/de_phone_5_duel.png" width="23%" alt="Duell">
</p>

## Was VoLab kann

**Vokabeln schnell erfassen**
- Vokabelliste abfotografieren: VoLab erkennt Wörter und Übersetzungen direkt auf dem Gerät, auch ohne Internet.
  Vor dem Speichern prüfst und korrigierst du jede Zeile. Mit optionaler online KI ist die Erkennung noch besser.
- Eigene Listen anlegen, Wörter eintippen oder eine Tabelle (CSV) einlesen.
- KI-Vorschläge: Übungswörter passend zur Klasse (1–10) und zu einem Thema.

**Lernen, wie es passt**
- Karteikarten, Eintippen, Auswahl, Buchstabensalat und Sprechen.
- Hören-Modus: VoLab liest vor und hört zu – ganz ohne Hände.
- Ein Lernplan zeigt, welche Wörter heute wieder dran sind.
- Spiele für zwischendurch („Paare finden“, „Blitzrunde“), Sticker und ein Garten, der mit dem Lernen wächst.

**Zu zweit spielen**
- Duell mit zwei Geräten im selben WLAN oder Hotspot – gegeneinander oder zusammen, sechs Spielarten.
- Kein Konto, kein Server, kein Chat: Die Geräte verbinden sich direkt.

**Vokabeln teilen**
- Listen per QR-Code weitergeben, ganz ohne Netz.
- Im WLAN an viele Geräte gleichzeitig, zum Beispiel von der Lehrkraft an die Klasse.

**Auf mehreren Geräten lernen**
- Lernstand eines Kindes zwischen Handy und Tablet abgleichen – über einen eigenen Speicher wie Nextcloud oder IServ.
- Die Daten werden vorher auf dem Gerät verschlüsselt. Der Anbieter des Speichers kann sie nicht lesen.

VoLab gibt es auf Deutsch und Englisch.

## Datenschutz

- Keine Werbung, keine In-App-Käufe, kein Tracking, keine Analyse, kein Konto, kein VoLab-Server.
- Ab Werk sendet VoLab nichts ins Internet.
- Was Daten senden kann (Online-KI, Online-Spracherkennung, Synchronisation), ist freiwillig und lässt sich nur in den
  Einstellungen einschalten. Vor dem Senden zeigt VoLab genau, was gesendet wird, und schwärzt Gesichter und Namen auf
  Fotos.
- Die Einstellungen lassen sich mit einer PIN schützen. Sicherung als Datei, jederzeit alles exportieren oder löschen.

Mehr dazu in einfachen Worten: [Datenschutz bei VoLab](docs/PRIVACY.md) ·
Datenschutzerklärung: [Deutsch](docs/PRIVACY_POLICY.md) / [English](docs/PRIVACY_POLICY.en.md)

## Gut zu wissen

- **Online-KI** (genaueres Einlesen von Fotos, Wortvorschläge) braucht einen eigenen Schlüssel von OpenRouter oder
  EUrouter. Alles andere funktioniert ohne – auch das Einlesen von Fotos.
- **Das Duell** braucht zwei Geräte im selben WLAN. Klappt es im Schul-WLAN nicht, hilft der Hotspot eines Handys.
- **Die Synchronisation** braucht einen WebDAV-Speicher, zum Beispiel Nextcloud oder IServ der Schule.
- VoLab läuft ab Android 8.

## Herunterladen

VoLab kommt bald in den Google Play Store. Bis dahin gibt es die App als APK-Datei unter
[Releases](https://github.com/TheChosenOne1984/VoLab/releases), in zwei Varianten:

- **VoLab** – alle Funktionen. Online-KI und Synchronisation sind freiwillig und ab Werk aus.
- **VoLab offline** – ohne Online-KI und ohne Synchronisation. Netzwerk nutzen nur Duell und Teilen, und zwar nur im
  eigenen WLAN. Beide Varianten lassen sich nebeneinander installieren.

Die Play-Store-Version und die APK von GitHub lassen sich nicht gegenseitig aktualisieren. Wer wechseln will, sichert
vorher seine Daten als Datei (Einstellungen → Daten → Sichern), löscht die App und installiert die andere Version.
Selbst bauen geht auch: siehe [Beschreibung für Entwickler](docs/DEVELOPMENT.md).

## Für Entwickler

Bauen, Testen und Aufbau des Projekts: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) ·
Entscheidungen und Begründungen: [docs/DECISIONS.md](docs/DECISIONS.md)

## Lizenz

VoLab ist freie Software unter der [GNU General Public License v3.0 oder später](LICENSE), das Logo eingeschlossen.
Weil VoLab Google ML Kit nutzt, gibt es dafür eine Zusatzerlaubnis: siehe [NOTICE.md](NOTICE.md).

---

## English summary

VoLab is a vocabulary trainer for children and teenagers, on phones and tablets, for several children on one device.
Take a photo of a vocabulary list and VoLab reads it on the device; learn with flashcards, typing, multiple choice,
letter scramble, speaking and a hands-free listening mode; play games, duel a friend on the same Wi-Fi, share lists by
QR code, and sync a child's progress between devices through your own encrypted WebDAV storage.

No ads, no tracking, no account, no VoLab server – everything stays on the device unless you turn on an optional
online feature in the settings. Available in German and English. Download the APK from
[Releases](https://github.com/TheChosenOne1984/VoLab/releases). Licensed under the
[GPL v3 or later](LICENSE). [Privacy policy](docs/PRIVACY_POLICY.en.md) · [Developer guide (German)](docs/DEVELOPMENT.md)
