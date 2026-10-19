package online.toraka.lootbeam.hook;

import dev.keystone.event.Events;
import dev.keystone.task.Tasks;

import online.toraka.lootbeam.Log;
import online.toraka.lootbeam.LootBeam;
import online.toraka.lootbeam.engine.BeamEngine;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Optional CraftEngine item lookup and reload listener. Beam models are supplied separately. */
public final class CraftEngineHook {

    private static volatile boolean available = false;

    private CraftEngineHook() {}

    public static boolean isAvailable() {
        return available;
    }

    /** The old ACTIVE awake (first tick). */
    public static void detect() {
        available = connect();
        if (!available) {
            Log.note("未找到 CraftEngine：光柱物品无法构建，插件待机（装上 CraftEngine 后自动可用）。");
        }
    }

    /**
     * CraftEngine 重载了（包括我们的包刚装进去的那次首启加载）：之前造不出来的光柱物品现在可能有了，清掉"缺失"缓存并重新自检。按类名监听，没装 CE 时这个监听器直接被跳过。
     */
    public static void listen() {
        Events.listenOptional(
                "net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent",
                event ->
                        Tasks.run(
                                () -> {
                                    available = connect();
                                    BeamEngine.onCeReload();
                                    LootBeam.checkTierItems();
                                }));
    }

    private static boolean connect() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("CraftEngine");
        if (plugin == null || !plugin.isEnabled()) return false;
        try {
            CraftEngineItemsBridge.initialize(plugin);
            return true;
        } catch (ReflectiveOperationException | LinkageError failure) {
            Log.warn("CraftEngine loot beam API is unavailable: " + failure.getMessage());
            return false;
        }
    }

    /** item 的 CraftEngine id（{@code namespace:value}），原版物品返回 null。 */
    public static String itemId(ItemStack item) {
        if (!available) {
            return null;
        }
        try {
            return CraftEngineItemsBridge.itemId(item);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 按 id 造一件 CraftEngine 物品。
     *
     * <p>用无参的 {@code buildBukkitItem()}：光柱是给 ItemDisplay 看的，没有"给谁构建"这回事，传 player 只会让 PAPI
     * 之类的动态处理器白跑一遍。
     */
    public static ItemStack buildItem(String id) {
        if (!available) {
            return null;
        }
        try {
            return CraftEngineItemsBridge.build(id);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 启动自检用：这个 id 在 CraftEngine 里存不存在。 */
    public static boolean exists(String id) {
        if (!available) {
            return false;
        }
        try {
            return CraftEngineItemsBridge.exists(id);
        } catch (Throwable t) {
            return false;
        }
    }
}
