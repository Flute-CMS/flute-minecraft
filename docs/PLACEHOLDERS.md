# Placeholders

Two separate placeholder systems:

1. **In CMS-sent commands** — literals replaced by the plugin before
   `dispatchCommand` runs.
2. **In external text via PlaceholderAPI** — `%flutelink_*%` tokens
   exposed by the plugin's PAPI expansion.

---

## 1. Placeholders in commands

Style is configurable: `curly` ({}) or `percent` (%%). Set it in
`config.yml`:

```yaml
placeholder-style: curly   # {player} — default
# or
placeholder-style: percent # %player% — AzLink / PAPI-style
```

### Supported literals

| Token           | Replaced with                         |
|-----------------|---------------------------------------|
| `player`        | Target player's name                  |
| `name`          | Same as `player`                      |
| `uuid`          | Target player's UUID (or empty)       |
| `id`            | Numeric CMS command id                |

So, with `placeholder-style: curly` and a command
`give {player} diamond 64 {id}`, for player `Steve` with CMS id `42`
the actual command dispatched is:

```
give Steve diamond 64 42
```

### PlaceholderAPI pass-through

If [PlaceholderAPI](https://github.com/PlaceholderAPI/PlaceholderAPI) is
installed, **any PAPI placeholder** inside the CMS-sent command is also
resolved, against the target player:

```
broadcast %player% just spent %vault_eco_balance% coins
```

The literal `%player%` is resolved by PAPI if you use
`placeholder-style: percent`. With `curly`, use `{player}` for literals
and reserve `%…%` for PAPI tokens.

### Safety

The plugin only substitutes the four literals plus PAPI tokens. No
shell-level expansion, no recursive resolution. Malicious placeholders
in CMS-sent commands can still `/kick @a` — treat your CMS admin panel
as privileged.

---

## 2. The plugin's PlaceholderAPI expansion

Available when PAPI is installed. Identifier: `flutelink`.

### Connection status

| Placeholder                    | Value |
|--------------------------------|-------|
| `%flutelink_connected%`        | `true` / `false` — plugin is configured. |
| `%flutelink_last_sync_ok%`     | `true` / `false` — last sync returned 200. |
| `%flutelink_maintenance%`      | `true` / `false` — CMS reported maintenance mode. |
| `%flutelink_queue_size%`       | Integer — count of pending commands. |
| `%flutelink_server_id%`        | Integer — this server's id. |

### Per-viewer data

| Placeholder                    | Value |
|--------------------------------|-------|
| `%flutelink_balance%`          | `float(2)` — viewer's Vault balance. `0` when no Vault. |
| `%flutelink_groups%`           | Comma-separated LuckPerms inherited groups. Empty when no LP. |

### Vote goal

Populated from `vote_goal` in the `/sync` response — see
[PROTOCOL.md § 4.1](PROTOCOL.md#41-post-sync). Empty string / zero
when the CMS has not sent an active goal.

| Placeholder                            | Value |
|----------------------------------------|-------|
| `%flutelink_vote_goal_active%`         | `true` / `false` — is there an active goal right now. |
| `%flutelink_vote_goal_current%`        | Integer — votes received so far. |
| `%flutelink_vote_goal_target%`         | Integer — votes needed to hit the goal. |
| `%flutelink_vote_goal_remaining%`      | Integer — `target − current`, clamped to 0. |
| `%flutelink_vote_goal_percent%`        | Integer 0..100. |
| `%flutelink_vote_goal_progress%`       | Float with one decimal, e.g. `24.6`. |
| `%flutelink_vote_goal_reward%`         | String — human-readable reward description. |
| `%flutelink_vote_goal_period%`         | String — `"monthly"`, `"weekly"`, … |
| `%flutelink_vote_goal_resets_in%`      | Human-readable, e.g. `"3d 5h 12m"`. Empty when no reset time. |
| `%flutelink_vote_goal_completed%`      | `true` / `false` — current ≥ target. |

**Example — bossbar plugin** (ProBossBars style):

```yaml
bossbar:
  title: "Monthly goal: %flutelink_vote_goal_current%/%flutelink_vote_goal_target% (%flutelink_vote_goal_progress%%)"
  progress: "%flutelink_vote_goal_percent%"
  color: "GREEN"
  resets-in: "Resets in %flutelink_vote_goal_resets_in%"
```

**Example — scoreboard**:

```yaml
lines:
  - "&6Vote goal: &f%flutelink_vote_goal_current%&7/&f%flutelink_vote_goal_target%"
  - "&6Remaining: &f%flutelink_vote_goal_remaining%"
  - "&6Reward: &f%flutelink_vote_goal_reward%"
```

### Example uses

In a scoreboard plugin:

```yaml
lines:
  - "&7Balance: &f%flutelink_balance%$"
  - "&7Rank: &f%flutelink_groups%"
```

In a join-message plugin:

```yaml
welcome: "Welcome, %player_name%! Your CMS id is %flutelink_server_id%."
```

In a sign plugin to show server connection health:

```
Line 1: &aCMS
Line 2: %flutelink_connected%
Line 3: Queue: %flutelink_queue_size%
```

---

## 3. Adding your own placeholders

Two options, from least to most invasive:

### A. Register a PAPI expansion in your own plugin

Standard PlaceholderAPI — no need to touch FluteMC Link. Expose
whatever data you have.

### B. Contribute data to the sync payload

Use the `DataContributor` SPI — your data ends up in
`players[].data.<namespace>` of the CMS-side sync payload, not as a
placeholder in-game.

See [API.md § DataContributor](API.md#datacontributor-spi).

---

## 4. Gotchas

- **Offline players and literals.** If the CMS sends a command with
  `{uuid}` and the target is offline, the UUID comes from the CMS
  payload, not from an online-lookup. So an offline player still gets
  the right UUID.
- **Missing UUID.** If the CMS sends a command with an empty
  `player_uuid`, `{uuid}` substitutes to an empty string. Design your
  commands accordingly — e.g. `give {player}` instead of
  `pex user {uuid} add perm`.
- **`{player}` is name, not display-name.** No coloured nicknames; use a
  PAPI token like `%deluxenick_nickname%` if you need that.
- **Case sensitivity.** Tokens are case-sensitive. `{Player}` is NOT
  replaced. This is on purpose — fewer surprises with custom CMS data.
