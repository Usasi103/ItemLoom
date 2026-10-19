package dev.itemloom.probe;

import online.toraka.lootbeam.config.BeamConfig;
import online.toraka.lootbeam.data.PrefsCache;
import online.toraka.lootbeam.data.PrefsStore;
import online.toraka.lootbeam.engine.BeamEngine;
import online.toraka.lootbeam.hook.CraftEngineHook;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Real Paper entities and SQLite; does not claim client rendering coverage. */
final class BeamProbe {
    static CompletableFuture<Map<String, Object>> run(JavaPlugin probe) throws Exception {
        var result = new CompletableFuture<Map<String, Object>>();
        List<String> checks = new ArrayList<>();
        var owner = Bukkit.getPluginManager().getPlugin("ItemLoom");
        Path config =
                owner.getDataFolder().toPath().resolveSibling("LootBeam").resolve("config.yml");
        byte[] original = Files.readAllBytes(config);
        check(PrefsStore.isReady(), "SQLite ready", checks);
        check(
                Bukkit.getCommandMap().getCommand("lootbeam") != null
                        && Bukkit.getCommandMap().getCommand("beam") != null
                        && Bukkit.getCommandMap().getCommand("lb") != null,
                "legacy command aliases",
                checks);
        var loaded = PrefsStore.load(UUID.fromString("10000000-0000-0000-0000-000000000001"));
        check(!loaded.failed(), "legacy preference readable", checks);
        if (System.getProperty("beam.expectLegacy", "false").equals("true"))
            check(
                    !loaded.prefs().getBeams() && !loaded.prefs().getSounds(),
                    "old disabled preferences retained",
                    checks);
        var prefs = PrefsCache.INSTANCE.of(UUID.randomUUID());
        prefs.setBeams(false);
        prefs.setSounds(false);
        PrefsCache.INSTANCE.save(prefs);
        var location = Bukkit.getWorlds().getFirst().getSpawnLocation().add(0, 2, 0);
        location.getChunk().load();
        Item item = location.getWorld().dropItem(location, new ItemStack(Material.DIAMOND));
        item.setGravity(false);
        item.setPickupDelay(32767);
        Bukkit.getScheduler()
                .runTaskLater(
                        probe,
                        () -> {
                            try {
                                boolean ce = CraftEngineHook.isAvailable();
                                if (ce) {
                                    check(
                                            CraftEngineHook.exists(
                                                    BeamConfig.tierById("rare").itemId()),
                                            "real CE model lookup",
                                            checks);
                                    check(
                                            item.getPassengers().stream()
                                                    .anyMatch(e -> e instanceof ItemDisplay),
                                            "drop gets beam passenger",
                                            checks);
                                    ItemDisplay display =
                                            (ItemDisplay)
                                                    item.getPassengers().stream()
                                                            .filter(e -> e instanceof ItemDisplay)
                                                            .findFirst()
                                                            .orElseThrow();
                                    check(
                                            "rare"
                                                    .equals(
                                                            display.getPersistentDataContainer()
                                                                    .get(
                                                                            new NamespacedKey(
                                                                                    "lootbeam",
                                                                                    "beam"),
                                                                            PersistentDataType
                                                                                    .STRING)),
                                            "legacy PDC and tier",
                                            checks);
                                    check(!display.isPersistent(), "beam not persisted", checks);
                                } else
                                    check(
                                            item.getPassengers().isEmpty(),
                                            "no CE starts without linking CE types",
                                            checks);
                                check(
                                        !item.isCustomNameVisible(),
                                        "drop name stays hidden",
                                        checks);
                                Object before = BeamConfig.class.getMethod("conf").invoke(null);
                                int active = BeamEngine.activeCount();
                                Files.writeString(config, "enabled: [broken\n");
                                Bukkit.dispatchCommand(
                                        Bukkit.getConsoleSender(), "lootbeam reload");
                                check(
                                        before == BeamConfig.class.getMethod("conf").invoke(null)
                                                && active == BeamEngine.activeCount(),
                                        "invalid reload retains state/entities",
                                        checks);
                                Files.write(config, original);
                                Bukkit.dispatchCommand(
                                        Bukkit.getConsoleSender(), "lootbeam reload");
                                check(
                                        BeamConfig.class.getMethod("conf").invoke(null) != before,
                                        "repaired reload installed",
                                        checks);
                                item.remove();
                                BeamEngine.clearAll();
                                check(BeamEngine.activeCount() == 0, "entity cleanup", checks);
                                result.complete(
                                        Map.of(
                                                "passed",
                                                true,
                                                "craftEngine",
                                                ce,
                                                "checks",
                                                checks));
                            } catch (Throwable failure) {
                                result.completeExceptionally(failure);
                            } finally {
                                try {
                                    Files.write(config, original);
                                } catch (Exception ignored) {
                                }
                                item.remove();
                            }
                        },
                        30L);
        return result;
    }

    private static void check(boolean condition, String label, List<String> checks) {
        if (!condition) throw new AssertionError(label);
        checks.add(label);
    }
}
