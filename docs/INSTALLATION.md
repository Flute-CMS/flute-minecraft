# Installation

## You need

- Paper 1.20.4+ (or a fork / supported hybrid — see [COMPATIBILITY](COMPATIBILITY.md)), Java 17+.
- An online-mode server or a proxy that forwards real UUIDs (Velocity modern forwarding, BungeeCord IP
  forwarding). Offline-mode servers work too once the site admin sets the server's auth mode — see
  [TROUBLESHOOTING](TROUBLESHOOTING.md#offline-mode-servers).
- A Flute CMS site with Game Link v1, reachable from the game server over HTTP(S).

## 1. Get the jar

Download `FluteMCLink-1.1.0.jar` from the releases, or build it:

```bash
./gradlew build     # → build/libs/FluteMCLink-1.1.0.jar
```

## 2. Install

Put the jar into `plugins/` and start the server. The plugin writes `plugins/FluteMCLink/config.yml` and
`messages.yml` and logs:

```
[FluteMCLink] not configured yet. Run /flutelink setup <site-url> <token> (token: Admin → Servers → server → Flute Link).
```

Until setup is done `/link`, `/login` and `/balance` answer "not configured yet" and `/menu` says the menu
is off.

## 3. Get the token

On the site: **Admin → Servers → your server → Flute Link**. Copy the token — `flute_srv_` followed by
48 lowercase hex characters. It identifies the server; there is no server id to configure. One token per
game server: every backend of a network gets its own server record and token.

## 4. Connect

In the server console (or in game with `flutelink.admin`):

```
flutelink setup https://your-site.example flute_srv_0123…
```

The command checks the URL (`http://` or `https://`) and the token format, writes `web-url` and `token`
into `config.yml`, reloads the plugin and runs a sync:

| Output | Meaning |
|---|---|
| `✔ Connected (site server #3).` | Done. |
| `✘ Connection failed: unauthorized` | Wrong or reset token. |
| `✘ Connection failed: invalid_signature` | The admin enabled **Require signature** — set `sign-requests: true`, `/flutelink reload`. |
| `✘ Connection failed: network_error` | Site unreachable (URL, DNS, firewall, TLS). |

More codes: [TROUBLESHOOTING](TROUBLESHOOTING.md). Editing `config.yml` by hand and running
`/flutelink reload` works too.

## 5. Verify

1. `/flutelink status` — `configured: true`, `last-sync: …s ago` without an error, the list of `actions`.
2. On the site the server shows as online with its player list.
3. Queue a test command for the server on the site (e.g. `say hello`) — it runs within a few seconds.
4. As a player: get a code on the site (profile → Settings → Integrations), type `/link <code>`.
5. `/menu` opens the site menu (if the admin enabled it for this server).

## 6. Optional plugins

Vault, LuckPerms, LiteBans, EssentialsX, SkinsRestorer, PlaceholderAPI and NuVotifier are picked up
automatically. Install them before FluteMCLink starts, or run `/flutelink reload` afterwards. See
[INTEGRATIONS](INTEGRATIONS.md).

## Uninstall

Stop the server, delete the jar and `plugins/FluteMCLink/`. Reset or delete the token on the site.
`plugins/FluteMCLink/queue.json` holds commands not yet executed — keep it if you plan to reinstall.
