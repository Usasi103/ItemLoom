package online.toraka.lootbeam.engine;

/**
 * 一个稀有度档位。
 *
 * <p>ordinal 是强度序，附魔抬档、同一堆掉落的提示音去重（响过同档或更高档就不再响）全看它，所以配置里档位的书写顺序就是强度顺序 —— 不另设 weight
 * 字段，免得顺序和权重两份真相打架。
 *
 * @param itemId CraftEngine 物品 id，光柱的外观来自它。
 * @param tooltipStyle 命中这个 {@code minecraft:tooltip_style} 组件值的物品归本档；空串表示本档只从覆盖表来。
 * @param sound 掉落时播的音效，空串表示这一档不出声。
 * @param display 显示名，只用于命令回显。
 */
public record Tier(
        String id, int ordinal, String itemId, String tooltipStyle, String sound, String display) {}
