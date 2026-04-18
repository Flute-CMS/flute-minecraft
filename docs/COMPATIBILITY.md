# Compatibility matrix

Short answer: **Paper 1.20.1 and newer, Java 17 or Java 21**. Pure Spigot
won't work — the plugin uses Paper-only APIs (Adventure, `Player#kick(Component)`,
`Player#sendActionBar(Component)`, `Player#getPing()`).

---

## Minecraft servers

### Paper-family (native — plugin runs directly)

| Server software         | Status        | Notes |
|-------------------------|---------------|-------|
| **Paper** 1.20.1        | ✅ Supported  | Oldest version tested. |
| **Paper** 1.20.2–1.20.4 | ✅ Supported  | Java 17 runtime. |
| **Paper** 1.20.5–1.20.6 | ✅ Supported  | Java 21 runtime. |
| **Paper** 1.21.x        | ✅ Supported  | Current channel; primary target. |
| **Purpur** 1.20+        | ✅ Supported  | Paper fork — identical API surface. |
| **Pufferfish** 1.20+    | ✅ Supported  | Paper fork. |
| **Folia** 1.20+         | ⚠️ Partially  | Runs, but uses `BukkitScheduler`. Sync polling + async HTTP work fine; regional scheduler rewrite is a TODO for full Folia support. |

### Hybrid (Forge / Fabric with Bukkit compat)

| Hybrid                          | Base MC versions       | Status        | Full guide |
|---------------------------------|------------------------|---------------|------------|
| **Mohist** (Forge + Bukkit)     | 1.16 / 1.18 / 1.20.1 / 1.21.1 | ✅ Works      | [HYBRID_SERVERS.md § Mohist](HYBRID_SERVERS.md#mohist-forge--bukkit) |
| **Magma** (Forge + Bukkit)      | 1.12 – 1.20.6          | ✅ Works      | [HYBRID_SERVERS.md § Magma](HYBRID_SERVERS.md#magma-forge--bukkit) |
| **Arclight** (Forge/NeoForge + Bukkit) | 1.20 – 1.21.x   | ✅ Works      | [HYBRID_SERVERS.md § Arclight](HYBRID_SERVERS.md#arclight-forge--neoforge--bukkit) |
| **Banner** (Fabric + Bukkit)    | 1.20 – 1.21.x          | ⚠️ Varies     | [HYBRID_SERVERS.md § Banner](HYBRID_SERVERS.md#banner-fabric--bukkit) |
| **Cardboard** (Fabric + Bukkit) | 1.17 – 1.19            | ❌ Unsupported | Too old. Use Banner. |

Pick the hybrid that matches your mod loader + MC version; the plugin
detects it at boot and logs
`[FluteMCLink] Running on Mohist [forge-hybrid]`. See
[HYBRID_SERVERS.md](HYBRID_SERVERS.md) for install flow and known quirks.

### Unsupported

| Server software       | Status            | Reason |
|-----------------------|-------------------|--------|
| **Spigot**            | ❌ Not supported  | No Adventure API. |
| **CraftBukkit**       | ❌ Not supported  | Too old, no Adventure. |
| **Pure Forge** (no hybrid)   | ❌ Not supported | Different API — install Mohist / Arclight instead. |
| **Pure NeoForge** (no hybrid) | ❌ Not supported | Install Arclight NeoForge flavour. |
| **Pure Fabric** (no hybrid) | ❌ Not supported | Install Banner. |
| **Sponge**            | ❌ Not supported  | Different API. |

If you're on **Paper 1.19.x** or older, the plugin will refuse to start
(`api-version: '1.20'` in `plugin.yml`). Upgrade your server.

---

## Java versions

| Java version | Verdict         |
|--------------|-----------------|
| Java 17      | ✅ Works. Required by Paper 1.20.1–1.20.4. |
| Java 21      | ✅ Works. Required by Paper 1.20.6+ and 1.21+. |
| Java 11 / 8  | ❌ Too old. Paper itself requires ≥ 17. |

The shipped jar is compiled with `--release 17`, so it runs on any Java 17+
runtime without rebuilding.

---

## Proxies (for reference)

FluteMC Link is a **server-side plugin**. You install it on each backend
Minecraft server, not on the proxy. Proxies below are supported in the
sense that they don't interfere:

| Proxy          | Status         | Notes |
|----------------|----------------|-------|
| **BungeeCord** | ✅ Transparent | Install plugin on each backend. |
| **Waterfall**  | ✅ Transparent | BungeeCord fork. |
| **Velocity**   | ✅ Transparent | Modern proxy; backends still need the plugin. |

On multi-server networks, give each backend a distinct `server-id` in its
own `config.yml`. The CMS will see multiple entries in its `servers` table.

---

## Optional plugin dependencies

All of these are auto-detected at runtime. Install any combination you
want; the plugin adapts.

| Plugin              | Minimum version   | What you get |
|---------------------|-------------------|--------------|
| **Vault**           | 1.7+              | Economy deltas applied on sync (`deposit` / `withdraw`). |
| **LuckPerms**       | 5.3+              | Player groups in sync payload. |
| **PlaceholderAPI**  | 2.11+             | `%flutelink_*%` placeholders and PAPI expansion in queued commands. |
| **SkinsRestorer**   | 15.x+             | Skin texture captured in sync (for offline-mode avatars on CMS). |
| **EssentialsX**     | 2.20+             | `muted`/`jailed`/`mute_expires_at` in `data.essentials`. |
| **LiteBans**        | 2.10+             | Detected; kick-events still pushed via the vanilla listener. |

None of the above are **required** — the plugin works without any of them,
just with fewer data fields.

---

## Building from source for different targets

The shipped jar targets max compat. If you have a specific reason to
rebuild:

```bash
# Target newer Paper (1.21.x): bump dependency + release to 21
./gradlew shadowJar -PpaperApi=1.21.1-R0.1-SNAPSHOT -Prelease=21
```

(These properties are documented in `build.gradle.kts`; feel free to edit
them directly if you don't want the CLI flag.)

---

## What happens if compatibility breaks

The plugin fails **loudly**:

- Missing `Player#kick(Component)` (pre-1.17 Paper) → `NoSuchMethodError`
  at runtime; the plugin will refuse to process kicks and log a warning.
- Missing `Adventure` (Spigot) → `ClassNotFoundException` on startup; the
  plugin disables itself and logs the cause.
- Wrong Java version → Paper itself refuses to start, before we even load.

We never silently degrade — a log line with `[FluteMCLink]` and a Java
stacktrace is always produced so you know exactly what broke.
