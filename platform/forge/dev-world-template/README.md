# Dev control test world template

Bundled single-player save for **C 层** `devWorldControlTest` (`AnirufDevWorldControlHarness`).

| Item | Value |
| --- | --- |
| Save **folder** name (runtime, quick play) | `mcbot-dev-control` (ASCII) |
| **`level.dat` `LevelName`** | Must also be `mcbot-dev-control` (not a locale display name like `新的世界`) |
| Template path | `platform/forge/dev-world-template/mcbot-dev-control/` |
| Gradle sync | `:platform:forge:syncDevControlTestWorld` → `run/client/saves/mcbot-dev-control/` |
| Quick play | `-PmcbotDevWorld=mcbot-dev-control` (Forge `client` / `clientDevControlTest` default when unset) |

## Folder name vs `LevelName`

Minecraft uses the **directory name** under `saves/` for `--quickPlaySingleplayer`. The **in-game** level title comes from NBT `Data.LevelName` in `level.dat`. Both must stay **`mcbot-dev-control`** so logs and UI match the bundled template and CI expectations.

Verify after edits:

```bash
python3 -c "import nbtlib; d=nbtlib.load('platform/forge/dev-world-template/mcbot-dev-control/level.dat')['Data']; print(d['LevelName'])"
```

Expect: `mcbot-dev-control`.

## Contents

- `level.dat` — flat overworld preset, spawn near arena anchor `(8, 120, 6)` (see `DevWorldControlArenaLayout` in forge devtest).
- `data/`, `serverconfig/mcbot-server.toml`（模板内默认，与 dev 跑测一致）, Forge / YSM serverconfig stubs.
- **No** pre-baked `region/` / `entities/` / `playerdata/` in git when freshly regenerated (chunks generate on first join; harness builds the runway via commands).
- **No** `DIM-1` / `DIM1`, no `session.lock`.

Target size **&lt; 10 MB** in git (regenerated template is typically well under 1 MB).

## Command-built arena (runtime)

When `-Dmcbot.devWorldControlTest=true`, the integrated server runs **`DevWorldControlArenaSetup`** once companion + main player + session bind are ready. It executes idempotent console `/fill` / `/setblock` / `/setworldspawn` / `/tp` commands from **`DevWorldControlArenaLayout`** (op level 4, server thread). The harness **does not** enter locomotion until arena setup succeeds; then it **sprints +X** (`forward=+1`), **turns to face -X** on the same runway Z, **sprints back** (`forward=+1`, not backward input), and asserts **`|dz| < 1`** before the dig window.

Constants (single source): `platform/forge/src/main/java/mcbot/forge/devtest/DevWorldControlArenaLayout.java`.

## Refreshing the template

**One-shot regen (recommended after layout changes):**

```bash
./scripts/generate-dev-control-world-template.sh
```

This patches `level.dat` (`LevelName`, flat preset, spawn), and removes `region/`, `entities/`, `playerdata/` so the next dev join creates fresh chunks (not a copied survival world).

**Manual / after playing in dev:**

1. Optionally run `cd mod && ./gradlew :platform:forge:syncDevControlTestWorld` and play once with `runClientDevControlTest` so chunk files exist locally.
2. Copy only what you need into `mcbot-dev-control/`, or re-run the script and commit the small `level.dat` + `serverconfig` set.
3. Update `serverconfig/mcbot-server.toml` in the template when mod 默认服配置变更（以 Forge / `mcbot-server.toml` 契约为准）。
4. Re-verify `LevelName` and size (`du -sh mcbot-dev-control`).

Do **not** commit full production saves (30 MB+). Do **not** clone an old Chinese-named world; use the script or a new flat creative world and trim dimensions.