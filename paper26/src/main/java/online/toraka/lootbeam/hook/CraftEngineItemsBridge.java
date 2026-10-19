package online.toraka.lootbeam.hook;

import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/** Cached optional CraftEngine API, resolved only after the plugin is enabled. */
final class CraftEngineItemsBridge {
    private static Method customItemId;
    private static Method byId;
    private static Method build;

    private CraftEngineItemsBridge() {}

    static void initialize(Plugin plugin) throws ReflectiveOperationException {
        ClassLoader loader = plugin.getClass().getClassLoader();
        Class<?> api =
                Class.forName(
                        "net.momirealms.craftengine.bukkit.api.CraftEngineItems", true, loader);
        Class<?> definition =
                Class.forName(
                        "net.momirealms.craftengine.bukkit.item.BukkitItemDefinition",
                        true,
                        loader);
        customItemId = api.getMethod("getCustomItemId", ItemStack.class);
        byId = api.getMethod("byId", String.class);
        build = definition.getMethod("buildBukkitItem");
    }

    static String itemId(ItemStack item) throws ReflectiveOperationException {
        Object id = customItemId.invoke(null, item);
        return id == null ? null : id.toString();
    }

    static ItemStack build(String id) throws ReflectiveOperationException {
        Object definition = byId.invoke(null, id);
        return definition == null ? null : (ItemStack) build.invoke(definition);
    }

    static boolean exists(String id) throws ReflectiveOperationException {
        return byId.invoke(null, id) != null;
    }
}
