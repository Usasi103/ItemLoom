package dev.itemloom.paper.binding;

import dev.keystone.lang.Lang;
import dev.keystone.util.Texts;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseArmorEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** Soulbind's owned item behavior, hosted by Malkuth with no optional event bridge. */
public final class BindingModule implements Listener, AutoCloseable {
    public record ScanResult(int bound, int foreign) {}

    private final JavaPlugin plugin;
    private final ForeignReturns returns;
    private final Consumer<CommandSender> reload;
    private final Map<UUID, Long> lastDeny = new HashMap<>();
    private final Set<UUID> queued = new HashSet<>();
    private final Set<UUID> scanning = new HashSet<>();
    private volatile BindingSettings settings;
    private BukkitTask recovery;
    private boolean active;
    private boolean commandsRegistered;
    private java.util.function.Function<ItemStack, String> itemIdReader = ignored -> null;

    public BindingModule(
            JavaPlugin plugin,
            BindingSettings settings,
            Path journalDirectory,
            ForeignMailbox mailbox,
            Consumer<CommandSender> reload)
            throws IOException {
        this.plugin = plugin;
        this.settings = settings;
        this.reload = reload;
        this.returns = new ForeignReturns(plugin, journalDirectory, mailbox, this::returned);
    }

    /** Read old language files via Keystone; call before the enclosing plugin's Lang.load(). */
    public static void overlayLegacyLanguage(Path legacyDirectory) {
        Lang.overlay("soulbind.", legacyDirectory.resolve("lang").toFile(), true);
    }

    public BindingSettings settings() {
        return settings;
    }

    /** Caller installs only after the entire Malkuth ReloadTransaction commits. */
    public void install(BindingSettings candidate) {
        settings = java.util.Objects.requireNonNull(candidate);
    }

    public ForeignReturns returns() {
        return returns;
    }

    public void itemIdReader(java.util.function.Function<ItemStack, String> reader) {
        itemIdReader = java.util.Objects.requireNonNull(reader);
    }

    String itemId(ItemStack item) {
        return itemIdReader.apply(item.clone());
    }

    /** Declare routes during onEnable; no inventory scans or recovery work start here. */
    public void registerCommands() {
        if (commandsRegistered) return;
        BindingCommands.register(this, reload);
        commandsRegistered = true;
    }

    public boolean ready() {
        return active;
    }

