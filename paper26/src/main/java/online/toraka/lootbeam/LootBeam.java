package online.toraka.lootbeam;

import online.toraka.lootbeam.config.BeamConfig;
import online.toraka.lootbeam.data.PrefsCache;
import online.toraka.lootbeam.engine.BeamEngine;
import online.toraka.lootbeam.engine.Tier;
import online.toraka.lootbeam.hook.CraftEngineHook;

import java.util.ArrayList;
import java.util.List;

/**
 * 掉落光柱：每件掉在地上的物品头顶一根光柱，颜色和造型按稀有度分五档。
 *
 * <p>外观完全在 CraftEngine 那边（{@code loot_vfx} 包的五个模型 + 五个物品），这里只管给哪件物品挂、挂哪一档、谁看得见。
 */
public final class LootBeam {

    private static long configLoadMs = 0L;

    /** 上次打印的自检结论；CraftEngine 首启那次 reload 事件会让自检再跑一遍，同样的话不重复说。 */
    private static String lastTierSummary;

    private LootBeam() {}

    public static void enable() {
        long started = System.currentTimeMillis();
        BeamConfig.load();
        configLoadMs = System.currentTimeMillis() - started;
    }

    /** ACTIVE 而不是 ENABLE：CraftEngine 是软依赖，到这一步才保证起来了。引擎必须等它——光柱物品造不出来的话，开着的引擎只会每次掉落都刷一条警告。 */
    public static void active() {
        BeamEngine.start();
        Log.loaded(
                BeamConfig.tiers().size() + " 个档位, " + BeamConfig.overrideCount() + " 条覆盖规则",
                configLoadMs);
        checkTierItems();
        Log.ready();
    }

    /**
     * 配置里的 CraftEngine 物品 id 写错是静默的：光柱就是不出现，日志一个字没有。启动时就把它验一遍，比开服后靠玩家反馈"某一档没光柱"强得多。
     *
     * <p>五档全缺不是写错，是 loot_vfx 包还没加载（裸服首启、包刚被 Shipped 装进去但 CraftEngine 还没读）——这种情况说一句就好，包加载后
     * CraftEngine 的 reload 事件会再叫这里一次。只缺几档才像是 id 打错，那才值得警告。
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
