# The online API

What rimu! speaks to its servers: osu!droid's API as upstream osu!droid (`osudroid/osu-droid`) speaks it, which the
game's client implements and the mock server (a separate Node.js project) serves. Samples of each response and payload
are in `shared/src/desktopTest/resources/online/`, which the game's tests decode and the mock's tests (a copy in its
`test/fixtures/`) produce: a change to the API changes them on both sides.

There are three servers, given by the game's `OnlineServer`:

| | Official | Local mock |
|---|---|---|
| game API (`api`) | `https://osudroid.moe/api/` | `http://localhost:3000/api/` |
| web pages and images (`web`) | `https://osudroid.moe/` | `http://localhost:3000/` |
| multiplayer (`multiplayer`) | `https://multi.osudroid.moe` | `http://localhost:3000` |

## Conventions

- **Requests** to the game API are `POST`s with a form body (`application/x-www-form-urlencoded`, or `multipart/form-data` for a
  score's submission), with the fields in the order listed below.
- **Responses** of the game API are lines (`\n`, a last `\r\n` or `\n` ignored), the *line format*:
  - line 0 is `SUCCESS` or `FAIL`;
  - on `SUCCESS`, the lines after it are the payload: each line is a *record*, its fields separated by whitespace in the
    order listed, the last ones optional where noted (a record shorter than that is malformed). A response with several
    records has one per line, and possibly none.
  - on `FAIL`, line 1 is the message shown to the player and line 2, when present, a hint (see Login).
  - A response that's empty or starts with anything else is malformed, as is a failed HTTP status.
- In records, numbers are written as Java writes them (`98.5`, `0.98765`, `1234567`), booleans as `1`/`0`, mods as a JSON array
  without spaces (the game's `serializeMods()`, e.g. `[{"acronym":"HD"},{"acronym":"DT","settings":{"rateMultiplier":1.5}}]`, `[]`
  for none), and only the last field of a record may contain spaces (a player's name in a score's `data`).
- **JSON** responses (the challenge, the banners, the multiplayer HTTP endpoints) may come with any content type, and
  unknown fields are ignored.
- **`version`**: the game API's is `69`, the multiplayer's `10`.

## Signatures

The game logs in with a session key, an ECDSA key on the P-256 curve (secp256r1), and signs the requests after it with it: `sign`
is the base64 of the DER-encoded `SHA256withECDSA` signature of the request's *sign payload*, the values below joined with `|`,
each written as text (an absent optional value as the empty string).

| Request | Sign payload |
|---|---|
| `submit.php` | `userID\|ssid\|filename\|hash\|data\|version\|cs\|ar\|od\|hp\|replayFileChecksum` |
| `getrank.php` | `uid\|ssid\|hash` |
| `gettop.php` | `uid\|ssid\|playID` |
| `GET /getrooms` | `query\|uid\|sessionId\|10\|getrooms` |
| `POST /createroom` | `hostUid\|name\|maxPlayers\|beatmapMd5\|password\|sessionId\|10\|createroom` |
| room connection | `roomId\|uid\|gameSessionID\|multiplayerSessionID\|password\|10\|connect` |

A blank password is the empty string, and isn't sent. `sign_payloads.json` has examples.

On Android the key is made in the Android Keystore, attested with the server's challenge: the login sends its certificate chain,
whose leaf certificate holds the public key. Where it can't be attested (no hardware keystore, a failed attestation, desktop,
the web), the login sends the reason and the public key itself, and the server decides whether it accepts that (`FALLBACK_ALLOWED`).
A key lives at most 15 minutes, after which the next login makes a new one with a new challenge.

## Game API

### `GET attestation_challenge.php`

```json
{"challenge": "<base64 bytes>", "token": "<opaque>"}
```

The challenge the key is attested with, and the token that names it at the login. Asked again once on a 429 or 5xx.

### `POST login.php`

