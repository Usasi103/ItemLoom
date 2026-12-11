package dev.itemloom.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

final class BoundItemMailboxTest {

    @Test
    void functionalInterfaceDeliversArgumentsAndOutcome() {
        AtomicReference<String> seenDelivery = new AtomicReference<>();
        AtomicReference<UUID> seenRecipient = new AtomicReference<>();
        BoundItemMailbox mailbox =
                (deliveryId, recipient, item, sender, reason) -> {
                    seenDelivery.set(deliveryId);
                    seenRecipient.set(recipient);
                    return BoundItemMailbox.Outcome.ACCEPTED;
                };

        UUID recipient = UUID.randomUUID();
        BoundItemMailbox.Outcome outcome =
                mailbox.enqueue("delivery-1", recipient, null, "Soulbind", "return");

        assertEquals(BoundItemMailbox.Outcome.ACCEPTED, outcome);
        assertEquals("delivery-1", seenDelivery.get());
        assertEquals(recipient, seenRecipient.get());
    }
}
