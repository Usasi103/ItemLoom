# ItemLoom maintenance

## Scope and source

- ItemLoom is a public GPL-3.0 project. Keep upstream attribution and dependency licenses. Runtime independence does not remove source provenance.
- Use Java for plugin implementation on Paper 26.2+ (Java 25 for `:paper26`, Java 21 for `:core` and compatibility modules). Kotlin DSL is limited to Gradle build scripts; do not introduce Kotlin runtime, TabooLib, or `sparrow-yaml`.
- The public API lives under `dev.itemloom.api` (and core value types under `dev.itemloom.core`), packaged as `dist/ItemLoom-<version>-api.jar` for downstream `compileOnly` consumers. Keep format-specific behavior in compatibility modules; `:core` must remain independent of Bukkit and those modules.
- Preserve NI and SX configuration text during ordinary loading and generation. Explicit save operations may write their documented targets. Do not imply that configuration compatibility includes arbitrary legacy Java APIs.
- Maintain normal Java formatting (`.\gradlew.bat formatSources check`) and remove confirmed dead code, obsolete documentation, and unused dependencies within the affected scope. Retain valid compatibility code and documented pending work.

## Frozen cross-plugin contracts

- `dev.itemloom.api.ItemLoom` (service registered via Bukkit `ServicesManager`), `ItemLoom.rebuild(...)`, `ItemGenerateEvent`, `EquipmentProvider`, `ComparisonStatProvider`, and `BoundItemMailbox` SPI (registered via `ServicesManager` by mailbox plugins such as `Malkuth`; ItemLoom never reflects into `Malkuth`).
- Transitional loot-beam preference contract: `online.toraka.lootbeam.data.PrefsCache.INSTANCE.peek(UUID)` and `online.toraka.lootbeam.data.PlayerPrefs` getters remain frozen until `DialogMenu` migrates to a direct API surface in Wave 2.
- Soulbind legacy data contract: `torakasoulbind:owner` / `torakasoulbind:owner_name` PDC keys, return journal durability, and `plugins/LootBeam/` legacy data directory remain supported.

## Public content boundary

- Do not commit server-specific artwork, deployment configurations, player data, credentials, machine paths, local evidence, or dedicated migration tools. Use generic examples and synthetic fixtures.
- Keep the independent public repository history separate from any earlier private development history. Do not import private commits, tags, or release assets.
- Use ItemLoom consistently for the plugin name, commands, permissions, API packages, and native identity. Migration from another product's private namespace belongs outside the plugin.
- Keystone 0.4.0 is consumed via the pinned release JAR `libs/keystone-0.4.0.jar` (`provenance/runtime-dependencies.json`) and relocated into `dev.itemloom.internal.keystone`. Keep its license and origin record aligned when upgrading.

## Validation and release

- Follow [BUILDING.md](BUILDING.md). Build output, server sandboxes, caches, and evidence stay outside deployment server directories.
- Distinguish unit tests, synthetic-player probes, real-client checks, load tests, and optional reference comparisons. A skipped test is not a passed test; previous-version results are not current-version validation.
- Inspect the built JAR as well as the source tree for identity, dependencies, licenses, and unintended content. Rebuild after source or packaged-resource changes.
- GitHub Releases attach only the plugin JAR (`ItemLoom-<version>.jar`) and `SHA256SUMS.txt`. `dist/ItemLoom-<version>-api.jar` is produced locally for downstream workspace builds (`Malkuth`, `Enchant`, etc.) and is not uploaded to public releases.
- Completed changes require a cumulative changelog, final source commit, matching version tag, and formal GitHub Release (`draft=false`, `prerelease=false`). Verify the remote commit, tag, metadata, and downloaded asset hashes. Preserve existing published versions.
- Publishing does not authorize changing a user's running server. Deployment requires explicit task scope and a safe stop/install/start procedure.

## Documentation

- Standard document set: `AGENTS.md`, `DESIGN.md`, `README.md`, `README.en.md`, `BUILDING.md`, `USAGE.md`, `TODO.md`, `CHANGELOG.md`, `RELEASE-VALIDATION.md`.
- `README.md` is the Chinese introduction; `README.en.md` is a standalone English introduction. Keep reciprocal language links.
- Describe current behavior accurately. Do not claim full NI/SX compatibility, verified production performance, or real-client validation without corresponding evidence.
