package online.toraka.lootbeam.engine;

/**
 * Rarity tier definition ordered by ascending strength via {@code ordinal}.
 *
 * @param itemId CraftEngine item ID providing the beam model
 * @param tooltipStyle matching {@code minecraft:tooltip_style} component value, or empty
 * @param sound chime sound played on drop, or empty for silent tiers
 * @param display formatted display name for command output
 */
public record Tier(
        String id, int ordinal, String itemId, String tooltipStyle, String sound, String display) {}
