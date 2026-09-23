# Security

## Model

- The plugin only makes outbound HTTP(S) calls to `web-url`. It opens no port and the site never calls it.
- Everything the site wants done arrives as a command in the sync response and runs as **console**. Anyone who
  controls the site admin, or can impersonate the site (plain HTTP), can run any console command — protect
  the admin and use HTTPS.
- Menu purchases and `chargeBalance` are charged by the site; the plugin never decides prices or balances.

## Token

- `Authorization: Bearer flute_srv_<48 hex>` on every request. The token identifies the server — there is no
  server id.
- Stored in plain text in `plugins/FluteMCLink/config.yml`. Keep that file out of backups you share, git
  repos and screenshots. `debug: true` logs request bodies but never the token.
- **Rotate:** Admin → Servers → server → Flute Link → reset token. The old token stops working at once
  (the plugin logs `unauthorized`); then run `/flutelink setup <url> <new-token>`.
- Rate limits are per token (one budget per server, see the spec §1.3); the plugin backs off on
  `429` and honours `Retry-After`.

## Request signing (optional)

For extra protection against a leaked token being replayed from elsewhere, and against tampering on the way.
Protocol spec §1.2.

1. Set `sign-requests: true`, `/flutelink reload`.
2. Admin → Servers → server → Flute Link → enable **Require signature**.

Order matters only for downtime: signed requests are accepted even when the site does not require them, so
turn the plugin setting on first.

Each request then carries:

```
X-Flute-Timestamp: <unix ms, strictly increasing>
X-Flute-Signature: sha256=<hex HMAC-SHA256>
```

keyed with `sha256(token)` over timestamp, method, path + query and `sha256(body)`. The site accepts ±60 s of
clock skew and each signature once, so **keep the game server clock in sync (NTP)** — a drifting clock gives
`invalid_signature`.

## HTTPS

Use an `https://` `web-url` in production: the token travels in every request. Plain `http://` is accepted
for local testing only. The JVM's trust store validates the certificate; self-signed certificates need to be
imported into it.

## Players

- Offline-mode ids, which anyone can forge by picking a name, are sent as a separate `minecraft_offline` type.
  The site accepts them only on servers the admin marked offline, never merges them with Mojang accounts and,
  without an auth plugin, refuses sign-in links, balance charges and account actions in the menu.
- Link codes are single use, valid 10 minutes, limited to 5 attempts per player per minute by the site.
- `/login` links are one-time and expire after ~10 minutes; accounts with 2FA still get the second factor.
- Menu clicks send only the item id; the site rebuilds the menu for that player and rejects forged or stale
  ids (`unknown_menu_item`). Each click has a fresh `request_id`, so a repost cannot charge twice.

## Permissions

`flutelink.admin` (op by default) can change `web-url` and `token` with `/flutelink setup` — i.e. point the
server at another site that can run console commands. Give it only to people you would give console to.
