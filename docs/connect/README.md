# FluteMCLink

[Русский](https://github.com/Flute-CMS/flute-minecraft/blob/main/docs/connect/README.ru.md)

A plugin for Paper and Folia, plus mods for Fabric and NeoForge, that connects a Minecraft server to a [Flute CMS](https://flute-cms.com) site over GameLink v1. The server makes outbound HTTPS calls to the site; it opens no ports and the site never calls it.

This page covers what the plugin does with the site's GameLink API.

Version 1.0.0. It has not been run on a live server with a real Flute site yet, so online-mode players, Velocity and BungeeGuard, Geyser with Floodgate, LiteBans, Vault, LuckPerms on Folia and a real 26.3 client on the mods are untested.

## What it does

- Reports the server in every sync: online players with LuckPerms groups, TPS, MSPT, RAM, uptime, map, MOTD and forwarding mode.
- Runs what the site queues: console commands and typed actions (kick, message, title, group, economy, ban, chat block, items). Every command is acknowledged; delivery is at least once, with a 24 h dedupe and a queue that survives a restart.
- Sends events: join, quit, death, NuVotifier votes, optional chat, per-player `player.stats`, PvP tags, and bans and mutes issued or lifted on the server.
- `/link <code>` attaches the Minecraft account to a site account, `/login` gives a one-time sign-in link, `/balance` shows the site balance.
- `/menu` opens the site menu (shop, profile, settings) as a chest GUI. The site builds it and charges for it; the plugin only renders it.
- `/report [name]` lets a player pick another player and a reason in a chest; the site gets `chat.report` with the target's last chat lines.
- One jar runs on Paper and Folia. On Folia, player work runs in the player's region, the rest on the global region.
- Bedrock players through Floodgate, as `minecraft_bedrock` (XUID), only when the server can trust them.
- Player messages in English, Russian and Ukrainian, picked by the client language.

## Requirements

- Paper or Folia 1.20.4 to 26.3, or Fabric 26.3 with Fabric API, or NeoForge 26.3.
- Java 17 for Paper 1.20.4, 21 for 1.20.5 to 1.21.x, 25 or newer for 26.x. The mods need Java 25.
- An online-mode server, Velocity modern forwarding, or BungeeCord with BungeeGuard. Offline-mode servers work once the site admin sets the server's auth mode, see [Offline-mode servers](#offline-mode-servers).
- A Flute CMS site with GameLink v1 and a record for this server, reachable from the game host.

Purpur and Pufferfish work as Paper forks. Paper 1.20 to 1.20.3 loads (`api-version: '1.20'`) but is not tested: the jar is built against 1.20.4. Spigot and CraftBukkit cannot run it: the plugin uses Paper-only APIs (Adventure components, `Player#kick(Component)`, `Player#showTitle`, `Player#locale()`, the region schedulers). Forge, older Fabric or NeoForge and Sponge are not supported, except through a [hybrid](#hybrid-servers).

At startup the plugin logs the detected platform, e.g. `Running on Folia [regional-scheduler] (…)`.

## Install

1. Download from [Releases](https://github.com/Flute-CMS/flute-minecraft/releases): `flute-minecraft-paper-1.0.0.jar` into `plugins/` (Paper, Folia), or `flute-minecraft-fabric-1.0.0.jar` (with Fabric API) / `flute-minecraft-neoforge-1.0.0.jar` into `mods/`. Start the server. The plugin writes `plugins/FluteMCLink/config.yml` and `messages.yml` (mods: `config/flutemclink/`) and logs:

   ```
   [FluteMCLink] not configured yet. Run /flutelink setup <site-url> <token> (token: Admin → Servers → server → GameLink).
   ```

2. On the site: Admin → Servers → your server → GameLink, copy the token: `flute_srv_` followed by 48 lowercase hex characters. The token identifies the server; there is no server id to configure. Every game server, every backend of a network included, gets its own server record and token.
3. In the server console or over RCON (refused in game, even for operators):

   ```
   flutelink setup https://your-site.example flute_srv_<48 hex>
   ```

   The command checks the URL (`https://`; `http://` only with `allow-insecure-http: true`) and the token format, writes `web-url` and `token` into `config.yml`, reloads the plugin and runs a sync. `✔ Connected (site server #3).` means it works. `✘ Connection failed: <code>` names the problem, see [Troubleshooting](#troubleshooting).

   Editing `config.yml` by hand and running `/flutelink reload` works too.

Until setup is done, `/link`, `/login` and `/balance` answer `common.unavailable` and `/menu` says the menu is off.

To verify, run `/flutelink status`: it should show `configured: true`, `last-sync: …s ago` without an error and the list of `actions`. The site then shows the server online with its player list, and a test command queued there (`say hello`) runs within a few seconds. A player gets a link code on the site (profile → Settings → Integrations) and types `/link <code>`; `/menu` opens the site menu if the admin enabled it for this server.

Optional plugins (Vault, LuckPerms, LiteBans, AdvancedBan, EssentialsX, SkinsRestorer, PlaceholderAPI, NuVotifier) are picked up when FluteMCLink starts. Installed one later? Run `/flutelink reload`.

To uninstall, stop the server, delete the jar and `plugins/FluteMCLink/`, and reset or delete the token on the site. `plugins/FluteMCLink/queue.json` holds commands not yet executed: keep it if you plan to reinstall.

GameLink setup on the server page in the Flute admin (Servers → server → Plugins):

![GameLink setup in the Flute admin](https://raw.githubusercontent.com/Flute-CMS/flute-minecraft/main/docs/images/connect-en.webp)

Players link their game account in their profile: Settings → Linked accounts → Get code.

![Linking a game account in the profile](https://raw.githubusercontent.com/Flute-CMS/flute-minecraft/main/docs/images/profile-link-en.gif)

## Configuration

`plugins/FluteMCLink/config.yml` (mods: `config/flutemclink/config.yml`). `/flutelink reload` applies changes and restarts every service; waiting commands are saved and restored.

The plugin counts as configured when `web-url` is `https://` (or `http://` with `allow-insecure-http`) and `token` is not empty. There is no sync interval key: the site sets it with `next_sync` (5 to 10 s while commands wait, 30 to 60 s otherwise).

| Key | Default | Meaning |
|---|---|---|
| `web-url` | `""` | Site URL, `https://`. Trailing slashes are stripped; a sub-directory install is fine. |
| `allow-insecure-http` | `false` | Accept a `http://` `web-url`. Everything, commands included, then travels in the clear. Only for a site on the same machine. |
| `token` | `""` | Per-server token `flute_srv_<48 hex>`. |
| `commands-per-tick` | `5` | Commands executed per server tick (min 1). |
| `persistent-queue` | `true` | Keep delayed commands, unsent acks and the 24 h dedupe list in `plugins/FluteMCLink/queue.json`. Turn off only if you accept re-running or losing commands after a crash. |
| `max-queue-size` | `10000` | Commands held locally (min 100). When full, new ones are not taken and the site re-offers them later. |
| `raw-commands.allowed` | `false` | Run `kind: raw` console commands from the site. `false` leaves structured actions only (`raw` is acked `failed: unsupported_action`). |
| `raw-commands.blacklist` | `[stop, restart, reload, rl, op, deop, plugman, flutelink, fmclink, fmcl]` | Commands the site may never run (acked `failed: invalid_args`). See [Raw commands](#raw-commands). |
| `groups.allow-privileged` | `false` | Let `group.add` grant any group. Off: groups on `groups.forbidden` and LuckPerms groups granting `*`, op or LuckPerms editing are refused (acked `failed: forbidden: …`). |
| `groups.forbidden` | `[owner, admin, administrator, superadmin, root, op, operator]` | Group names `group.add` never grants (case-insensitive) while `groups.allow-privileged` is off. |
| `http.connect-timeout` | `10` | Seconds. |
| `http.call-timeout` | `20` | Seconds for the whole exchange, answer body included. An answer over 2 MB is refused (`network_error`). |
| `menu.enabled` | `true` | `false` turns the chest menu off and stops reporting menu capabilities, so the site never offers it. The site can also switch it off per server (`menu_enabled`). |
| `reports.enabled` | `true` | `false` switches `/report` off (it answers `report.disabled`). |
| `reports.reasons` | `[cheat, abuse, grief, other]` | Reason codes offered in the chest, in this order; the site gets the code. Lower-case words (`a-z`, `0-9`, `_`, `-`, up to 32). The chest shows `report.reason.<code>` from `messages*.yml`, or the code itself. At most 28 are shown. |
| `reports.same-target-seconds` | `300` | One report on the same player per this many seconds. |
| `reports.max-reports`, `reports.window-seconds` | `3`, `600` | At most this many reports from one player in this many seconds. |
| `reports.chat-lines` | `10` | The target's last chat lines sent with a report (0 = none, at most 20). Chat is kept in memory only, per player, and dropped when they leave. |
| `reports.chat-seconds` | `300` | Only lines written in the last this many seconds. |
| `events.chat` | `false` | Send `chat.message` for every chat message. Verbose on busy servers. |
| `events.votes` | `true` | Send `vote` (NuVotifier). |
| `events.stats` | `true` | Send `player.stats` and the `tags` of `player.death`, see [Events sent](#events-sent). |
| `track-playtime` | `true` | Add the play time statistic (ticks) to `players[].extra`. |
| `debug` | `false` | Log every request (method, path, body) and response. The token is never logged, but bodies contain player data. |

The `integrations.*` keys (all `true`) are listed under [Integrations](#integrations): each plugin is used only when installed, `false` ignores it. Report limits count per reporter and survive a rejoin, not a restart. `player.join`, `player.quit` and the ban and mute events have no switch: the site waits for the latter as the confirmation of its own actions.

On the mods only `integrations.economy` (Common Economy API, Fabric) and `integrations.luckperms` exist, and `events.votes` is absent.

Every player-facing string is in `messages.yml`, `messages_ru.yml` and `messages_uk.yml`. A player whose game runs in Russian gets `messages_ru.yml`, in Ukrainian `messages_uk.yml`, anyone else (and the console) `messages.yml`. A key missing from your file falls back to that language's default in the jar, then to English, so partial overrides are safe. Legacy `&` colours (`&a`, `&#ff0000`) and MiniMessage tags both work; `{prefix}` inserts the `prefix` key. Admin output (`/flutelink setup`, `status`…) is English only. Menu labels, prices and descriptions come from the site in the player's locale.

## Commands

Player commands need `flutelink.link` (default: everyone). All site calls run off the main thread.

| Command | Aliases | Does |
|---|---|---|
| `/flink <code>` | `/link` | Claims a link code from the site (profile → Settings → Integrations: 8 characters, 10 minutes, single use, case-insensitive). The account owner confirms the link on the site; the result arrives as a chat message. |
| `/flogin` | `/login` | Sends a clickable one-time sign-in link for the linked account (valid about 10 min). |
| `/fbalance` | `/balance` | Shows the site balance of the linked account. |
| `/fmenu [settings]` | `/menu`, `/flute` | Opens the site menu as a chest; `settings` opens the settings page directly. |
| `/freport [name]` | `/report` | A chest of the players online, then a chest of reasons. With a name (or part of one) it goes straight to the reasons when one player matches. |

The same five work as `/flutelink link|login|balance|menu|report`. When another plugin owns a short name (EssentialsX `/balance`, AuthMe `/login`), that plugin wins and players use the `f` name. Change `help.player` in `messages.yml` to show the names that work.

Admin commands: `/flutelink` (aliases `/fmclink`, `/fmcl`), permission `flutelink.admin` (default: op), also from the console.

| Subcommand | Does |
|---|---|
| `setup <site-url> <token>` | Server console or RCON only. Validates the URL and the token, writes them to `config.yml`, reloads and runs a test sync. |
| `status` | Configured, `web-url`, site server id, last sync (age and error code), maintenance, menu on or off, queue size, reported actions, `forwarding`, `bedrock`. |
| `sync` | Runs a sync now and prints the result. |
| `queue` | Commands held, local API commands waiting for their player, unsent acks. |
| `reload` | Re-reads `config.yml` and `messages.yml`, restarts all services. |

Without an argument or with an unknown one, `/flutelink` prints help. Tab completion lists only what the sender may use.

| Node | Default | Grants |
|---|---|---|
| `flutelink.link` | `true` | player commands |
| `flutelink.admin` | `op` | `/flutelink status`, `sync`, `queue`, `reload` (`setup` only from the console or RCON) |

The commands carry no permission in `plugin.yml` on purpose: the client hides a gated command and the player would see "unknown command" instead of a useful reply. The handlers check the nodes themselves.

Replies come from `messages.yml`: `common.not-linked` (not linked yet), `link.invalid-code` (wrong, expired or used code), `link.already-linked` (linked to another site user), `common.rate-limited` (more than 5 link attempts a minute), `common.offline-mode` (offline-mode server without an auth plugin, `identity_unverified`), `common.login-first` (not logged in to AuthMe / nLogin yet), `common.unavailable` (plugin not configured), `menu.disabled` (menu off locally or by the site). `/report` answers `report.disabled`, `report.nobody` / `report.not-found` (nobody else online, no name matches), `report.sent`, `report.same` (same player within `reports.same-target-seconds`), `report.many` (`reports.max-reports` used up, said before the chest opens) and `report.gone` (the target left before the reason was picked).

## Integrations

All optional, detected at start or on `/flutelink reload`. `/flutelink status` → `actions` shows what is active.

| Plugin | Key | What you get |
|---|---|---|
| Vault + an economy (EssentialsX Economy, CMI, …) | `integrations.economy` | `economy.deposit` / `economy.withdraw`, `extra.flutemclink.balance`, `%flutelink_balance%` |
| LuckPerms | `integrations.luckperms` | `group.add` / `group.remove`, `players[].groups`, `%flutelink_groups%` |
| LiteBans | `integrations.litebans` | bans and chat blocks through LiteBans, ban and mute events including offline ones |
| AdvancedBan | `integrations.advancedban` | the same through AdvancedBan, when LiteBans is absent |
| EssentialsX | `integrations.essentials` | `muted` / `jailed` in `extra.flutemclink.essentials`, mute events, `comms.gag` / `comms.unblock` when no ban plugin mutes |
| SkinsRestorer | `integrations.skinsrestorer` | skin texture (`value`, `signature`) in `extra.flutemclink.skin` |
| NuVotifier | `events.votes` | `vote` events |
| AuthMe, nLogin | none | offline-mode servers: players are reported only after login |
| PlaceholderAPI | none | `%flutelink_*%`, and `track_placeholders` from the site |
| Floodgate (+ Geyser) | none | Bedrock players as `minecraft_bedrock` |
| BungeeGuard | none | legacy BungeeCord forwarding counts as safe (`metrics.forwarding: bungeeguard`) |

APIs used: LuckPerms 5.4 API, the LiteBans API, SkinsRestorer v15 API, PlaceholderAPI 2.11+; Vault, AdvancedBan, EssentialsX, SkinsRestorer, NuVotifier, Floodgate and Geyser-Spigot are reached by reflection. On Folia, LuckPerms runs; EssentialsX does not; Vault does not declare Folia support (VaultUnlocked does, but has not been tried); the others are not confirmed. What the plugin itself does on Folia was checked; whether each of these plugins loads there is up to that plugin.

### Vault

Needs Vault and a registered economy provider. Vault alone logs `Vault is loaded but no economy provider is registered.` and the economy actions are not reported. Deposits and withdrawals work for offline players as far as the provider allows; a refused transaction is acked `failed: economy transaction refused`. This is the in-game currency. The site balance is separate: `/balance`, menu purchases and `FluteLinkAPI.chargeBalance` use the site.

### LuckPerms

Used through its API, not console commands. `group.add` adds a parent group; with `expires_at` it is a temporary group that LuckPerms removes itself. `group.remove` removes the parent group, permanent and temporary. Both work for offline players. `players[].groups` holds the inherited groups of each online player. Without LuckPerms `group.*` is not reported and the site has to use `raw` commands.

### Bans and chat blocks

One plugin executes: LiteBans, else AdvancedBan, else the vanilla ban list for bans and EssentialsX for mutes. All installed ones are listened to.

| Installed | `ban.apply` / `ban.lift` | `comms.gag` / `comms.unblock` | Reported back |
|---|---|---|---|
| LiteBans | `litebans:ban` / `unban`, moderator as `--sender=` | `litebans:mute` / `unmute` | every ban and mute, online or not (LiteBans API) |
| AdvancedBan | `advancedban:ban` / `tempban` / `unban` | `advancedban:mute` / `tempmute` / `unmute` | every ban and mute (its Bukkit events) |
| EssentialsX only | vanilla ban list, moderator as the ban source | EssentialsX mute | mutes (its event), bans from the vanilla list |
| none | vanilla ban list | not available: `unsupported_action` | bans and unbans from the vanilla list |

`comms.gag` / `comms.unblock` are listed in `capabilities.actions` only when something can mute. `comms.mute` (voice) never is: Minecraft has no voice chat and no supported plugin offers a voice mute. A ban or mute that simply ran out is not reported. The player is named by the site-sent name when it is a valid Minecraft name, else the name the server knows, else the UUID. Durations become the largest whole unit (`1d`, `90m`, `45s`); none means permanent. Site text going into a command (reason, admin name) is cut to one line without control characters, quotes or `;`, at most 128 characters for the reason and 64 for the name.

- LiteBans: `litebans:ban <name> [--sender=<admin>] [duration] [-- reason]`, `litebans:mute …`, `litebans:unban` / `unmute <name> [--sender=<admin>]`. `--sender` sets "banned by" (spaces in the site name become `_`); `--` keeps a reason from being read as flags. Events come from `entryAdded` / `entryRemoved`. IP-only entries, warnings and kicks are not reported; LiteBans fires no event for wildcard unbans or for punishments made on another server of the network.
- AdvancedBan: `advancedban:ban` / `tempban <name> <duration> [reason]`, `mute` / `tempmute`, `unban`, `unmute`. From the console its "banned by" is always `CONSOLE`. Events: `PunishmentEvent` / `RevokePunishmentEvent`; a revoke does not say who did it, so `ban.lifted` / `comms.lifted` carry no admin. IP bans, warnings, kicks and notes are not reported.
- Vanilla ban list: the profile ban list with `admin` (or `Flute`) as the source; EssentialsX `/ban` writes the same list. Bukkit has no ban event, so the list is compared once a second: bans and unbans made in game, from the console or while the player is offline are all reported, the source going out as `admin_name`. Bans already on the list at start are not reported. Watched only when no ban plugin is active.
- EssentialsX: `MuteStatusChangeEvent` becomes `comms.issued` / `comms.lifted`. `comms.gag` / `comms.unblock` go through the Essentials user API; a player Essentials has never seen fails. Essentials has no "muted by", so `admin` is only echoed to the site.

### SkinsRestorer

Sends the current skin texture so the site can render it; reports nothing when the SkinsRestorer API is missing or has changed shape. Site skins in game are not automatic. When the site's Minecraft module serves skins (`minecraft.skin_api` in the sync data, e.g. `https://site/api/skin-api`), point SkinsRestorer at the PNG: players run `/skin url https://site/api/skin-api/skins/<name>.png [classic|slim]`, an admin `/sr set <player> https://site/api/skin-api/skins/<name>.png` (the syntax differs between SkinsRestorer versions, check `/sr help`). `https://site/api/skin-api/profile/<name>` tells whether the player has a custom skin (`skin.default`) and its model (`skin.slim`). SkinsRestorer uploads URL skins through MineSkin, so each change takes a few seconds and is rate-limited.

### NuVotifier

Listens to `VotifierEvent` (by reflection; the plugin runs without NuVotifier, which must be installed as `Votifier`). Each vote becomes a `vote` event with the service name; site modules decide the reward. The identity is included only when the server knows the voter's UUID (online or cached), otherwise only the name.

### Geyser and Floodgate

| Setup | Bedrock players reported as |
|---|---|
| Floodgate on this backend (preferred) | `minecraft_bedrock` with the XUID, as Floodgate confirms it |
| Geyser and Floodgate on Velocity only, modern forwarding | `minecraft_bedrock` from the Floodgate UUID shape `00000000-0000-0000-<xuid in hex>`, which only the proxy can hand out |
| Floodgate on a legacy BungeeCord proxy only | not reported, and their `/link`, `/login`, `/balance`, `/menu` are refused: the shape could be forged. Install Floodgate on the backend too |
| Geyser with `validate-bedrock-login: false` (`advanced.bedrock`) | not reported at all, whatever else is installed |

Current Geyser builds need Minecraft 1.20.5 or newer on the backend. Floodgate only knows online players: a ban issued on the server for a Bedrock player not seen since the last restart is not reported (without Velocity in front). A Bedrock player who linked a Java account in Floodgate plays as that account and is reported as `minecraft`, with the XUID in `extra.flutemclink.xuid`. The site's Minecraft module registers `minecraft_bedrock` as a verified identity, so an online-mode server needs nothing more; an offline-mode server that also takes Floodgate players needs the auth mode `mixed` on the site.

## Proxies and forwarding

Install the plugin on every backend, never on the proxy. The plugin reads the forwarding setup at start and reports it as `metrics.forwarding`:

| Setup | `metrics.forwarding` | Players |
|---|---|---|
| `online-mode=true`, no proxy | `none` | `minecraft`, `auth_mode: online` |
| Velocity modern forwarding (`paper-global.yml` → `proxies.velocity.enabled` + `online-mode`) | `velocity` | `minecraft`, `auth_mode: online` |
| BungeeCord / Waterfall with BungeeGuard enabled and a real token in `allowed-tokens` | `bungeeguard` | `minecraft`, `auth_mode: online` |
| BungeeCord / Waterfall legacy IP forwarding (`spigot.yml` → `settings.bungeecord`) without BungeeGuard | `bungeecord` | `auth_mode: offline`: anyone who reaches the backend port can claim any UUID |
| Offline mode, no forwarding | `none` | `minecraft_offline` |

BungeeGuard that is installed but disabled, or still holds only the sample token, counts as legacy forwarding. The mods report `auth_mode: online` only for the server's own `online-mode`: FabricProxy-Lite proves where a player came from, not that the proxy checked them.

## Offline-mode servers

Offline-mode players have name-derived version-3 UUIDs. The plugin sends them as `minecraft_offline` (Mojang ids stay `minecraft`) with `platform.auth_mode: offline`. The site accepts them only when the admin sets the server's auth mode to match (Admin → Servers → server → GameLink):

- Offline: no login plugin. Players can `/link`, are reported and get commands, but `/login`, `/balance` charges and acting as their account in `/menu` are refused (`403 identity_unverified`, shown as `common.offline-mode`; the menu renders as for a guest). Anyone joining under a name gets what was bought for that name.
- Offline with auth plugin (`offline_protected`): AuthMe, LimboAuth, nLogin and similar make every player log in to their name, so account actions are allowed.

Left on Online (the default), the site drops every `minecraft_offline` player and refuses their `/link` with `bad_request`. An offline server can never speak for a Mojang account.

With AuthMe or nLogin on the backend, a joining player waits for the login event (AuthMe `LoginEvent`, nLogin `AuthenticateEvent`, session logins included). Until then they are left out of `players`, none of their events are sent (`player.join` goes out at login), site commands for them are acked `deferred`, and `/link`, `/login`, `/balance`, `/menu` answer `common.login-first`. Quitting before login drops them silently. LimboAuth runs on the Velocity proxy, so the backend only sees players who already logged in.

The player check for this server is set in the same place, under "For power users":

![Player check settings](https://raw.githubusercontent.com/Flute-CMS/flute-minecraft/main/docs/images/auth-en.webp)

## Fabric and NeoForge

One mod jar per loader, for Minecraft 26.3 on dedicated servers only; nothing goes on clients. Config in `config/flutemclink/`. The menu is a vanilla chest (`GENERIC_9x3` / `9x6`) with the same layout, commands are Brigadier, `raw` runs as the server console, `flutelink setup` works only from the server console or RCON, and `group.*` uses LuckPerms on both. What differs from the plugin:

| | Fabric | NeoForge |
|---|---|---|
| Permissions | `flutelink.link`, `flutelink.admin` through fabric-permissions-api (LuckPerms) | PermissionAPI nodes (LuckPerms) |
| Without a permission mod | `link` for everyone, admin commands need operator level 4 | same |
| Bans, ban events | vanilla ban list | same |
| `comms.*`, mute events | not supported (`unsupported_action`) | same |
| `player.stats` counters | `damage`, `npcs`, `animals`, `gathered` (Fabric API has no place or craft event) | `damage`, `npcs`, `animals`, `built`, `gathered`, `crafted` |
| `economy.*`, balance | Common Economy API (any economy mod implementing it) | not supported |
| Proxy forwarding | FabricProxy-Lite with a `secret` set → `velocity`, else `none` | `none` |
| Bedrock | Floodgate, `config/Geyser-Fabric/config.yml` | Floodgate, `config/Geyser-NeoForge/config.yml` |
| Not available | NuVotifier, PlaceholderAPI, SkinsRestorer, EssentialsX, LiteBans, AdvancedBan, the Java API | same |

## Hybrid servers

On a Forge or older Fabric server the Paper plugin runs through a hybrid that loads Bukkit plugins next to mods. It behaves the same there and logs the hybrid at start, e.g. `Running on Mohist [forge-hybrid] (…)`. Include that line in bug reports; most hybrid issues are fixed by upgrading the hybrid.

Mohist and Magma (Forge 1.20.x) need a build with the Paper Adventure API. Arclight (Forge / NeoForge 1.21.x) comes as a `-forge-` or `-neoforge-` jar. On Banner (Fabric 1.20.x to 1.21.x) Paper API coverage varies by build, and titles are the most likely to do nothing on older builds. Cardboard (Fabric 1.17 to 1.19) is too old.

The hybrid must provide `Player#sendMessage(Component)`, `Player#kick(Component)`, `Player#showTitle`, `Player#locale()` and `Bukkit.createInventory(holder, size, Component)`; without them the plugin fails at startup or on the first message or menu. Replace the Forge launcher with the hybrid jar for the same Minecraft version, put the plugin jar into `plugins/` (mods stay in `mods/`) and continue with [Install](#install). Mohist 1.20.x may report `ping` 0 for Forge clients, which is harmless. Arclight loads plugins after mods, so a plugin using `FluteLinkAPI` should `softdepend` on FluteMCLink. To show mod data on the site, write a small Bukkit plugin that registers a `DataContributor` (see [API for other plugins](#api-for-other-plugins)).

## Placeholders

The `flutelink` PlaceholderAPI expansion is registered when PlaceholderAPI is installed at startup. Commands from the site need no placeholders: the site substitutes `{player}`, `{uuid}`, `{user_id}` … before sending.

| Placeholder | Value |
|---|---|
| `%flutelink_connected%` | `true` when `web-url` and `token` are set (configuration only, not a live check) |
| `%flutelink_last_sync_ok%` | `true` when the last sync succeeded |
| `%flutelink_maintenance%` | `true` while the site is in maintenance mode |
| `%flutelink_queue_size%` | commands in the local queue |
| `%flutelink_server_id%` | site server id (0 before the first sync) |
| `%flutelink_balance%` | in-game Vault balance, `0.00` format; `0` without Vault |
| `%flutelink_groups%` | LuckPerms groups, comma-separated; empty without LuckPerms |
| `%flutelink_site_balance%` | site balance from the sync key `site_balances`; `0` when the site does not send it |
| `%flutelink_vote_goal_active%`, `%flutelink_vote_goal_completed%` | `true` / `false`; completed when current ≥ target |
| `%flutelink_vote_goal_current%`, `%flutelink_vote_goal_target%`, `%flutelink_vote_goal_remaining%` | votes so far, goal, `target − current` (≥ 0) |
| `%flutelink_vote_goal_percent%`, `%flutelink_vote_goal_progress%` | 0 to 100 as an integer; percent with one decimal, e.g. `24.6` |
| `%flutelink_vote_goal_reward%`, `%flutelink_vote_goal_period%`, `%flutelink_vote_goal_resets_in%` | reward text; e.g. `monthly`; e.g. `3d 5h 12m` |

The vote goal placeholders are filled only when a site module sends `vote_goal`; without it flags are `false`, numbers `0` and text empty. A site module can also list placeholders in `track_placeholders`: the plugin resolves them for every online player and sends the results in `players[].extra.flutemclink.placeholders`, skipping unresolved ones.

## Site actions

`platform.capabilities.actions` lists only what this server can run right now.

| Action | On the server | Needs |
|---|---|---|
| `raw` | console command as is (off by default); a command that returns `false` fails with `Unknown command` | `raw-commands.allowed` |
| `player.kick` | kick with `reason`; an offline player is `done` | |
| `message.player`, `message.broadcast` | chat message to one player or everyone | player online for `message.player` |
| `message.title` | title and subtitle, `fade_in` / `stay` / `fade_out` in ticks (10/70/20) | player online |
| `notify.player` | title and a chat line | player online |
| `ban.apply`, `ban.lift` | see [Bans and chat blocks](#bans-and-chat-blocks); an online player is kicked | |
| `comms.gag`, `comms.unblock` (`type` `gag` / `all`) | see [Bans and chat blocks](#bans-and-chat-blocks) | LiteBans, AdvancedBan or EssentialsX |
| `group.add`, `group.remove` | LuckPerms API, `expires_at` gives a temporary group | LuckPerms |
| `economy.deposit`, `economy.withdraw` | Vault, `amount > 0` | Vault and an economy |
| `admin.reload`, `vip.reload` | nothing is cached here, acked `done` | |
| `menu.refresh` | drops cached menus (the player's or all) | |
| `minecraft.item.give` | gives an item stack, all or nothing | player online |

`comms.mute`, `comms.unblock` with `type: mute` and any unknown name are acked `failed: unsupported_action`; missing or malformed arguments `failed: invalid_args`. Text accepts `&` colour codes.

### `minecraft.item.give`

| Arg | | |
|---|---|---|
| `item` | required | namespaced id, `minecraft:diamond_sword` or `diamond_sword`; lowercase letters, digits, `_ . - /` |
| `amount` | default 1 | whole number ≥ 1, at most 100 stacks of the item |
| `components` | optional | item components (`[custom_name='"Gem"',max_stack_size=16]`, Minecraft 1.20.5+) or NBT `{…}` (1.20.4), read by the server's own parser, so the syntax is that of the server's version |
| `name` | optional | display name, `&` colour codes, not italic, cut at 64 characters |
| `on_full` | default `defer` | `defer` or `drop` |
| `ref` | optional | ignored by the plugin, kept by the site |

Room is counted on the 36 storage slots before anything moves (empty slots plus partly filled stacks of the same item).

| Case | Ack |
|---|---|
| everything given | `done` |
| unknown item, air, bad `components`, `amount` < 1, not whole or over 100 stacks, bad `on_full` | `failed: invalid_args` |
| player offline | `deferred: player_offline` |
| player dead | `deferred: player_dead`, `retry_in: 30` |
| no room, `on_full: defer` | `deferred: inventory_full`, `retry_in: 60`; nothing is given and the player gets a chat line |
| no room, `on_full: drop` | `done`; what fits goes in, the rest is dropped at the player's feet |

If the inventory still takes less than counted, the rest is dropped at the player's feet, never lost.

### Delivery

- Commands run `commands-per-tick` per tick on the global region; `player.kick`, `message.player`, `message.title`, `notify.player` and `minecraft.item.give` run in the player's region. A player who leaves before that gets the command acked `deferred: player_offline`.
- `delay` is honoured; after `expires_at` a command is acked `failed: expired` without running.
- A `require_online` command for an absent player is acked `deferred` and dropped locally: the site stays the source of truth and re-delivers it at the sync after the player joins (a join or quit triggers a sync about 1 s later). Actions that need an online player are deferred the same way with `retry_in: 60` even without `require_online`. Only local `FluteLinkAPI#queueCommand` commands wait in the queue for their player.
- Ids that ran successfully are remembered for 24 h; a re-delivered id is acked `done` without running again. An action for a player without a Minecraft identity fails `invalid_args`.
- Acks travel inside the next sync, at most 100 per sync.

## What the plugin sends

Identities: `minecraft` (dashed lowercase Mojang UUID, direct or forwarded), `minecraft_offline` (dashed lowercase version-3 UUID), `minecraft_bedrock` (XUID in decimal, no leading zeros). A player who is not reported (waiting for login, unconfirmed Bedrock) is missing from `players` and from events.

The sync carries `platform.game` = `minecraft`, `software` (server name and Bukkit version; mods: `fabric` / `neoforge`), `plugin` = `FluteMCLink/<version>`; `players` with `name`, `ping`, `groups` and `extra`; `metrics`: `tps`, `mspt`, `ram_used_mb`, `ram_max_mb`, `map` (first world), `hostname` (MOTD without colour codes), `version`, `forwarding`. `extra.flutemclink` holds `world`, `balance`, `playtime_ticks`, `skin`, `essentials`, `placeholders` and `xuid` as described above; other plugins add `extra.<namespace>`. Each player's part is read in their region; when a region does not answer within 10 s the sync goes out with the players it has and `full: false`.

Optional keys a site module may put into the sync response `data` (the Minecraft module sends `site_balances` and `track_placeholders` under `data.minecraft`; the plugin reads them there and falls back to the top level):

| Key | Shape | Used for |
|---|---|---|
| `vote_goal` | `{current, target, reward, period, resets_at (unix s)}` | `%flutelink_vote_goal_*%` |
| `site_balances` | `{"<uuid>": 12.5, …}` | `%flutelink_site_balance%` |
| `track_placeholders` | `["%vault_eco_balance%", …]` | resolved per player into `extra.flutemclink.placeholders` |

### Events sent

| Type | When | `data` |
|---|---|---|
| `player.join` | join | `{}` |
| `player.quit` | quit | `seconds` |
| `player.death` | death | `weapon` (the killer's main-hand item id, `""` for none), `headshot: false`; `attacker` and `attacker_name` only for a player killer the site may see; `tags` when any (`events.stats`): `blind`, `domination` (4th kill of the victim in a row), `revenge` |
| `player.stats` | every 60 s while the last sync succeeded, on quit and on shutdown, only for a player with something new (`events.stats`) | `counters`, deltas since the last one: `damage`, `npcs`, `animals`, `built`, `gathered`, `crafted`; Paper and Folia also `shots`, `hits` |
| `chat.message` | chat, only with `events.chat: true` | `text` |
| `chat.report` | `/report`; identity is the reporter | `target`, `target_name`, `reason`, `recent_chat` `[{at, text}]` oldest first. No `team`, `map`, `match_id`, `round`, `tick` or `target_stats`: the game has no team chat and no matches |
| `vote` | NuVotifier vote (`events.votes`) | `service`; identity only if the voter's UUID is known |
| `ban.issued`, `ban.lifted` | a ban or an unban (not an expiry) in LiteBans, AdvancedBan or the vanilla list | `reason` and `duration` (seconds, `0` = permanent) for a ban, `admin`?, `admin_name`?, `source` (`litebans` / `advancedban` / `vanilla`), `ref`? |
| `comms.issued`, `comms.lifted` | a mute or unmute in LiteBans, AdvancedBan or EssentialsX | `type: gag`, then as the ban events (`source` may be `essentials`) |

Plus whatever other plugins send through `FluteLinkAPI.sendEvent`. Events go out every 5 s in batches of up to 100. Each gets an `id` (`<12 hex of this run>-<counter>`) when buffered, so a batch sent twice counts once. Up to 1000 events are buffered while the site is down, oldest dropped first; a batch refused with a non-retryable 4xx is dropped, except `401`, where the events wait for a working token. The plugin remembers each `ban.*` / `comms.*` action it ran for 30 s: the ban plugin's event for it goes out with the action's `ref`, or not at all when the action had none. `admin` is sent when the moderator's UUID is known.

### Menu

Reported menu capabilities: no images, HTML, QR codes or text input; descriptions and colours yes; at most 28 items per page and 32-character titles (`max_items_per_page`, `max_title_len`). The menu is a 6-row chest framed with glass panes: slot 4 is the page's own item with its description and "Page X of Y", 28 entries fill rows 1 to 4, the bottom row navigates. Item material comes from `icon_game` (a Material name), else the generic `icon` (`user` → player head, `shop` → emerald, …), else book, paper or oak sign. `confirm` actions open a Confirm / Cancel dialog; every post carries a fresh `request_id`, so a repost cannot charge twice. Answers: `message` → chat, `notify` → title, `open_url` → clickable chat link, `refresh` → refetch. The menu is cached per player until `menu_version` changes, `menu.refresh` arrives, the player quits or links an account. The plugin never charges or executes a menu action itself.

## API for other plugins

Compile against the FluteMCLink jar (`compileOnly`) and add `softdepend: [FluteMCLink]` to your `plugin.yml`. Paper and Folia only; the mods have no Java API.

```java
FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
if (api == null) return;   // FluteMCLink not installed / not enabled yet
```

The service is registered even before `/flutelink setup`. Without `softdepend`, listen for `PluginEnableEvent` of `FluteMCLink`.

| Method | Does |
|---|---|
| `boolean isConnected()` | `true` when the last sync succeeded. |
| `int serverId()` | Site server id from the last sync, `0` before it. |
| `void queueCommand(String command, UUID player, String name, boolean requireOnline)` | Runs a console command through the local queue, never reported to the site. `requireOnline` holds it until that player is online. Saved with `persistent-queue`; dropped with a warning while not configured. |
| `void sendEvent(String type, UUID player, String name, Map<String,Object> data)` | Adds an event to the next batch; site modules receive it as `flute.gamelink.event`. Namespace your types: `myplugin.quest_done`. `player` may be null. |
| `CompletableFuture<ChargeResult> chargeBalance(UUID player, double amount, String reason, String reference, String idempotencyKey)` | Charges the player's site balance. Needs Allow balance charge for the server in the admin. |
| `void registerDataContributor(DataContributor c)` / `unregisterDataContributor(c)` | Adds per-player data to every sync. |
| `void forceSync()` | Starts a sync now (non-blocking). |

`chargeBalance` returns `ChargeResult(double charged, double balance, String currency)` off the main thread. Use one `idempotencyKey` per purchase and reuse it on retries: the site then returns the first answer instead of charging twice. Failures complete the future with `com.flutemc.link.api.ApiException` (possibly wrapped in `CompletionException`); branch on `code()`: `insufficient_funds`, `not_linked`, `charge_disabled`, `purchases_blocked`, `idempotency_conflict`, `too_many_requests`, `network_error`, `not_configured`. `retryable()` tells whether a retry makes sense.

```java
api.chargeBalance(p.getUniqueId(), 49.9, "Case: Dragon", "order-8812", "order-8812")
   .whenComplete((res, err) -> Bukkit.getScheduler().runTask(this, () -> {
       Throwable t = err instanceof CompletionException ? err.getCause() : err;
       if (t == null) giveCase(p);
       else if (t instanceof ApiException e) p.sendMessage("Payment failed: " + e.code());
   }));
```

A `DataContributor` has `String namespace()` (e.g. `"com.example.ranks"`) and `Map<String, Object> contribute(Player p)` (null or empty is skipped). It is called in the player's region (the main thread on Paper) for every online player while the sync is built; the map goes to `players[].extra.<namespace>`. Keep it cheap and the namespace stable. An exception skips that namespace for that player and is logged.

| Event | Fired | Accessors |
|---|---|---|
| `com.flutemc.link.event.FluteLinkSyncEvent` | global region (main thread on Paper), after every successful sync | `commandsQueued()`, `maintenance()` |
| `com.flutemc.link.event.PlayerLinkedEvent` | the player's region, when `/link` is answered `linked: true`; a claim waiting for confirmation on the site does not fire it | `player()`, `websiteUser()` |

`FluteLinkAPI`, `DataContributor`, `FluteLinkSyncEvent`, `PlayerLinkedEvent` and `ApiException` are the stable API: additions in minor versions, breaking changes only in a major one.

## Security

Everything the site wants done arrives as a command in the sync answer and runs as console. Whoever controls the site admin can run any console command the plugin lets through, so protect the admin and use HTTPS. Menu purchases and `chargeBalance` are charged by the site; the plugin never decides prices or balances.

The token never leaves the game server. It is stored in plain text in `config.yml`: keep that file out of shared backups, git repositories and screenshots. To rotate it, reset the token on the site (the old one stops working at once and the plugin logs `unauthorized`), then run `/flutelink setup <url> <new-token>`. Each request carries:

```
X-Flute-Key:       <first 32 hex of sha256(sha256(token))>
X-Flute-Timestamp: <unix ms, strictly increasing>
X-Flute-Nonce:     <fresh random hex>
X-Flute-Signature: sha256=<hex HMAC-SHA256>
```

The HMAC is keyed with `sha256(token)` over timestamp, method, path and query, `sha256(body)` and the nonce. The site accepts ±60 s of clock skew and each signature once, so keep the server clock in sync (NTP). Only an answer signed over that nonce, the status and the body is accepted; anything else (wrong signature, a plain answer, a proxy's error page) counts as a network failure: nothing from it runs, the queue and events are kept, the sync backs off. A `401` changes nothing either. There is no other mode to fall back to. A `http://` URL is refused by `setup` and at start unless `allow-insecure-http: true`. The JVM trust store validates the certificate; a self-signed one has to be imported into it. The signatures still protect the link when the JVM was started with `-Djdk.internal.httpclient.disableHostnameVerification` or another plugin replaced its default SSL context.

`flutelink setup` runs only in the server console or over RCON, never from the game, whatever `flutelink.admin`, operator level or a permission mod says; command blocks and `execute as` are refused too. Otherwise an in-game admin could point the plugin at a site of their own and collect the token.

Link codes are single use, valid 10 minutes and limited by the site to 5 attempts per player per minute. `/login` links are one-time and expire after about 10 minutes; accounts with 2FA still get the second factor. Menu clicks send only the item id, and the site rebuilds the menu for that player, so forged or stale ids are rejected (`unknown_menu_item`).

### Raw commands

`raw-commands.allowed` is `false` by default. When an owner turns it on, `raw-commands.blacklist` is checked in every `;` part and in every command a line can run: after any `run` word (`execute … run` nested at any depth, `return run`) and after `sudo <player>`. A rule matches the whole command or its first words; quotes, case, extra spaces, a leading `/` and `namespace:` are ignored (`minecraft:stop` = `stop`). A command with a line break or another control character is refused. `stop`, `restart`, `reload`, `rl`, `op`, `deop`, `plugman`, `datapack` and `flutelink` / `fmclink` / `fmcl` are refused always, even when removed from the list; the list only adds to them. Aliases from `commands.yml` or other plugins are not resolved: add them yourself.

`group.add` refuses admin groups unless `groups.allow-privileged: true`: names on `groups.forbidden` and any LuckPerms group that, with what it inherits, grants `*`, `luckperms.*`, LuckPerms user or group editing, or op. The refusal is logged and acked `failed: forbidden: group '…' grants admin rights`. `group.remove` is not restricted.

## Troubleshooting

Start with `/flutelink status`: `last-sync` shows the age of the last sync and, after a failure, the error code in brackets. For details set `debug: true`, run `/flutelink reload` and `/flutelink sync`, and read the console.

| Code | Where | Cause and fix |
|---|---|---|
| `unauthorized` | sync, setup | Token missing, wrong or reset: copy it again and run `flutelink setup <url> <token>` in the console. Or the site is older than this plugin's signed requests: update the site. |
| `invalid_signature` | sync, setup | The server clock is off by more than 60 s (fix NTP), or a proxy rewrites the path, query or body. |
| `too_many_requests` | any | Rate limit per server token; the plugin waits `Retry-After`. Two servers sharing one token? Give each its own. |
| `network_error` | any | Site unreachable: URL, DNS, firewall, TLS certificate, timeout (`http.*`), or an unsigned answer. From the game host, `curl -X POST -d '{}' <web-url>/api/v1/link/sync` answering a JSON `401 unauthorized` means the network is fine. |
| `server_error` | any | Site-side 5xx. Check the site logs; the plugin retries with backoff. |
| `http_404` / other `http_*` | any | Not a GameLink answer: wrong `web-url` (sub-directory missing?), a CDN or WAF page, or a site without GameLink v1. |
| `bad_request` | any | Malformed request, usually an unsupported identity. Report it with a `debug` log. |
| `not_linked` | `/login`, `/balance`, menu, `chargeBalance` | The player has not linked yet. |
| `link_code_invalid` | `/link` | Code wrong, expired (10 min) or used. |
| `already_linked` | `/link` | This Minecraft account belongs to another site account; unlink it there first. |
| `feature_disabled` | menu | The admin switched the menu off for this server. |
| `unknown_menu_item` / `menu_item_disabled` | menu | The menu changed meanwhile; the plugin refetches it. |
| `charge_disabled`, `insufficient_funds`, `purchases_blocked`, `idempotency_conflict` | `chargeBalance` | The site refused the charge: charging is off for this server, the balance is too low, the account has an open chargeback, or the same request was sent again with a different body. |

Backoff on 429, 5xx and network errors is 5, 10, 20 … up to 300 s, or `Retry-After` when sent. Other 4xx on sync are retried every 60 s. A cloud proxy (Cloudflare etc.) in front of the site must let `/api/v1/link/*` through without a browser challenge; a challenge page shows up as `http_403` / `http_503`.

Commands from the site do not run:

1. Is the last sync OK and is the action listed under `actions`? An action not listed (`group.add` without LuckPerms) is acked `failed: unsupported_action`.
2. Commands for an offline player are acked `deferred` and stay on the site, not in `/flutelink queue`.
3. `raw` is off by default. A `raw` command stopped by the blacklist logs `refused by raw-commands.blacklist`; `'<unparsed>'` there means a line break or another control character. `Unknown command` means the console rejected it.
4. Console warnings `command #N … failed: <reason>` show the result. Commands past `expires_at` are acked `failed: expired`.

Other problems:

- `/balance` or `/login` runs another plugin: use `/fbalance`, `/flogin`, `/fmenu`, `/flink` or `/flutelink <sub>`.
- `menu.disabled`: the menu is off in `config.yml`, for this server on the site, or the plugin is not configured. Items shown as paper: `icon_game` is not a valid Material name on this Minecraft version.
- Bedrock players missing: `/flutelink status` → `bedrock` says why, see [Geyser and Floodgate](#geyser-and-floodgate).
- Players reported as offline behind BungeeCord: legacy forwarding without BungeeGuard. Switch to Velocity modern forwarding or install BungeeGuard with a real token and restart; `/flutelink status` → `forwarding` shows what the plugin found.
- No chat events: `events.chat` is `false` by default. No votes: NuVotifier must be installed as `Votifier`, with `events.votes: true`.
- `not connecting to http://…` at start: `web-url` is plain `http://`.

Still stuck? Post `/flutelink status`, the `debug` log of one `/flutelink sync` and the site's log for that request.

## Build from source

`cd connect && ./gradlew build` (JDK 25; plugin bytecode 17) runs the tests and writes `FluteMCLink-1.0.0.jar`, `FluteMCLink-1.0.0-fabric.jar` and `FluteMCLink-1.0.0-neoforge.jar` to `connect/build/libs/`. Releases publish them as `flute-minecraft-paper-1.0.0.jar`, `flute-minecraft-fabric-1.0.0.jar` and `flute-minecraft-neoforge-1.0.0.jar`. On Windows, build from a path with ASCII characters only: from a Cyrillic or CJK path the tests fail with `ClassNotFoundException`.

## License

GPL-3.0, see [LICENSE](https://github.com/Flute-CMS/flute-minecraft/blob/main/LICENSE).