| Field | |
|---|---|
| `username` | |
| `password` | MD5 (lowercase hex) of the password, trimmed, followed by `taikotaiko` |
| `version` | `69` |
| `deviceManufacturer`, `deviceModel`, `androidSdk` | the device (desktop and web: the platform's name, its OS and `0`) |
| `keygenMs` | optional: how long making the key took |
| `attestationAttempt` | the number of this login attempt, from 1 |
| `attestationChain` + `attestationToken` | an attested key: its certificate chain (PEM, the leaf first) and the challenge's token |
| `attestationError` + `sessionPublicKey` | otherwise: why it isn't attested (at most 255 characters) and the public key (PEM `PUBLIC KEY`) |

`SUCCESS`, then the record `userId sessionId rank score pp accuracy username [avatarUrl]` (`login_success.txt`).

`FAIL`'s line 2 is the hint of what to do next, its action then `key=seconds` options:

- `RETRY [after=<s>] [deadline=<s>]`: log in again after `after` seconds (at least one second after the last attempt), unless
  `deadline` (or 30 seconds) passed since the first one.
- `FALLBACK_ALLOWED [after=<s>] [deadline=<s>]`: log in again as `RETRY` does, with an unattested key.
- No hint and the message `CHALLENGE_EXPIRED`: retry once with a new challenge.

### `POST submit.php` (multipart)

| Field | |
|---|---|
| `userID`, `ssid` | the session |
| `filename` | the beatmap's full name (`Artist - Title (Creator) [Version]`), trimmed |
| `hash` | the beatmap's MD5 |
| `data` | the score (below) |
| `version` | `69` |
| `cs`, `ar`, `od`, `hp` | the beatmap's original difficulty |
| `replayFile` | the replay (`application/octet-stream`, its file name) |
| `replayFileChecksum` | SHA-256 (lowercase hex) of the replay file |
| `sign` | |

`data` is the record `mods score maxCombo rank geki 300 katu 100 50 misses sliderHeadHits sliderTickHits sliderRepeatHits
sliderEndHits accuracy time perfect playerName` (`score_data.txt`): `rank` is the grade (`XH`, `X`, `SH`, `S`, `A`, `B`, `C`, `D`),
`accuracy` from 0 to 1, `time` the epoch milliseconds the play ended, `perfect` `1` for a full combo.

`SUCCESS`, then the record `rank score accuracy beatmapRank pp` (`submit_success.txt`): the player's global rank, total score,
accuracy and pp after this score, and its rank on the beatmap. A submission is sent once: a failed one isn't sent again by
itself, as the server may have stored it.

### `POST getrank.php`

Fields `hash uid ssid type sign`, `type` being `pp` or `score` (how the leaderboard is ranked).

`SUCCESS`, then one record per score, best first (`getrank_success.txt`, `getrank_empty.txt`):
`scoreId username score pp combo mark mods accuracy avatarUrl [beatmapRank]`. A record with `beatmapRank` is the player's own
best score when it's outside the scores listed; otherwise a score's rank is its position.

### `POST gettop.php`

Fields `playID uid ssid type sign`.

`SUCCESS`, then the record `mods score maxCombo mark geki 300 katu 100 50 misses hasReplay [time [sliderHeadHits [sliderTickHits
[sliderRepeatHits [sliderEndHits]]]]]` (`gettop_success.txt`, and `gettop_old.txt` for a score older than these fields).

### Replays, banners and images

- `GET upload/<scoreId>.odr` (score leaderboard) and `GET bestpp/<scoreId>.odr` (pp leaderboard): a score's replay.
- `GET game/banner.php`: `[{"Url": "<page>", "ImageLink": "<image>"}]` (`banners.json`), the main menu's banners.
- `GET <web>user/avatar/<userId>.png`, `GET <web>user/banner/<userId>.png`: images, answering `If-Modified-Since`;
  `user/avatar/0.png` is the default avatar.
- `<web>game/profile.php?uid=<userId>` (opened with the user agent `osudroid`) and `<web>user/?action=register`: web pages.

## Multiplayer

### `GET /getrooms`

Query parameters `[query] uid sessionId version sign` (`query` only when searching). The rooms, as JSON (`getrooms.json`):
`id name isLocked maxPlayers mods gameplaySettings{isRemoveSliderLock,isFreeMod} teamMode winCondition playerCount playerNames status`.

### `POST /createroom`

A JSON body `{hostUid, name, maxPlayers, beatmap?{md5,title,artist,creator,version}, password?, version, sessionId, sign}`,
answered with `{"id": "<roomId>"}` (a number, possibly as a string).

### Room connection

Socket.IO 4 (Engine.IO 4, over a WebSocket alone) to the namespace `/<roomId>` of the multiplayer server, with the `auth`
`{uid, gameSessionID, version, sign, multiplayerSessionID?, password?, lastChatId?}` (`multiplayerSessionID` when reconnecting,
`lastChatId` the last chat message received, which isn't signed). A refused connection is a `connect_error` with the reason.
The client doesn't reconnect by itself: it connects again with the room's `multiplayerSessionID`.

Values: ids are numbers sent as strings; `teamMode` is `HeadToHead` or `TeamVS`, `winCondition` `ScoreV1`, `Accuracy`,
`MaxCombo` or `ScoreV2`, a player's `status` `NotReady`, `Ready`, `MissingBeatmap` or `Playing`, a room's `status` `Idle`,
`ChangingBeatmap` or `Playing`, a team `Red` or `Blue`.

**Server to client:**

| Event | Arguments |
|---|---|
| `initialConnection` | the room (`initial_connection.json`): `id name isLocked maxPlayers mods gameplaySettings teamMode winCondition sessionId host{id} beatmap? status players[]` (a slot per `maxPlayers`, `null` when empty) and its recovery: `roundId`, `round?{allLoaded,allSkipped,loadReceived,skipReceived,scoreReceived}`, `lastResults?{roundId,scores[]}`, `recentChat[{id,uid?,message}]`, `latestChatId` |
| `error` | message |
| `playerJoined` | player (`player.json`): `id username rank status team? mods` |
| `playerLeft`, `playerKicked`, `hostChanged` | uid |
| `playerModsChanged` | uid, mods |
| `playerStatusChanged` | uid, status |
| `teamChanged` | uid, team or `null` |
| `beatmapChanged` | `{md5?, title, artist, creator, version, beatmapSetId?}` or `null` |
| `roomModsChanged` | mods |
| `roomGameplaySettingsChanged` | `{isRemoveSliderLock, isFreeMod}` |
| `teamModeChanged`, `winConditionChanged`, `roomNameChanged` | value |
| `maxPlayersChanged` | max players, as a string |
| `roomStatusChanged` | status |
| `playBeatmap` | roundId |
| `allPlayersBeatmapLoadComplete`, `allPlayersSkipRequested` | none |
| `liveScoreData` | the live leaderboard (`live_scores.json`): `[{username, score, combo, accuracy, isAlive}]` |
| `allPlayersScoreSubmitted` | the final leaderboard (`final_scores.json`): `[{uid?, username, score, mods?, maxCombo?, geki?, perfect?, katu?, good?, bad?, miss?, isAlive}]` (a team's total in team mode, without `uid`), roundId |
| `chatMessage` | uid or `null` (the server), message, id |

**Client to server:**

| Event | Arguments | Acknowledged |
|---|---|---|
| `beatmapChanged` | `{md5?, title, artist, version, creator}` (host) | |
| `hostChanged`, `playerKicked` | uid (host) | |
| `roomModsChanged` | mods (host) | |
| `roomGameplaySettingsChanged` | `{isRemoveSliderLock}` or `{isFreeMod}` (host) | |
| `teamModeChanged`, `winConditionChanged`, `roomNameChanged`, `roomPasswordChanged` | value (host) | |
| `maxPlayersChanged` | number (host) | |
| `playBeatmap` | none (host) | |
| `playerModsChanged` | mods | |
| `playerStatusChanged` | status | |
| `teamChanged` | team | |
| `liveScoreData` | `{accuracy, score, combo, isAlive}` | |
| `chatMessage` | message, a UUID the server drops repeats of | yes |
| `beatmapLoadComplete` | roundId | yes |
| `skipRequested` | roundId | yes |
| `scoreSubmission` | the score (`score_submission.json`): `{accuracy, score, username, mods, maxCombo, geki, perfect, katu, good, bad, miss, isAlive}`, roundId | yes |

An acknowledged event waits for the server's acknowledgement, `{"ok": true}` or `{"ok": false, "reason": "..."}` (`ack_ok.json`,
`ack_rejected.json`), up to 5 seconds, and is sent again after a reconnection until it's acknowledged, unless its round is
over or the recovery says the server received it (`round.loadReceived`, `skipReceived`, `scoreReceived`). A rejection isn't sent again.
