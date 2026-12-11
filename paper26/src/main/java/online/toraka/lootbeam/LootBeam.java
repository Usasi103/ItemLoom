package online.toraka.lootbeam;

import online.toraka.lootbeam.config.BeamConfig;
import online.toraka.lootbeam.data.PrefsCache;
import online.toraka.lootbeam.engine.BeamEngine;
import online.toraka.lootbeam.engine.Tier;
import online.toraka.lootbeam.hook.CraftEngineHook;

import java.util.ArrayList;
import java.util.List;

/**
 * Dropped-item loot beams rendered by rarity tier using CraftEngine models ({@code loot_vfx}).
 */
public final class LootBeam {

    private static long configLoadMs = 0L;

    /** Last self-check summary printed, to suppress duplicate logs across CraftEngine reloads. */
    private static String lastTierSummary;

    private LootBeam() {}

    public static void enable() {
        long started = System.currentTimeMillis();
        BeamConfig.load();
        configLoadMs = System.currentTimeMillis() - started;
    }

    /** Starts after server tick 1 so optional CraftEngine items are registered first. */
    public static void active() {
        BeamEngine.start();
        Log.loaded(
                BeamConfig.tiers().size() + " 个档位, " + BeamConfig.overrideCount() + " 条覆盖规则",
                configLoadMs);
        checkTierItems();
        Log.ready();
    }

    /**
     * Verifies configured CraftEngine beam item IDs at startup and after reloads. If all tiers are
     * missing, emits a single info notice; partial mismatches log a warning.
     */
    public static void checkTierItems() {
        if (!CraftEngineHook.isAvailable()) {
            return;
        }
        List<Tier> missing = new ArrayList<>();
        for (Tier tier : BeamConfig.tiers()) {
            if (!CraftEngineHook.exists(tier.itemId())) {
                missing.add(tier);
            }
        }
        String summary;
        if (missing.isEmpty()) {
            summary = BeamConfig.tiers().size() + " 个档位的光柱物品均已在 CraftEngine 中就位.";
        } else if (missing.size() == BeamConfig.tiers().size()) {
            summary = "光柱物品尚未加载（CE 包 loot_vfx 未生效）：光柱暂不生成，包加载后自动恢复.";
        } else {
            summary = null;
        }
        if (summary != null) {
            if (!summary.equals(lastTierSummary)) {
                lastTierSummary = summary;
                Log.note(summary);
            }
            return;
        }
        List<String> names = new ArrayList<>();
        for (Tier tier : missing) {
            names.add(tier.id() + "(" + tier.itemId() + ")");
        }
        Log.warn("这些档位的光柱物品在 CraftEngine 里不存在, 对应档位不会出现光柱: " + String.join(", ", names));
    }

    public static void disable() {
        BeamEngine.stop();
        PrefsCache.INSTANCE.shutdown();
    }
}
