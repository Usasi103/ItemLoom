# Building ItemLoom

[简体中文介绍](README.md) · [English introduction](README.en.md)

## Requirements

- A JDK 25 installation, with `JAVA_HOME` pointing to it.
- Network access to resolve Gradle and the declared Maven dependencies on the first build.
- Python 3 when running the release preparation tool.

Use the checked-in Gradle wrapper. The Paper module targets the Mojang mappings in
`26.2.build.123-stable`; changing that target requires a corresponding runtime check.
The core and compatibility modules emit Java 21 bytecode, while the Paper module emits
Java 25 bytecode. The complete plugin therefore requires Java 25.

## Build

From the repository root, on Windows:

```powershell
.\gradlew.bat build :paper26:probeJar
```

On Linux or macOS:

```sh
bash ./gradlew build :paper26:probeJar
```

Build output defaults to `~/.gradle-builds/ItemLoom/`, with a directory for each module.
The installable plugin is `paper26/libs/ItemLoom-<version>.jar`. The separately generated
`ItemLoomProbe.jar` is a development test plugin, not a release attachment.

Override the output root when needed:

```text
gradlew build :paper26:probeJar -PbuildRoot=/absolute/path/to/itemloom-build
```

Use the appropriate wrapper command for your platform. Keep build output and test servers
outside a deployment server's directory.

## Dependencies and reproducibility

The build resolves Paper, PlaceholderAPI, ItemBridge 1.0.32, Nashorn, ASM, and test dependencies from the
repositories declared in Gradle. Keystone 0.4.0 is pinned as `libs/keystone-0.4.0.jar` from the
published Keystone release (`https://github.com/Usasi103/Keystone/releases/tag/v0.4.0`) and verified
by SHA-256 before packaging; no private repository or `sparrow-yaml` dependency is required.
NI and SX-Item are not runtime dependencies. See [NOTICE](NOTICE.md) for origins and licenses.

ItemBridge's input JAR is pinned by SHA-256. The build removes its NI/SX provider classes and
compiles the attributed discovery customization in `vendor/itembridge`. Its other providers
and core remain from the MIT-licensed artifact. Review the input hash, provider inventory and
discovery API together before updating this dependency; the artifact audit rejects removed
adapters and direct NI/SX type references.

The production Java review inventory is under `provenance/`. After reviewing a
source change, update its decision and LF-normalized hash. It also covers main
resources, legal texts, maintained build inputs and release tools. Run
`python -B tools/verify_source_review.py`; release preparation requires this check.
It verifies review coverage and hashes, not authorship or legal originality.

`provenance/runtime-dependencies.json` pins the six resolved Maven runtime artifacts (Nashorn 15.4
and ASM 7.3.1), `libs/keystone-0.4.0.jar`, and `cn.gtemc:itembridge:1.0.32` by SHA-256 and records
their official source URLs. `shadowJar` verifies that exact set before packaging. Version-matched
complete legal texts from `licenses/` are included in the JAR and checked by content hash. Review
source and license changes together when updating dependencies.

Code formatting and style checks run through `gradle/source-quality.gradle`:

```powershell
.\gradlew.bat formatSources check
```

Build outputs are placed under `dist/` (`ItemLoom-<version>.jar` and `ItemLoom-<version>-api.jar`);
only the plugin JAR and `SHA256SUMS.txt` are attached to public GitHub Releases.

The legacy material table is generated from the target Paper API. See
[its observation record](provenance/legacy-materials.md) for regeneration and
exhaustive checking. The oracle/export probe may stall for Paper initialization;
the normal generation path must not call it.

Do not add server plugin binaries or paid integration JARs to the repository. Optional
runtime integrations must be installed separately in a test server that you control.

## Tests and runtime checks

`build` runs the ordinary unit tests. Some reference-comparison tests require explicit
external inputs and otherwise skip; review test reports rather than counting skips as success.
The optional inputs are:

```text
-PniReferenceJar=/absolute/path/to/compatible-reference.jar
-PniConfigRoot=/absolute/path/to/test-configuration
```

These inputs are used for development comparisons only. Do not distribute private configurations
or imply that one fixture set proves every NI/SX extension compatible.

For Paper/NMS checks, install the built plugin and `ItemLoomProbe.jar` in a separate Paper 26.2
test server. Use the probe commands and fixtures under `paper26/src/probe/`. Install optional
plugins only for the integration scenarios being exercised. Check the server's successful
startup, individual JSON assertions, errors, and normal shutdown; the process exit code alone
does not establish that all scenarios passed.

For the 2.6.0 rewrite, run `ilprobe source-replacement` against the released 2.5.0
and the candidate in separate, sequential Paper 26.2 instances. Keep that probe's
observation schema identical; probes that instantiate changed internal runtime
constructors need version-appropriate fixture wiring.
Compare the `observations` objects in `plugins/ItemLoomProbe/source-replacement.json`,
including value types and expected exception classes. Top-level string values
are recorded as UTF-16 code units so isolated surrogate results remain exact.
Its `passed` flag reports
that observation groups completed; it does not establish equivalence without the
cross-version comparison. Inspect normal fixtures as well: two matching errors
are not proof that a valid fixture worked. Durability, state carry, NBT/item
ordering, text nodes, SX locks and item fields are covered; arbitrary scripts and
all configurations are not. Use the action/runtime/editor and other relevant
probes alongside the unit tests for execution paths outside this observation set.

Synthetic players and events do not test actual client rendering, prediction, or network load.
Record real-client and stress testing separately. Do not load the probe on a live server.

For equipment comparison, run `ilprobe equipment-comparison`. The probe temporarily changes
`comparison.yml`, restores its exact original bytes, and checks complete candidate publication,
PDC formats, provider eligibility, asynchronous snapshot reads, creative cursor preservation,
and rejected reloads. Installing PlaceholderAPI adds native/legacy identifier checks; installing
CraftEngine 26.9.1 adds checks against its actual public ItemSource registry, build and identity
API. Inspect the JSON checks as well as `passed`. It uses a synthetic player and does not verify
real client packets, resource-pack glyph rendering, recipe combinations or load behavior.

## Configuration census

`tools/inventory.py` reads configuration and script text without executing scripts or
reading upstream implementation source. It requires Python 3 and PyYAML. Supply one
or more `--config` directories and an `--output` path outside every input directory:

```text
python -B tools/inventory.py --config /path/to/NI-data --config /path/to/SX-data --output /path/to/evidence/config-inventory.json
```

The default `--format auto` recognizes NI and SX directory layouts. Use `--format ni`
or `--format sx` to select one format explicitly. The report lists definitions,
configuration fields, script references and parse errors; it does not establish
runtime compatibility. Keep private configuration reports outside the public repository.

## Prepare a release

After testing the exact JAR to be distributed:

```text
python -B tools/prepare_release.py --jar /absolute/path/to/ItemLoom-<version>.jar --output /absolute/path/to/new-release-directory
```

The output directory must be new. The tool checks the source tree and JAR, then prepares
only the plugin and `SHA256SUMS.txt`. Keep validation logs outside that directory.

Commit the final source and cumulative changelog, create a matching version tag, and publish
a formal release. Download its assets and verify the hashes against `SHA256SUMS.txt`; also
verify the tag and source archive. Do not overwrite an existing version with different bytes.
