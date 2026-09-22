# Configuration

`plugins/FluteMCLink/config.yml`. Apply changes with `/flutelink reload` (restarts every service; waiting
commands are saved and restored).

## Connection

| Key | Default | Meaning |
|---|---|---|
| `web-url` | `""` | Site URL, `http://` or `https://`. Trailing slashes are stripped; a sub-directory install is fine. |
| `token` | `""` | Per-server token `flute_srv_<48 hex>` from Admin → Servers → server → Flute Link. |
| `sign-requests` | `false` | Sign every request (HMAC-SHA256). Turn on together with **Require signature** in the admin. See [SECURITY](SECURITY.md). |

The plugin is "configured" when `web-url` starts with `http(s)://` and `token` is non-empty.
`/flutelink setup <url> <token>` writes both keys for you.

There is no sync-interval key: the site sets it with `next_sync` (5–10 s while commands wait, 30–60 s
otherwise).

## Delivery

| Key | Default | Meaning |
|---|---|---|
| `commands-per-tick` | `5` | Commands executed per server tick (min 1). |
| `persistent-queue` | `true` | Keep delayed commands, unsent acks and the 24 h dedupe list in `plugins/FluteMCLink/queue.json`. Turn off only if you accept re-running or losing commands after a crash. |
| `max-queue-size` | `10000` | Commands held locally (min 100). When full, new ones are not taken and the site re-offers them later. |
| `raw-commands.allowed` | `true` | Run `kind: raw` console commands from the site. `false` = structured actions only (`raw` acked `failed: unsupported_action`). |
| `raw-commands.blacklist` | `[stop, restart, reload, rl, op, deop, plugman, flutelink]` | Commands the site may never run (acked `failed: invalid_args`). A rule matches the whole command or its first words, case-insensitive; `/` and `namespace:` are ignored (`minecraft:stop` = `stop`). |
| `http.connect-timeout` | `10` | Seconds. |
| `http.read-timeout` | `15` | Seconds. |
| `http.call-timeout` | `20` | Seconds, whole request. |

## Menu

| Key | Default | Meaning |
|---|---|---|
| `menu.enabled` | `true` | `false` turns the chest menu off locally and stops reporting menu capabilities, so the site never offers it. The site can also switch it off per server (`menu_enabled`). |

## Events

| Key | Default | Meaning |
|---|---|---|
| `events.chat` | `false` | Send `player.chat` for every chat message. Verbose on busy servers. |
| `events.bans` | `true` | Send `ban.issued` / `ban.lifted` (LiteBans; vanilla ban list otherwise). |
| `events.votes` | `true` | Send `vote` (NuVotifier). |

`player.join` / `player.quit` are always sent.

## Integrations

Each one is used only when the plugin is installed; set `false` to ignore it.

| Key | Default | Plugin | Used for |
|---|---|---|---|
| `integrations.economy` | `true` | Vault + economy | `economy.deposit` / `economy.withdraw`, balance in `players[].extra` |
| `integrations.luckperms` | `true` | LuckPerms | `group.add` / `group.remove`, `players[].groups` |
| `integrations.litebans` | `true` | LiteBans | `ban.apply` / `ban.lift` through LiteBans, ban events |
| `integrations.skinsrestorer` | `true` | SkinsRestorer | skin texture in `players[].extra` |
| `integrations.essentials` | `true` | EssentialsX | mute / jail flags in `players[].extra` |

Details: [INTEGRATIONS](INTEGRATIONS.md).

## Misc

| Key | Default | Meaning |
|---|---|---|
| `track-playtime` | `true` | Add the `PLAY_ONE_MINUTE` statistic (ticks) to `players[].extra`. |
| `debug` | `false` | Log every request (method, path, body) and response. The token is never logged, but bodies contain player data. |

## messages.yml

Every player-facing string. Legacy `&` colours (`&a`, `&#ff0000`) and MiniMessage tags both work;
`{prefix}` inserts the `prefix` key. A key missing from your file falls back to the jar's default, so
partial overrides are safe. Reloaded by `/flutelink reload`.

Menu labels, prices and descriptions are not here — they come from the site in the player's locale.
