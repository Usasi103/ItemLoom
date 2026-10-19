package online.toraka.lootbeam.engine;

import online.toraka.lootbeam.config.BeamConfig;
import online.toraka.lootbeam.hook.CraftEngineHook;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * 一件物品归哪一档。
 *
 * <p>优先级（先命中先返回）：
 *
 * <ol>
 *   <li>覆盖表的 <b>CraftEngine id</b> —— 精确点名某件自定义物品，是"我就要这个亮成这样" 的强制通道，压在所有人上面。
 *   <li>{@code minecraft:tooltip_style} 组件 —— 物品自己声明的品质。NeigeItems 的 431 件装备按品质自带 minecraft:rare /
 *       epic / legendary，这条链是白捡的。
 *   <li>覆盖表的 <b>material</b> —— 粗粒度兜底，管的是原版物品。
 *   <li>default-tier。最后再按 {@code enchanted-bonus} 给带附魔的物品抬档。
 * </ol>
 *
 * <p>★ material 必须排在 tooltip_style <b>后面</b>。自定义装备的底材都是原版材质（{@code toraka_sword} 是 iron_sword、矿物装备是
 * chainmail_*），material 一旦压过 tooltip_style，往表里加一条 {@code CHAINMAIL_HELMET: uncommon}
 * 就会把所有传说品质的矿物装备静默打成绿光柱，而且从外面完全看不出是这条规则干的。
 *
 * <p>★ 这里<b>不读</b> {@code minecraft:rarity}。原版的 rarity 是个硬编码的四值枚举，而且分的是
 * "是不是从世界里找到的独特物品"而不是价值——钻石和整套下界合金装备全是 common，鞘翅和龙蛋才是 epic。拿它当稀有度会得到一张荒腔走板的表。
 */
public final class TierResolver {

    private TierResolver() {}

    public static Tier resolve(ItemStack item) {
        String ceId = CraftEngineHook.itemId(item);
        String style = tooltipStyleOf(item);
        boolean enchanted = isEnchanted(item);

        // 判档只看这三样，所以它们就是缓存键。挖矿一路掉的圆石全命中同一条。
        String key = (ceId != null ? ceId : item.getType().name()) + "|" + style + "|" + enchanted;
        Tier cached = BeamConfig.resolveCache().get(key);
        if (cached != null) {
            return cached;
        }

        Tier tier = ceId != null ? BeamConfig.overrideById(ceId) : null;
        if (tier == null && style != null) {
            tier = BeamConfig.tierByTooltipStyle(style);
        }
        if (tier == null) {
            tier = BeamConfig.overrideByMaterial(item.getType());
        }
        if (tier == null) {
            tier = BeamConfig.defaultTier();
        }

        if (enchanted && BeamConfig.enchantedBonus() > 0) {
            tier = bump(tier, BeamConfig.enchantedBonus());
        }
        BeamConfig.resolveCache().put(key, tier);
        return tier;
    }

    /** {@link #explain} 的结果：判成哪一档、是哪一环判的、依据是什么。 */
    public record Explain(Tier tier, String reason, String detail) {}

    /**
     * 和 {@link #resolve} 同一条链，但把"为什么"也报出来，供 {@code /lootbeam check} 用。
     *
     * <p>单独写一遍而不是让 resolve 返回理由：resolve 在 ItemSpawnEvent
     * 上每次掉落都跑，是最热的那条路径，不该为了一个调试命令去背字符串拼接。两边的判定顺序必须一致， 改一处就要改另一处。
     */
    public static Explain explain(ItemStack item) {
        String ceId = CraftEngineHook.itemId(item);
        String style = tooltipStyleOf(item);

        Tier base = ceId != null ? BeamConfig.overrideById(ceId) : null;
        String reason = "覆盖表 · CraftEngine id";
        String detail = ceId != null ? ceId : "";

        if (base == null) {
            base = style != null ? BeamConfig.tierByTooltipStyle(style) : null;
            reason = "tooltip_style 组件";
            detail = style != null ? style : "";
        }
        if (base == null) {
            base = BeamConfig.overrideByMaterial(item.getType());
            reason = "覆盖表 · material";
            detail = item.getType().name();
        }
        if (base == null) {
            base = BeamConfig.defaultTier();
            reason = "默认档";
            detail = (ceId != null ? ceId : item.getType().name()) + " 无规则命中";
        }

        if (isEnchanted(item) && BeamConfig.enchantedBonus() > 0) {
            Tier bumped = bump(base, BeamConfig.enchantedBonus());
            if (bumped != base) {
                return new Explain(
                        bumped,
                        reason,
                        detail
                                + " →带附魔再抬 "
                                + BeamConfig.enchantedBonus()
                                + " 档(原 "
                                + base.display()
                                + "§r)");
            }
        }
        return new Explain(base, reason, detail);
    }

    /** 往上抬 steps 档，封顶在最高档。 */
    public static Tier bump(Tier tier, int steps) {
        List<Tier> tiers = BeamConfig.tiers();
        int target = (int) Math.min((long) tier.ordinal() + Math.max(0, steps), tiers.size() - 1L);
        return tiers.get(target);
    }

    /**
     * 物品的 {@code minecraft:tooltip_style} 组件值，没有则 null。
     *
     * <p>用 Bukkit 的 ItemMeta 访问器而不是 Paper 的 DataComponent API：前者从 1.21.2 起就在，后者这两个大版本间改过几次签名。
     */
    private static String tooltipStyleOf(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasTooltipStyle()) {
            return null;
        }
        return meta.getTooltipStyle() != null ? meta.getTooltipStyle().toString() : null;
    }

    /**
     * 带不带附魔。
     *
     * <p>★ 只看物品自身的附魔，<b>不看</b>附魔书的 {@code
     * stored-enchants}。抬档的语义是「这件装备被附魔过所以更值钱」，附魔书本身并没有被附魔，它就是一件商品。把 stored 算进来的话，覆盖表里已经是稀有档的附魔书会再 +1
     * 变成史诗——附魔书满地都是，紫光柱会泛滥到毫无意义。原版 rarity 也是这么划的：附魔书硬编码为 RARE，不因自己存着附魔而再升。
     */
    private static boolean isEnchanted(ItemStack item) {
        return !item.getEnchantments().isEmpty();
    }
}
