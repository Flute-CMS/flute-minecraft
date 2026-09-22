# Publishing

Releases go to GitHub Releases and [Modrinth](https://modrinth.com). The Minotaur Gradle plugin is already
configured in `build.gradle.kts`.

## Automatic (tag push)

`.github/workflows/release.yml` runs on a `v*` tag:

1. builds and tests on Java 17 and 21;
2. builds the shaded jar and creates a GitHub Release with `build/libs/FluteMCLink-*.jar`
   (tags containing `alpha`, `beta` or `rc` become pre-releases);
3. runs `./gradlew modrinth` (as `beta` for pre-release tags) when the `MODRINTH_TOKEN` secret is set.

```bash
# bump version = "1.1.0" in build.gradle.kts first
git tag v1.1.0 && git push origin v1.1.0
```

## Manual

One-time:

1. Create the Modrinth project (type Plugin, server-side). Default slug in the build: `flute-mc-link`.
2. Create a PAT at <https://modrinth.com/settings/pats> with `PROJECT_WRITE` and `VERSION_CREATE`.
3. In `~/.gradle/gradle.properties` (not the repo file):
   ```properties
   modrinthProjectId=flute-mc-link
   modrinthVersionType=release
   ```
4. Export the token: `export MODRINTH_TOKEN='modrinth_pat_…'`.

Then:

```bash
./gradlew modrinth
```

It builds the shaded jar and uploads it as version `1.1.0` (from `build.gradle.kts`). The Modrinth project
body is synced from `README.md`. `failSilently` is on: a missing token or an upload error does **not** fail
the build — read the task output.

## Options

| Property | Default |
|---|---|
| `versionNumber` | `project.version` |
| `versionName` | `FluteMC Link <version>` |
| `versionType` | `release`, override with `-PmodrinthVersionType=beta` |
| `changelog` | link to GitHub releases, override with `-PmodrinthChangelog="…"` |
| `gameVersions` | 1.20 – 1.21.5 |
| `loaders` | `paper`, `purpur`, `folia` |

New Minecraft versions: extend `gameVersions` in `build.gradle.kts` — metadata only, no rebuild of the
plugin logic needed.

## Troubleshooting

- `401` — PAT lacks `PROJECT_WRITE` / `VERSION_CREATE`.
- `409` — this version number already exists; bump `version`.
- `unknown game version` — Modrinth has not added it yet; remove it from `gameVersions` or wait.
- `Plugin [id: 'com.modrinth.minotaur'] was not found` — the `pluginManagement` repositories in
  `settings.gradle.kts` were removed.
