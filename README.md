# FluteMCLink

Paper plugin that bridges a Minecraft server with [Flute CMS](https://flute-cms.com). Syncs online players, executes queued commands from the web panel, pushes game events, and lets players link their in-game account to the website. Built for web dashboards, shop fulfilment, and admin panels.

**Works on:** Paper 1.20.1 -- 1.21.x (Purpur / Pufferfish / Folia), Java 17+. Also runs on Mohist / Magma / Arclight (Forge hybrid) and Banner (Fabric hybrid).

---

## Features

- **Periodic sync** (every 30 s) -- online players, TPS, RAM, uptime pushed to the CMS; commands, balance deltas, kicks, and announcements pulled back
- **Player event stream** -- join / quit / chat events pushed in real time
- **Account linking** -- `/flutelink link <code>` ties the in-game account to the website profile
- **Economy bridge** (Vault) -- balance deposits applied from the web shop
- **LuckPerms / Essentials / SkinsRestorer / LiteBans** -- group sync, mute/jail state, skin texture, ban list
- **PlaceholderAPI expansion** -- expose CMS data as `%flutelink_*%` placeholders
- **HMAC-signed requests** -- every API call is signed with a shared secret
- **Persistent command queue** -- commands survive server restarts, rate-limited per tick
- **DataContributor SPI** -- third-party plugins can inject custom data into the sync payload without forking
- **Bukkit API** -- `FluteLinkAPI` service, `FluteLinkSyncEvent`, `PlayerLinkedEvent`

---

## Quick start

1. Drop `FluteMCLink-1.0.0.jar` into your server's `plugins/` folder.
2. Start the server once, then stop it.
3. In your Flute CMS admin panel, create a server record and copy the server id + token.
4. Start the server again. In console:
   ```
   /flutelink setup https://your-cms.example.com 1 <your-token>
   ```
5. Verify: you should see `Connection OK -- syncing every 30s`.

Full walk-through: [docs/INSTALLATION.md](docs/INSTALLATION.md).

---

## Documentation

| File | Covers |
|---|---|
| [docs/INSTALLATION.md](docs/INSTALLATION.md) | step-by-step install |
| [docs/CONFIGURATION.md](docs/CONFIGURATION.md) | every config key explained |
| [docs/COMMANDS.md](docs/COMMANDS.md) | every command |
| [docs/PROTOCOL.md](docs/PROTOCOL.md) | wire protocol, CMS-side reference |
| [docs/INTEGRATIONS.md](docs/INTEGRATIONS.md) | Vault / LuckPerms / SkinsRestorer / Essentials / LiteBans |
| [docs/PLACEHOLDERS.md](docs/PLACEHOLDERS.md) | PlaceholderAPI expansion |
| [docs/API.md](docs/API.md) | public API for third-party plugins |
| [docs/SECURITY.md](docs/SECURITY.md) | HMAC, token rotation, hardening |
| [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) | Minecraft / Java version matrix |
| [docs/HYBRID_SERVERS.md](docs/HYBRID_SERVERS.md) | Forge / Fabric hybrid servers |
| [docs/MIGRATION.md](docs/MIGRATION.md) | migrate from AzLink / Tebex / NamelessMC |
| [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) | common issues |

---

## Requirements

- Paper 1.20.1+ (or Purpur / Pufferfish / Folia)
- Java 17+
- [Flute CMS](https://flute-cms.com) instance with a server record

Optional: Vault, LuckPerms, PlaceholderAPI, EssentialsX, SkinsRestorer, LiteBans.

---

## Building from source

```bash
./gradlew shadowJar
# -> build/libs/FluteMCLink-<version>.jar
```

Requires Java 17+. The Gradle wrapper pulls what it needs on first run.

---

## License

MIT -- see [LICENSE](LICENSE).
