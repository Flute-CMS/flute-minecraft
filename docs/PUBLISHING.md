# Publishing to Modrinth

FluteMC Link ships with the Minotaur Gradle plugin already wired up.
Releases can go to [Modrinth](https://modrinth.com) with a single
command — no CI set-up required, though CI is trivial to bolt on.

---

## One-time setup

### 1. Create the Modrinth project

1. Log in to <https://modrinth.com>.
2. Click **Create a project** → **Plugin**.
3. Fill in:
   - **Name:** FluteMC Link
   - **Slug:** whatever you want (defaults to `flute-mc-link`).
   - **Summary** + **description** — feel free to copy the README.
   - **Categories:** `management`, `utility`.
   - **Supported environments:** Server-side.
4. Save. Note the **project slug** — you'll need it below.

### 2. Create a Personal Access Token

1. Go to <https://modrinth.com/settings/pats>.
2. Click **Create a PAT**.
3. Scopes required: **`PROJECT_WRITE`** and **`VERSION_CREATE`**.
4. Copy the token. **This is your only chance to see it.**

### 3. Store the credentials locally

Edit `~/.gradle/gradle.properties` (create the file if missing). **Do
not put this in the repo-tracked file.**

```properties
modrinthProjectId=flute-mc-link
modrinthVersionType=release
```

Store the token in your environment, not a file — it leaks less:

```bash
# Linux / macOS:
export MODRINTH_TOKEN='modrinth_pat_xxxxxxxxxxxxxxxxxxxxxxxxxxx'

# Windows PowerShell:
$env:MODRINTH_TOKEN = 'modrinth_pat_xxxxxxxxxxxxxxxxxxxxxxxxxxx'
```

---

## Publishing a release

From the project root:

```bash
./gradlew modrinth
```

This does three things in order:

1. Rebuilds `build/libs/FluteMCLink-<version>.jar` via `shadowJar`.
2. Uploads the jar to Modrinth under the configured project.
3. Marks the version with the number in `build.gradle.kts`
   (`version = "1.0.0"`).

Output on success:

```
> Task :modrinth
Successfully uploaded version 1.0.0 to flute-mc-link (Project ID: xxxxxxxx).
```

If `MODRINTH_TOKEN` is empty or missing, the task exits with a clear
error — the build does **not** fail silently.

---

## Customising a release

The Minotaur configuration lives in `build.gradle.kts` near the bottom
of the file. The values we ship with:

| Property               | Default                                         |
|------------------------|-------------------------------------------------|
| `versionNumber`        | `project.version` (from `version = "1.0.0"`)    |
| `versionName`          | `FluteMC Link <version>`                         |
| `versionType`          | `release` (override via `modrinthVersionType`)  |
| `uploadFile`           | `tasks.shadowJar` output                        |
| `gameVersions`         | Paper 1.20 – 1.21.5                              |
| `loaders`              | `paper`, `purpur`, `folia`                       |
| `changelog`            | Link to GitHub releases (override via `modrinthChangelog`)|

### Per-release changelog

Pass it as a Gradle property on the CLI:

```bash
./gradlew modrinth -PmodrinthChangelog="$(cat CHANGELOG-1.2.0.md)"
```

Or export it in the environment:

```bash
export ORG_GRADLE_PROJECT_modrinthChangelog="$(cat CHANGELOG-1.2.0.md)"
./gradlew modrinth
```

### Betas and snapshots

```bash
./gradlew modrinth -PmodrinthVersionType=beta
```

`beta` / `alpha` versions are hidden from the "recommended" filter on
Modrinth — safe for pre-releases.

---

## Adding new MC versions

Edit `build.gradle.kts`, bump the `gameVersions.set(listOf(...))`
argument:

```kotlin
gameVersions.set(listOf(
    "1.20.1", "1.20.2", "1.20.3", "1.20.4", "1.20.5", "1.20.6",
    "1.21",   "1.21.1", "1.21.2", "1.21.3", "1.21.4", "1.21.5",
    "1.21.6"   // ← new
))
```

You don't need to rebuild the plugin — adding a version is a pure
metadata change on Modrinth.

---

## Automating with GitHub Actions

Minimal workflow (`.github/workflows/release.yml`):

```yaml
name: Publish release
on:
  release:
    types: [published]

jobs:
  modrinth:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 21
      - name: Publish
        env:
          MODRINTH_TOKEN: ${{ secrets.MODRINTH_TOKEN }}
          ORG_GRADLE_PROJECT_modrinthChangelog: ${{ github.event.release.body }}
        run: ./gradlew modrinth --no-daemon
```

Add `MODRINTH_TOKEN` as a repo secret.

---

## Troubleshooting

- **`401 Unauthorized`** — wrong token scopes. Recreate the PAT with
  `PROJECT_WRITE` + `VERSION_CREATE`.
- **`409 Conflict`** — you already uploaded this `versionNumber`.
  Bump `version` in `build.gradle.kts` and rerun.
- **`unknown game version`** — Modrinth's allowed list lags behind
  actual MC releases by a day or two. Wait, or remove the offending
  value from `gameVersions`.
- **`Plugin [id: 'com.modrinth.minotaur'] was not found`** — someone
  removed the `pluginManagement` block from `settings.gradle.kts`. The
  Minotaur plugin lives on `maven.minotaur.cafe`, not in Gradle Central.

---

## Publishing elsewhere

The project currently ships only Modrinth integration. If you want to
publish to Hangar (PaperMC's registry), add the
`io.papermc.hangar-publish-plugin` Gradle plugin; the configuration
shape is similar. For Spigot / Bukkit dev — upload manually (there is
no sanctioned API).
