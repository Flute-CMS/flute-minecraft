# Running on hybrid (Forge / Fabric) servers

FluteMC Link is a **Paper plugin**, not a Forge mod or a Fabric mod.
But you can still use it on a modded server — install a **hybrid server
implementation** that runs Paper plugins alongside Forge / Fabric mods.

---

## TL;DR

| Your setup                              | Install this hybrid           | Status |
|-----------------------------------------|-------------------------------|--------|
| Forge 1.20.1                            | **Mohist** 1.20.1             | ✅ Works |
| Forge 1.20.4 – 1.20.6                   | **Magma** or **Mohist**       | ✅ Works |
| Forge / NeoForge 1.21.x                 | **Arclight** 1.21             | ✅ Works |
| Fabric 1.20.1 – 1.21.x                  | **Banner** or **Cardboard**   | ⚠️ Varies by version |
| Vanilla Forge / Fabric (no hybrid)      | —                             | ❌ Our plugin cannot load |

No configuration changes are needed on the FluteMC Link side — the jar
detects the hybrid at startup and logs it:

```
[FluteMCLink] Running on Mohist [forge-hybrid] (Mohist 1.20.1-664-...).
```

---

## Why not a native Forge / Fabric mod?

We considered it. Our reasoning:

1. **Target audience.** CMS integration (shop, voting, player linking)
   is almost always a **commercial server** feature. Modpack servers
   are overwhelmingly private / non-commercial — the Venn overlap with
   "needs a CMS" is small.
2. **API surface.** Bukkit/Paper and Forge have completely different
   event, scheduling, and command APIs. A native port is roughly a
   **full rewrite**, not a build-flavour swap.
3. **Maintenance cost.** Minecraft's Forge mappings change every minor
   version. Each 1.20.x → 1.21.x bump is potentially a week of mapping
   fixes. A hybrid server absorbs that cost for us.

If you have a hard requirement for a **native** Forge / NeoForge /
Fabric mod (e.g. the server operator refuses to install Mohist), open
an issue with the business case. We'd consider it via
[Architectury](https://docs.architectury.dev/) — one code base,
multi-loader output — but only if there's concrete demand.

---

## Mohist (Forge + Bukkit)

Project: <https://mohistmc.com>

Supported MC versions as of this writing: **1.7.10, 1.12.2, 1.16.5,
1.18.2, 1.19.x, 1.20.x, 1.21.1**.

**Install:**
1. Download the Mohist jar matching your MC version.
2. Replace your `forge-universal.jar` with `mohist-X.Y.jar`.
3. Drop FluteMC Link into `plugins/` (Mohist creates this folder on
   first boot).
4. Forge mods still go in `mods/` — they coexist.

**Known quirks with our plugin:**
- On Mohist 1.20.x, `Player#getPing()` sometimes returns `0` for players
  that connected via a Forge-aware client. Non-fatal — metrics just
  show 0 ping until Mohist patches it.
- `Bukkit.getServicesManager()` works; our `FluteLinkAPI` service is
  registered exactly the same way.

---

## Magma (Forge + Bukkit)

Project: <https://magmafoundation.org>

Older and more stable than Mohist for 1.12 / 1.16 servers. For 1.20+
Mohist is usually a better pick. Magma supports MC 1.12.2 through 1.20.6.

Same install flow as Mohist: replace the Forge launcher jar with
`magma-X.Y.jar`, drop the plugin in `plugins/`.

---

## Arclight (Forge / NeoForge + Bukkit)

Project: <https://github.com/IzzelAliz/Arclight>

Supports **Forge 1.21.x** and **NeoForge 1.21.x** — currently the only
hybrid with solid 1.21 support.

**Install (Forge):**
1. Install Forge for your target MC version.
2. Download `arclight-<mcversion>-forge-<buildnumber>.jar`.
3. Launch the server with this jar instead of the Forge universal jar.
4. `plugins/FluteMCLink-*.jar` is picked up normally.

**NeoForge is the same flow** — pick the `-neoforge-` flavour of the
Arclight jar.

**Known quirks:**
- Arclight loads plugins **after** all mods. If a mod you have hooks
  into Bukkit's ServicesManager, it may race with our service
  registration. Usually harmless; call
  `Bukkit.getServicesManager().load(FluteLinkAPI.class)` from
  `PluginEnableEvent` as described in [API.md](API.md) to avoid that
  race in your own plugin.

---

## Banner (Fabric + Bukkit)

Project: <https://github.com/MohistMC/Banner>

The most active Fabric + Bukkit hybrid. Supports MC 1.20.1 – 1.21.x
but explicit Bukkit-API coverage varies — some Paper-specific APIs
we use may not be implemented yet.

**What we've seen work:**
- Basic plugin loading, config reading, command execution: ✅
- `Player#sendMessage(Component)`: ✅
- `Player#kick(Component)`: ✅
- `Player#sendActionBar(Component)`: ⚠️ works on recent Banner builds
  but silently no-ops on older ones.
- `Player#showTitle(Title)`: ⚠️ same deal.

**Announcements** (CMS-sent `broadcast` / `actionbar` / `title` items)
that use the Adventure APIs work on recent Banner. If your users report
silent announcement failures, bump Banner to the latest build.

---

## Cardboard (Fabric + Bukkit)

Project: <https://github.com/CardboardPowered/cardboard>

Older, less actively maintained. Works on 1.17 – 1.19. **Not recommended
for 1.20+** — use Banner instead.

---

## Writing a Forge / Fabric side plugin that talks to FluteMC Link

If you already have a **native Forge or Fabric mod** (written in
Forge/Fabric API, not Bukkit) and you want it to expose data to the
CMS, the cleanest pattern is **two JVMs**:

1. **Run a hybrid server** (Mohist / Arclight / Banner). Your mod
   continues to load as a mod.
2. **Write a small Bukkit "shim" plugin** that implements
   [`DataContributor`](API.md#datacontributor-spi) and reads your mod's
   state via a shared singleton.

The shim is ~50 lines of Java. It gives you the full FluteMC Link
event/queue surface from within a Bukkit plugin, while your mod keeps
its native Forge code.

```java
// In your hybrid-mode Bukkit shim plugin:
public final class MyModBridge extends JavaPlugin implements DataContributor {
    @Override public void onEnable() {
        var api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
        if (api != null) api.registerDataContributor(this);
    }
    @Override public String namespace() { return "com.example.mymod"; }
    @Override public Map<String, Object> contribute(Player p) {
        // Call into your mod's state from here.
        return Map.of("mana", MyMod.getMana(p.getUniqueId()));
    }
}
```

---

## Diagnostics

`/flutelink status` always prints the detected platform in the log on
boot:

```
[FluteMCLink] Running on Arclight [forge-hybrid] (Arclight 1.21.1-0.7.2).
```

When filing a bug report on a hybrid server, include that line —
nine times out of ten the fix is a hybrid upgrade, not a plugin bug.

---

## Version-pinning checklist

Modded servers tend to be pinned to specific MC versions for a long
time. Before shipping:

1. `/flutelink status` — confirm `Configured: true` and a recent
   `Last sync OK: true`.
2. Run `/flutelink sync` and watch the console for a 200 response.
3. Queue a test command from the CMS (`say hello from FluteMC`) and
   confirm it runs.
4. Run `/lp user <you> parent add vip` from the CMS (if LuckPerms is
   installed). Confirm the group actually changes.

If any of those fails on a hybrid server, the fault is 95 % likely in
the hybrid's Bukkit-compat layer, not in FluteMC Link — file with them
first.
