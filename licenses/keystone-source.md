# Keystone runtime library

ItemLoom consumes the published `Keystone 0.4.0` shared runtime (`libs/keystone-0.4.0.jar`,
release `https://github.com/Usasi103/Keystone/releases/tag/v0.4.0`), shaded and relocated into
`dev.itemloom.internal.keystone`. No separate Keystone plugin or private repository download is
required at runtime.

Keystone 0.4.0 is pure Java on Paper 26.2 with Paper's built-in SnakeYAML 2.x; it no longer
bundles or depends on Sparrow YAML or any SnakeYAML Engine fork. Copyright and GPL-3.0 licensing
are retained; see `keystone-GPL-3.0.txt` beside this file and the repository `NOTICE.md`.

The exact SHA-256 of `libs/keystone-0.4.0.jar` is pinned in `provenance/runtime-dependencies.json`
and checked by `verifyRuntimeInputs` before packaging.
