# Integrations

All optional, detected when FluteMCLink starts (or on `/flutelink reload`). Each can be ignored with its
`integrations.*` / `events.*` key. Installed a plugin later? Run `/flutelink reload`.
`/flutelink status` → `actions` shows what is active.

| Plugin | Config key | What you get |
|---|---|---|
| Vault + an economy (EssentialsX Economy, CMI, …) | `integrations.economy` | `economy.deposit` / `economy.withdraw`; `extra.flutemclink.balance` in sync; `%flutelink_balance%` |
| LuckPerms | `integrations.luckperms` | `group.add` / `group.remove`; `players[].groups`; `%flutelink_groups%` |
| LiteBans | `integrations.litebans` | `ban.apply` / `ban.lift` via LiteBans commands; `ban.issued` / `ban.lifted` events including offline bans |
| EssentialsX | `integrations.essentials` | `muted` / `jailed` in `extra.flutemclink.essentials` |
| SkinsRestorer | `integrations.skinsrestorer` | skin texture (`value`, `signature`) in `extra.flutemclink.skin` |
| NuVotifier | `events.votes` | `vote` events |
| AuthMe / nLogin | — (offline-mode servers only) | players are reported only after they log in ([TROUBLESHOOTING](TROUBLESHOOTING.md#offline-mode-servers)) |
| PlaceholderAPI | — | `%flutelink_*%` ([PLACEHOLDERS](PLACEHOLDERS.md)); `track_placeholders` from the site |

## Vault

Needs Vault **and** a registered economy provider; Vault alone logs `Vault is loaded but no economy provider
is registered.` and the economy actions are not reported. Deposits and withdrawals work for offline players
(whatever the provider supports). A refused transaction → `failed: economy transaction refused`.

This is the **in-game** currency. The site balance is separate: `/balance`, menu purchases and
`FluteLinkAPI.chargeBalance` use the site.

## LuckPerms

Uses the LuckPerms API directly (no console commands):

- `group.add` adds the parent group; with `expires_at` it is a temporary group that LuckPerms removes itself.
- `group.remove` removes the parent group, permanent and temporary.
- Works for offline players (LuckPerms loads the user).
- `players[].groups` = inherited groups of each online player.

Without LuckPerms `group.*` is not reported and the site should use `raw` commands instead.

## LiteBans

- `ban.apply` → `litebans:ban <name> [duration] [reason]` (duration converted to the largest whole unit:
  `1d`, `90m`, `45s`; none = permanent). `ban.lift` → `litebans:unban <name>`. The site-sent name is used when
  it is a valid Minecraft name, the UUID otherwise.
- Events come from the LiteBans API: every ban and unban, online or not, including IP bans (`ip_ban: true`).

## Bans without LiteBans

`ban.apply` / `ban.lift` use the vanilla profile ban list. EssentialsX `/ban` uses the same list, so it
sees these bans. Events are limited: Bukkit has no ban event, so `ban.issued` is sent only when a player on
the ban list is kicked (the usual effect of a ban). Offline bans and unbans produce no event.

## EssentialsX

Read-only: mute and jail flags are added to the player's `extra` when either is set. Economy goes through
Vault.

## SkinsRestorer

Sends the current skin texture so the site can render the in-game skin. Silently reports nothing when the
SkinsRestorer API is missing or has changed shape.

The other way — site skins in game — is not automatic. When the site's Minecraft module serves skins
(`minecraft.skin_api` in the sync data, e.g. `https://site/api/skin-api`), point SkinsRestorer at the PNG URL:
players run `/skin url https://site/api/skin-api/skins/<name>.png [classic|slim]`, an admin
`/sr set <player> https://site/api/skin-api/skins/<name>.png` (syntax differs between SkinsRestorer versions —
check `/sr help`). `https://site/api/skin-api/profile/<name>` tells whether the player has a custom skin
(`skin.default`) and its model (`skin.slim`). SkinsRestorer uploads URL skins through MineSkin, so each change
takes a few seconds and is rate-limited.

## NuVotifier

Listens to `VotifierEvent` (wired by reflection; the plugin runs without NuVotifier). Each vote becomes a
`vote` event with the service name; site modules decide the reward. The identity is included only when the
server knows the voter's UUID (online or cached), otherwise only the name is sent.
