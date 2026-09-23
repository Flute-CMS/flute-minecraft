# FluteMCLink

Paper plugin that connects a Minecraft server to [Flute CMS](https://flute-cms.com) through the
**Flute Game Link API v1**. The plugin only makes outbound HTTPS calls to the site — no open ports on the
game server.

Version **1.1.0**.

## Features

| | |
|---|---|
| **Command delivery** | Console commands and typed actions (kick, message, title, group, economy, ban…) queued by the site arrive with the sync and are acknowledged. At-least-once delivery, 24 h dedupe, restart-safe queue. |
| **Account linking** | `/link <code>` ties the Minecraft account to a site account; `/login` gives a one-time sign-in link; `/balance` shows the site balance. |
| **In-game menu** | `/menu` opens the site's menu (shop, profile, settings) as a chest GUI. The site builds it and charges for it; the plugin only renders it. |
| **Server state** | Online players (with LuckPerms groups), TPS, MSPT, RAM, uptime, map, MOTD in every sync. |
| **Events** | Join, quit, votes (NuVotifier), bans (LiteBans or vanilla), optional chat. |
| **Integrations** | Vault, LuckPerms, LiteBans, EssentialsX, SkinsRestorer, PlaceholderAPI, NuVotifier — all optional. |
| **Security** | Bearer token per server; optional HMAC-SHA256 request signing. |
| **Developer API** | `FluteLinkAPI` service, `FluteLinkSyncEvent`, `PlayerLinkedEvent`, `DataContributor`. |

## Quick start

1. Put `FluteMCLink-1.1.0.jar` into `plugins/` and start the server.
2. On the site: **Admin → Servers → your server → Flute Link**, copy the token (`flute_srv_…`).
3. In the server console:
   ```
   flutelink setup https://your-site.example flute_srv_<48 hex>
   ```
4. You should see `✔ Connected (site server #N).` Check any time with `/flutelink status`.

Full walk-through: [docs/INSTALLATION.md](docs/INSTALLATION.md).

## Documentation

| File | Covers |
|---|---|
| [INSTALLATION](docs/INSTALLATION.md) | install, connect, verify |
| [CONFIGURATION](docs/CONFIGURATION.md) | every `config.yml` key, `messages.yml` |
| [COMMANDS](docs/COMMANDS.md) | player and admin commands, permissions |
| [PROTOCOL](docs/PROTOCOL.md) | how this plugin implements Game Link v1 (spec lives in Flute CMS) |
| [INTEGRATIONS](docs/INTEGRATIONS.md) | Vault, LuckPerms, LiteBans, EssentialsX, SkinsRestorer, NuVotifier |
| [PLACEHOLDERS](docs/PLACEHOLDERS.md) | `%flutelink_*%` PlaceholderAPI expansion |
| [API](docs/API.md) | public API for other plugins |
| [SECURITY](docs/SECURITY.md) | token, request signing, hardening |
| [COMPATIBILITY](docs/COMPATIBILITY.md) | server software / Java matrix |
| [HYBRID_SERVERS](docs/HYBRID_SERVERS.md) | Mohist, Magma, Arclight, Banner |
| [TROUBLESHOOTING](docs/TROUBLESHOOTING.md) | error codes, common problems |
| [PUBLISHING](docs/PUBLISHING.md) | releasing to Modrinth |

## Requirements

- Paper 1.20.4+ (or a Paper fork / supported hybrid), Java 17+.
- Online-mode server or a proxy with UUID forwarding. Offline-mode servers work once the site admin sets the
  server's auth mode ([details](docs/TROUBLESHOOTING.md#offline-mode-servers)).
- A Flute CMS site with Game Link v1 and a server record.

## Building

```bash
./gradlew build          # JDK 21 toolchain, bytecode 17
# → build/libs/FluteMCLink-1.1.0.jar
```

## License

MIT — see [LICENSE](LICENSE).
