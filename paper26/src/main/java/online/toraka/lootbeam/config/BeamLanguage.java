package online.toraka.lootbeam.config;

import dev.itemloom.paper.beam.compat.ModuleFiles;
import dev.keystone.lang.Lang;

import java.io.File;

/**
 * Overlays operator-edited {@code plugins/LootBeam/lang/<code>.yml} files as {@code lootbeam-<key>}
 * taking precedence over bundled keys; read-only, never writes to the legacy directory.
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
