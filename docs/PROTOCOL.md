# FluteMC Link — wire protocol

This document is the authoritative description of everything that travels
between the plugin and the Flute CMS. It is written so that a CMS-side
engineer can implement the server half without reading a single line of the
plugin source.

---

## 1. Transport

* **Direction:** plugin → CMS (pull / push). The CMS never opens a
  connection to the plugin.
* **Protocol:** HTTPS preferred, HTTP allowed for localhost / LAN only.
* **Encoding:** UTF-8 JSON (`Content-Type: application/json; charset=utf-8`).
* **Version:** there is no `Accept-Version` negotiation. Additive fields
  are allowed in both directions without bumping the protocol.

---

## 2. Authentication

Every request carries the following headers:

```
X-Server-Id:        <integer>                    mandatory
X-Server-Token:     <opaque string, 16+ bytes>   mandatory
X-Server-Signature: <hex-lowercase>              optional, see §2.1
User-Agent:         FluteMCLink/<version> (<server-software>)
```

The CMS MUST:

1. Resolve `X-Server-Id` to a row in its `servers` table.
2. Compare its stored `token` against `X-Server-Token` using a constant-time
   comparison (`hash_equals` in PHP, `crypto_compare_digest` in Python).
3. If `hmac-enabled` is true for the server, also verify
   `X-Server-Signature` — see §2.1.

If any check fails, return `401 Unauthorized` with an empty body.

### 2.1 HMAC-SHA256 signature

When the plugin has `hmac-enabled: true` in its config, it additionally
sends:

```
X-Server-Signature: hex(hmac_sha256(raw_request_body, server_token))
```

Reference PHP:

```php
$expected = hash_hmac('sha256', $request->getContent(), $server->token);
if (!hash_equals($expected, $request->header('X-Server-Signature') ?? '')) {
    abort(401);
}
```

The plugin signs the *exact* byte stream sent on the wire, so the CMS must
verify it before any middleware that re-parses or re-serialises the body.
Laravel: use `$request->getContent()`, not `$request->input()`.

---

## 3. Rate limiting

Recommended server-side throttling (Laravel example):

```php
Route::middleware(['throttle:120,1'])->group(function () { ... });
```

The plugin never makes more than one sync cycle in flight; bursts come from
player join/quit events triggering an extra sync the tick after.

---

## 4. Endpoints

All endpoints are rooted at
`{{ web-url }}/api/minecraft/servers/{{ server-id }}/…`.

### 4.1 `POST /sync`

The main polling endpoint. The plugin sends a state snapshot and expects
commands / balance updates / kicks / announcements in return.

**Request body:**

```json
{
  "server_id": 7,
  "players_online": 2,
  "players_max": 100,
  "tps": 19.98,
  "ram_used": 2048,
  "ram_max": 8192,
  "uptime_seconds": 3600,
  "full_snapshot": true,
  "players": [
    {
      "uuid": "e0aab4fa-f361-4b6f-9a64-f7b2a9fa9cd5",
      "name": "Steve",
      "ip": "198.51.100.4",
      "ping": 34,
      "world": "world",
      "groups": ["default", "vip"],
      "balance": 5000.0,
      "playtime_ticks": 144000
    }
  ],
  "version": "1.0.0",
  "server_software": "Paper 1.20.6-139-main",
  "timestamp": 1710000000
}
```

* `full_snapshot` is `true` only on the first sync after plugin start /
  reload. Use it as a cue to reset cached state on the CMS side.
* `groups` is omitted (empty list) when LuckPerms is not installed.
* `balance` is `null` when no Vault provider is registered.
* `playtime_ticks` is Bukkit's `PLAY_ONE_MINUTE` statistic — 20 ticks = 1s.

**Response body:**

```json
{
  "status": "ok",
  "timestamp": 1710000000,
  "commands": [
    {
      "id": 42,
      "player_uuid": "e0aab4fa-f361-4b6f-9a64-f7b2a9fa9cd5",
      "player_name": "Steve",
      "command": "give {player} diamond 64",
      "require_online": true
    }
  ],
  "balance_updates": {
    "e0aab4fa-f361-4b6f-9a64-f7b2a9fa9cd5": 100.0,
    "Alex": -50.0
  },
  "group_updates": {
    "e0aab4fa-f361-4b6f-9a64-f7b2a9fa9cd5": ["default", "vip"]
  },
  "kicks": {
    "Alex": "&cYou were banned on our website."
  },
  "vote_goal": {
    "current": 327,
    "target": 500,
    "reward": "Diamond Helmet for everyone online",
    "period": "monthly",
    "resets_at": 1730419200
  },
  "announcements": [
    { "id": 7, "type": "broadcast", "message": "&aRaffle winner: Steve!" }
  ],
  "next_sync": 30,
  "maintenance": false
}
```

