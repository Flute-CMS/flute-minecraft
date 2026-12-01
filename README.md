<a href="https://flute-cms.com">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/banner-dark.png">
    <img alt="flute-minecraft, plugin for Flute CMS" src=".github/banner-light.png">
  </picture>
</a>

<p align="center">
  Connects a Minecraft server to a Flute CMS site: a plugin for Paper and Folia, mods for Fabric and NeoForge. Only outbound HTTPS, no open ports.
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue"></a>
  <a href="https://papermc.io"><img alt="Paper | Folia" src="https://img.shields.io/badge/Paper%20%7C%20Folia-1.20.4%20%E2%80%93%2026.3-555"></a>
  <a href="https://fabricmc.net"><img alt="Fabric | NeoForge" src="https://img.shields.io/badge/Fabric%20%7C%20NeoForge-26.3-555"></a>
</p>

<p align="center"><b>English</b> · <a href="README.ru.md">Русский</a></p>

<p align="center">
  <img src=".github/demo.gif" width="420" alt="The site menu as a chest GUI, as the admin panel previews it">
</p>

> Not run on a live server with a real Flute site yet.

## Features

- <img src=".github/icons/server-square.svg" width="18" height="18" align="top"> Sends the site the online players with LuckPerms groups, TPS, MSPT, RAM, uptime, map, MOTD and forwarding mode.
- <img src=".github/icons/programming.svg" width="18" height="18" align="top"> Runs site commands: console commands and actions (kick, message, title, group, economy, ban, chat block, items). Each one is acknowledged, a 24 h dedupe keeps it from running twice.
- <img src=".github/icons/bell.svg" width="18" height="18" align="top"> Reports joins, quits, deaths, NuVotifier votes, `player.stats`, and bans and mutes from LiteBans, AdvancedBan, EssentialsX or the vanilla list.
- <img src=".github/icons/link-round.svg" width="18" height="18" align="top"> `/link <code>` links the account, `/login` gives a one-time sign-in link, `/balance` shows the site balance. Bedrock players through Floodgate.
- <img src=".github/icons/flag.svg" width="18" height="18" align="top"> `/report [name]` picks a player and a reason in a chest and sends the target's last chat lines.
- <img src=".github/icons/widget.svg" width="18" height="18" align="top"> `/menu` opens the site menu as a chest GUI.

## What the site needs

| Plugin feature | Site module | Price |
|---|---|---|
| Account linking, sign-in link, site balance, site menu, online players | Flute core | free |
| Bans, mutes and gags | [Sentinel](https://flute-cms.com) | paid |
| Player statistics | [Stats](https://flute-cms.com) | free |
| Player reports | [Reports](https://flute-cms.com) | paid |
| Granting groups and privileges | [GiveCore](https://flute-cms.com) | free |
| NuVotifier votes | [Votes](https://flute-cms.com) | paid |

## Requirements

- Paper or Folia 1.20.4 – 26.3 (Purpur and Pufferfish too), Java 17 or newer. Spigot and CraftBukkit cannot run it.
- Or Fabric 26.3 with Fabric API, or NeoForge 26.3; the mods need Java 25.

## Install

1. Download from [Releases](https://github.com/Flute-CMS/flute-minecraft/releases): `flute-minecraft-paper-1.0.0.jar` into `plugins/` (Paper, Folia), or `flute-minecraft-fabric-1.0.0.jar` / `flute-minecraft-neoforge-1.0.0.jar` into `mods/`. Start the server.
2. On the site: Admin → Servers → your server → **GameLink** → copy the token.
3. In the server console:

   ```
   flutelink setup https://your-site.example flute_srv_xxxxxxxx
   ```

4. You should see `✔ Connected (site server #N).` Check any time with `/flutelink status`.

## Settings

`plugins/FluteMCLink/config.yml` (mods: `config/flutemclink/config.yml`), applied with `/flutelink reload`. The keys you change first:

| Key | Default | Meaning |
|---|---|---|
| `raw-commands.allowed` | `false` | run console commands from the site; `false` leaves structured actions only |
| `allow-insecure-http` | `false` | allow an `http://` site address (only for a site on this machine) |
| `groups.allow-privileged` | `false` | let the site grant the groups in `groups.forbidden` and any group with `*`, op or LuckPerms editing |
| `raw-commands.blacklist` | `[stop, restart, reload, rl, op, deop, plugman, flutelink, fmclink, fmcl]` | commands the site may never run |
| `menu.enabled` | `true` | `false` turns the chest menu off on this server |
| `reports.enabled` | `true` | `false` switches `/report` off |

The token never leaves the server: every request carries the key id and a signature, and the plugin runs nothing from an unsigned answer. `flutelink setup` works only in the server console.

Every key, commands and permissions, integrations, placeholders, the API and compatibility: [docs/connect](docs/connect/README.md).

## Links

[Flute CMS](https://flute-cms.com) · [All plugins](https://github.com/Flute-CMS) · [Full documentation](docs/connect/README.md) · License: [GPL-3.0](LICENSE)
