package online.toraka.lootbeam;

import org.bukkit.command.CommandSender;

import java.util.function.Supplier;

/**
 * The loot beam module's console voice: Keystone's {@link dev.keystone.log.Log} with the name
 * colour the standalone LootBeam had ({@code §e}; the ambient module is {@code §1}). Both print the
 * {@code [ItemLoom]} tag, as the TabooLib build did with its two {@code Log} objects.
 *
 * <p>The old {@code plugins/LootBeam/lang/*.yml} texts, which win over ItemLoom's own {@code
 * lootbeam-*} keys, are part of Keystone's lang nodes (see {@link
 * online.toraka.lootbeam.config.BeamLanguage}), so {@link #lang} needs nothing extra for them.
 */
public final class Log {

    /** The standalone LootBeam's name colour. */
    private static final String NAME = "§e";

    private Log() {}

    public static void info(String text) {
        run(() -> dev.keystone.log.Log.info(text));
    }

    public static void warn(String text) {
        run(() -> dev.keystone.log.Log.warn(text));
    }

    public static void loaded(String text, long millis) {
        run(() -> dev.keystone.log.Log.loaded(text, millis));
    }

    public static void storage(String text) {
        run(() -> dev.keystone.log.Log.storage(text));
    }

    public static void note(String text) {
        run(() -> dev.keystone.log.Log.note(text));
    }

    public static void ready() {
        run(dev.keystone.log.Log::ready);
    }

    /** Lang node {@code node}: console output tagged, players untagged, every line of a list. */
    public static void lang(CommandSender sender, String node, Object... args) {
        run(() -> dev.keystone.log.Log.lang(sender, node, args));
    }

    /** Runs {@code body} with this module's name colour, for Keystone code that logs itself. */
    public static void run(Runnable body) {
        String previous = dev.keystone.log.Log.nameColor();
        dev.keystone.log.Log.setNameColor(NAME);
        try {
            body.run();
        } finally {
            dev.keystone.log.Log.setNameColor(previous);
        }
    }

    /** {@link #run(Runnable)} for a body that returns a value. */
    public static <T> T supply(Supplier<T> body) {
        String previous = dev.keystone.log.Log.nameColor();
        dev.keystone.log.Log.setNameColor(NAME);
        try {
            return body.get();
        } finally {
            dev.keystone.log.Log.setNameColor(previous);
        }
    }
}
