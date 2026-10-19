package dev.itemloom.paper.binding;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.bukkit.Bukkit;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Source items are durably tagged before debit. After a crash a tagged source is removed once;
 * a stable mailbox delivery ID makes acceptance retries safe. Direct/drop deliveries enter an
 * uncertain state before the first side effect and are never automatically repeated.
 */
public final class ForeignReturns {
    private final JavaPlugin plugin;
    private final ReturnJournal journal;
    private final ForeignMailbox mailbox;
    private final BiConsumer<Player, ReturnJournal.Entry> completed;
    private final Map<UUID, ReturnJournal.Entry> pending = new LinkedHashMap<>();

    public ForeignReturns(
            JavaPlugin plugin,
            Path directory,
            ForeignMailbox mailbox,
            BiConsumer<Player, ReturnJournal.Entry> completed)
            throws IOException {
        this.plugin = plugin;
        this.journal = new ReturnJournal(directory);
        this.mailbox = mailbox;
        this.completed = completed;
        for (ReturnJournal.Entry entry : journal.entries()) {
            if (entry.state() != ReturnJournal.State.COMPLETED
                    && entry.state() != ReturnJournal.State.CANCELLED) {
                pending.put(entry.id(), entry);
            }
        }
    }

    public List<ReturnJournal.Entry> pending() {
        return List.copyOf(pending.values());
    }

    public boolean begin(Player holder, int slot, ItemStack expected, BindingSettings settings) {
        requireMainThread();
        if (holder.isDead()
                || slot < 0
                || slot > 40
                || !expected.equals(holder.getInventory().getItem(slot))) {
            return false;
        }
        BindingItems.Inspection inspection = BindingItems.inspect(expected, holder.getUniqueId());
        if (inspection.quarantined() || inspection.malformed()) {
            return false;
        }
        BindingItems.Extraction extraction =
                BindingItems.extractForeign(expected, holder.getUniqueId());
        if (extraction == null) {
            return false;
        }
        ReturnJournal.Entry entry =
                new ReturnJournal.Entry(
                        UUID.randomUUID(),
                        holder.getUniqueId(),
                        slot,
                        extraction.owner().uuid(),
                        extraction.owner().name(),
                        settings.foreignAction(),
                        settings.mailSender(),
                        settings.mailReason(),
                        ReturnJournal.State.PREPARED,
                        expected.serializeAsBytes(),
                        BindingItems.present(extraction.remaining())
                                ? extraction.remaining().serializeAsBytes()
                                : null,
                        extraction.item().serializeAsBytes());
        try {
            save(entry);
            holder.getInventory()
                    .setItem(slot, BindingItems.quarantine(expected, entry.id().toString()));
            persist(holder, entry.id(), true);
            entry = save(entry.withState(ReturnJournal.State.TAGGED));
            removeSource(holder, entry, slot);
            deliver(holder, pending.get(entry.id()));
            return true;
        } catch (IOException | RuntimeException failure) {
            report(entry, failure);
            return false;
        }
    }

    /** Called on join and periodically. Offline inventories are never guessed or rewritten. */
    public void recover(Player holder) {
        requireMainThread();
        if (holder.isDead()) {
            return;
        }
        for (ReturnJournal.Entry original : new ArrayList<>(pending.values())) {
            if (!original.holder().equals(holder.getUniqueId())) {
                continue;
            }
            ReturnJournal.Entry entry = original;
            try {
                if (entry.state() == ReturnJournal.State.DELIVERY_STARTED) {
                    continue;
                }
                List<Integer> tagged = taggedSlots(holder, entry.id());
                if (tagged.size() > 1) {
                    throw new IOException(
                            "Multiple quarantined source copies; manual reconciliation required");
                }
                if (entry.state() == ReturnJournal.State.PREPARED) {
                    if (tagged.isEmpty()) {
                        save(entry.withState(ReturnJournal.State.CANCELLED));
                        continue;
                    }
                    persist(holder, entry.id(), true);
                    entry = save(entry.withState(ReturnJournal.State.TAGGED));
                }
                if (!tagged.isEmpty()) {
                    if (entry.state() != ReturnJournal.State.TAGGED) {
                        // A completed debit cannot recreate the surviving contents a second time.
                        holder.getInventory().setItem(tagged.getFirst(), null);
                        persist(holder, entry.id(), false);
                    } else {
                        removeSource(holder, entry, tagged.getFirst());
                        entry = pending.get(entry.id());
                    }
                } else if (entry.state() == ReturnJournal.State.TAGGED) {
                    // Crash between verified source save and recording REMOVED. Verify that the
                    // durable player record has no token before completing the same debit.
                    verifyDisk(holder, entry.id(), false);
                    entry = save(entry.withState(ReturnJournal.State.REMOVED));
                }
                if (entry.state() == ReturnJournal.State.REMOVED
                        || entry.state() == ReturnJournal.State.MAIL_PENDING) {
                    deliver(holder, entry);
                }
            } catch (IOException | RuntimeException failure) {
                report(entry, failure);
            }
        }
    }

    private void removeSource(Player holder, ReturnJournal.Entry entry, int slot)
            throws IOException {
        ItemStack current = holder.getInventory().getItem(slot);
        if (!entry.id().toString().equals(BindingItems.returnId(current))) {
            throw new IOException("Quarantined source changed before debit");
        }
        byte[] remaining = entry.remaining();
        holder.getInventory()
                .setItem(slot, remaining == null ? null : ItemStack.deserializeBytes(remaining));
        try {
            persist(holder, entry.id(), false);
        } catch (IOException | RuntimeException failure) {
            // No delivery has begun. Restore the lock in memory, so recovery cannot confuse a
            // failed save with a committed source debit during the same server run.
            holder.getInventory().setItem(slot, current);
            throw failure;
        }
        save(entry.withState(ReturnJournal.State.REMOVED));
    }

