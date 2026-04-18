# FluteMC Link

A Paper plugin that connects your Minecraft server to your Flute CMS
website. It syncs players, runs commands the website queues, applies
economy deposits, tracks bans, and lets players link their in-game
account to their website account.

**Works on:** Paper 1.20.1 – 1.21.x (and Purpur / Pufferfish / Folia\*)
with Java 17+. Also runs on **Mohist / Magma / Arclight** (Forge hybrid)
and **Banner** (Fabric hybrid) — see
[HYBRID_SERVERS.md](docs/HYBRID_SERVERS.md). Spigot is not supported.

**Replaces:** AzLink, Tebex / BuycraftX, NamelessMC Link — see
[docs/MIGRATION.md](docs/MIGRATION.md).

---

## 30-second install

```
1.  Drop dist/FluteMCLink-1.0.0.jar into your server's plugins/ folder.
2.  Start the server once. Stop it.
3.  In your Flute CMS admin panel, create a server record and copy
    the server id + token.
4.  Start the server again. In console:
        /flutelink setup https://your-cms.example.com 1 <your-token>
5.  You should see: "✔ Connection OK — syncing every 30s."
```

**Full walk-through** with screenshots' worth of detail:
[docs/INSTALLATION.md](docs/INSTALLATION.md).

---

## What it does — in one screen

### On a timer (every 30 s by default)

The plugin sends to the CMS:

- Online players (UUID, name, IP, ping, world)
- TPS, RAM, uptime
- Each player's Vault balance, LuckPerms groups, Essentials mute/jail
  state, SkinsRestorer skin texture — if the matching plugin is
  installed
- Custom data from any other plugin that implements
  [`DataContributor`](docs/API.md#datacontributor-spi)

And it receives from the CMS:

- Commands to run (with `{player}` / `{uuid}` placeholders)
- Balance deltas to apply via Vault
- Kicks to dispatch
- Announcements (broadcast, actionbar, title, PM)

### On player events

- Join / quit / chat events pushed to the CMS (`/event` endpoint)
- `/flutelink link <code>` — player links their in-game account to the
  website account they already have
- Bans trigger a push to the CMS ban list

### For other plugins

- A `FluteLinkAPI` Bukkit service for queueing commands and forcing
  sync.
- Bukkit events `FluteLinkSyncEvent` and `PlayerLinkedEvent`.
- A `DataContributor` SPI so you can shove custom data into the sync
  payload without forking.

---

## Compared to the alternatives

| Feature                                   | FluteMC Link | AzLink | Tebex | NamelessMC |
|-------------------------------------------|:--:|:--:|:--:|:--:|
| Pull-based command queue                  | ✅ | ✅ | ✅ | ✅ |
| HMAC-signed requests                      | ✅ | ❌ | ❌ | ❌ |
| Persistent queue on disk                  | ✅ | ✅ | ✅ | ❌ |
| Commands-per-tick rate limit              | ✅ | ✅ | ✅ | ❌ |
| `require_online` flag                     | ✅ | ❌ | ✅ | ❌ |
| Vault economy bridge                      | ✅ | ✅ | ❌ | ❌ |
| LuckPerms group sync                      | ✅ | ❌ | ❌ | ✅ |
| PlaceholderAPI expansion                  | ✅ | ✅ | ❌ | ❌ |
| SkinsRestorer texture capture             | ✅ | ❌ | ❌ | ❌ |
| EssentialsX mute / jail state             | ✅ | ❌ | ❌ | ❌ |
| Ban list sync                             | ✅ | ✅ | ❌ | ✅ |
| Account linking via code                  | ✅ | ✅ | ❌ | ✅ |
| Kicks / announcements / actionbar / title | ✅ | ❌ | ❌ | ❌ |
| Event stream (join / quit / chat)         | ✅ | ❌ | ❌ | ✅ |
| Configurable endpoint paths (migration)   | ✅ | ❌ | ❌ | ❌ |
| Configurable placeholder style            | ✅ | ❌ | ❌ | ❌ |
| Public API for third-party plugins        | ✅ | ❌ | ❌ | ❌ |
| DataContributor SPI                       | ✅ | ❌ | ❌ | ❌ |

---

## Documentation

| Topic                                              | Start here |
|----------------------------------------------------|------------|
| What Minecraft versions / Java versions work       | [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) |
| Running on Forge / Fabric (Mohist, Arclight, …)    | [docs/HYBRID_SERVERS.md](docs/HYBRID_SERVERS.md) |
| Install step-by-step                               | [docs/INSTALLATION.md](docs/INSTALLATION.md) |
| Every config key explained                         | [docs/CONFIGURATION.md](docs/CONFIGURATION.md) |
| Every command                                      | [docs/COMMANDS.md](docs/COMMANDS.md) |
| Placeholders, PlaceholderAPI expansion             | [docs/PLACEHOLDERS.md](docs/PLACEHOLDERS.md) |
| Vault / LuckPerms / SkinsRestorer / EssentialsX…   | [docs/INTEGRATIONS.md](docs/INTEGRATIONS.md) |
| Wire protocol, CMS-side reference DB schema        | [docs/PROTOCOL.md](docs/PROTOCOL.md) |
| Migrate from AzLink / Tebex / NamelessMC           | [docs/MIGRATION.md](docs/MIGRATION.md) |
| Writing plugins against the public API             | [docs/API.md](docs/API.md) |
| Security — HMAC, token rotation, hardening         | [docs/SECURITY.md](docs/SECURITY.md) |
| Publishing releases to Modrinth                    | [docs/PUBLISHING.md](docs/PUBLISHING.md) |
| Something broke                                    | [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) |

---

## Building from source

```bash
./gradlew shadowJar
# → build/libs/FluteMCLink-<version>.jar
```

Requires Java 17+. No global Gradle install needed — the wrapper pulls
what it needs on first run.

**Windows + Cyrillic path:** `./gradlew test` fails with
`ClassNotFoundException` due to a known JDK launcher bug. Build from
an ASCII path (`C:\plugins\flute-mc-link\`) or see
[docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md#tests-fail-from-a-cyrillic--cjk-path-on-windows).

---

## License

MIT — see [LICENSE](LICENSE).
