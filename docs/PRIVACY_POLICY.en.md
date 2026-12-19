# Privacy Policy for the VoLab app

*Last updated: 19.12.2026. Deutsche Fassung: [PRIVACY_POLICY.md](PRIVACY_POLICY.md)*

## 1. Who is responsible?

VoLab is a vocabulary trainer for children, developed by:

Kai Wiechers
E-Mail: play.dev@mailbox.org

For privacy questions, write to this address.

## 2. In short

- VoLab has **no server**, **no account**, **no ads**, **no tracking**, **no analytics** and **no crash reporting**.
- Everything you enter in VoLab stays **on your device**.
- The developer receives **no** data from you or your child.
- Some features send data to other devices or services. This happens **only when you turn them on or start them
  yourself**. Each one is described below. Out of the box, every feature that sends data to the internet is off.

## 3. Data on the device

VoLab stores only on the device:

- Names of the learners (a first name or nickname is enough) and a chosen picture (avatar)
- Languages, lists and vocabulary
- Learning progress, learning sessions and game results
- Settings

The PIN for the settings (only as a hash), an API key for an AI service and the sync login are stored encrypted.
The key for this is kept in Android's protected keystore. Photos of vocabulary lists are not stored permanently.
Android cloud backup is turned off for VoLab.

You can delete all data in the app at any time (Settings → Data → “Delete all data”). When you uninstall the app,
Android deletes all of VoLab's data.

## 4. Features that send data off the device

### 4.1 Online AI for reading vocabulary and for word suggestions (optional)

Off by default. To use it, you must allow it in the settings, enter **your own** API key for an AI service and turn
it on for the learner.

- **Recipient:** the service you choose, **OpenRouter** (OpenRouter, Inc., USA) or **EUrouter** (EUrouter B.V.,
  Netherlands). The service forwards the request to the provider of the chosen AI model. VoLab asks the services to
  use only providers that do not store the data and do not use it for training.
- **What is sent:**
  - When reading a vocabulary list, depending on the setting, either only the recognized text or a downsized photo
    without metadata is sent. Before that, VoLab blacks out faces and recognizable personal details on the device, for
    example names, class, phone number or email address.
  - For word suggestions, only the two languages, the school grade, the number of words and one topic word are sent.
  - Before each request, VoLab shows what will be sent.
- **The terms** and privacy policies of the chosen service and the model provider apply. With OpenRouter and some
  model providers, data is processed in the USA. You make the agreement with the service yourself when you create the
  API key.

**Reporting a word:** For word suggestions, you can report unsuitable words. VoLab then opens your email app with a
prepared message to the developer (the reported words, languages, grade, topic, which AI suggested them, app version).
It is only sent if you send the email yourself. The developer uses the report only to improve the word suggestions
and deletes it afterwards.

With “Own AI app”, VoLab itself sends nothing. You pass the text or the blacked-out photo through Android's share
feature to an AI app installed on your device. That app's terms then apply.

### 4.2 Online speech recognition (optional)

In speaking mode, VoLab recognizes the spoken answer on the device whenever possible. If you allow online recognition
in the settings, the spoken answer is sent to your device's speech recognition service, usually Google. VoLab does not
store recordings.

### 4.3 Sync via WebDAV (optional)

Only if you set it up for a learner. VoLab then stores this learner's learning data in a WebDAV storage that you
specify yourself, for example Nextcloud or IServ.

- The data is **encrypted on the device** (AES-256). Only your devices have the key; the storage provider cannot read
  the contents.
- The provider sees encrypted files, their size, when they change, your IP address and your user name. Its terms
  apply.
- If an address you enter does not work, VoLab checks common WebDAV addresses on the same domain, without sending
  your password.
- PIN, API key and settings are not synced.

### 4.4 Duel and sharing over Wi-Fi

Only when you start a duel or share vocabulary over Wi-Fi. The data goes directly to the other device on the same
Wi-Fi or hotspot, not to the internet. What is sent: the device name, the avatar number, the words of the game or the
shared lists and the answers during the game. The child's name is not sent. There is no chat.

### 4.5 Sharing by QR code, as an image or as a file

- **QR codes on the screen** are read by the other device with its camera. Nothing goes over a network.
- **Sharing as an image or exporting a backup:** Android passes the file to the app or place you choose. From then on,
  their rules apply. A backup contains no PIN, no API key and no password.

## 5. On-device recognition (Google ML Kit, Gemini Nano)

Text recognition, recognizing the language of each column and face detection for blacking out run with Google ML
Kit **on the device**. If the device has a built-in AI (Gemini Nano), it can improve recognition. This also runs only
on the device. ML Kit would send anonymous usage statistics to Google by default. VoLab has turned this off.

## 6. Permissions

| Permission | Used for |
|---|---|
| Camera | Taking photos of vocabulary lists, reading QR codes. Asked only at the first photo. |
| Microphone | Speaking mode. Asked only the first time you speak. |
| Internet | Online AI, sync, duel and sharing on the local network |
| Nearby devices on the local network | Duel and sharing over Wi-Fi |

VoLab does not use location, contacts or device identifiers such as the advertising ID.

## 7. Children

VoLab is made for children. We do not collect any data from children. Features that send data to the internet are
off by default and can only be turned on in the settings. You can protect the settings with a PIN. A first name
or nickname is enough as the learner's name.

## 8. Your rights

Under the General Data Protection Regulation (GDPR), you have the right of access, rectification, erasure, restriction
of processing, data portability and objection. Since the developer stores no data about you, you manage your data
directly in the app: you can view, export and delete it. For data held by OpenRouter, EUrouter, your WebDAV provider
or your speech recognition service, contact that provider.

You can lodge a complaint with a data protection supervisory authority.

## 9. Google Play

When you download VoLab from Google Play, Google processes data under its own privacy policy. The developer only
receives aggregated statistics from Google, such as the number of installs. If you have allowed Android to send
diagnostic data to Google, the developer also receives anonymous crash reports of the app through Google Play. The
developer does not receive data that identifies individual people.

## 10. Changes

If the app changes so that this policy is no longer accurate, we will update it. The date at the top shows the
current version.
