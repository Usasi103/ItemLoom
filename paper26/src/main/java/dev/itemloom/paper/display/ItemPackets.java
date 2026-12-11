package dev.itemloom.paper.display;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Rewrites item-bearing outbound packets without stream allocation on the Netty hot path. */
public final class ItemPackets {
    private ItemPackets() {}

    public static Object map(Object packet, BiFunction<ItemStack, Boolean, ItemStack> mapper) {
        return switch (packet) {
            case ClientboundContainerSetSlotPacket p ->
                    new ClientboundContainerSetSlotPacket(
                            p.getContainerId(),
                            p.getStateId(),
                            p.getSlot(),
                            mapper.apply(p.getItem(), true));
            case ClientboundContainerSetContentPacket p -> {
                List<ItemStack> source = p.items();
                List<ItemStack> mapped = new ArrayList<>(source.size());
                for (int i = 0; i < source.size(); i++) {
                    mapped.add(mapper.apply(source.get(i), true));
                }
                yield new ClientboundContainerSetContentPacket(
                        p.containerId(), p.stateId(), mapped, mapper.apply(p.carriedItem(), true));
            }
            case ClientboundSetCursorItemPacket p ->
                    new ClientboundSetCursorItemPacket(mapper.apply(p.contents(), true));
            case ClientboundSetPlayerInventoryPacket p ->
                    new ClientboundSetPlayerInventoryPacket(
                            p.slot(), mapper.apply(p.contents(), true));
            case ClientboundSetEquipmentPacket p -> {
                List<Pair<EquipmentSlot, ItemStack>> source = p.getSlots();
                List<Pair<EquipmentSlot, ItemStack>> mapped = new ArrayList<>(source.size());
                for (int i = 0; i < source.size(); i++) {
                    Pair<EquipmentSlot, ItemStack> slot = source.get(i);
                    mapped.add(Pair.of(slot.getFirst(), mapper.apply(slot.getSecond(), false)));
                }
                yield new ClientboundSetEquipmentPacket(p.getEntity(), mapped);
            }
            case ClientboundSetEntityDataPacket p -> {
                List<SynchedEntityData.DataValue<?>> source = p.packedItems();
                List<SynchedEntityData.DataValue<?>> mapped = new ArrayList<>(source.size());
                for (int i = 0; i < source.size(); i++) {
                    mapped.add(mappedValue(source.get(i), mapper));
                }
                yield new ClientboundSetEntityDataPacket(p.id(), mapped);
            }
            case ClientboundBundlePacket p -> {
                var children = new ArrayList<Packet<? super ClientGamePacketListener>>();
                for (var child : p.subPackets()) {
                    children.add(mappedPacket(child, mapper));
                }
                yield new ClientboundBundlePacket(children);
            }
            default -> packet;
        };
    }

    @SuppressWarnings("unchecked")
    private static Packet<? super ClientGamePacketListener> mappedPacket(
            Object packet, BiFunction<ItemStack, Boolean, ItemStack> mapper) {
        return (Packet<? super ClientGamePacketListener>) map(packet, mapper);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static SynchedEntityData.DataValue<?> mappedValue(
            SynchedEntityData.DataValue<?> value,
            BiFunction<ItemStack, Boolean, ItemStack> mapper) {
        if (!(value.value() instanceof ItemStack item)) {
            return value;
        }
        return new SynchedEntityData.DataValue(
                value.id(), value.serializer(), mapper.apply(item, false));
    }

    public static boolean any(Object packet, BiPredicate<ItemStack, Boolean> test) {
        switch (packet) {
            case ClientboundContainerSetSlotPacket p -> {
                return test.test(p.getItem(), true);
            }
            case ClientboundContainerSetContentPacket p -> {
                List<ItemStack> items = p.items();
                for (int i = 0; i < items.size(); i++) {
                    if (test.test(items.get(i), true)) {
                        return true;
                    }
                }
                return test.test(p.carriedItem(), true);
            }
            case ClientboundSetCursorItemPacket p -> {
                return test.test(p.contents(), true);
            }
            case ClientboundSetPlayerInventoryPacket p -> {
                return test.test(p.contents(), true);
            }
            case ClientboundSetEquipmentPacket p -> {
                List<Pair<EquipmentSlot, ItemStack>> slots = p.getSlots();
                for (int i = 0; i < slots.size(); i++) {
                    if (test.test(slots.get(i).getSecond(), false)) {
                        return true;
                    }
                }
            }
            case ClientboundSetEntityDataPacket p -> {
                List<SynchedEntityData.DataValue<?>> values = p.packedItems();
                for (int i = 0; i < values.size(); i++) {
                    if (values.get(i).value() instanceof ItemStack item && test.test(item, false)) {
                        return true;
                    }
                }
            }
            case ClientboundBundlePacket p -> {
                for (var child : p.subPackets()) {
                    if (any(child, test)) {
                        return true;
                    }
                }
            }
            default -> {}
        }
        return false;
    }
}
