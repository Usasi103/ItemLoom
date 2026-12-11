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

    /** Listens for CraftEngine reloads by class name to refresh missing-item cache and self-check. */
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

    /** Returns the CraftEngine item ID ({@code namespace:value}), or {@code null} for vanilla items. */
    public static String itemId(ItemStack item) {
        if (!available) {
            return null;
        }
        try {
            return CraftEngineItemsBridge.itemId(item);
        } catch (Exception | LinkageError t) {
            return null;
        }
    }

    /** Builds a player-independent CraftEngine item stack for {@code ItemDisplay} rendering. */
    public static ItemStack buildItem(String id) {
        if (!available) {
            return null;
        }
        try {
            return CraftEngineItemsBridge.build(id);
        } catch (Exception | LinkageError t) {
            return null;
        }
    }

    /** Checks whether {@code id} is registered in CraftEngine during startup self-checks. */
    public static boolean exists(String id) {
        if (!available) {
            return false;
        }
        try {
            return CraftEngineItemsBridge.exists(id);
        } catch (Exception | LinkageError t) {
            return false;
        }
    }
}
