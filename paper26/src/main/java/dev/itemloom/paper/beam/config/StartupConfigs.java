package dev.itemloom.paper.beam.config;

import dev.keystone.Keystone;
import dev.keystone.config.ConfigFile;
import dev.keystone.config.ConfigProblems;
import dev.keystone.config.LoadProblem;
import dev.keystone.config.ReloadTransaction;
import dev.keystone.storage.FileBackup;
import dev.keystone.storage.StorageWriter;
import dev.keystone.storage.WriteGuard;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Validate startup candidates before upgrades or engine installation can change anything. */
public final class StartupConfigs {
    public record Source(String path, String resource, boolean settings) {}

    private static Map<String, Entry> active;

    private static final class Entry {
        final Source source;
        final File file;
        final String defaults;
        final Set<String> skipped = new LinkedHashSet<>();
        byte[] original;
        byte[] expected;
        String replacement;

        Entry(Source source) {
            this.source = source;
            file = new File(Keystone.dataFolder(), source.path());
            defaults = Keystone.resourceText(source.resource());
            if (defaults == null)
                throw new IllegalStateException("Missing resource " + source.resource());
            try {
                if (!file.exists()) StorageWriter.writeAtomic(file, defaults);
                original = Files.readAllBytes(file.toPath());
                expected = original;
            } catch (IOException | RuntimeException error) {
                // The public transaction will report the actual read error, with no replacement.
            }
        }
    }

    private StartupConfigs() {}

    public static boolean active() {
        return active != null;
    }

    /** Also used by module/content readers; ordinary reloads still use the public transaction. */
    public static ConfigFile read(ConfigFile file) {
        Entry entry = active == null ? null : active.get(file.path());
        if (entry == null || entry.replacement == null) return file.load();
        YamlConfiguration content = yaml(entry.replacement);
        for (String key : entry.skipped) content.set(key, null);
        try {
            file.loadFromString(content.saveToString());
        } catch (InvalidConfigurationException error) {
            throw new IllegalStateException(error);
        }
        return file;
    }

    public static <T> T load(Supplier<T> parser, Source... sources) {
        if (active != null || ReloadTransaction.current() != null) {
            throw new IllegalStateException("Startup validation cannot be nested");
        }
        active = new LinkedHashMap<>();
        List<LoadProblem> reports = new ArrayList<>();
        try {
            for (Source source : sources) active.put(source.path(), new Entry(source));
            for (int pass = 0; pass < 8; pass++) {
                List<LoadProblem> problems;
                try (ReloadTransaction transaction = ReloadTransaction.begin()) {
                    parser.get();
                    problems = transaction.problems();
                }
                if (problems.isEmpty()) {
                    T candidate = parser.get();
                    reports.forEach(ConfigProblems::report);
                    return candidate;
                }
                Map<String, List<LoadProblem>> grouped = new LinkedHashMap<>();
                for (LoadProblem problem : problems) {
                    grouped.computeIfAbsent(problem.path(), key -> new ArrayList<>()).add(problem);
                }
                // A bad global setting must not make valid definitions look invalid.
                boolean settings =
                        grouped.keySet().stream()
                                .anyMatch(path -> active.get(path).source.settings());
                for (Map.Entry<String, List<LoadProblem>> group : grouped.entrySet()) {
                    Entry entry = active.get(group.getKey());
                    if (!settings || entry.source.settings())
                        recover(entry, group.getValue(), reports);
                }
            }
            throw new IllegalStateException(
                    "Startup recovery did not converge; check bundled defaults");
        } finally {
            active = null;
        }
    }

