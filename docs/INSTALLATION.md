# Installation — step by step

Written for someone who has never installed a Minecraft plugin before.
If you already know the drill, skim the headings.

---

## What you need upfront

1. A Minecraft **server** running Paper 1.20.1 or newer
   (see [COMPATIBILITY.md](COMPATIBILITY.md)).
2. **Filesystem access** to that server — either SSH, an FTP panel
   (Pterodactyl, CubedHost, Shockbyte, …), or it's your own machine.
3. A running **Flute CMS** instance and admin access to it.

---

## Step 1 — get the jar

**Option A: download the prebuilt jar.**

Take `dist/FluteMCLink-1.0.0.jar` from this repository.

**Option B: build from source.**

```bash
git clone <repo-url>
cd flute-mc-link
./gradlew shadowJar
# → build/libs/FluteMCLink-1.0.0.jar
```

You need Java 17+ installed locally. No global Gradle needed — the
wrapper bundled in the repo will download everything it needs.

---

## Step 2 — drop it in the server

Stop the server, then copy the jar into the server's `plugins/` directory.

```
your-server/
├── server.jar
├── server.properties
└── plugins/
    ├── Vault.jar            ← optional, for economy sync
    ├── LuckPerms.jar        ← optional, for group sync
    └── FluteMCLink-1.0.0.jar   ← this plugin
```

Start the server. On the first launch you'll see in console:

```
[FluteMCLink] plugin is not configured yet. Run /flutelink setup ...
```

That's expected. The plugin creates two files on first boot:

```
plugins/FluteMCLink/
├── config.yml        ← main settings
└── messages.yml      ← player-facing text (customise if you want)
```

---

## Step 3 — create a server record on the CMS

In your Flute CMS admin panel:

1. Go to **Minecraft → Servers → Add server**.
2. Enter a name and any metadata you want.
3. The CMS generates two things:
   - a **numeric server id** (e.g. `1`)
   - a **long random token** (64+ characters)
4. Copy both. You'll paste them into the plugin in the next step.

If your CMS doesn't have this feature yet, see the reference SQL in
[PROTOCOL.md § 5](PROTOCOL.md#5-reference-database-schema-flute-cms-side).
Insert a row manually into `servers` with a token of your choice.

---

## Step 4 — connect the plugin to the CMS

Log in to the Minecraft server (or open the console) and run:

```
/flutelink setup https://your-cms.example.com 1 <paste-the-token-here>
```

- The URL **must** start with `http://` or `https://`, no trailing slash.
- The server id is the number from step 3.
- The token is the long random string from step 3.

The plugin will:

1. Write the values into `config.yml`.
2. Reload itself.
3. Make a test call to the CMS.

On success you'll see:

```
✔ Connection OK — syncing every 30s.
```

If it fails, see [TROUBLESHOOTING.md](TROUBLESHOOTING.md).

---

## Step 5 — verify everything works

Run:

```
/flutelink status
```

Expected output:

```
— FluteMCLink status —
Configured: true
Web URL: https://your-cms.example.com
Server id: 1
Sync interval: 30s
HMAC: true
Persistent queue: true
Economy bridge: true       ← if Vault is installed
LuckPerms bridge: true     ← if LuckPerms is installed
SkinsRestorer bridge: false
LiteBans bridge: false
EssentialsX bridge: false
Last sync OK: true
Last sync: 5s ago
Maintenance: false
Pending commands: 0
```

Any red `false` next to a bridge you **do** have installed means the
optional dependency is configured but the plugin failed to wire it up —
check the server log for `[FluteMCLink] failed to initialise …`.

---

## Step 6 — install optional dependencies (any time later)

Want skin capture? Drop `SkinsRestorer.jar` into `plugins/` and run
`/flutelink reload`. Want mute/jail sync? Install EssentialsX and reload.
The plugin detects and attaches to them automatically — no code changes.

See [INTEGRATIONS.md](INTEGRATIONS.md) for the full list.

---

## Uninstalling

1. Stop the server.
2. Remove `plugins/FluteMCLink-*.jar`.
3. Optionally remove `plugins/FluteMCLink/` (contains your config +
   persisted queue). Leaving it in place is harmless.

That's it — the plugin doesn't write anywhere else on disk.

---

## Common first-run mistakes

- **Forgot the trailing slash handling.** URL `https://site.com/` is
  accepted; `https://site.com` is also accepted. But
  `https://site.com/some-path/` is not — use the site root.
- **Wrong server id.** If you have multiple servers in the CMS, each
  one has its own id. Pasting the wrong id authenticates against the
  wrong row and sync will fail silently.
- **Token has whitespace or quotes.** Some panels add leading/trailing
  spaces when you paste. The plugin trims them, but if your token
  starts with `"` or ends with `,`, those are treated as token chars
  and break HMAC.
- **CMS behind an HTTP auth / CDN.** Cloudflare's "under attack" mode
  will block the plugin's User-Agent. Whitelist `FluteMCLink/*` in
  the CDN rules.