    public void start() {
        if (active) {
            throw new IllegalStateException("Binding module already started");
        }
        active = true;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Player player : Bukkit.getOnlinePlayers()) {
            queue(player);
        }
        recovery =
                Bukkit.getScheduler()
                        .runTaskTimer(
                                plugin,
                                () -> {
                                    for (Player player : Bukkit.getOnlinePlayers()) {
                                        returns.recover(player);
                                    }
                                },
                                200L,
                                200L);
    }

    @Override
    public void close() {
        active = false;
        HandlerList.unregisterAll(this);
        if (recovery != null) {
            recovery.cancel();
        }
        queued.clear();
        lastDeny.clear();
    }

    public boolean bypass(Player player) {
        String permission = settings.bypassPermission();
        return !permission.isEmpty()
                && player.isPermissionSet(permission)
                && player.hasPermission(permission);
    }

    public ScanResult scan(Player player, boolean quiet) {
        if (!active) throw new IllegalStateException("Binding module is not ready");
        if (!scanning.add(player.getUniqueId())) {
            return new ScanResult(0, 0);
        }
        try {
            returns.recover(player);
            int bound = 0;
            int foreign = 0;
            for (int slot = 0; slot <= 40; slot++) {
                ItemStack item = player.getInventory().getItem(slot);
                if (!BindingItems.present(item)) {
                    continue;
                }
                String token = BindingItems.returnId(item);
                if (token != null) {
                    returns.recoverOrphanToken(player, slot, token);
                    continue;
                }
                try {
                    BindingItems.Acquisition acquired =
                            BindingItems.acquire(item, player, settings);
                    if (acquired.bound() > 0) {
                        player.getInventory().setItem(slot, acquired.item());
                        item = acquired.item();
                        bound += acquired.bound();
                        if (!quiet) {
                            bound(player, item);
                        }
                    }
                    if (shouldReturn(player)
                            && BindingItems.inspect(item, player.getUniqueId()).foreignOwner()
                                    != null) {
                        if (returns.begin(player, slot, item, settings)) {
                            foreign++;
                            queue(player);
                        }
                    }
                } catch (RuntimeException failure) {
                    plugin.getLogger()
                            .severe(
                                    "Cannot inspect bound inventory slot "
                                            + player.getUniqueId()
                                            + "/"
                                            + slot
                                            + ": "
                                            + failure.getMessage());
                }
            }
            return new ScanResult(bound, foreign);
        } finally {
            scanning.remove(player.getUniqueId());
        }
    }

    private boolean shouldReturn(Player player) {
        return settings.foreignAction() != BindingSettings.ForeignAction.KEEP
                && !bypass(player)
                && !(settings.foreignIgnoreCreative() && player.getGameMode() == GameMode.CREATIVE);
    }

    private void queue(Player player) {
        if (!active || !queued.add(player.getUniqueId())) {
            return;
        }
        Bukkit.getScheduler()
                .runTask(
                        plugin,
                        () -> {
                            queued.remove(player.getUniqueId());
                            if (active && player.isOnline()) {
                                scan(player, true);
                            }
                        });
    }

    @EventHandler
    public void onSlot(PlayerInventorySlotChangeEvent event) {
        Player player = event.getPlayer();
        if (scanning.contains(player.getUniqueId())) {
            return;
        }
        int slot = event.getSlot();
        if (slot < 0 || slot > 40) {
            return;
        }
        ItemStack item = event.getNewItemStack();
        ItemStack live = player.getInventory().getItem(slot);
        if (!BindingItems.present(item) || !item.equals(live)) {
            return;
        }
        try {
            BindingItems.Inspection inspection = BindingItems.inspect(item, player.getUniqueId());
            if (inspection.quarantined() || inspection.foreignOwner() != null) {
                queue(player);
                return;
            }
            if (settings.bindOnSlotChange()) {
                BindingItems.Acquisition acquired = BindingItems.acquire(item, player, settings);
                if (acquired.bound() > 0) {
                    player.getInventory().setItem(slot, acquired.item());
                    bound(player, acquired.item());
                }
            }
        } catch (RuntimeException failure) {
            plugin.getLogger().severe("Binding slot inspection failed: " + failure.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickupGuard(EntityPickupItemEvent event) {
        ItemStack item = event.getItem().getItemStack();
        Player player = event.getEntity() instanceof Player candidate ? candidate : null;
        if (locked(item)
                || settings.protectPickup()
                        && (player == null ? protectedItem(item) : denied(player, item))) {
            event.setCancelled(true);
            if (player != null) {
                deny(player, item, "deny-pickup", false);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickupBind(EntityPickupItemEvent event) {
        if (!settings.bindOnPickup() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        try {
            BindingItems.Acquisition acquired =
                    BindingItems.acquire(event.getItem().getItemStack(), player, settings);
            if (acquired.bound() > 0) {
                event.getItem().setItemStack(acquired.item());
                bound(player, acquired.item());
            }
        } catch (RuntimeException failure) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack current = event.getCurrentItem();
        ItemStack hotbar =
                event.getHotbarButton() >= 0
                        ? player.getInventory().getItem(event.getHotbarButton())
                        : null;
        if (locked(current) || locked(event.getCursor()) || locked(hotbar)) {
            event.setCancelled(true);
            return;
        }
        if (!settings.protectContainers()) {
            return;
        }
        Inventory clicked = event.getClickedInventory();
        if (clicked != null && clicked != player.getInventory() && denied(player, current)) {
            event.setCancelled(true);
            deny(player, current, "deny-take", true);
            return;
        }
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                && BindingItems.present(event.getCursor())) {
            for (ItemStack item : event.getView().getTopInventory().getContents()) {
                if (BindingItems.present(item)
                        && item.isSimilar(event.getCursor())
                        && denied(player, item)) {
                    event.setCancelled(true);
                    deny(player, item, "deny-take", true);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClickComplete(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (settings.bindOnCursor()) {
            Bukkit.getScheduler()
                    .runTask(
                            plugin,
                            () -> {
                                if (!active || !player.isOnline()) {
                                    return;
                                }
                                ItemStack cursor = player.getItemOnCursor();
                                if (BindingItems.present(cursor) && !locked(cursor)) {
                                    try {
                                        BindingItems.Acquisition acquired =
                                                BindingItems.acquire(cursor, player, settings);
                                        if (acquired.bound() > 0) {
                                            player.setItemOnCursor(acquired.item());
                                            bound(player, acquired.item());
                                        }
                                    } catch (RuntimeException failure) {
                                        plugin.getLogger()
                                                .severe(
                                                        "Binding cursor inspection failed: "
                                                                + failure.getMessage());
                                    }
                                }
                            });
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (locked(event.getOldCursor())) {
            event.setCancelled(true);
            return;
        }
        for (int slot : event.getRawSlots()) {
            ItemStack before = event.getView().getItem(slot);
            if (locked(before)
                    || settings.protectContainers()
                            && slot < event.getView().getTopInventory().getSize()
                            && denied(player, before)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (locked(event.getPlayerItem())
                || locked(event.getArmorStandItem())
                || settings.protectArmorStand()
                        && denied(event.getPlayer(), event.getArmorStandItem())) {
            event.setCancelled(true);
            deny(event.getPlayer(), event.getArmorStandItem(), "deny-armor-stand", false);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDispense(BlockDispenseArmorEvent event) {
        if (locked(event.getItem())
                || settings.protectPickup()
                        && (event.getTargetEntity() instanceof Player player
                                ? denied(player, event.getItem())
                                : protectedItem(event.getItem()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(InventoryMoveItemEvent event) {
        if (locked(event.getItem())
                || settings.blockHopperTransfer() && protectedItem(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        ItemStack item = event.getItem().getItemStack();
        if (locked(item) || settings.blockHopperPickup() && protectedItem(item)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSpawn(ItemSpawnEvent event) {
        ItemStack item = event.getEntity().getItemStack();
        if (locked(item)) {
            event.setCancelled(true);
            return;
        }
        if (settings.protectPickup()) {
            BindingItems.Owner owner = BindingItems.owner(item);
            if (owner != null) {
                event.getEntity().setOwner(owner.uuid());
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (locked(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (locked(event.getMainHandItem()) || locked(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent event) {
        if (locked(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (locked(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (locked(event.getItemInHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        // Keep the exact source, including unrelated surviving container contents, for recovery
        // after respawn. Removing a tagged container without keeping it would lose those contents.
        if (!event.getKeepInventory()) {
            for (ItemStack item : event.getDrops()) {
                if (locked(item)) {
                    event.getItemsToKeep().add(item.clone());
                }
            }
        }
        event.getDrops().removeIf(BindingModule::locked);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player
                && locked(player.getInventory().getItemInMainHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            queue(player);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        queue(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        queue(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastDeny.remove(event.getPlayer().getUniqueId());
        queued.remove(event.getPlayer().getUniqueId());
    }

    /** Quarantine is an internal transaction lock and cannot be bypassed by permissions. */
    public static boolean locked(ItemStack item) {
        if (!BindingItems.present(item)) {
            return false;
        }
        try {
            return BindingItems.inspect(item, new UUID(0, 0)).quarantined();
        } catch (RuntimeException failure) {
            return true;
        }
    }

    private static boolean protectedItem(ItemStack item) {
        if (!BindingItems.present(item)) {
            return false;
        }
        try {
            return BindingItems.inspect(item, new UUID(0, 0)).protectedItem();
        } catch (RuntimeException failure) {
            return true;
        }
    }

    private boolean denied(Player player, ItemStack item) {
        if (!BindingItems.present(item)) {
            return false;
        }
        try {
            BindingItems.Inspection result = BindingItems.inspect(item, player.getUniqueId());
            return result.quarantined()
                    || !bypass(player) && (result.malformed() || result.foreignOwner() != null);
        } catch (RuntimeException failure) {
            return true;
        }
    }

    private void deny(Player player, ItemStack item, String key, boolean gui) {
        BindingSettings.MessageMode mode = gui ? settings.denyGuiMode() : settings.denyMode();
        long now = System.currentTimeMillis();
        if (mode == BindingSettings.MessageMode.NONE
                || now - lastDeny.getOrDefault(player.getUniqueId(), 0L)
                        < settings.denyCooldownMillis()) {
            return;
        }
        lastDeny.put(player.getUniqueId(), now);
        String owner = "?";
        try {
            BindingItems.Owner foreign =
                    BindingItems.inspect(item, player.getUniqueId()).foreignOwner();
            if (foreign != null) {
                owner = foreign.name();
            }
        } catch (RuntimeException ignored) {
            // A damaged tree remains blocked; no item data is discarded to construct a message.
        }
        send(player, mode, key, owner, BindingItems.name(item));
    }

    private void bound(Player player, ItemStack item) {
        if (settings.bindNotify()) {
            send(player, settings.denyMode(), "bound-notice", BindingItems.name(item));
        }
    }

    private static void send(
            Player player, BindingSettings.MessageMode mode, String key, Object... arguments) {
        if (mode == BindingSettings.MessageMode.CHAT) {
            Lang.send(player, "soulbind." + key, arguments);
        } else if (mode == BindingSettings.MessageMode.ACTIONBAR) {
            player.sendActionBar(Texts.component(Lang.text(player, "soulbind." + key, arguments)));
        }
    }

    private void returned(Player holder, ReturnJournal.Entry entry) {
        String key =
                entry.state() == ReturnJournal.State.MAIL_PENDING
                        ? "foreign-returned"
                        : entry.action() == BindingSettings.ForeignAction.RETURN
                                        && Bukkit.getPlayer(entry.owner()) != null
                                ? "foreign-given"
                                : "foreign-dropped";
        Lang.send(
                holder,
                "soulbind." + key,
                entry.ownerName(),
                BindingItems.name(ItemStack.deserializeBytes(entry.returned())));
    }
}