    private void deliver(Player holder, ReturnJournal.Entry entry) throws IOException {
        ItemStack item = ItemStack.deserializeBytes(entry.returned());
        if (entry.action() == BindingSettings.ForeignAction.RETURN) {
            entry = save(entry.withState(ReturnJournal.State.MAIL_PENDING));
            ForeignMailbox.Outcome outcome;
            try {
                outcome =
                        mailbox.enqueue(
                                "soulbind:" + entry.id(),
                                entry.owner(),
                                item.clone(),
                                entry.sender(),
                                entry.reason());
            } catch (RuntimeException failure) {
                report(entry, failure);
                return;
            }
            if (outcome == ForeignMailbox.Outcome.ACCEPTED) {
                finish(holder, entry);
                return;
            }
            if (outcome != ForeignMailbox.Outcome.REJECTED) {
                return;
            }
            // Only a guaranteed nonacceptance opens the historical online/drop fallback.
        }
        entry = save(entry.withState(ReturnJournal.State.DELIVERY_STARTED));
        Player online =
                entry.action() == BindingSettings.ForeignAction.RETURN
                        ? Bukkit.getPlayer(entry.owner())
                        : null;
        Player at = online == null ? holder : online;
        if (online == null) {
            drop(at, item, entry);
        } else {
            Map<Integer, ItemStack> leftovers = online.getInventory().addItem(item.clone());
            StoredInventoryProof.saveAndVerify(online);
            for (ItemStack remaining : leftovers.values()) {
                drop(at, remaining, entry);
            }
        }
        finish(holder, entry);
    }

    private void drop(Player at, ItemStack item, ReturnJournal.Entry entry) throws IOException {
        Item dropped = at.getWorld().dropItemNaturally(at.getLocation(), item.clone());
        if (!dropped.isValid() || dropped.isDead()) {
            throw new IOException(
                    "Bound item drop cancelled; delivery result needs reconciliation");
        }
        dropped.setOwner(entry.owner());
        dropped.setPickupDelay(20);
    }

    private void finish(Player holder, ReturnJournal.Entry entry) throws IOException {
        save(entry.withState(ReturnJournal.State.COMPLETED));
        completed.accept(holder, entry);
    }

    private ReturnJournal.Entry save(ReturnJournal.Entry entry) throws IOException {
        journal.save(entry);
        if (entry.state() == ReturnJournal.State.COMPLETED
                || entry.state() == ReturnJournal.State.CANCELLED) {
            pending.remove(entry.id());
        } else {
            pending.put(entry.id(), entry);
        }
        return entry;
    }

    /** Completed journal IDs retain tombstones; an old copied escrow item cannot be reused. */
    public void recoverOrphanToken(Player holder, int slot, String token) {
        try {
            UUID id = UUID.fromString(token);
            ReturnJournal.Entry entry = journal.read(id);
            if (entry == null || !entry.holder().equals(holder.getUniqueId())) {
                return;
            }
            if (entry.state() == ReturnJournal.State.COMPLETED) {
                holder.getInventory().setItem(slot, null);
                persist(holder, id, false);
            }
        } catch (IOException | RuntimeException failure) {
            plugin.getLogger()
                    .severe(
                            "Binding return token "
                                    + token
                                    + " requires manual reconciliation: "
                                    + failure.getMessage());
        }
    }

    private static List<Integer> taggedSlots(Player holder, UUID id) {
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot <= 40; slot++) {
            if (id.toString().equals(BindingItems.returnId(holder.getInventory().getItem(slot)))) {
                slots.add(slot);
            }
        }
        return slots;
    }

    private static void persist(Player holder, UUID id, boolean tokenExpected) throws IOException {
        StoredInventoryProof.saveAndVerify(holder);
        verifyDisk(holder, id, tokenExpected);
    }

    /** Bukkit saveData has a void result; read the persisted NBT to detect silent write failures. */
    private static void verifyDisk(Player holder, UUID id, boolean tokenExpected)
            throws IOException {
        CompoundTag data = StoredInventoryProof.read(holder);
        int tokens = tokenCount(data, id.toString(), 0);
        if (tokenExpected ? tokens != 1 : tokens != 0) {
            throw new IOException(
                    "Player inventory save did not persist binding return token state");
        }
    }

    private static int tokenCount(Tag tag, String id, int depth) throws IOException {
        if (depth > 128) {
            throw new IOException("Player NBT exceeds verification depth");
        }
        if (tag instanceof StringTag text) {
            return text.value().equals(id) ? 1 : 0;
        }
        int count = 0;
        if (tag instanceof CompoundTag compound) {
            for (Tag child : compound.values()) {
                count += tokenCount(child, id, depth + 1);
            }
        } else if (tag instanceof CollectionTag collection) {
            for (Tag child : collection) {
                count += tokenCount(child, id, depth + 1);
            }
        }
        return count;
    }

    private static void requireMainThread() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Binding returns require the server thread");
        }
    }

    private void report(ReturnJournal.Entry entry, Exception failure) {
        plugin.getLogger()
                .severe(
                        "Binding return "
                                + entry.id()
                                + " ("
                                + entry.state()
                                + ") retained for recovery: "
                                + failure.getMessage());
    }
}
