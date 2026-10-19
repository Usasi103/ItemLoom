package dev.itemloom.paper.binding;

import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/** Main-thread, durable, idempotent bridge to Malkuth's internal mailbox. */
@FunctionalInterface
public interface ForeignMailbox {
    enum Outcome {
        ACCEPTED,
        REJECTED,
        UNCERTAIN
    }

    /**
     * ACCEPTED includes an identical already accepted delivery ID. REJECTED guarantees that
     * nothing was accepted; exceptions and timeouts are UNCERTAIN. Implementations must never
     * reuse the same delivery ID for different payloads, even after a restart.
     */
    Outcome enqueue(
            String deliveryId, UUID recipient, ItemStack item, String sender, String reason);
}
