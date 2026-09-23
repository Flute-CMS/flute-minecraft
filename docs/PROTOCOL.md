# Protocol

FluteMCLink speaks **Flute Game Link API v1**. The specification — endpoints, payloads, error codes,
signature, menu format — lives in the Flute CMS repository:
**`app/Core/Api/GameLink/PROTOCOL.md`**. This page only says how this plugin implements it.

## Transport

- Base `<web-url>/api/v1/link`, JSON, outbound only. `Authorization: Bearer <token>`,
  `User-Agent: FluteMCLink/<version> (<server>/<bukkit version>)`.
- Optional request signing (`X-Flute-Timestamp` + `X-Flute-Signature`) when `sign-requests: true` — spec §1.2.
  Timestamps are strictly increasing per process.
- Errors: the plugin reads `errors[0].code` from the envelope. Network failures surface as `network_error`,
  a non-JSON 5xx as `server_error`.
- Backoff: 429, 5xx and network errors → 5, 10, 20 … up to 300 s, or `Retry-After` when sent. Other 4xx on
  sync (e.g. `unauthorized`) → retry every 60 s, logged once and then every 20th time.

## Endpoints used

| Endpoint | When |
|---|---|
| `POST /link/sync` | Heartbeat. First one 1 s after start, then every `next_sync` s (30 if absent); at most 5 s while acks are unsent. Extra syncs 1 s after a join or quit, after an `ok` menu action, and on `/flutelink sync`. |
| `POST /link/events` | Every 5 s, batches of ≤ 100. |
| `POST /link/accounts/link` | `/link <code>` |
| `POST /link/accounts/login-url` | `/login` |
| `GET /link/players/minecraft:<uuid>` | `/balance` |
| `GET /link/menu` | Opening the menu (`identity`, `locale` = client language, e.g. `ru`, `name`). |
| `POST /link/menu/action` | Menu clicks. |
| `POST /link/balance/charge` | Only through `FluteLinkAPI.chargeBalance` ([API](API.md)). |

Acks always travel inside the next sync (`sync.acks`, ≤ 100 per sync); `/link/commands/ack` is not called.

## Identity

