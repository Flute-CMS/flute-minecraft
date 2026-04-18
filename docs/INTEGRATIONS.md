# Integrations with other plugins

FluteMC Link works **standalone** — no extra plugin required. Below is
what you additionally get if you install each of the following.

All bridges are reflection-based: compile-time dependencies stay `compileOnly`,
so the plugin jar still loads on servers that don't have them.

---

## Vault + economy provider (EssentialsXEconomy, iConomy, CMI, …)

**What it does:**
- Reads each online player's balance and includes it under
  `players[].balance` in the sync payload.
- Applies the `balance_updates` field from the CMS response —
  positive numbers = deposit, negative = withdraw.

**Installed when:** both `Vault` plugin and at least one provider
(e.g. `EssentialsX` with economy enabled) are present.

**Config:**
```yaml
integrations:
  economy: true
```

**CMS usage example.** Your web shop gave the user 500 coins; trigger a
CMS-side insert into a `pending_balance_deltas` table and return it in
the next `/sync` response:

```json
{
  "balance_updates": {
    "e0aab4fa-f361-4b6f-9a64-f7b2a9fa9cd5": 500.0
  }
}
```

The plugin applies this on the main thread using Vault's
`depositPlayer()`. Works for offline players if the economy provider
supports it.

---

## LuckPerms

**What it does:**
- Reads each player's inherited groups and lists them under
  `players[].groups` in the sync payload.

**Installed when:** `LuckPerms` plugin 5.3+ is loaded.

**Config:**
```yaml
integrations:
  luckperms: true
```

**Writing groups back** — the plugin intentionally **does not write**
to LuckPerms. Queue a normal command instead:

```json
{
  "commands": [
    { "id": 1, "player_name": "Steve",
      "command": "lp user {player} parent add vip",
      "require_online": false }
  ]
}
```

This keeps the LuckPerms side as the single source of truth and avoids
DB-level conflicts.

---

## PlaceholderAPI

**What it does:**
1. Exposes a `flutelink` expansion with diagnostic placeholders. See
   [PLACEHOLDERS.md § 2](PLACEHOLDERS.md#2-the-plugins-placeholderapi-expansion).
2. Makes CMS-sent commands respect PAPI tokens like
   `%vault_eco_balance%`.

**Installed when:** `PlaceholderAPI` plugin 2.11+ is loaded.

No config flag — always on when PAPI is present.

---

## SkinsRestorer

**What it does:** captures each online player's skin texture (base64 value +
signature) into the sync payload under `players[].skin_value` and
`players[].skin_signature`.

**Why it matters:** on **offline-mode servers**, Mojang's API returns
404 for non-premium UUIDs — so the CMS has no way to render a correct
avatar via `crafatar.com/avatars/<uuid>`. The texture + signature
captured here is exactly what the Mojang profile protocol expects, so
your CMS can serve avatars identical to what the player sees in-game.

**Installed when:** `SkinsRestorer` plugin 15.x+ is loaded.

**Config:**
```yaml
integrations:
  skinsrestorer: true
```

**CMS rendering example (PHP / Laravel Blade):**

```php
<img src="data:image/png;base64,{{ $avatarFromTexture($player->skin_value) }}">
```

where `$avatarFromTexture` base64-decodes the property, JSON-decodes it
(`{"textures":{"SKIN":{"url":"..."}}}`), and fetches the URL via HTTPS.

---

## EssentialsX

**What it does:** adds `muted` / `jailed` / `mute_expires_at` to
`players[].data.essentials` in the sync payload.

**Installed when:** `Essentials` plugin 2.20+ is loaded.

**Config:**
```yaml
integrations:
  essentials: true
```

**CMS-side usage:** show a warning badge on the user's profile page if
`data.essentials.muted == true`. Nothing is written back from the CMS —
this is read-only.

---

## LiteBans

**What it does:** detected and shown in `/flutelink status`. Currently
an identification hook only — LiteBans's own ban events are not pushed
via the API in 1.0.0. However, **online bans** made via LiteBans still
reach the CMS because our `PlayerKickEvent` listener fires for them.

**Config:**
```yaml
integrations:
  litebans: true
```

**Full LiteBans listener (offline bans, mutes, warnings) is planned
for 1.1.** Until then, query LiteBans' own database for canonical
history.

---

## Not-yet-integrated plugins

The following have been considered but are out of scope for 1.0:

| Plugin        | Why not                             |
|---------------|-------------------------------------|
| **AuthMe / nLogin** | Register/password flow in-game is an anti-pattern — auth through the website is safer. |
| **DiscordSRV** | That's the CMS's job — announce news to Discord via a webhook on your CMS, not via the plugin. |
| **Towny / Factions** | Per-server gameplay data. If you need it on the CMS, ship a `DataContributor` from a glue plugin. |
| **CoreProtect** | Block history is gigabytes of data, doesn't belong in a web-UI sync. |
| **WorldGuard** | Likewise — region data is not user-facing. |
| **MythicMobs / Citizens** | Gameplay plugins, not relevant for website. |

If you need any of these, write a tiny glue plugin that implements
[`DataContributor`](API.md#datacontributor-spi). 40 lines of Java,
zero fork required.

---

## Bridge status at runtime

`/flutelink status` lists every bridge with a true/false flag:

```
Economy bridge: true
LuckPerms bridge: true
SkinsRestorer bridge: false
LiteBans bridge: false
EssentialsX bridge: true
```

- `true` = optional plugin is installed AND our bridge attached to it.
- `false` + optional plugin NOT installed = expected, no action needed.
- `false` + optional plugin IS installed = check the startup log for
  `[FluteMCLink] failed to initialise ... bridge: <reason>`. Common
  causes: API version mismatch, plugin not yet enabled at the moment
  we tried to attach.

---

## Load order

FluteMC Link declares `softdepend: [PlaceholderAPI, Vault, LuckPerms]` —
Paper loads those first when present, so our bridges attach cleanly on
startup. SkinsRestorer, Essentials and LiteBans are auto-detected
without `softdepend` because they're niche and we don't want to force
a load-order constraint on users who don't have them.
