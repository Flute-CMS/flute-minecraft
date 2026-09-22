# Placeholders

Registered as the `flutelink` PlaceholderAPI expansion when PlaceholderAPI is installed at startup.

Commands from the site need no placeholders on the server: the site substitutes `{player}`, `{uuid}`,
`{user_id}` … before sending (see the protocol spec), and the plugin runs the text as is.

## Status

| Placeholder | Value |
|---|---|
| `%flutelink_connected%` | `true` when `web-url` and `token` are set (configuration only, not a live check) |
| `%flutelink_last_sync_ok%` | `true` when the last sync succeeded |
| `%flutelink_maintenance%` | `true` while the site is in maintenance mode |
| `%flutelink_queue_size%` | commands in the local queue |
| `%flutelink_server_id%` | site server id (0 before the first sync) |

## Per player

| Placeholder | Value |
|---|---|
| `%flutelink_balance%` | in-game Vault balance, `0.00` format; `0` without Vault |
| `%flutelink_groups%` | LuckPerms groups, comma-separated; empty without LuckPerms |
| `%flutelink_site_balance%` | site balance from the sync key `site_balances`; `0` when the site does not send it |

## Vote goal

Filled only when a site module sends `vote_goal` in the sync `data` (not part of core).
Without it: `active`/`completed` = `false`, numbers = `0`, text = empty.

| Placeholder | Value |
|---|---|
| `%flutelink_vote_goal_active%` | `true` / `false` |
| `%flutelink_vote_goal_current%` | votes so far |
| `%flutelink_vote_goal_target%` | goal |
| `%flutelink_vote_goal_remaining%` | `target − current`, ≥ 0 |
| `%flutelink_vote_goal_percent%` | 0–100, integer |
| `%flutelink_vote_goal_progress%` | percent with one decimal, e.g. `24.6` |
| `%flutelink_vote_goal_reward%` | reward text |
| `%flutelink_vote_goal_period%` | e.g. `monthly` |
| `%flutelink_vote_goal_resets_in%` | e.g. `3d 5h 12m` |
| `%flutelink_vote_goal_completed%` | `true` when current ≥ target |

## Sending placeholder values to the site

A site module can list placeholders in the sync key `track_placeholders`; the plugin resolves them for
every online player and sends the results in `players[].extra.flutemclink.placeholders`. Unresolved
placeholders are skipped.

For your own data prefer a `DataContributor` ([API](API.md)).
