package dev.itemloom.paper.beam.config;

import dev.keystone.config.ConfigFile;
import dev.keystone.config.ReloadTransaction;

import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.Locale;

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
        Number value = numeric(file, sec, path);
        return value == null ? def : value.intValue();
    }

    public static long longNumber(
            ConfigFile file, ConfigurationSection sec, String path, long def) {
        Number value = numeric(file, sec, path);
        return value == null ? def : value.longValue();
    }

    public static double decimal(ConfigFile file, ConfigurationSection sec, String path) {
        return decimal(file, sec, path, 0.0);
    }

    public static double decimal(
            ConfigFile file, ConfigurationSection sec, String path, double def) {
        Number value = numeric(file, sec, path);
        return value == null ? def : value.doubleValue();
    }

    public static boolean bool(
            ConfigFile file, ConfigurationSection sec, String path, boolean def) {
        Object raw = sec.get(path);
        if (raw == null) return def;
        if (raw instanceof Boolean value) return value;
        String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
        return switch (text) {
            case "true", "yes", "on", "1" -> true;
            case "false", "no", "off", "0" -> false;
            default -> {
                problem(file, sec, path, "Expected a boolean value: " + raw);
                yield def;
            }
        };
    }

    public static ConfigurationSection section(
            ConfigFile file, ConfigurationSection sec, String path) {
        ConfigurationSection result = sec.getConfigurationSection(path);
        if (ReloadTransaction.current() != null && sec.contains(path) && result == null) {
            problem(file, sec, path, "期望配置段");
        }
        return result;
    }

    private static Number numeric(ConfigFile file, ConfigurationSection sec, String path) {
        Object raw = sec.get(path);
        if (raw == null) return null;
        try {
            Number parsed =
                    raw instanceof Number number
                            ? number
                            : new java.math.BigDecimal(String.valueOf(raw).trim());
            if (Double.isFinite(parsed.doubleValue())) return parsed;
        } catch (NumberFormatException ignored) {
            // Report through the same candidate transaction as the remaining settings.
        }
        problem(file, sec, path, "Expected a finite number: " + raw);
        return null;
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
