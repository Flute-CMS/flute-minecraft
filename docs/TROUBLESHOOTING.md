# Troubleshooting

Start with `/flutelink status`: `last-sync` shows the age of the last sync and, when it failed, the error
code in brackets. For details set `debug: true`, `/flutelink reload`, `/flutelink sync` and read the console.

## Error codes

| Code | Where | Cause → fix |
|---|---|---|
| `unauthorized` | sync, setup | Token missing, wrong or reset. Copy it again from Admin → Servers → Flute Link, `/flutelink setup <url> <token>`. |
| `invalid_signature` | sync, setup | **Require signature** is on but `sign-requests: false`; or the server clock is off by more than 60 s (fix NTP); or a proxy rewrites the path/query or body. |
| `too_many_requests` | any | Rate limit per server token. The plugin waits `Retry-After`. Two servers sharing one token? Give each its own. |
| `network_error` | any | Site unreachable: wrong URL, DNS, firewall, TLS certificate, timeout (`http.*`). Try `curl -X POST -d '{}' <web-url>/api/v1/link/sync` from the game host — a JSON `401 unauthorized` means the network is fine. |
| `server_error` | any | Site-side error (5xx). Check the site logs; the plugin retries with backoff. |
| `http_404` / other `http_*` | any | The response was not a Game Link envelope: wrong `web-url` (sub-directory missing?), a CDN/WAF page, or a site without Game Link v1. |
| `bad_request` | any | Malformed request, usually an unsupported identity. Report it with a `debug` log. |
| `not_linked` | `/login`, `/balance`, menu, `chargeBalance` | The player has not linked yet → `/link <code>`. |
| `link_code_invalid` | `/link` | Code wrong, expired (10 min) or used. Get a new one. |
| `already_linked` | `/link` | This Minecraft account belongs to another site account. Unlink it there first. |
| `feature_disabled` | menu | The admin switched the menu off for this server. |
| `unknown_menu_item` / `menu_item_disabled` | menu | Menu changed meanwhile; the plugin refetches it. |
| `charge_disabled`, `insufficient_funds`, `purchases_blocked`, `idempotency_conflict` | `chargeBalance` | See the protocol spec §7.4. |

A cloud proxy (Cloudflare etc.) in front of the site must let `/api/v1/link/*` through without a browser
challenge — a challenge page shows up as `http_403`/`http_503`.

## Offline-mode UUIDs

Players on an offline-mode server have name-derived (v3) UUIDs. The protocol does not accept them: such
players get `common.offline-mode` from `/link`, `/login`, `/balance` and `/menu`, are left out of the
player list, and their events carry no identity. Fixes:

- Turn on `online-mode`, or
- run behind Velocity (modern forwarding) or BungeeCord (IP forwarding) with an online-mode proxy, so backends
  see real UUIDs.

There is no way to link offline-mode accounts. (A hidden `debug-allow-offline-uuids: true` key exists for
automated tests with bots — never use it in production: anyone could take over another player's link by
joining under their name.)

## Commands from the site do not run

1. `/flutelink status` — is the last sync OK and is the action listed under `actions`? An action not listed
   (e.g. `group.add` without LuckPerms) is acked `failed: unsupported_action`.
2. Commands for an offline player are acked `deferred` and stay on the site (not in `/flutelink queue`); the
   site re-delivers them at the sync that follows the player's join. `require_online` commands and
   `message.player` / `message.title` / `notify.player` behave this way.
   A `raw` command refused by `raw-commands.blacklist` logs `refused by raw-commands.blacklist`.
3. Console warnings `command #N … failed: <reason>` show the result; `Unknown command` means the console
   rejected a `raw` command.
4. Commands past `expires_at` are acked `failed: expired` and never run.

## Menu does not open

- `menu.disabled` message: the menu is off in `config.yml` (`menu.enabled`), for this server in the admin, or
  the plugin is not configured.
- Items show as paper: `icon_game` is not a valid Material name on this Minecraft version.

## `/balance` or `/login` runs another plugin

Another plugin owns the command. Use `/fbalance`, `/flogin`, `/fmenu`, `/flink` or `/flutelink <sub>`
([COMMANDS](COMMANDS.md)).

## Events missing

- Chat: `events.chat` is `false` by default.
- Votes: NuVotifier must be installed as `Votifier`, `events.votes: true`.
- Bans without LiteBans: only bans followed by a kick of an online player are seen; unbans never are.
- The buffer holds 1000 events while the site is down; older ones are dropped.

## Tests fail from a non-ASCII path on Windows

`ClassNotFoundException` for test classes when the project path has Cyrillic/CJK characters: the JDK
launcher reads Gradle's argfile in the ANSI codepage. Build from an ASCII path, or enable "Use Unicode UTF-8
for worldwide language support" in Windows region settings. `shadowJar` itself is unaffected.

## Still stuck

Post `/flutelink status`, the `debug` log of one `/flutelink sync`, and the site's log for that request.
