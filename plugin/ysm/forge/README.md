# MCBot YSM (`:plugin:ysm:forge`)

YSM integration is **merged into main `:platform:forge`** (`modId` **`mcbot`**). This subproject remains a `java-library` slice compiled into the main Forge JAR.

## Bundled default model

- Source: `dev/芙宁娜_v3.13中文配音.ysm` (committed user-known-good asset, ~13.7 MB).
- YSM model id when the file lives in `config/yes_steve_model/custom/`: **`芙宁娜_v3.13中文配音.ysm`** (filename).
- At server start, `YsmBundledModelInstall` copies the jar resource into `config/yes_steve_model/custom/` when missing or outdated (covers `./dev` without Gradle sync).
- `:platform:forge` `syncFurinaYsmConfig*` still pre-seeds `run/client` / `run/server` before `runClient` / `runServer`.
- Companions still on the legacy bundled id `furina_v2.6.ysm` are upgraded to v3.13 via `YsmAnirufEmbodimentDefaults` migration on login.
- Legacy re-export (`dev/furina_v2.6.ysm`, format 32 from git format-1): `./dev/reexport-furina.sh` or `./gradlew -p mod :plugin:ysm:forge:reexportFurina` (JDK 17, OpenYSM dev JAR). Output is for the old reexport task only; **shipping default is v3.13**.

## OpenYSM dev JAR (optional)

If present at `../../ai-study/.data/external/OpenYSM/build/libs/openysm-2.6.5-forge+mc1.20.1-all-dev.jar`, `:platform:forge:runClient` loads it and adds YSM mixin/remap args. **Build succeeds when the file is missing.**

## Dev run

```bash
./gradlew -p mod :platform:forge:runClient
```

`yes_steve_model` remains optional at runtime; hooks no-op when absent.

## Compile (slice only)

```bash
./gradlew -p mod :plugin:ysm:forge:compileJava
```

## Scope note

MCP YSM tools (`plugin/ysm/src` orphan tree) are **not** restored in this slice. Client: picker, preview mixins, model views. Server: default companion skin via `YsmAnirufEmbodimentDefaults`.