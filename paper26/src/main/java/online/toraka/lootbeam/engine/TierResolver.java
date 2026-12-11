package online.toraka.lootbeam.engine;

import online.toraka.lootbeam.config.BeamConfig;
import online.toraka.lootbeam.hook.CraftEngineHook;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * Resolves the rarity {@link Tier} of an item in strict priority order:
 *
 * <ol>
 *   <li>Explicit CraftEngine item ID overrides.
 *   <li>{@code minecraft:tooltip_style} component match (must precede material matching so custom
 *       equipment on vanilla base materials keeps its rarity).
 *   <li>Vanilla material overrides.
 *   <li>Default tier, optionally stepped up by {@code enchanted-bonus} for enchanted items.
 * </ol>
 *
 * <p>Vanilla {@code minecraft:rarity} is intentionally ignored.
 */
public final class TierResolver {

    private TierResolver() {}

    public static Tier resolve(ItemStack item) {
        String ceId = CraftEngineHook.itemId(item);
        String style = tooltipStyleOf(item);
        boolean enchanted = isEnchanted(item);

        // Cache key covers the three inputs that determine tier resolution.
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

    /** Diagnostic breakdown returned by {@link #explain} for {@code /lootbeam check}. */
    public record Explain(Tier tier, String reason, String detail) {}

    /**
     * Mirrors {@link #resolve} while returning the matching rule for {@code /lootbeam check}, keeping
     * string formatting off the {@code ItemSpawnEvent} hot path.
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

    /** Steps up {@code steps} tiers, clamped at the highest tier. */
    public static Tier bump(Tier tier, int steps) {
        List<Tier> tiers = BeamConfig.tiers();
        int target = (int) Math.min((long) tier.ordinal() + Math.max(0, steps), tiers.size() - 1L);
        return tiers.get(target);
    }

    /** Returns the item's {@code minecraft:tooltip_style} key via Bukkit ItemMeta, or null. */
    private static String tooltipStyleOf(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasTooltipStyle()) {
            return null;
        }
        return meta.getTooltipStyle() != null ? meta.getTooltipStyle().toString() : null;
    }

    /**
     * Returns whether the item carries applied enchantments (intentionally excluding enchanted book
     * stored enchants so books are not double-promoted).
     */
    private static boolean isEnchanted(ItemStack item) {
        return !item.getEnchantments().isEmpty();
    }
}
