package online.toraka.lootbeam.config;

import dev.itemloom.paper.beam.compat.ModuleFiles;
import dev.itemloom.paper.beam.config.ReloadValues;
import dev.itemloom.paper.beam.config.StartupConfigs;
import dev.keystone.config.ConfigFile;
import dev.keystone.config.ReloadTransaction;

import online.toraka.lootbeam.Log;
import online.toraka.lootbeam.engine.Tier;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Configuration loader for {@code plugins/LootBeam/config.yml}. Tiers are ordered by ascending
 * strength so declaration index defines {@link Tier#ordinal()}. Unparsable files are backed up as
 * {@code config.yml_<time>.bak} and fall back to bundled defaults.
 */
public final class BeamConfig {

    /** A {@code namespace:id} pattern of the override table ({@code *} wildcards). */
    private record IdOverride(Pattern pattern, Tier tier) {}

    /** Tier lookup cache keyed by CraftEngine id/material, tooltip_style, and enchanted flag. */
    private static final HashMap<String, Tier> resolveCache = new HashMap<>();

    private BeamConfig() {}

    private static volatile Candidate current = new Candidate(null);

    public static final class Candidate {
        private ConfigFile conf;

        private boolean enabled = true;

        // ---- beam ----
        /** Visibility range in blocks; server stops tracking outside this distance plus margin. */
        private double viewDistance = 32.0;

        private int brightnessBlock = 15;
        private int brightnessSky = 15;
        private float yOffset = 0.8f;
        private boolean rotationEnabled = true;
        private double rotationPeriodTicks = 125.663706;
        private long rotationUpdateTicks = 10L;
        private int enchantedBonus = 1;

        // ---- sound ----
        private boolean soundEnabled = true;
        private float soundVolume = 0.7f;
        private float soundPitch = 1.0f;

        // ---- worlds ----
        private boolean worldWhitelist = false;
        private Set<String> worldList = Set.of();

        // ---- tiers ----
        /** Tiers ordered by ascending strength (list index equals ordinal). */
        private List<Tier> tiers = List.of();

        private Map<String, Tier> byId = Map.of();
        private Map<String, Tier> byTooltipStyle = Map.of();
        private Set<String> carrierItemIds = Set.of();
        private Tier defaultTier;

        // ---- overrides ----
        /** Exact material overrides for vanilla items (O(1) map lookup). */
        private Map<Material, Tier> materialOverrides = Map.of();

        /** Wildcard {@code namespace:id} overrides for custom items, memoized in resolveCache. */
        private List<IdOverride> idOverrides = List.of();

        private Candidate(ConfigFile conf) {
            this.conf = conf;
        }

        private void parse() {
            enabled = ReloadValues.bool(conf, conf, "enabled", true);

            // Minimum 3.2 blocks corresponds to Display view_range 0.05.
            viewDistance =
                    ReloadValues.decimal(
                            conf, conf, "beam.view-distance", 32.0, 3.2, Double.MAX_VALUE);
            brightnessBlock = ReloadValues.integer(conf, conf, "beam.brightness.block", 15, 0, 15);
            brightnessSky = ReloadValues.integer(conf, conf, "beam.brightness.sky", 15, 0, 15);
            yOffset = (float) ReloadValues.decimal(conf, conf, "beam.y-offset", 0.8);
            rotationEnabled = ReloadValues.bool(conf, conf, "beam.rotation.enabled", true);
            double period =
                    ReloadValues.decimal(
                            conf, conf, "beam.rotation.period-seconds", 6.2831853, 1.0, 3600.0);
            rotationPeriodTicks =
                    Double.isFinite(period)
                            ? Math.max(1.0, Math.min(3600.0, period)) * 20.0
                            : 125.663706;
            // Cap per-step rotation to a quarter turn so quaternion interpolation keeps forward
            // direction.
            long maxUpdate = Math.max(1L, Math.min(100L, (long) (rotationPeriodTicks / 4.0)));
            rotationUpdateTicks =
                    Math.max(
                            1L,
                            Math.min(
                                    maxUpdate,
                                    ReloadValues.longNumber(
                                            conf,
                                            conf,
                                            "beam.rotation.update-ticks",
                                            10L,
                                            1L,
                                            100L)));

            enchantedBonus =
                    Math.max(
                            ReloadValues.integer(
                                    conf, conf, "enchanted-bonus", 1, 0, Integer.MAX_VALUE),
                            0);

            soundEnabled = ReloadValues.bool(conf, conf, "sound.enabled", true);
            soundVolume =
                    (float)
                            ReloadValues.decimal(
                                    conf, conf, "sound.volume", 0.7, 0.0, Float.MAX_VALUE);
            soundPitch =
                    (float)
                            ReloadValues.decimal(
                                    conf, conf, "sound.pitch", 1.0, 0.0, Float.MAX_VALUE);

            if (ReloadTransaction.current() != null
                    && conf.contains("worlds.mode")
                    && !Set.of("whitelist", "blacklist")
                            .contains(conf.getString("worlds.mode", "").toLowerCase(Locale.ROOT))) {
                conf.issue("worlds.mode", "可用 whitelist / blacklist");
            }
            worldWhitelist =
                    "whitelist".equalsIgnoreCase(conf.getString("worlds.mode", "blacklist"));
            Set<String> worlds = new HashSet<>();
            for (String world : ReloadValues.strings(conf, "worlds.list")) {
                worlds.add(world.toLowerCase(Locale.ROOT));
            }
            worldList = worlds;

            loadTiers();
            loadOverrides();
        }

        private void loadTiers() {
            ConfigurationSection section = ReloadValues.section(conf, conf, "tiers");
            List<Tier> list = new ArrayList<>();
            // getKeys(false) preserves YAML declaration order for tier strength ordering.
            // strength is that order.
            if (section != null) {
                int index = 0;
                for (String id : section.getKeys(false)) {
                    if (ReloadValues.section(conf, section, id) == null) continue;
                    list.add(
                            new Tier(
                                    id,
                                    index,
                                    orEmpty(ReloadValues.text(conf, section, id + ".item", "")),
                                    orEmpty(
                                            ReloadValues.text(
                                                    conf, section, id + ".tooltip-style", "")),
                                    orEmpty(ReloadValues.text(conf, section, id + ".sound", "")),
                                    orEmpty(
                                            ReloadValues.text(
                                                    conf, section, id + ".display", id))));
                    if (list.getLast().itemId().isBlank()) {
                        conf.issue("tiers." + id + ".item", "Beam item id must not be empty");
                    }
                    index++;
                }
            }
            if (list.isEmpty()) {
                // Ensure at least one fallback tier exists even if all tiers were removed from
                // config.
                list.add(new Tier("common", 0, "loot_vfx:beam_common", "", "", "&f普通"));
                warn(conf, "tiers", "配置里没有任何档位, 已回退到单档 common.");
            }
            tiers = List.copyOf(list);
            Map<String, Tier> ids = new LinkedHashMap<>();
            Set<String> carriers = new HashSet<>();
            Map<String, Tier> styles = new LinkedHashMap<>();
            for (Tier tier : list) {
                ids.put(tier.id(), tier);
                carriers.add(tier.itemId().toLowerCase(Locale.ROOT));
                if (!tier.tooltipStyle().isBlank()) {
                    styles.put(tier.tooltipStyle().toLowerCase(Locale.ROOT), tier);
                }
            }
            byId = ids;
            carrierItemIds = carriers;
            byTooltipStyle = styles;
            Tier configured = byId.get(conf.getString("default-tier", "common"));
            if (ReloadTransaction.current() != null
                    && conf.contains("default-tier")
                    && configured == null) {
                conf.issue("default-tier", "档位不存在");
            }
            defaultTier = configured != null ? configured : list.get(0);
        }

        private void loadOverrides() {
            ConfigurationSection section = ReloadValues.section(conf, conf, "overrides");
            HashMap<Material, Tier> materials = new HashMap<>();
            List<IdOverride> ids = new ArrayList<>();
            int unknown = 0;
            if (section != null) {
                for (String tierId : section.getKeys(false)) {
                    Tier tier = byId.get(tierId);
                    if (tier == null) {
                        warn(conf, "tiers", "覆盖表里的档位 '" + tierId + "' 不存在, 该组已跳过.");
                        continue;
                    }
                    for (String raw : ReloadValues.strings(section, tierId)) {
                        String pattern = raw.strip();
                        if (pattern.isEmpty()) {
                            continue;
                        }
                        if (pattern.contains(":")) {
                            ids.add(new IdOverride(wildcardRegex(pattern), tier));
                        } else {
                            Material material =
                                    Material.matchMaterial(pattern.toUpperCase(Locale.ROOT));
                            if (material == null) {
                                unknown++;
                                warn(conf, "tiers", "覆盖表里的 '" + pattern + "' 不是有效的 material, 已忽略.");
                            } else {
                                materials.put(material, tier);
                            }
                        }
                    }
                }
            }
            materialOverrides = materials;
            idOverrides = ids;
            if (unknown > 0) {
                warn(conf, "tiers", "覆盖表共有 " + unknown + " 条无效 material.");
            }
        }
    }

    public static void load() {
        install(
                StartupConfigs.load(
                        BeamConfig::prepare,
                        new StartupConfigs.Source(
                                "../LootBeam/config.yml", "lootbeam/config.yml", true)));
    }

    public static void reload() {
        try (ReloadTransaction tx = ReloadTransaction.begin()) {
            Candidate next = prepare();
            if (tx.commit(null)) {
                install(next);
            }
        }
    }

    public static Candidate prepare() {
        ConfigFile file =
                Log.supply(
                        () -> ModuleFiles.content(ModuleFiles.lootBeam(), "lootbeam/config.yml"));
        Candidate next = new Candidate(file);
        next.parse();
        return next;
    }

    public static void install(Candidate next) {
        current = Objects.requireNonNull(next);
        resolveCache.clear();
    }

    private static void warn(ConfigFile file, String path, String message) {
        if (ReloadTransaction.current() != null) {
            file.issue(path, message);
        } else {
            Log.warn(message);
        }
    }

    public static ConfigFile conf() {
        return current.conf;
    }

    /** Compiles a glob pattern (only {@code *} wildcard) into an escaped regex. */
    static Pattern wildcardRegex(String pattern) {
        String[] parts = pattern.split("\\*", -1);
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                regex.append(".*");
            }
            regex.append(Pattern.quote(parts[i]));
        }
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
    }

    // ---- queries ----

    public static boolean enabled() {
        return current.enabled;
    }

    public static double viewDistance() {
        return current.viewDistance;
    }

    /** Display {@code view_range} scales relative to 64 blocks = 1.0. */
    public static float viewRange() {
        return (float) (current.viewDistance / 64.0);
    }

    public static int brightnessBlock() {
        return current.brightnessBlock;
    }

    public static int brightnessSky() {
        return current.brightnessSky;
    }

    public static float yOffset() {
        return current.yOffset;
    }

    public static boolean rotationEnabled() {
        return current.rotationEnabled;
    }

    public static double rotationPeriodTicks() {
        return current.rotationPeriodTicks;
    }

    public static long rotationUpdateTicks() {
        return current.rotationUpdateTicks;
    }

    public static int enchantedBonus() {
        return current.enchantedBonus;
    }

    public static boolean soundEnabled() {
        return current.soundEnabled;
    }

    public static float soundVolume() {
        return current.soundVolume;
    }

    public static float soundPitch() {
        return current.soundPitch;
    }

    public static List<Tier> tiers() {
        return current.tiers;
    }

    public static Tier defaultTier() {
        return current.defaultTier;
    }

    public static Tier tierById(String id) {
        return current.byId.get(id);
    }

    /** Returns true for beam display carrier items so dropped carriers do not spawn beams. */
    public static boolean isCarrierId(String id) {
        if (id == null) {
            return false;
        }
        return id.regionMatches(true, 0, "loot_vfx:", 0, "loot_vfx:".length())
                || current.carrierItemIds.contains(id.toLowerCase(Locale.ROOT));
    }

    public static Tier tierByTooltipStyle(String style) {
        return current.byTooltipStyle.get(style.toLowerCase(Locale.ROOT));
    }

    public static Tier overrideByMaterial(Material material) {
        return current.materialOverrides.get(material);
    }

    public static Tier overrideById(String id) {
        for (IdOverride override : current.idOverrides) {
            if (override.pattern().matcher(id).matches()) {
                return override.tier();
            }
        }
        return null;
    }

    public static int overrideCount() {
        return current.materialOverrides.size() + current.idOverrides.size();
    }

    public static boolean worldEnabled(String name) {
        boolean listed = current.worldList.contains(name.toLowerCase(Locale.ROOT));
        return current.worldWhitelist ? listed : !listed;
    }

    public static HashMap<String, Tier> resolveCache() {
        return resolveCache;
    }

    private static String orEmpty(String text) {
        return text == null ? "" : text;
    }
}
