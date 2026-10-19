package online.toraka.ambience.config;

import dev.keystone.config.ConfigFile;
import dev.keystone.config.ReloadTransaction;
import java.util.Locale;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/** Used by startup previews and reloads; candidates must pass validation before installation. */
public final class ReloadValues {
    private ReloadValues() {}

    public static ConfigFile source(ConfigurationSection sec) {
        return sec.getRoot() instanceof ConfigFile file ? file : null;
    }

    public static int integer(ConfigFile file, ConfigurationSection sec, String path) {
        return integer(file, sec, path, 0);
    }

    public static int integer(ConfigFile file, ConfigurationSection sec, String path, int def) {
        numeric(file, sec, path);
        return sec.getInt(path, def);
    }

    public static long longNumber(
            ConfigFile file, ConfigurationSection sec, String path, long def) {
        numeric(file, sec, path);
        return sec.getLong(path, def);
    }

    public static double decimal(ConfigFile file, ConfigurationSection sec, String path) {
        return decimal(file, sec, path, 0.0);
    }

    public static double decimal(
            ConfigFile file, ConfigurationSection sec, String path, double def) {
        numeric(file, sec, path);
        return sec.getDouble(path, def);
    }

    public static boolean bool(
            ConfigFile file, ConfigurationSection sec, String path, boolean def) {
        Object raw = sec.get(path);
        if (ReloadTransaction.current() != null && raw != null && !(raw instanceof Boolean)) {
            String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
            if (!java.util.Set.of("true", "false", "yes", "no", "on", "off", "0", "1")
                    .contains(text)) {
                problem(file, sec, path, "期望布尔值，实际为 " + raw);
            }
        }
        return sec.getBoolean(path, def);
    }

    public static ConfigurationSection section(
            ConfigFile file, ConfigurationSection sec, String path) {
        ConfigurationSection result = sec.getConfigurationSection(path);
        if (ReloadTransaction.current() != null && sec.contains(path) && result == null) {
            problem(file, sec, path, "期望配置段");
        }
        return result;
    }

    private static void numeric(ConfigFile file, ConfigurationSection sec, String path) {
        Object raw = sec.get(path);
        if (ReloadTransaction.current() == null || raw == null) {
            return;
        }
        // Preserve the existing getter's valid coercions without duplicating Keystone's parser.
        double value = sec.getDouble(path);
        if (value != 0.0 && Double.isFinite(value)) {
            return;
        }
        try {
            double parsed =
                    raw instanceof Number number
                            ? number.doubleValue()
                            : Double.parseDouble(String.valueOf(raw).trim());
            if (Double.isFinite(parsed)) {
                return;
            }
        } catch (NumberFormatException error) {
            // A supplied value must parse; silently falling back to zero cancels the reload.
        }
        problem(file, sec, path, "期望有限数字，实际为 " + raw);
    }

    public static int integer(
            ConfigFile file, ConfigurationSection sec, String path, int def, int min, int max) {
        int value = integer(file, sec, path, def);
        range(file, sec, path, value, min, max);
        return Math.max(min, Math.min(max, value));
    }

    public static long longNumber(
            ConfigFile file, ConfigurationSection sec, String path, long def, long min, long max) {
        long value = longNumber(file, sec, path, def);
        range(file, sec, path, value, min, max);
        return Math.max(min, Math.min(max, value));
    }

    public static double decimal(
            ConfigFile file,
            ConfigurationSection sec,
            String path,
            double def,
            double min,
            double max) {
        double value = decimal(file, sec, path, def);
        range(file, sec, path, value, min, max);
        return Math.max(min, Math.min(max, value));
    }

    private static void range(
            ConfigFile file,
            ConfigurationSection sec,
            String path,
            double value,
            double min,
            double max) {
        if (ReloadTransaction.current() != null
                && sec.contains(path)
                && (value < min || value > max)) {
            problem(file, sec, path, "数值超出范围 " + min + ".." + max);
        }
    }

    public static List<Double> decimals(
            ConfigFile file, ConfigurationSection sec, String path, int size) {
        List<Double> values = sec.getDoubleList(path);
        if (ReloadTransaction.current() != null && sec.contains(path)) {
            Object raw = sec.get(path);
            if (!(raw instanceof List<?> list)
                    || list.size() != size
                    || values.size() != size
                    || values.stream().anyMatch(v -> !Double.isFinite(v))) {
                problem(file, sec, path, "期望 " + size + " 个有限数字");
            }
        }
        return values;
    }

    public static String text(ConfigFile file, ConfigurationSection sec, String path, String def) {
        Object raw = sec.get(path);
        if (ReloadTransaction.current() != null
                && raw != null
                && !(raw instanceof String || raw instanceof Number || raw instanceof Boolean)) {
            problem(file, sec, path, "期望文本");
        }
        return sec.getString(path, def);
    }

    public static List<String> strings(ConfigurationSection sec, String path) {
        Object raw = sec.get(path);
        if (ReloadTransaction.current() != null
                && raw != null
                && (!(raw instanceof List<?> list)
                        || list.stream().anyMatch(v -> !(v instanceof String)))) {
            problem(source(sec), sec, path, "期望文本列表");
        }
        return sec.getStringList(path);
    }

    private static void problem(
            ConfigFile file, ConfigurationSection sec, String path, String cause) {
        if (file == null) {
            return;
        }
        String parent = sec.getCurrentPath();
        file.issue(parent == null || parent.isEmpty() ? path : parent + "." + path, cause);
    }
}
