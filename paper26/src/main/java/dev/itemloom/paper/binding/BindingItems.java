package dev.itemloom.paper.binding;

import dev.keystone.util.Texts;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** The retained ownership contract and bounded traversal of real container components. */
public final class BindingItems {
    public static final NamespacedKey OWNER = new NamespacedKey("torakasoulbind", "owner");
    public static final NamespacedKey OWNER_NAME =
            new NamespacedKey("torakasoulbind", "owner_name");
    public static final NamespacedKey RETURN_ID = new NamespacedKey("malkuth", "binding_return");

    public record Owner(UUID uuid, String name) {}

    public record Inspection(
            boolean protectedItem, Owner foreignOwner, boolean malformed, boolean quarantined) {}

    public record Acquisition(ItemStack item, int bound) {}

    public record Extraction(ItemStack remaining, ItemStack item, Owner owner) {}

    private BindingItems() {}

    public static boolean present(ItemStack item) {
        return item != null && !item.getType().isAir() && item.getAmount() > 0;
    }

    public static boolean bound(ItemStack item) {
        return present(item) && item.getPersistentDataContainer().has(OWNER);
    }

    /** Malformed ownership is retained and protected, never rebound to the holder. */
    public static Owner owner(ItemStack item) {
        if (!bound(item)) {
            return null;
        }
        String raw = item.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING);
        if (raw == null) {
            return null;
        }
        try {
            UUID uuid = UUID.fromString(raw);
            String name =
                    item.getPersistentDataContainer().get(OWNER_NAME, PersistentDataType.STRING);
            return new Owner(
                    uuid, name == null || name.isBlank() ? uuid.toString().substring(0, 8) : name);
        } catch (IllegalArgumentException failure) {
            return null;
        }
    }

    public static String returnId(ItemStack item) {
        if (!present(item)) {
            return null;
        }
        return item.getPersistentDataContainer().get(RETURN_ID, PersistentDataType.STRING);
    }

    public static ItemStack quarantine(ItemStack item, String id) {
        ItemStack result = item.clone();
        result.editMeta(
                meta ->
                        meta.getPersistentDataContainer()
                                .set(RETURN_ID, PersistentDataType.STRING, id));
        return result;
    }

    public static ItemStack bind(
            ItemStack original, OfflinePlayer player, BindingSettings settings) {
        ItemStack item = original.clone();
        String name =
                player.getName() == null
                        ? player.getUniqueId().toString().substring(0, 8)
                        : player.getName();
        item.editMeta(
                meta -> {
                    stripLore(meta, settings.loreLine());
                    meta.getPersistentDataContainer()
                            .set(OWNER, PersistentDataType.STRING, player.getUniqueId().toString());
                    meta.getPersistentDataContainer()
                            .set(OWNER_NAME, PersistentDataType.STRING, name);
                    if (settings.loreEnabled() && !settings.loreLine().isBlank()) {
                        List<Component> lore =
                                meta.lore() == null
                                        ? new ArrayList<>()
                                        : new ArrayList<>(meta.lore());
                        lore.add(
                                Texts.component(settings.loreLine().replace("{player}", name))
                                        .decoration(TextDecoration.ITALIC, false));
                        meta.lore(lore);
                    }
                });
        return item;
    }

    public static ItemStack unbind(ItemStack original, BindingSettings settings) {
        ItemStack item = original.clone();
        item.editMeta(
                meta -> {
                    stripLore(meta, settings.loreLine());
                    meta.getPersistentDataContainer().remove(OWNER);
                    meta.getPersistentDataContainer().remove(OWNER_NAME);
                });
        return item;
    }

    public static List<String> markedBy(ItemStack item, BindingSettings settings) {
        if (!present(item)) {
            return List.of();
        }
        List<String> result = new ArrayList<>(3);
        ItemMeta meta = item.getItemMeta();
        if (settings.detectLore()
                && meta.lore() != null
                && meta.lore().stream()
                        .map(BindingItems::plain)
                        .anyMatch(s -> contains(s, settings.markers()))) {
            result.add("lore");
        }
        if (settings.detectName() && contains(plain(item.effectiveName()), settings.markers())) {
            result.add("name");
        }
        CustomData data = CraftItemStack.asNMSCopy(item).get(DataComponents.CUSTOM_DATA);
        if (settings.detectNbt()
                && data != null
                && tagContains(data.copyTag(), settings.markers(), new Budget(), 0)) {
            result.add("nbt");
        }
        return List.copyOf(result);
    }

    public static String customData(ItemStack item) {
        CustomData data = CraftItemStack.asNMSCopy(item).get(DataComponents.CUSTOM_DATA);
        return data == null ? "" : data.copyTag().toString();
    }

    public static String name(ItemStack item) {
        return present(item) ? plain(item.effectiveName()) : "?";
    }

    public static String plain(Component value) {
        return PlainTextComponentSerializer.plainText().serialize(value);
    }

    private static boolean contains(String text, List<String> words) {
        return words.stream().anyMatch(text::contains);
    }

    private static boolean tagContains(Tag tag, List<String> words, Budget budget, int depth) {
        budget.tag(depth);
        if (tag instanceof CompoundTag compound) {
            for (var entry : compound.entrySet()) {
                if (contains(entry.getKey(), words)
                        || tagContains(entry.getValue(), words, budget, depth + 1)) {
                    return true;
                }
            }
        } else if (tag instanceof CollectionTag collection) {
            for (Tag child : collection) {
                if (tagContains(child, words, budget, depth + 1)) {
                    return true;
                }
            }
        } else if (tag instanceof StringTag text) {
            return contains(text.value(), words);
        } else {
            return contains(tag.toString(), words);
        }
        return false;
    }

    private static void stripLore(ItemMeta meta, String template) {
        List<Component> lines = meta.lore();
        if (lines == null || template.isBlank()) {
            return;
        }
        String name = meta.getPersistentDataContainer().get(OWNER_NAME, PersistentDataType.STRING);
        String exact =
                plain(Texts.component(template.replace("{player}", name == null ? "" : name)));
        int at = template.indexOf("{player}");
        String prefix = at < 0 ? "" : plain(Texts.component(template.substring(0, at))).strip();
        List<Component> kept =
                lines.stream()
                        .filter(
                                line -> {
                                    String text = plain(line);
                                    return !text.equals(exact)
                                            && (prefix.isEmpty()
                                                    || !text.strip().startsWith(prefix));
                                })
                        .toList();
        if (kept.size() != lines.size()) {
            meta.lore(kept.isEmpty() ? null : kept);
        }
    }

    public static Inspection inspect(ItemStack item, UUID viewer) {
        Inspection[] result = {new Inspection(false, null, false, false)};
        walk(
                item,
                node -> {
                    Inspection previous = result[0];
                    Owner owner = owner(node);
                    boolean hasOwner = bound(node);
                    boolean foreign = owner != null && !owner.uuid().equals(viewer);
                    result[0] =
                            new Inspection(
                                    previous.protectedItem() || hasOwner,
                                    previous.foreignOwner() != null
                                            ? previous.foreignOwner()
                                            : foreign ? owner : null,
                                    previous.malformed() || hasOwner && owner == null,
                                    previous.quarantined()
                                            || node.getPersistentDataContainer().has(RETURN_ID));
                    return node;
                },
                new Budget(),
                0);
        return result[0];
    }

    /** Every newly acquired nested item binds to the holder, except foreign-owned subtrees. */
    public static Acquisition acquire(
            ItemStack original, OfflinePlayer player, BindingSettings settings) {
        int[] count = {0};
        ItemStack result = acquire(original, player, settings, count, new Budget(), 0);
        return new Acquisition(result, count[0]);
    }

    private static ItemStack acquire(
            ItemStack item,
            OfflinePlayer player,
            BindingSettings settings,
            int[] count,
            Budget budget,
            int depth) {
        if (!present(item)) {
            return item;
        }
        budget.item(depth);
        Owner owner = owner(item);
        if (bound(item) && (owner == null || !owner.uuid().equals(player.getUniqueId()))
                || returnId(item) != null) {
            return item.clone();
        }
        ItemStack result = item.clone();
        if (!bound(result) && !markedBy(result, settings).isEmpty()) {
            result = bind(result, player, settings);
            count[0]++;
        }
        return children(
                result, child -> acquire(child, player, settings, count, budget, depth + 1));
    }

    /** Removes only one foreign subtree. Other owners' contents and the holder's container stay. */
    public static Extraction extractForeign(ItemStack original, UUID holder) {
        Extraction[] found = {null};
        ItemStack remaining = extract(original, holder, found, new Budget(), 0);
        return found[0] == null
                ? null
                : new Extraction(remaining, found[0].item(), found[0].owner());
    }

    private static ItemStack extract(
            ItemStack item, UUID holder, Extraction[] found, Budget budget, int depth) {
        if (!present(item)) {
            return item;
        }
        budget.item(depth);
        Owner owner = owner(item);
        if (found[0] == null && owner != null && !owner.uuid().equals(holder)) {
            found[0] = new Extraction(null, item.clone(), owner);
            return null;
        }
        if (bound(item) && owner == null || found[0] != null) {
            return item.clone();
        }
        return children(item.clone(), child -> extract(child, holder, found, budget, depth + 1));
    }

    private static ItemStack walk(
            ItemStack item, UnaryOperator<ItemStack> visitor, Budget budget, int depth) {
        if (!present(item)) {
            return item;
        }
        budget.item(depth);
        return children(visitor.apply(item), child -> walk(child, visitor, budget, depth + 1));
    }

    /** Rebuilds only changed components and preserves original container slots. */
    private static ItemStack children(ItemStack item, UnaryOperator<ItemStack> visit) {
        net.minecraft.world.item.ItemStack nms = CraftItemStack.asNMSCopy(item);
        ItemContainerContents container = nms.get(DataComponents.CONTAINER);
        boolean changed = false;
        if (container != null) {
            List<net.minecraft.world.item.ItemStack> before =
                    container.allItemsCopyStream().toList();
            List<net.minecraft.world.item.ItemStack> after = new ArrayList<>();
            for (net.minecraft.world.item.ItemStack child : before) {
                ItemStack bukkit = CraftItemStack.asBukkitCopy(child);
                ItemStack edited = present(bukkit) ? visit.apply(bukkit) : bukkit;
                changed |= !java.util.Objects.equals(bukkit, edited);
                after.add(
                        present(edited)
                                ? CraftItemStack.asNMSCopy(edited)
                                : net.minecraft.world.item.ItemStack.EMPTY);
            }
            if (changed) {
                nms.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(after));
            }
        }
        BundleContents bundle = nms.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            boolean bundleChanged = false;
            List<ItemStackTemplate> after = new ArrayList<>();
            for (net.minecraft.world.item.ItemStack child : bundle.itemCopyStream().toList()) {
                ItemStack bukkit = CraftItemStack.asBukkitCopy(child);
                ItemStack edited = visit.apply(bukkit);
                bundleChanged |= !java.util.Objects.equals(bukkit, edited);
                if (present(edited)) {
                    after.add(
                            ItemStackTemplate.fromNonEmptyStack(CraftItemStack.asNMSCopy(edited)));
                }
            }
            if (bundleChanged) {
                nms.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(after));
                changed = true;
            }
        }
        return changed ? CraftItemStack.asBukkitCopy(nms) : item;
    }

    private static final class Budget {
        private int items;
        private int tags;

        void item(int depth) {
            if (depth > 16 || ++items > 1024) {
                throw new IllegalArgumentException("Binding container exceeds inspection limits");
            }
        }

        void tag(int depth) {
            if (depth > 48 || ++tags > 65_536) {
                throw new IllegalArgumentException("Binding NBT exceeds inspection limits");
            }
        }
    }
}
