# Compatibility

Short answer: **Paper 1.20.4 or newer, Java 17+, online mode.** The plugin is compiled against the
Paper 1.20.4 API and uses Paper-only APIs (Adventure components, `Player#kick(Component)`,
`Player#showTitle`, `Player#locale()`), so Spigot/CraftBukkit cannot run it.

## Server software

| Software | Status | Notes |
|---|---|---|
| Paper 1.20.4 – 1.21.x | ✅ | Primary target. |
| Purpur, Pufferfish | ✅ | Paper forks, same API. |
| Paper 1.20 – 1.20.3 | ⚠️ | `api-version: '1.20'` lets it load, but the jar is built against 1.20.4 — not tested. |
| Folia | ❌ | Uses the Bukkit scheduler, and `plugin.yml` does not declare `folia-supported`, so Folia will not load it. |
| Mohist, Magma, Arclight (Forge hybrids) | ⚠️ | Detected at boot; see [HYBRID_SERVERS](HYBRID_SERVERS.md). |
| Banner (Fabric hybrid) | ⚠️ | Adventure coverage varies by build. |
| Spigot, CraftBukkit | ❌ | No Adventure API. |
| Pure Forge / NeoForge / Fabric, Sponge | ❌ | Not a Bukkit server. |

At startup the plugin logs the detected platform, e.g. `Running on Paper (Paper 1.21.4-…)`.

## Java

| Java | |
|---|---|
| 17 | ✅ (bytecode target) |
| 21 | ✅ |
| < 17 | ❌ |

## Online mode and proxies

The protocol only accepts Mojang (v4) UUIDs, so the server must be online-mode or behind a proxy that
forwards real UUIDs:

| Proxy | Status |
|---|---|
| Velocity (modern forwarding) | ✅ install the plugin on each backend, not on the proxy |
| BungeeCord / Waterfall (IP forwarding) | ✅ same |
| Offline mode without forwarding | ✅ `minecraft_offline` identities; the site admin must set the auth mode — see [TROUBLESHOOTING](TROUBLESHOOTING.md#offline-mode-servers) |

Every backend gets its own server record and token on the site.

## Optional plugins

| Plugin | Used through |
|---|---|
| Vault (+ an economy) | reflection |
| LuckPerms 5.4 API | LuckPerms API |
| LiteBans | LiteBans API + `litebans:ban` / `litebans:unban` commands |
| EssentialsX | reflection |
| SkinsRestorer (v15 API) | reflection |
| NuVotifier | reflection (`VotifierEvent`) |
| PlaceholderAPI 2.11+ | expansion |

All are optional; see [INTEGRATIONS](INTEGRATIONS.md).
