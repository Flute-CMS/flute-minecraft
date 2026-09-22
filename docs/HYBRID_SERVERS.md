# Hybrid (Forge / Fabric) servers

FluteMCLink is a Paper plugin, not a mod. On a modded server it runs through a **hybrid** that loads Bukkit
plugins next to mods. The plugin behaves the same there; it only detects the hybrid and logs it:

```
[FluteMCLink] Running on Mohist [forge-hybrid] (Mohist 1.20.1-…).
```

Include that line in bug reports — most hybrid issues are fixed by upgrading the hybrid.

| Setup | Hybrid | Notes |
|---|---|---|
| Forge 1.20.x | Mohist, Magma | Needs a build with the Paper/Adventure API (see below). |
| Forge / NeoForge 1.21.x | Arclight | Pick the `-forge-` or `-neoforge-` jar. |
| Fabric 1.20.x – 1.21.x | Banner | Paper API coverage varies by build. |
| Fabric 1.17 – 1.19 (Cardboard) | — | Too old for this plugin. |
| Forge / Fabric without a hybrid | — | Cannot load Bukkit plugins. |

## What the plugin needs from a hybrid

Paper's Adventure API: `Player#sendMessage(Component)`, `Player#kick(Component)`, `Player#showTitle`,
`Player#locale()`, `Bukkit.createInventory(holder, size, Component)`. A hybrid without it fails at startup
or when the first message/menu is shown. Titles (`message.title`, `notify.player`, menu `notify`) are the
most likely to no-op on older Banner builds.

Everything else is plain Bukkit: scheduler, services manager, console commands, inventories.

## Install (Mohist / Magma / Arclight)

1. Replace the Forge launcher jar with the hybrid jar for the same Minecraft version.
2. Put `FluteMCLink-1.1.0.jar` into `plugins/` (created on first boot); mods stay in `mods/`.
3. Continue with [INSTALLATION](INSTALLATION.md).

Known quirks:

- Mohist 1.20.x may report `ping` 0 for Forge clients. Harmless.
- Arclight loads plugins after mods. A plugin of yours that needs `FluteLinkAPI` should `softdepend` on
  FluteMCLink ([API](API.md)).

## Exposing mod data to the site

Write a small Bukkit plugin on the hybrid that reads your mod's state and registers a `DataContributor`:

```java
public final class MyModBridge extends JavaPlugin implements DataContributor {
    @Override public void onEnable() {
        FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
        if (api != null) api.registerDataContributor(this);
    }
    @Override public String namespace() { return "com.example.mymod"; }
    @Override public Map<String, Object> contribute(Player p) {
        return Map.of("mana", MyMod.getMana(p.getUniqueId()));
    }
}
```

The data arrives on the site in `players[].extra.com.example.mymod`.

## Checklist before going live

1. `/flutelink status` — last sync OK.
2. Queue `say hello` from the site — it runs.
3. With LuckPerms: send a `group.add` — the group changes.
4. `/menu` opens and a click reaches the site.

If one of these fails only on the hybrid, report it to the hybrid first.
