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
 * config.yml 的全部内容（{@code plugins/LootBeam/config.yml}，沿用独立插件的目录）。
 *
 * <p>分档表是<b>有序</b>的：{@code tiers:} 里的书写顺序就是强度顺序，{@link Tier#ordinal()}
 * 由此而来。附魔抬档、同一堆掉落的提示音去重（响过同档或更高档就不再响）全看这个序，所以不另设 weight 字段——两份真相迟早打架。
 *
 * <p>The file is the operator's, read as written: no version header and no merge (only a missing
 * file is created from the jar default, as before). A file that does not parse is copied to {@code
 * config.yml_<time>.bak} next to it (as TabooLib did) and the built-in defaults apply.
 */
public final class BeamConfig {

    /** A {@code namespace:id} pattern of the override table ({@code *} wildcards). */
    private record IdOverride(Pattern pattern, Tier tier) {}

    /**
     * 判档结果缓存。
     *
     * <p>键是「CraftEngine id 或 material 名 + tooltip_style +
     * 是否附魔」，因为判档只看这三样。挖矿一路掉的圆石全走同一个键，省掉每次的通配遍历。reload 时清空。
     */
    private static final HashMap<String, Tier> resolveCache = new HashMap<>();

    private BeamConfig() {}

    private static volatile Candidate current = new Candidate(null);

    public static final class Candidate {
        private ConfigFile conf;

        private boolean enabled = true;

        // ---- beam ----
        /** 看得见光柱的距离（格）：客户端画到这里，服务端在此之外留一段余量后不再发送，提示音也只给这个范围内的人。 */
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
        /** 按强度升序，index 即 ordinal。 */
        private List<Tier> tiers = List.of();

        private Map<String, Tier> byId = Map.of();
        private Map<String, Tier> byTooltipStyle = Map.of();
        private Set<String> carrierItemIds = Set.of();
        private Tier defaultTier;

        // ---- overrides ----
        /** 原版物品：material 精确匹配，一次 HashMap 命中。 */
        private Map<Material, Tier> materialOverrides = Map.of();

        /** 自定义物品：{@code namespace:id} 带 {@code *} 通配，只能逐条试。命中结果进 resolveCache。 */
        private List<IdOverride> idOverrides = List.of();

        private Candidate(ConfigFile conf) {
            this.conf = conf;
        }

        private void parse() {
            enabled = ReloadValues.bool(conf, conf, "enabled", true);

            // 下限 3.2 格对应 Display view_range 0.05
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
            // 每段最多转四分之一圈，避免四元数插值选到反方向或把整圈当成原地不动。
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
            // getKeys(false) keeps the written order (as TabooLib's Configuration did): the tier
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
                // 配置被删空也不能让插件半死不活地跑：造一个最小可用档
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

    /** {@code prism:hextech_*_ascended} -> 正则。只把 {@code *} 当通配，其余字符原样转义。 */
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

    // ------------------------------------------------------------------ 查询

    public static boolean enabled() {
        return current.enabled;
    }

    public static double viewDistance() {
        return current.viewDistance;
    }

    /** Display 的 view_range 属性以 64 格为 1.0。 */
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

    /** 特效载体已经自带光柱，掉在地上时不能再给它叠一根。也涵盖重配的其他命名空间。 */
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
