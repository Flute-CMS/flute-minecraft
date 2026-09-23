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

## Offline-mode servers

Players on an offline-mode ("cracked") server have name-derived version-3 UUIDs. The plugin sends them as
`minecraft_offline` identities (Mojang ids stay `minecraft`) and reports `platform.auth_mode: offline`.
The site accepts them only if the admin sets the server's auth mode to match — Admin → Servers → server →
Flute Link:

- **Offline** — no login plugin. Players can `/link` and are reported, commands reach them, but `/login`,
  `/balance` charges and acting as their account in `/menu` are refused (`403 identity_unverified` →
  `common.offline-mode`; the menu renders as for a guest). Anyone joining under a name gets what was bought
  for that name — nothing more.
- **Offline with auth plugin** (`offline_protected`) — AuthMe, LimboAuth, nLogin, … make every player log in to
  their name, so account actions are allowed.

With the server left on **Online** (the default) the site drops every `minecraft_offline` player and refuses
their `/link` with `bad_request`. An offline server can never speak for a Mojang account.

With **AuthMe** or **nLogin** on an offline server (own `auth_mode: offline`), a joining player is *pending*
until the auth plugin's login event (AuthMe `LoginEvent`, nLogin `AuthenticateEvent`, session logins
included): they are left out of `players`, none of their events are sent (`player.join` goes out at login),
every site command addressed to them is acked `deferred`, and `/link`, `/login`, `/balance`, `/menu` answer
`common.login-first`. Quitting before login drops them silently. **LimboAuth** runs on the Velocity proxy, so
the backend only ever sees players who already logged in — nothing to wait for there. Without an auth plugin,
and on online-mode servers, players are reported on join as before.

The old hidden `debug-allow-offline-uuids` key is ignored.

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
