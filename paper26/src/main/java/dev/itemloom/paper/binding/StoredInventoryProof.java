package dev.itemloom.paper.binding;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueOutput;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

/** Paper 26.2 inventory persistence proof, including armor/offhand and player PDC receipts. */
public final class StoredInventoryProof {
    private static final List<String> FIELDS = List.of("Inventory", "equipment", "BukkitValues");

    private StoredInventoryProof() {}

    /**
     * Throws when Paper's void saveData silently failed, or a save listener changed the expected
     * inventory. Call only after mutation on the primary thread, before recording confirmation.
     * Cursor items are not persistent inventory and must not be used as a durable source.
     */
    public static void saveAndVerify(Player player) throws IOException {
        requirePrimaryThread();
        ServerPlayer handle = ((CraftPlayer) player).getHandle();
        ProblemReporter.Collector problems = new ProblemReporter.Collector();
        TagValueOutput output = TagValueOutput.createWithContext(problems, handle.registryAccess());
        handle.saveWithoutId(output);
        if (!problems.isEmpty()) {
            throw new IOException(
                    "Cannot serialize inventory persistence proof: " + problems.getReport());
        }
        CompoundTag expected = output.buildResult();
        player.saveData();
        CompoundTag persisted = read(player);
        for (String key : FIELDS) {
            if (!Objects.equals(expected.get(key), persisted.get(key))) {
                throw new IOException(
                        "Player " + player.getUniqueId() + " save did not persist " + key);
            }
        }
    }

    public static CompoundTag read(Player player) throws IOException {
        requirePrimaryThread();
        CraftServer server = (CraftServer) Bukkit.getServer();
        Path file =
                server.getHandle()
                        .playerIo
                        .getPlayerDir()
                        .toPath()
                        .resolve(player.getUniqueId() + ".dat");
        return NbtIo.readCompressed(file, NbtAccounter.create(16 * 1024 * 1024));
    }

    private static void requirePrimaryThread() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Inventory persistence requires the server thread");
        }
    }
}
