# Troubleshooting

Symptoms → diagnosis → fix. Start at the top and scroll until something
matches.

---

## The plugin didn't start at all

### Symptom

```
[FluteMCLink] Could not load 'FluteMCLink-1.0.0.jar' in folder 'plugins'
java.lang.NoClassDefFoundError: net/kyori/adventure/text/Component
```

### Diagnosis

You're running **Spigot** or a Paper version older than 1.20.

### Fix

Switch to Paper 1.20.1+ (see [COMPATIBILITY.md](COMPATIBILITY.md)). The
plugin requires Adventure, which Spigot doesn't have.

---

## `/flutelink setup` reports `✘ Probe failed`

### Diagnosis A: wrong URL

Most common cause. `curl` the URL from the **server machine** (not your
laptop — firewalls can differ):

```bash
curl -I https://your-cms.example.com/
```

Expected: any 2xx or 3xx response. If you get `could not resolve host`,
DNS is wrong. If you get `connection refused`, the CMS is down or
firewalled.

### Diagnosis B: wrong token

Enable debug and force a sync:

```
/flutelink reload
# Edit config.yml: set debug: true
/flutelink reload
/flutelink sync
```

Watch the console. You'll see:

```
[FluteMCLink] POST /api/minecraft/servers/1/sync body=...
[FluteMCLink] <- {"status":"error", "message":"invalid token"}
```

— token mismatch. Re-issue the token in the CMS admin panel, update
`config.yml`, reload.

### Diagnosis C: HMAC mismatch

```
[FluteMCLink] sync -> HTTP 401
```

With `debug: true` you'd also see the CMS responding with "invalid
signature". Either:

1. The CMS uses a different HMAC algorithm or key derivation. Turn
   signing off: `hmac-enabled: false` in `config.yml`. *Not recommended
   for production.*
2. The CMS is parsing the body before verifying the signature. Tell
   the CMS dev to verify against `$request->getContent()` — see
   [PROTOCOL.md § 2.1](PROTOCOL.md#21-hmac-sha256-signature).

### Diagnosis D: Cloudflare / CDN

The CMS sits behind a WAF that blocks non-browser user agents. `/flutelink
sync` reports:

```
sync -> HTTP 403
```

and `debug: true` shows you get an HTML body starting with
`<!DOCTYPE html>`. Fix: in the CDN, add a firewall rule that allows
`User-Agent: FluteMCLink/*`. Or bypass the CDN for `/api/minecraft/**`.

---

## Commands from the CMS never execute

### Diagnosis A: they're queued but the CMS never sends them

```
/flutelink queue
→ Pending: 0
```

AND the CMS shows pending rows. Likely causes:

- Wrong `server-id` in `config.yml` — the CMS is returning commands for
  server 2, but the plugin is asking as server 1.
- The CMS-side query filters by `executed = 0 AND server_id = ?` but
  forgot the second clause.

Fix: double-check `/flutelink status` `Server id:` line against the CMS
DB.

### Diagnosis B: queued but never dispatched

```
/flutelink queue
→ Pending: 47   (and staying the same)
```

The executor isn't running. Either:

- You hit `commands-per-tick: 0` (invalid config, clamped to 1, but if
  you're somehow on a stuck config reload, restart the server).
- The main thread is blocked. Run a tick profiler or inspect for a
  hung plugin.

### Diagnosis C: `require_online = true` but player is offline

Commands with `require_online: true` and offline target retry up to 3
times, then report as `player_offline`:

```
[FluteMCLink] dispatch -> (skipped, player_offline attempt 2/3)
```

Fix on the CMS side: set `require_online: false` for commands that
should run for offline players (e.g. `lp user X parent add Y`).

---

## Balance updates don't apply

### Diagnosis A: Vault isn't installed

```
/flutelink status
→ Economy bridge: false
```

Install Vault + an economy provider. Reload.

### Diagnosis B: Vault is installed but no economy provider

Status shows `false`, log shows:

```
[FluteMCLink] Vault is loaded but no economy provider is registered.
```

Install something like EssentialsXEconomy or CMI's economy module.

### Diagnosis C: CMS sends the wrong key

`balance_updates` is keyed by UUID **or** player name. If your CMS
sends lowercase UUIDs and the player's actual UUID is uppercase,
lookup fails silently. Standardise on UUIDs in the form
`xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx` (lowercase, with dashes).

---

## Kicks arrive but players aren't kicked

Same UUID-vs-name issue as above. Send the UUID in the `kicks` map if
possible:

```json
{ "kicks": { "e0aab4fa-f361-4b6f-9a64-f7b2a9fa9cd5": "banned" } }
```

The plugin falls back to name lookup when the key isn't a valid UUID.

---

## Every sync is slow / HTTP timeouts

The CMS is slow. Raise `http.read-timeout` and `http.call-timeout`, e.g.:

```yaml
http:
  read-timeout: 60
  call-timeout: 90
```

**But investigate the CMS.** Sync should respond in under a second. If
it doesn't, the CMS is probably doing an N+1 query or a slow aggregation
on each request.

---

## Chat messages flooding the CMS

```yaml
push-chat-events: true
```

…is on, and you have 200 players. Turn it off. The `/event` endpoint
was meant for audit use, not a chat firehose. Use DiscordSRV or a
proper chat pipe for that.

---

## Queue keeps growing

- Check `/flutelink sync` — if it reports `in flight, skipped`, HTTP
  is stuck.
- Check the CMS `command_queue` table — are new rows being inserted
  faster than we drain? If yes, raise `commands-per-tick`.
- Inspect `queue.json` in `plugins/FluteMCLink/`. Is it a valid JSON
  array? If the file is corrupt, delete it and restart — you'll lose
  pending commands but recover.

---

## Tests fail from a Cyrillic / CJK path on Windows

```
Caused by: java.lang.ClassNotFoundException:
    com.flutemc.link.api.ApiClientTest
```

Known bug — the JDK 17/21 Windows launcher parses Gradle's test-worker
argfile with the system ANSI codepage instead of UTF-8, so class paths
with non-ASCII characters resolve to mojibake file names. Options:

1. **Build from an ASCII path.** Easiest. Copy the project to
   `C:\plugins\flute-mc-link\` and run there.
2. **Enable Windows UTF-8 system locale.** Control Panel → Region →
   Administrative → "Beta: Use Unicode UTF-8 for worldwide language
   support" → reboot.

The main `shadowJar` task works from any path — only `test` is affected.

---

## Still stuck?

1. Run `/flutelink status` and post the full output.
2. Set `debug: true`, run `/flutelink sync`, grab the resulting log
   lines.
3. Paste the CMS-side HTTP access log for that exact request.

Nine times out of ten the problem is in that first request/response
pair.
