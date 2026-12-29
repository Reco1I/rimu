# The online API

What rimu! speaks to its server, [rimu-server](https://github.com/Reco1I/rimu-server), whose address the game is built with
(`OnlineServer`: `-PonlineServerUrl=http://localhost:3000`, or `ONLINE_SERVER_URL` in the environment or in local.properties). A
game built without one is always offline. It isn't osu!droid's API, and the game doesn't connect to osu!droid's server.

`shared/src/desktopTest/resources/online/submission.json` is a submission the game's tests write and the server's tests read (a copy
in its `test/fixtures/`): a change to it changes them on both sides. `OnlineServerTest` plays a session against a running server.

## Conventions

- Everything is under `/api/v1/`, as JSON, and answers `200`, `201` for what it creates or `204` for nothing. Unknown fields are ignored.
- A refused request answers a `4xx` or `5xx` status with `{"error": {"code": "wrong_credentials", "message": "Wrong name or password"}}`:
  the code is for the game, the message is shown to the player.
- Requests marked **token** are made as a player, with `Authorization: Bearer <token>`. Without a valid one they answer `401`
  `unauthorized`, and the player has to log in again.
- Accuracies go from 0 to 1, times are milliseconds since the epoch, and mods are as the game's `serializeMods()` writes them:
  `[{"acronym": "HD"}, {"acronym": "CS", "settings": {"rateMultiplier": 1.25}}]`.

## Requests

| Request | Answer |
|---|---|
| `POST users` `{username, password}` | registers and logs in: `{token, user}` (`409` `username_taken`) |
| `POST sessions` `{username, password}` | logs in: `{token, user}` (`401` `wrong_credentials`) |
| `DELETE sessions/current` **token** | logs out |
| `GET users/me` **token**, `GET users/<id>` | the *user* |
| `GET users/<id>/scores` | `{scores}`: the player's best *score* on each ranked beatmap, at most 100, the highest pp first |
| `GET users/<id>/avatar` | the avatar's image, answering `If-Modified-Since` |
| `GET beatmaps/<md5>/scores?sort=score\|pp` **token** | `{scores, own}`: the best *score* of each player, at most 50, and the player's own wherever it is, or `null` |
| `POST scores` **token** | submits a score, see below: `{score, beatmapRank, user}` |
| `GET scores/<id>` | the *score* |
| `GET scores/<id>/replay` | its replay |
| `GET banners` | `{banners: [{url, imageUrl}]}`: the main menu's banners |

Outside of the API, `/users/<id>` is a player's profile page and `/register` the registration, which the game opens.

A **user** is `{id, username, avatarUrl, rank, pp, rankedScore, accuracy}`.

A **score** is `{id, position?, user: {id, username, avatarUrl}, beatmap: {md5, name}, mods, score, maxCombo, mark, hits: {great, ok, meh,
miss, geki, katu}, sliderHits: {heads, ticks, repeats, ends}, accuracy, pp, playedAt}`:

- `position` is its rank, in a leaderboard alone;
- `great` counts the gekis too, `ok` the katus, and the slider hits are `-1` when unknown;
- `score` has the mods' multiplier;
- `pp` is `null` until the server calculates it, as it's calculated apart from the submission.

## Sessions

The token of a login is what the game keeps (`OsuSettings.OnlineToken`), never the password. A session lasts 90 days since it was
last used. The game resumes it as it starts with `users/me`, and forgets it once the server answers `unauthorized`.

## Submitting a score

The request's body is the replay's file (at most 5 MB), which the server stores as it comes. The rest goes in headers:

- `Content-Digest: sha-256=:<base64>:`, the SHA-256 of the replay: a file that isn't the one of the digest is refused.
- `Rimu-Score`, the base64 of this JSON (UTF-8):

```json
{
  "beatmap": {"md5": "0123456789abcdef0123456789abcdef", "name": "Artist - Title (Mapper) [Hard]", "od": 8},
  "mods": [{"acronym": "HD"}],
  "rawScore": 12345678,
  "maxCombo": 812,
  "hits": {"great": 640, "ok": 34, "meh": 2, "miss": 1, "geki": 301, "katu": 12},
  "sliderHits": {"heads": 410, "ticks": 255, "repeats": 38, "ends": 406},
  "playedAt": 1765280000000
}
```

The server works out the accuracy, the mark and the score with the mods' multiplier. The `od` is for the beatmaps it doesn't know. It
refuses mods that aren't ranked (`422` `unranked_mods`) and a replay it already has (`409` `already_submitted`). The game sends a
score once: a failed submission isn't sent again by itself.

## Multiplayer

**The server doesn't have it yet**, so the game doesn't let it be entered (`MultiplayerClient.isAvailable`) but in the UI tests. What
follows is what the client speaks, for the server to come. Its requests carry the session's token as the others do.

- `GET /getrooms?[query]&version`: the rooms (`getrooms.json`): `id name isLocked maxPlayers mods
  gameplaySettings{isRemoveSliderLock,isFreeMod} teamMode winCondition playerCount playerNames status`.
- `POST /createroom` `{name, maxPlayers, beatmap?{md5,title,artist,creator,version}, password?, version}`, answered with
  `{"id": "<roomId>"}` (a number, possibly as a string).

### Room connection

Socket.IO 4 (Engine.IO 4, over a WebSocket alone) to the namespace `/<roomId>`, with the `auth`
`{uid, token, version, multiplayerSessionID?, password?, lastChatId?}` (`multiplayerSessionID` when reconnecting, `lastChatId` the
last chat message received). A refused connection is a `connect_error` with the reason. The client doesn't reconnect by itself: it
connects again with the room's `multiplayerSessionID`. The `version` is `10`.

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
| `allPlayersScoreSubmitted` | the final leaderboard (`final_scores.json`): `[{uid?, username, score, mods?, maxCombo?, geki?, perfect?, katu?, good?, bad?, miss?, isAlive}]`, roundId |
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
