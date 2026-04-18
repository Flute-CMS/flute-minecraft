# Security

This plugin puts a connection between your Minecraft server and your
website. Treat it like any other service-to-service integration.

---

## Threat model

What the plugin defends against:

| Threat                                               | Defence                    |
|------------------------------------------------------|-----------------------------|
| Attacker discovers the CMS endpoint URLs             | Token authentication        |
| Attacker guesses the server token                    | HMAC-SHA256 signature        |
| Attacker replays an old request                      | (Partially — see §4)        |
| Compromised server admin runs `/flutelink setup`     | Out of scope — they already own the server |
| Compromised CMS sends malicious commands             | Out of scope — CMS is trusted |
| Malicious player fabricates a UUID                   | Plugin sends its own, not player-supplied |

What it does **not** defend against:
- An attacker who can read your `config.yml` gets the token.
- An attacker on a shared network can MITM plain HTTP. **Always use HTTPS.**

---

## Token handling

- The token is stored in `config.yml` as plain text. File permissions
  on your server's filesystem are the only thing protecting it —
  `chmod 600 plugins/FluteMCLink/config.yml` on Linux.
- **Rotate on suspicion of compromise.** The flow is:
  1. CMS admin panel → regenerate token.
  2. Paste new token into `config.yml`.
  3. `/flutelink reload`.
  4. Confirm `/flutelink status` → `Last sync OK: true`.

The old token is invalidated immediately on the CMS side; the plugin
has a ~30-second window where pending requests may fail — acceptable.

---

## HMAC signature

When `hmac-enabled: true` the plugin sends
`X-Server-Signature: <hex-sha256>`. The CMS **must** verify this
against the raw request body, before any JSON-parse middleware runs.

PHP reference (same as in [PROTOCOL.md § 2.1](PROTOCOL.md#21-hmac-sha256-signature)):

```php
$expected = hash_hmac('sha256', $request->getContent(), $server->token);
if (!hash_equals($expected, $request->header('X-Server-Signature') ?? '')) {
    abort(401);
}
```

Why bother?
- **Belt-and-braces.** If the token leaks via a log file or a proxy
  buffer, HMAC prevents the attacker from constructing arbitrary
  authenticated requests (they still need the token as the signing
  key — symmetric crypto — but the log leak of a request line alone
  is no longer exploitable).
- **Matches PCI-grade service patterns** — tiny cost, big win.

---

## TLS / HTTPS

- **Required in production.** Plain HTTP leaks the token on every
  request.
- For local development only (`127.0.0.1` / LAN), HTTP is tolerated —
  the plugin does not enforce HTTPS.
- Self-signed certificates: OkHttp (the plugin's HTTP client) validates
  against the JVM's default truststore. To add a self-signed cert, put
  it in your server's `cacerts` keystore.

---

## Rate limiting (CMS side)

Recommended throttle: `120 req / min / server-token`. The plugin
normally makes at most `2 * 60 / sync-interval` requests per minute per
server (two during setup/verification, then one per sync cycle). Event
pushes (join/quit/chat) add a burst equal to the join rate.

Laravel example:

```php
Route::middleware(['throttle:120,1'])->group(function () {
    Route::post('/api/minecraft/servers/{id}/sync', ...);
    // ...
});
```

Don't rate-limit per IP — Minecraft servers are often behind shared
proxies.

---

## `php://input` trap

Laravel / Symfony middleware often rehydrates `$_POST` from the raw
body. If your middleware calls `$request->all()` before your route
verifies the signature, some frameworks rewind the input stream in a
way that breaks byte-exact HMAC checks.

**Always** read the signed body with `$request->getContent()` and
verify HMAC first, before any other processing.

---

## Replay protection

1.0.0 does **not** include a nonce or timestamp-window check. A
captured, valid request could in theory be replayed by an attacker who
captured it in transit — but under HTTPS this shouldn't happen. If you
need strict replay protection:

1. Add a `timestamp` field to the body (already included — the plugin
   sends one).
2. On the CMS side, reject requests where `now - timestamp > 60s`.

Planned for 1.1 as an optional `require-recent-timestamp` flag.

---

## Input validation — CMS side

Commands sent via `commands[]` run as console. Treat the CMS admin
panel as privileged. Key mitigations:

- **Template commands, not free-form input.** In the admin panel,
  define parameterised templates; users pick values from dropdowns.
- **Length-limit the `command` column** to ~4 KB.
- **Character-class filter.** Refuse control chars, newlines, etc. in
  the command field. A newline inside a single "command" becomes two
  console commands — unexpected.
- **Audit log.** Keep executed commands for 30+ days. The plugin
  reports every execution with its outcome.

---

## Least-privilege permissions

Default perms:

- `flutelink.admin` — OP only. Grants everything operator-side (setup,
  status, reload, force-sync, queue inspection).
- `flutelink.link` — everyone. Just lets a player consume a one-time
  linking code the CMS already issued them.

If you run a shared admin team:
- Grant `flutelink.admin` via LuckPerms to moderators; don't give them
  OP.
- Keep `setup` for a single deploy account. Once set up, moderators
  only need `status` and `reload`.

No plans for subcommand-level permissions (e.g. `flutelink.command.sync`)
— five subcommands don't justify the config overhead.

---

## Secrets in logs

- `debug: true` prints full request and response bodies. That includes
  the token header. **Turn it off in production.**
- Exception stack traces may quote request metadata, but not the body.

Rotate the token if `debug: true` logs were ever shipped to an external
log aggregator (Elastic, Loki, etc.).

---

## Dependency provenance

Shaded dependencies in the released jar:

- `com.squareup.okhttp3:okhttp:4.12.0` — relocated to
  `com.flutemc.link.libs.okhttp3`
- `com.squareup.okio:okio-jvm:3.6.0` — relocated to
  `com.flutemc.link.libs.okio`
- `com.google.code.gson:gson:2.11.0` — relocated to
  `com.flutemc.link.libs.gson`
- `org.jetbrains.kotlin:kotlin-stdlib:*` — relocated
  (transitive through OkHttp)

All pulled from Maven Central. Sha sums of the release jar published in
the release notes on GitHub.
