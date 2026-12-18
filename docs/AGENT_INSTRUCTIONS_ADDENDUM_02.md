# Addendum 02 – Local two-player duel mode

This addendum **extends** `AGENT_INSTRUCTIONS.md` and `AGENT_INSTRUCTIONS_ADDENDUM_01.md`. If anything conflicts, this addendum wins for the duel feature only.

## Goal
Two learners on two devices (phones or tablets) compete directly over the **local network**: no server, no internet, no accounts. One device (the host) picks the unit/batches and the game mode and sends both to the other device (the guest) before the game starts.

## Hard constraints
- No server, no cloud relay, no internet traffic. Everything stays on the local network.
- **No chat, no free-text exchange** between players. The only identity shown is the **device name** (see below). This keeps the feature out of the Play Families "social features" scope.
- No location permission. No Bluetooth or Nearby Connections. Use plain Wi-Fi/LAN only.
- Nothing about the opponent is stored permanently except an optional local match history entry (device name, date, mode, score) that can be deleted.

## Player identity
- Each device appears under its **system device name**: `Settings.Global.getString(contentResolver, "device_name")` (API 25+). If that is unavailable or blank, fall back to `Build.MODEL`.
- The app shows the active learner's avatar next to the device name. Avatars are local; only the avatar's id from the built-in set is sent, never images or learner names.
- No custom nicknames, no random names, no text input for identity.

## Discovery & connection
- **Discovery**: DNS-SD/mDNS via `NsdManager`. The host registers a service, e.g. `_vokabelduell._tcp`, with TXT records: `proto` (protocol version), `app` (app version), `dev` (device name).
- The guest browses and lists the open games by device name. Re-resolve services robustly; `NsdManager` is flaky on some OEMs, so add retry and timeout handling.
- **Transport**: a TCP socket on an ephemeral port advertised via NSD. Messages are length-prefixed JSON (kotlinx.serialization), with a protocol version check on handshake. If the versions are incompatible, show a clear message ("Bitte beide App-Versionen aktualisieren").
- **No PIN / pairing code.** Instead, when a guest connects, the host sees a **join request dialog** ("<device name> möchte mitspielen") and must accept it. The host accepts only one guest per game.
- Heartbeat every 2 s. If 3 heartbeats are missed, show a disconnect screen with "Erneut verbinden" (resume the game state on the host if the guest reconnects within 30 s) and "Beenden".
- Close the server socket and unregister NSD as soon as a guest is accepted or the lobby is left.
- **Client isolation hint**: if no game is found after ~10 s, show help text: school and guest Wi-Fi networks often block device-to-device traffic; workaround: one device opens a mobile hotspot and the other connects to it.

## Permissions & build flavors
- Sockets require `INTERNET`. Check the current Android requirements for **local network access permission** (newer Android versions introduce a dedicated local-network permission/restriction for apps targeting recent SDKs) and implement the required declaration and runtime flow. Verify against the current docs; don't guess.
- `full` flavor: duel mode included.
- `offline` flavor: **duel mode included**, which means the offline flavor gets `INTERNET` after all. Enforce in code that the networking stack used for duels can only bind to and connect to local addresses (RFC 1918, link-local, IPv6 ULA and link-local). Reject anything else. Document clearly in the README and the in-app privacy text that the permission is used for the local duel only. Make duel mode a compile-time toggle for this flavor (`DUEL_ENABLED`), defaulting to `true`, so a strictly no-network build stays possible.
- Add a test that the duel transport refuses non-local addresses.

## Game setup (host)
1. Choose the learner (local).
2. Choose content: one batch, several batches, or a whole language. Optionally cap the count (e.g. 10/20/30 vocab).
3. Choose a game mode (below) and options: direction, answer type (typed or multiple choice), time per question.
4. Optional **handicap per player**: more or less time, multiple choice instead of typed, or the easier direction.
5. Open the lobby and accept the guest. The host sends the `GameSetup` message.

## Content transfer
- The `GameSetup` message contains: mode, options, handicaps, the full vocab list for the game (`sourceText`, `targetText`, `altTargets`), and source/target locales. Send no IDs from the host's database and no review state.
- The guest keeps the received vocab **in memory only** during the game. After the game, the guest is offered "Vokabeln speichern" and can choose a learner and target batch. Then dedupe against existing entries.
- Cap the payload size (e.g. 2,000 vocab) and validate all received data; never trust the peer.

## Authority, timing & fairness
- The **host is authoritative**: it decides question order, distractors, scoring, and the game end. The guest only sends answers.
- Each device measures its own reaction time locally (monotonic clock from question display to answer) and sends `{questionId, answer, reactionMs}`. The host resolves ties by `reactionMs`, so network latency doesn't decide the outcome.
- The host validates answers with the same tolerant matcher as single-player (shared code).
- Start each question with a synchronized countdown: the host sends a `startAt` offset relative to a clock-offset estimate taken during the handshake (simple NTP-style ping exchange, median of 5).

## Game modes
Implement them in this order; each mode is a self-contained `DuelMode` implementation behind a common interface (`setup`, `onAnswer`, `onTick`, `isFinished`, `result`).

1. **Schnelles Duell**: both players get the same vocab; the first correct answer scores. A wrong answer locks that player out for ~2 s. Configurable number of rounds.
2. **Tauziehen**: each correct answer pulls the rope one step toward that player; the first to reach the edge wins. Show both players' progress live on both screens. A time limit can serve as a tiebreaker.
3. **Wettlauf**: both play the same list simultaneously at their own pace. The score is correct answers and total time. The opponent's progress is shown as a progress bar.
4. **Sudden Death**: players answer alternately; the first wrong answer loses. The time per question shrinks gradually.
5. **Memory**: a shared grid of word/translation cards, players take turns, a match keeps the turn. The host owns the board state; card flips are mirrored live on both devices.
6. **Koop**: both play together against the clock toward a team target (e.g. 30 correct in 3 min). Questions alternate or are split between the two players.

- **Speech answers are disabled in duel mode** (two people speaking next to each other degrade recognition).
- TTS is optional per device (off by default in duels).

## UI
- Entry point: "Duell" on the learner home screen.
- Lobby: "Spiel erstellen" / "Spiel beitreten", list of found games by device name, join request dialog on the host.
- In game: large touch targets, a clear indicator of whose turn it is, the opponent's device name and avatar, and live score.
- Result screen: winner, per-player stats, list of the vocab answered wrong (for later practice). Options: "Revanche" (same setup), "Neues Spiel", "Vokabeln speichern" (guest only).
- No leaderboards, no streaks, no online ranking.

## Protocol (sketch, finalize in implementation)
`Hello{proto, appVersion, deviceName, avatarId}` → `JoinRequest` → `JoinAccepted|JoinRejected` → `ClockSync*` → `GameSetup` → `Ready` → `QuestionStart{id, startAt}` → `Answer{id, answer, reactionMs}` → `QuestionResult` → … → `GameOver{result}`; plus `Heartbeat`, `Leave`, `Error`.
Version the protocol from day one.

## Tests
- Unit tests for every `DuelMode` (scoring, ties, end conditions).
- Protocol tests: serialization round-trip, version mismatch, malformed or oversized messages, out-of-order messages.
- Transport integration test: two in-process endpoints over loopback; simulate disconnect and reconnect within the grace period.
- Test that the local-address restriction rejects non-local addresses.

## Milestone
- **M7 – Duel mode**: discovery, connection with join confirmation, content transfer, modes 1–3. Stop for review.
- **M7b**: modes 4–6, handicaps, rematch, saving received vocab. Stop for review.