`{"type": "minecraft", "value": "<dashed UUID>"}`, compact `minecraft:<uuid>` in URLs. Version-3
(offline-mode, name-derived) UUIDs are sent as `minecraft_offline`; everything else as `minecraft`. Commands
addressed to either type are matched to the player's UUID. `platform.auth_mode` is `online` when
`online-mode` is on or proxy forwarding is configured (spigot.yml `settings.bungeecord`, Paper
`proxies.velocity.enabled` + `online-mode`), otherwise `offline`; the site enforces the admin's auth mode
([TROUBLESHOOTING](TROUBLESHOOTING.md#offline-mode-servers)).

## Sync body

- `platform.game` = `minecraft`, `software` = server name + Bukkit version, `plugin` = `FluteMCLink/<version>`.
- `full` is always `true`: `players` is the complete list of online v4 players, each with `name`, `ping`,
  `groups` (LuckPerms, else empty) and `extra`.
- `extra.flutemclink`: `world`, `balance` (Vault), `playtime_ticks`, `skin` (SkinsRestorer), `essentials`
  (`muted`, `jailed` — only when set), `placeholders` (see `track_placeholders` below).
  Other plugins add `extra.<namespace>` through `DataContributor`.
- `metrics`: `tps`, `mspt`, `ram_used_mb`, `ram_max_mb`, `map` (first world), `hostname` (MOTD without
  colour codes), `version`.
- `capabilities.link` = `true`; `capabilities.menu` only while `menu.enabled: true`.

### Optional `data` keys read from the sync response

Nothing in core sends these; a site module may add them (`LINK_SYNC_CONTRIBUTOR`).

| Key | Shape | Used for |
|---|---|---|
| `vote_goal` | `{current, target, reward, period, resets_at (unix s)}` | `%flutelink_vote_goal_*%` |
| `site_balances` | `{"<uuid>": 12.5, …}` | `%flutelink_site_balance%` |
| `track_placeholders` | `["%vault_eco_balance%", …]` | resolved per player into `extra.flutemclink.placeholders` (PlaceholderAPI) |

## Actions

`platform.capabilities.actions` lists only what this server can run right now:

| Action | Implementation | Needs |
|---|---|---|
| `raw` | `Bukkit.dispatchCommand` as console; `false` → failed `Unknown command` | — |
| `player.kick` | kick with `reason`; player offline → `done` (nothing to do) | — |
| `message.player` | chat message | player online |
| `message.broadcast` | chat message to everyone | — |
| `message.title` | title + subtitle; `fade_in`/`stay`/`fade_out` in ticks (10/70/20) | player online |
| `notify.player` | title + chat line | player online |
| `ban.apply` | `litebans:ban <name> [duration] [reason]` with LiteBans, vanilla profile ban list otherwise (EssentialsX reads that list); online player is kicked | — |
| `ban.lift` | `litebans:unban <name>` or vanilla pardon | — |
| `group.add` / `group.remove` | LuckPerms API; `expires_at` → temporary group; works for offline players | LuckPerms |
| `economy.deposit` / `economy.withdraw` | Vault, `amount > 0`; works for offline players | Vault + economy provider |
| `admin.reload`, `vip.reload` | no-op → `done` (nothing cached here) | — |
| `menu.refresh` | drops cached menus (the player's, or all) | — |

`comms.*` and any unknown name → `failed: unsupported_action`. Missing / malformed arguments →
`failed: invalid_args`. Text accepts `&` colour codes.

## Delivery

- Commands are parsed from `sync.commands` into a local queue and run on the main thread,
  `commands-per-tick` per tick.
- `delay` is honoured; after `expires_at` a command is acked `failed: expired` without running.
- `require_online` with the player away → ack `deferred` (`player_offline`, no `retry_in`) and the command is
  dropped locally: the site stays the source of truth. A join (or quit) triggers one early sync ~1 s later; the
  site sees the player in `players` and re-delivers the command, so one cancelled or expired on the site
  meanwhile never runs. Actions that need an online player (`message.player`, `message.title`,
  `notify.player`) without `require_online` are deferred the same way with `retry_in: 60` (the site cannot
  see they need the player). Only local `FluteLinkAPI#queueCommand` commands wait in the queue for their player.
  Since 1.1.0 the plugin keeps no local copy of deferred site commands; copies parked by older versions are
  dropped from `queue.json` on load.
- Ids executed successfully are remembered for 24 h; a re-delivered id is acked `done` without running
  again. A re-delivered id still in the queue (waiting for its `delay`) gets its new `claim_token`. An action for a player without a Minecraft identity fails `invalid_args`.
- Queue, unsent acks and the dedupe list are saved to `plugins/FluteMCLink/queue.json` after every change
  (`persistent-queue`).

## Events sent

| Type | When | `data` |
|---|---|---|
| `player.join` | join | `{}` |
| `player.quit` | quit | `session_seconds` |
| `player.chat` | chat, only with `events.chat: true` | `message` |
| `vote` | NuVotifier vote (`events.votes`) | `service`; identity only if the voter's UUID is known to the server |
| `ban.issued` | LiteBans ban, or vanilla: a kick of a player on the ban list (`events.bans`) | `reason`, `by`, `expires_at` (unix s or null), `source` (`litebans`/`vanilla`), `ip_ban` (LiteBans) |
| `ban.lifted` | LiteBans unban only | `by`, `reason`, `source` |

Plus anything other plugins send through `FluteLinkAPI.sendEvent`. Up to 1000 events are buffered while
the site is unreachable (oldest dropped first); a batch refused with a non-retryable 4xx is dropped.

## Menu

Rendered as a 6-row chest: 45 items per page, bottom row = navigation (back 45, previous 48, close 49,
next 50). Reported capabilities:

```json
{"images": false, "descriptions": true, "html": false, "qr": false, "colors": true,
 "input": false, "max_items_per_page": 45, "max_title_len": 32}
```

- Item material: `icon_game` (a Material name), else the generic `icon` map (`user` → player head,
  `coins` → gold nugget, `crown` → golden helmet, `star` → nether star, `shop` → emerald, …), else
  book (page) / paper (button) / oak sign (info).
- Name = `label`; lore = `description`, `price_label`, and `reason` for disabled items. Toggles are
  lime / grey dye. A page's own `description` is shown on the close button.
- `confirm` actions and `result: confirm` answers open a Confirm / Cancel dialog, then repost with
  `payload.confirmed = true`. Every post carries a fresh `request_id`.
- Answers: `message` → chat, `notify` → title, `open_url` → clickable chat link (inventory closes),
  `refresh` → refetch and stay on the same page, `unknown_menu_item` → refetch.
- The menu tree is cached per player until `menu_version` changes, `menu.refresh` arrives, the player
  quits, or links an account.
- `menu_enabled: false`, `enabled: false` or `feature_disabled` → `/menu` answers `menu.disabled`.
- The plugin never charges or executes a menu action itself; the site does, and delivery commands arrive
  with the next sync.
