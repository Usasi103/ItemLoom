package online.toraka.ambience.compat;

import dev.keystone.Keystone;
import dev.keystone.config.ConfigFile;
import dev.keystone.config.ReloadTransaction;
import online.toraka.ambience.config.StartupConfigs;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.function.Supplier;

/**
 * Retain the standalone modules' data paths without moving or replacing operator files.
 *
 * <p>{@code plugins/LootBeam/} and {@code plugins/PickupNotifier/} stay where the standalone
 * plugins left them: their config.yml is read as the operator wrote it (no version header, no
 * merge), and only written once, when it does not exist yet.
 */
public final class ModuleFiles {

    private ModuleFiles() {}

    public static File lootBeam() {
        return new File(Keystone.dataFolder().getParentFile(), "LootBeam");
    }

    public static File pickupNotifier() {
        return new File(Keystone.dataFolder().getParentFile(), "PickupNotifier");
    }

    /** {@code <folder>/config.yml}, copied from the jar resource {@code resource} when missing. */
    public static File config(File folder, String resource) {
        if (ReloadTransaction.current() != null || StartupConfigs.active()) {
            return new File(folder, "config.yml");
        }
        return ensureConfig(
                folder,
                () -> {
                    InputStream input = Keystone.resource(resource);
                    if (input == null) {
                        throw new IllegalArgumentException("Missing bundled resource: " + resource);
                    }
                    return input;
                });
    }

    /** Startup may release defaults; reload only reads and validates the existing file. */
    public static void required(File file, String path) {
        ReloadTransaction tx = ReloadTransaction.current();
        if (tx != null && !StartupConfigs.active() && !file.isFile()) {
            tx.problem(file, path, "必需的配置文件不存在或不是普通文件", 1, 1);
        }
    }

    public static ConfigFile content(File folder, String resource) {
        File file = config(folder, resource);
        String path = "../" + file.getParentFile().getName() + "/" + file.getName();
        required(file, path);
        if (ReloadTransaction.current() != null && !StartupConfigs.active()) {
            ReloadTransaction.current().checkYaml(file, path);
        }
        return StartupConfigs.read(new ConfigFile(path, null).repairFrom(resource));
    }

    static File ensureConfig(File folder, Supplier<InputStream> source) {
        File file = new File(folder, "config.yml");
        if (!file.exists()) {
            try {
                Files.createDirectories(folder.toPath());
                try (InputStream input = source.get()) {
                    Files.copy(input, file.toPath());
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (!file.isFile()) {
            throw new IllegalArgumentException("Configuration is not a file: " + file);
        }
        return file;
    }
}
