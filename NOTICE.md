# Source and dependencies

ItemLoom is distributed under the GNU General Public License, version 3. See [LICENSE](LICENSE).
Its Java runtime, item identity, and public API are independent of the upstream plugins.
Architectural independence does not erase source provenance or make this a clean-room implementation.

## Configuration compatibility sources

- **NeigeItems**, by **Neige** and its contributors: [NeigeItems-Kotlin](https://github.com/ankhorg/NeigeItems-Kotlin).
  Its GPL-3.0 source and configuration behavior informed the NI compatibility frontend and subsequent Java implementation.
  NI configuration and supported legacy script calls are adapted by separate modules. The plugin does not require or embed the NI JAR, Kotlin runtime, or NI framework.
- **SX-Item 4.5.11**, by **Saukiya, Ray_Hughes, Lounode**, and its contributors: [SX-Item](https://github.com/Saukiya/SX-Item),
  source revision `4ea02cacfe8687ab9cee34695fe2b44656d2ff35`.
  Its GPL-3.0 source and behavior informed the SX configuration adapter. The original plugin and its Java API classes are neither required nor embedded.

Attribution and GPL-3.0 licensing are retained. Compatibility does not cover every upstream defect,
third-party extension, command, Java API, or legacy server implementation. Supported behavior and
intentional differences are documented in [USAGE.md](USAGE.md).

Version 2.0.0 included a JavaScript action helper resource derived from NI's `lib.js`.
Version 2.1.0 removes that resource and replaces it with Java helpers and generated binding glue.
The source review also identified formula tokenization, gradient rendering, nested NBT editing,
regular-expression editing, and pack sampling for replacement; these were reimplemented from
behavioral contracts, together with SX branch/time parsing. This records the replacement work, not a claim of legal clean-room
status or an erasure of the project's development history. Required configuration vocabulary,
legacy script aliases, and data-format names remain in the compatibility boundary.

Version 2.2.0 extends the review to every existing production Java file. Additional
contract-based replacements cover NI collection nodes, percent text and escaped
paths, literal editors, inventory requirements, display templates and proofs,
durability/drop/trigger decisions, and the SX math/script boundaries. Retained
adapters and simple format policies have file-level review reasons in
[the source inventory](provenance/README.md). The review and replacements do not
certify historical originality or remove the licensing and attribution above.

Version 2.3.0 extends the review inventory to production resources and maintained
build inputs. Legacy numeric material conversion now uses observations generated
from the pinned Paper API, not NI/SX implementation code; see
[the material data record](provenance/legacy-materials.md). This follow-up also
corrects missing dependency license resources in the 2.2.0 distribution. It does
not establish a new historical independent-authorship claim.

Version 2.5.0 follows a renewed comparison against early NI adapters and the SX
frontend. It replaces five previously retained state/durability/comparison method
bodies, plus action context and grammar, string/regex nodes, SX scalar/lock
decoding and item-field application. Fresh workers used behavior contracts and
permitted adjacent APIs without reading the displaced bodies; the coordinator
had source exposure and integrated the results. This corrects the earlier review's
retention decisions for those regions. Required configuration names, script
aliases and ordinary platform rules remain. The targeted replacements do not
erase prior distribution or certify historical independent authorship.

Version 2.6.0 replaces all substantive ItemLoom-owned runtime implementations
against the released 2.5.0 behavior. Core generation, NI/SX configuration and
scripts, item operations, NBT views, gameplay actions, display, commands and
optional integrations are covered. Eight minimal public API declarations/events
remain individually reviewed contracts; third-party code remains explicitly
attributed below. Configuration files require no conversion, and existing
ItemLoom item data and public API contracts remain supported.

Workers used extracted contracts, approved adjacent APIs and project regression
fixtures. The coordinator had source exposure, supplied behavior clarifications
and made integration fixes. The source inventory records replacement/retention
decisions and input hashes, not a legal originality determination. No particular
third-party implementation is inherently required: these retained dependencies
serve the concrete callers recorded in the inventory and have reviewed sources
and licenses. GPL-3.0, attribution and historical releases remain unchanged.

## Included source and runtime libraries

- **ItemBridge 1.0.32**, copyright 2025 **jhqwqmc**: [ItemBridge](https://github.com/jhqwqmc/ItemBridge),
  MIT License, source revision `bdf107863b64dc6d70888e4597a7413d3eea88fb`.
  The public Maven artifact `cn.gtemc:itembridge:1.0.32` is filtered, embedded and relocated into
  `dev.itemloom.internal.itembridge`; its license is packaged at `META-INF/licenses/itembridge-MIT.txt`.
  ItemLoom removes the NI/SX provider bytecode and replaces provider discovery with the explicitly
  attributed customization in `vendor/itembridge`. The remaining provider implementations and
  core come from ItemBridge. Its input hash, source revision and modifications are documented in
  that directory and packaged at `META-INF/licenses/itembridge-modifications.md`. No NI/SX
  provider classes or direct NI/SX JVM type references are allowed in the resulting JAR.

- **Keystone 0.4.0** (GPL-3.0): consumed via the pinned release JAR `libs/keystone-0.4.0.jar`
  (`https://github.com/Usasi103/Keystone/releases/tag/v0.4.0`). The build embeds the library and
  relocates `dev.keystone` into `dev.itemloom.internal.keystone`. Keystone 0.4.0 uses Paper's
  built-in SnakeYAML 2.x directly and no longer embeds Sparrow YAML or any SnakeYAML Engine fork.
- **HikariCP 7.0.2**, copyright Brett Wooldridge and contributors (Apache-2.0): bundled inside
  Keystone for loot beam SQLite connection pooling, relocated under ItemLoom's private namespace.
  The SQLite JDBC driver and SLF4J API are provided by Paper.
- **OpenJDK Nashorn 15.4** (GPL-2.0 with Classpath exception) and its **ASM 7.3.1** dependencies
  (BSD-3-Clause): embedded for JavaScript support. Nashorn includes Joni and double-conversion
  components with their own notices. Complete version-matched license/notice texts are under
  `licenses/` and packaged at `META-INF/licenses/`. Nashorn keeps its original package names because
  its generated bytecode refers to them; ASM is relocated.

Resolved runtime artifact hashes and source URLs are recorded in
[the dependency manifest](provenance/runtime-dependencies.json). Packaging refuses unreviewed
binary changes; the artifact checker checks complete notice hashes. The precise remaining
source limits are described in [dependency origins](licenses/dependency-origins.md).

Paper and PlaceholderAPI are compile-time/server-provided dependencies and are not embedded.
PlaceholderAPI is optional at runtime. Optional integration plugins, including MythicMobs and Vault,
must be supplied separately by the server administrator and are not distributed with ItemLoom.

The loot beam module is carried forward from Toraka LootBeam and the Java implementation in Ambience, under GPL-3.0. Its compatibility class names and legacy data directory remain supported. Server artwork, sounds and deployment configurations are not included.