* Every collection field is optional — omit or send `null` to mean "none".
* `status` must be `"ok"`. Anything else is treated as a soft failure and
  logged, but does not trigger a reconnect.
* `balance_updates` values are *deltas* — positive deposits, negative
  withdraws. Apply them against Vault's current balance.
* `group_updates` is *informational*: the plugin does not write to
  LuckPerms itself. If you want to add/remove a group, queue a
  `lp user <player> parent add <group>` command instead.
* `kicks` immediately disconnects the listed players if they are online.
* `announcements[].type` ∈ `broadcast | player | actionbar | title`.
  Legacy-color codes (`&a`, `&#ff0000`, …) are understood.
* `vote_goal` is optional. Fields: `current`, `target`, `reward`,
  `period`, `resets_at` (epoch seconds) — all nullable. The plugin
  caches the latest goal and exposes it as `%flutelink_vote_goal_*%`
  placeholders. Omit the field or send `null` to clear the cache.
* `next_sync` is advisory — the plugin ignores it in 1.0.0 but may respect
  it in future versions.
* `maintenance: true` suppresses command execution on the plugin side until
  the next non-maintenance response.

### 4.2 `POST /commands/executed`

Batch reports the outcome of commands pulled in previous sync cycles.

**Request body:**

```json
{
  "items": [
    { "id": 42, "status": "executed", "reason": null },
    { "id": 43, "status": "failed",   "reason": "player_offline" }
  ]
}
```

* `status` ∈ `executed | failed`.
* `reason` (nullable) is a short machine-readable token —
  `player_offline`, `dispatch_returned_false`, `<JavaExceptionClass>`.
* The CMS should mark the row accordingly in the `command_queue` table.
  Once reported, a command must not be resent.

**Response:** any 2xx is treated as success. Body is ignored.

### 4.3 `POST /link`

Associates an in-game player with a CMS website account using a short-lived
one-time code the user copied from their profile page.

**Request body:**

```json
{
  "uuid": "e0aab4fa-f361-4b6f-9a64-f7b2a9fa9cd5",
  "name": "Steve",
  "code": "ABCD-1234"
}
```

**Response body:**

```json
{
  "status": "ok",
  "website_user": "steve42",
  "message": "Linked successfully."
}
```

On failure:

```json
{
  "status": "error",
  "message": "Invalid or expired code."
}
```

The plugin echoes `website_user` or `message` back to the player in chat.

### 4.4 `POST /ban`

Notification of a local ban / unban. Fire-and-forget.

**Request body:**

```json
{
  "action": "ban",
  "uuid": "...",
  "name": "Alex",
  "reason": "cheating",
  "banned_by": "CONSOLE",
  "expires_at": 1710100000
}
```

* `action` ∈ `ban | unban`.
* `expires_at` is Unix seconds; `null` means permanent.

### 4.5 `POST /event`

Generic event stream for audit-log / newsfeed / discord-webhook use cases.

**Request body:**

```json
{
  "type": "player_join",
  "uuid": "...",
  "name": "Steve",
  "timestamp": 1710000000,
  "data": { "ip": "198.51.100.4" }
}
```

Built-in types emitted by the plugin:

| `type`          | `data`                                |
|-----------------|---------------------------------------|
| `player_join`   | `{ "ip": "..." }`                     |
| `player_quit`   | `{ "session_seconds": 1234 }`         |
| `player_chat`   | `{ "message": "..." }` (opt-in)       |

CMS-side behaviour is entirely its own — the plugin does not read the
response body; any 2xx is treated as success.

---

## 5. Reference database schema (Flute CMS side)

