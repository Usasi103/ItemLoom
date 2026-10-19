package online.toraka.lootbeam.config;

import dev.itemloom.paper.beam.compat.ModuleFiles;
import dev.keystone.lang.Lang;

import java.io.File;

/**
 * The old operator-edited messages of the standalone LootBeam, kept working inside ItemLoom.
 *
 * <p>Every {@code plugins/LootBeam/lang/<code>.yml} whose code is a loaded language is read as
 * {@code lootbeam-<key>}. As in the TabooLib build, those texts <b>replace</b> ItemLoom's own
 * {@code lootbeam-*} nodes (README: "旧 LootBeam 语言文件中的同名文案优先"). The main class registers the folder
 * with Keystone's {@code Lang.overlay(prefix, folder(), true)}, so every lang load reads it; {@code
 * /lootbeam reload} reads it again through {@link #load()}. The folder is only read, never written.
 */
public final class BeamLanguage {

    private BeamLanguage() {}

    public static File folder() {
        return new File(ModuleFiles.lootBeam(), "lang");
    }

    /** Reads the folder again (with the rest of the languages). */
    public static void load() {
        Lang.reload();
    }
}