    private static void recover(
            Entry entry, List<LoadProblem> problems, List<LoadProblem> reports) {
        YamlConfiguration defaults = yaml(entry.defaults);
        boolean whole =
                entry.source.settings()
                        || problems.stream().anyMatch(p -> p.kind() != LoadProblem.Kind.CONTENT);
        String disk =
                entry.replacement != null
                        ? entry.replacement
                        : entry.original == null
                                ? entry.defaults
                                : new String(entry.original, StandardCharsets.UTF_8);
        Set<String> restored = new LinkedHashSet<>();
        if (whole) {
            disk = entry.defaults;
        } else {
            for (LoadProblem problem : problems) {
                String key = definitionKey(problem.cause());
                if (defaults.contains(key)) {
                    if (restored.add(key)) disk = replaceDefinition(disk, key, defaults);
                } else {
                    entry.skipped.add(key);
                }
            }
        }
        boolean replace = whole || !restored.isEmpty();
        FileBackup.Backup backup = null;
        Throwable failed = null;
        boolean saved = false;
        if (replace) {
            try {
                if (entry.original == null) throw new IOException("原文件无法读取，保持原样");
                if (!Arrays.equals(entry.expected, Files.readAllBytes(entry.file.toPath()))) {
                    throw new IOException("校验期间文件被修改，保持原样");
                }
                backup = FileBackup.beside(entry.file, entry.original);
                WriteGuard.unblock(entry.file);
                StorageWriter.writeAtomic(entry.file, disk);
                entry.expected = disk.getBytes(StandardCharsets.UTF_8);
                saved = true;
            } catch (IOException | RuntimeException error) {
                failed = error;
                WriteGuard.block(entry.file, "启动配置恢复未完成；原文件保持原样");
            }
        }
        // Never persist the removal of a custom definition, including mixed built-in/custom files.
        entry.replacement = disk;
        for (LoadProblem problem : problems) {
            boolean builtin = whole || restored.contains(definitionKey(problem.cause()));
            LoadProblem.Builder report =
                    LoadProblem.builder(entry.source.path(), entry.file)
                            .kind(problem.kind())
                            .cause(problem.cause())
                            .position(problem.line(), problem.column());
            if (builtin) {
                report.defaults(true)
                        .contentDefaults(!entry.source.settings())
                        .backup(backup)
                        .outcome(
                                saved
                                        ? LoadProblem.Outcome.REPLACED
                                        : LoadProblem.Outcome.WRITE_BLOCKED);
                if (backup == null && failed != null) report.backupFailed(failed);
            } else {
                report.outcome(LoadProblem.Outcome.NOT_LOADED)
                        .note(
                                "自建定义 "
                                        + definitionKey(problem.cause())
                                        + " 原文件保持原样，本次跳过；修好后"
                                        + ConfigProblems.reloadHint()
                                        + "即可恢复。");
            }
            reports.add(report.build());
        }
    }

    static String definitionKey(String cause) {
        return cause.split(" - ", 2)[0].split("\\.", 2)[0];
    }

    /**
     * Replace only this top-level block: custom definitions retain their exact text and comments.
     */
    static String replaceDefinition(String text, String key, YamlConfiguration defaults) {
        Pattern header =
                Pattern.compile(
                        "(?m)^(?:"
                                + Pattern.quote(key)
                                + "|'"
                                + Pattern.quote(key.replace("'", "''"))
                                + "'|\""
                                + Pattern.quote(key)
                                + "\"):[^\\r\\n]*(?:\\r?\\n|$)");
        Matcher start = header.matcher(text);
        YamlConfiguration block = new YamlConfiguration();
        block.set(key, defaults.get(key));
        StringBuilder result = new StringBuilder();
        int copied = 0;
        boolean found = false;
        while (start.find()) {
            found = true;
            Matcher next = Pattern.compile("(?m)^[^\\s#][^\\r\\n]*:").matcher(text);
            int end = next.find(start.end()) ? next.start() : text.length();
            result.append(text, copied, start.start()).append(block.saveToString());
            copied = end;
        }
        if (!found) throw new IllegalStateException("Cannot locate bundled definition " + key);
        return result.append(text.substring(copied)).toString();
    }

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (InvalidConfigurationException error) {
            throw new IllegalStateException("Invalid validated/default YAML", error);
        }
        return yaml;
    }
}
