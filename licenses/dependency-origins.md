# Included dependency origins

Exact resolved coordinates, binary hashes and source artifact URLs are recorded in
`runtime-dependencies.json` beside this file. ItemLoom's source repository also
contains that manifest under `provenance/`.

- Nashorn 15.4: OpenJDK tag `release-15.4`, commit
  `ab2542ea0f3decad033991916167dbce4a46f314`. Its GPL-2.0-with-Classpath-exception
  LICENSE, additional license information, assembly exception, Joni and
  double-conversion notices are supplied separately. Its namespace is preserved.
- ASM 7.3.1: the five included modules are asm, asm-commons, asm-tree,
  asm-analysis and asm-util. The complete BSD-3-Clause copyright/license text is
  reproduced from the exact-version source headers. Packages are relocated into
  `dev.itemloom.internal.asm`.
- Keystone 0.4.0: `libs/keystone-0.4.0.jar` from
  `https://github.com/Usasi103/Keystone/releases/tag/v0.4.0` (GPL-3.0), relocated
  into `dev.itemloom.internal.keystone`. Includes relocated HikariCP 7.0.2
  (Apache-2.0) for SQLite connection pooling; Paper supplies SnakeYAML 2.x, the
  SQLite JDBC driver, and SLF4J API.

ItemBridge and Keystone have separate notices in this directory. These records
document included dependencies and packaging changes; they are not an authorship
certificate or a guarantee of zero copyright risk.
