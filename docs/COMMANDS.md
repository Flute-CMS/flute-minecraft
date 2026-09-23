# Commands

## Player commands

Permission `flutelink.link` (default: everyone). All site calls run off the main thread.

| Command | Aliases | Does |
|---|---|---|
| `/flink <code>` | `/link` | Links the Minecraft account to a site account. The code comes from the site: profile → Settings → Integrations (8 characters, 10 minutes, single use, case-insensitive). |
| `/flogin` | `/login` | Sends a clickable one-time sign-in link for the linked site account (valid ~10 min). |
| `/fbalance` | `/balance` | Shows the site balance of the linked account. |
| `/fmenu [settings]` | `/menu`, `/flute` | Opens the site menu as a chest GUI; `settings` opens the settings page directly. |

The same four work as `/flutelink link|login|balance|menu`.

**Alias conflicts.** The primary names are the `f`-prefixed ones; the short names are aliases. When another
plugin owns the same command (EssentialsX `/balance`, AuthMe `/login`, …) that plugin wins — players then use
`/fbalance`, `/flogin` or `/flutelink balance`. Change `help.player` in `messages.yml` if you want the help
line to show the working names.

Replies:

| Situation | Message key |
|---|---|
| account not linked yet | `common.not-linked` |
| wrong / expired / used code | `link.invalid-code` |
| account linked to another site user | `link.already-linked` |
| more than 5 link attempts a minute | `common.rate-limited` |
| offline-mode server without an auth plugin (`identity_unverified`) | `common.offline-mode` |
| not logged in to AuthMe / nLogin yet | `common.login-first` |
| plugin not configured | `common.unavailable` |
| menu off (locally or by the site) | `menu.disabled` |

A successful `/link` fires `PlayerLinkedEvent` ([API](API.md)) and drops the player's cached menu.

## Admin commands

`/flutelink` (aliases `/fmclink`, `/fmcl`). Permission `flutelink.admin` (default: op). Works from the console.

| Subcommand | Does |
|---|---|
| `setup <site-url> <token>` | Validates the URL (`http(s)://`) and token (`flute_srv_` + 48 lowercase hex), writes them to `config.yml`, reloads and runs a test sync. |
| `status` | Configured, `web-url`, `sign-requests`, site server id, last sync (age + error code), maintenance, menu on/off, queue size, reported actions. |
| `sync` | Runs a sync now and prints the result (`✔ Connected (site server #N)` or the error code). |
| `queue` | Local queue: commands held, how many local API commands wait for their player, unsent acks. |
| `reload` | Re-reads `config.yml` and `messages.yml`, restarts all services. |

`/flutelink` with no or an unknown argument prints help. Tab completion lists only what the sender may use.

## Permissions

| Node | Default | Grants |
|---|---|---|
| `flutelink.link` | `true` | player commands |
| `flutelink.admin` | `op` | `/flutelink setup|status|sync|queue|reload` |

The commands have no permission in `plugin.yml` on purpose: a gated command is hidden by the client, and the
player would see "unknown command" instead of a useful reply. The handlers check the nodes themselves.
