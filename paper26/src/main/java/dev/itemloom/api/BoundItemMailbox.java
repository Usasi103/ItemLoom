package dev.itemloom.api;

import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/**
 * Service provider interface registered through Bukkit's {@code ServicesManager} by a mailbox
 * plugin (such as Malkuth) so ItemLoom can return misheld bound items durably without reflection.
 */
@FunctionalInterface
public interface BoundItemMailbox {

    enum Outcome {
        /** Durable delivery accepted (including idempotent replays of an accepted delivery ID). */
        ACCEPTED,
        /** Delivery definitively rejected; nothing was stored. */
        REJECTED,
        /** Delivery outcome unknown due to transient error or timeout; journal must retry. */
        UNCERTAIN
    }

    /**
     * Enqueues a bound item return on the server primary thread.
     *
     * @param deliveryId stable idempotency token that never changes for the same return record
     * @param recipient owner UUID
     * @param item single-item or stacked payload to deliver
     * @param sender display sender name
     * @param reason human-readable return reason
     */
    Outcome enqueue(
            String deliveryId, UUID recipient, ItemStack item, String sender, String reason);
}