```sql
CREATE TABLE servers (
  id              BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
  name            VARCHAR(64)  NOT NULL,
  url             VARCHAR(255) NOT NULL,
  token           VARCHAR(128) NOT NULL,
  is_online       TINYINT(1)   NOT NULL DEFAULT 0,
  last_sync_at    TIMESTAMP    NULL,
  players_online  SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  players_max     SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  tps             DECIMAL(4,2) NULL,
  ram_used_mb     INT          NULL,
  ram_max_mb      INT          NULL,
  created_at      TIMESTAMP    NOT NULL,
  updated_at      TIMESTAMP    NOT NULL,
  UNIQUE KEY uq_servers_token (token)
);

CREATE TABLE server_command_queue (
  id           BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
  server_id    BIGINT UNSIGNED NOT NULL,
  player_uuid  CHAR(36)     NULL,
  player_name  VARCHAR(16)  NULL,
  command      TEXT         NOT NULL,
  require_online TINYINT(1) NOT NULL DEFAULT 0,
  status       ENUM('pending','executed','failed') NOT NULL DEFAULT 'pending',
  attempts     INT UNSIGNED NOT NULL DEFAULT 0,
  reason       VARCHAR(64)  NULL,
  created_at   TIMESTAMP    NOT NULL,
  executed_at  TIMESTAMP    NULL,
  INDEX ix_queue_pending (server_id, status, id)
);

CREATE TABLE server_transactions (
  id           BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
  server_id    BIGINT UNSIGNED NOT NULL,
  user_id      BIGINT UNSIGNED NULL,      -- CMS user that triggered it
  player_uuid  CHAR(36),
  player_name  VARCHAR(16),
  product_id   BIGINT UNSIGNED NULL,
  amount       DECIMAL(10,2) NULL,
  currency     CHAR(3)       NULL,
  queue_ids    JSON          NULL,        -- id(s) in server_command_queue
  status       ENUM('pending','sent','executed','failed') NOT NULL DEFAULT 'pending',
  created_at   TIMESTAMP     NOT NULL,
  executed_at  TIMESTAMP     NULL,
  INDEX ix_tx_status (server_id, status)
);

CREATE TABLE server_online_players (
  server_id   BIGINT UNSIGNED NOT NULL,
  player_uuid CHAR(36)   NOT NULL,
  player_name VARCHAR(16) NOT NULL,
  joined_at   TIMESTAMP  NOT NULL,
  updated_at  TIMESTAMP  NOT NULL,
  world       VARCHAR(64) NULL,
  ping        SMALLINT   NULL,
  PRIMARY KEY (server_id, player_uuid)
);

CREATE TABLE server_bans (
  id           BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
  server_id    BIGINT UNSIGNED NOT NULL,
  player_uuid  CHAR(36)    NOT NULL,
  player_name  VARCHAR(16) NOT NULL,
  reason       TEXT        NULL,
  banned_by    VARCHAR(64) NULL,
  expires_at   TIMESTAMP   NULL,
  unbanned_at  TIMESTAMP   NULL,
  created_at   TIMESTAMP   NOT NULL,
  INDEX ix_bans_server_uuid (server_id, player_uuid)
);

CREATE TABLE server_link_codes (
  id          BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
  user_id     BIGINT UNSIGNED NOT NULL,       -- CMS user
  code        VARCHAR(16) NOT NULL,
  expires_at  TIMESTAMP   NOT NULL,
  consumed    TINYINT(1)  NOT NULL DEFAULT 0,
  UNIQUE KEY uq_link_codes_code (code)
);

CREATE TABLE user_minecraft_accounts (
  user_id      BIGINT UNSIGNED NOT NULL,
  server_id    BIGINT UNSIGNED NOT NULL,
  player_uuid  CHAR(36) NOT NULL,
  player_name  VARCHAR(16) NOT NULL,
  linked_at    TIMESTAMP NOT NULL,
  PRIMARY KEY (user_id, server_id)
);
```

---

## 6. Security checklist for CMS implementers

1. **Use `hash_equals` / constant-time comparisons** for `X-Server-Token`
   and `X-Server-Signature`. A plain `==` is vulnerable to timing attacks.
2. **Verify the HMAC against the raw body** (`php://input`,
   `$request->getContent()`) before any JSON parse middleware runs.
3. **Enforce HTTPS** in production. HTTP leaks the token.
4. **Rate-limit per server id**, not per IP. Minecraft servers can be
   behind load balancers.
5. **Sanitise commands** before inserting into `server_command_queue`.
   Never concatenate user input into the command string.
6. **Use queue.command `TEXT` column with LIMIT 4096 chars** to avoid
   gigantic queue rows that can OOM the plugin queue.
7. **Soft-delete reported commands** — keep them for at least 24 h so an
   admin can audit "what was executed for whom".
8. **Do not trust `player_uuid` on `/link`**: the plugin guarantees the
   UUID belongs to the caller, so this is safe, but still keep an
   invalidation path (`UPDATE user_minecraft_accounts SET player_uuid=NULL`)
   in case of account disputes.
9. **Log `IP`** from the HTTP layer (`X-Forwarded-For` when appropriate) in
   addition to the plugin-provided `ip` field — the plugin cannot be
   trusted for forensic detail.
10. **Rotate the token** on suspicion of compromise — the plugin reads
    `token` from `config.yml`, so ops flow is: rotate in CMS → paste into
    config → `/flutelink reload`.

---

## 7. Versioning

This document describes **protocol version 1** as implemented by plugin
1.0.0. Future additive changes (new endpoints, new optional fields) do not
require a version bump; a breaking change will introduce
`Accept-Version: 2` negotiation and a parallel `/api/minecraft/v2/…` path.
