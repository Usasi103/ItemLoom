package online.toraka.lootbeam.engine;

import dev.keystone.Keystone;
import dev.keystone.event.Events;
import dev.keystone.task.Task;
import dev.keystone.task.Tasks;

import online.toraka.lootbeam.Log;
import online.toraka.lootbeam.config.BeamConfig;
import online.toraka.lootbeam.data.PlayerPrefs;
import online.toraka.lootbeam.data.PrefsCache;
import online.toraka.lootbeam.hook.CraftEngineHook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Manages loot beam spawning, per-player distance visibility, rotation interpolation, and cleanup.
 *
 * <p>Every dropped item receives its own non-persistent {@code ItemDisplay} passenger (no chunk
 * persistence, no cap, and no item custom-name mutations), hidden by default and selectively shown
 * to nearby players with beams enabled.
 */
public final class BeamEngine {

    /** PDC diagnostic tag recording the tier ID on beam display entities. */
    @SuppressWarnings("deprecation")
    private static final NamespacedKey MARKER_KEY = new NamespacedKey("lootbeam", "beam");

    /** Extra show-distance margin beyond client view-distance so beams appear smoothly on approach. */
    static final double SEND_MARGIN = 16.0;

    /** Hysteresis margin before hiding a visible beam to avoid boundary packet churn. */
    static final double HIDE_MARGIN = 8.0;

    /** Visibility refresh and fallback cleanup period in ticks. */
    private static final long TICK_PERIOD = 10L;

    /** Delays attachment by one tick because {@code ItemSpawnEvent} fires before entity registration. */
    private static final long ATTACH_DELAY_TICKS = 1L;

    /** Per-tick deduplication radius squared so a drop pile plays at most one chime per tier. */
    private static final double CHIME_RADIUS_SQ = 2.5 * 2.5;

    /** Lifetime of temporary beams spawned by {@code /lootbeam test}. */
    private static final long TEST_LIFETIME_MS = 15_000L;

    static final class Beam {
        final ItemDisplay display;

        /** Host dropped item, or {@code null} for standalone test beams (re-parented on item merge). */
        Item host;

        final Tier tier;

        /** Expiry timestamp for test beams; item-attached beams use {@link Long#MAX_VALUE}. */
        final long expireAt;

        double rotationRadians = 0.0;

        Beam(ItemDisplay display, Item host, Tier tier, long expireAt) {
            this.display = display;
            this.host = host;
            this.tier = tier;
            this.expireAt = expireAt;
        }
    }

    /** Chimes already played during the current tick for pile deduplication. */
    private record Chime(UUID worldId, double x, double y, double z, int tier) {}

    /** Host item UUID to active beam mapping for O(1) cleanup on pickup or despawn. */
    private static final HashMap<UUID, Beam> byHost = new HashMap<>();

    /** Active beam set for O(1) removal and periodic visibility updates. */
    private static final LinkedHashSet<Beam> all = new LinkedHashSet<>();

    private static final List<Chime> chimes = new ArrayList<>();
    private static int chimeTick = Integer.MIN_VALUE;

    private static Task task;
    private static Task rotationTask;

    private static long totalSpawned = 0L;

    /** Tier IDs whose CraftEngine item failed to build (warned once per reload). */
    private static final HashSet<String> missingTiers = new HashSet<>();

    private BeamEngine() {}

    public static void listen() {
        Events.listen(ItemSpawnEvent.class, EventPriority.MONITOR, true, BeamEngine::onSpawn);
        Events.listen(
                EntityPickupItemEvent.class,
                EventPriority.MONITOR,
                true,
                event -> removeByHost(event.getItem().getUniqueId()));
        Events.listen(
                ItemDespawnEvent.class,
                EventPriority.MONITOR,
                true,
                event -> removeByHost(event.getEntity().getUniqueId()));
        Events.listen(ItemMergeEvent.class, EventPriority.MONITOR, true, BeamEngine::onMerge);
        Events.listen(EntitiesLoadEvent.class, BeamEngine::onEntitiesLoad);
    }

    public static long totalSpawned() {
        return totalSpawned;
    }

    public static int activeCount() {
        return all.size();
    }

    /** Clears existing beams, rebuilds beams for loaded drops, and starts periodic tasks. */
    public static void start() {
        stop();
        task = Tasks.timer(0L, TICK_PERIOD, () -> tick());
        if (BeamConfig.rotationEnabled()) {
            rotationTask = Tasks.timer(0L, BeamConfig.rotationUpdateTicks(), () -> rotate());
        }
        attachLoaded();
    }

    public static void stop() {
        if (task != null) {
            task.cancel();
        }
        task = null;
        if (rotationTask != null) {
            rotationTask.cancel();
        }
        rotationTask = null;
        clearAll();
    }

    /** Removes all active beams on disable, reload, or master toggle off. */
    public static void clearAll() {
        for (Beam beam : List.copyOf(all)) {
            remove(beam);
        }
        all.clear();
        byHost.clear();
    }

    // ---- spawning ----

    static void onSpawn(ItemSpawnEvent event) {
        if (!BeamConfig.enabled() || !CraftEngineHook.isAvailable()) {
            return;
        }
        Item item = event.getEntity();
        // Skip beam carrier items themselves so dropped preview items never spawn nested beams.
        if (isCarrier(item.getItemStack())) {
            return;
        }
        if (!BeamConfig.worldEnabled(item.getWorld().getName())) {
            return;
        }
        UUID hostId = item.getUniqueId();
        Tasks.later(
                ATTACH_DELAY_TICKS,
                () -> {
                    if (Bukkit.getEntity(hostId) instanceof Item spawned) {
                        attach(spawned, true);
                    }
                });
    }

    /** Re-attaches silent beams when chunks reload with surviving dropped items. */
    static void onEntitiesLoad(EntitiesLoadEvent event) {
        List<UUID> items = new ArrayList<>();
        for (Entity entity : event.getEntities()) {
            if (entity instanceof Item) {
                items.add(entity.getUniqueId());
            }
        }
        if (items.isEmpty()) {
            return;
        }
        Tasks.later(
                ATTACH_DELAY_TICKS,
                () -> {
                    for (UUID id : items) {
                        if (Bukkit.getEntity(id) instanceof Item item) {
                            attach(item, false);
                        }
                    }
                });
    }

    /** Attaches silent beams to all currently loaded dropped items across worlds. */
    public static void attachLoaded() {
        if (!BeamConfig.enabled() || !CraftEngineHook.isAvailable()) {
            return;
        }
        for (World world : Bukkit.getWorlds()) {
            if (!BeamConfig.worldEnabled(world.getName())) {
                continue;
            }
            for (Item item : world.getEntitiesByClass(Item.class)) {
                attach(item, false);
            }
        }
    }

    /**
     * Attaches a beam to {@code item} if none exists yet.
     *
     * @param chime true for fresh drops; false for chunk load, startup, or reload backfills
     */
    private static void attach(Item item, boolean chime) {
        if (!BeamConfig.enabled() || !CraftEngineHook.isAvailable()) {
            return;
        }
        if (!item.isValid()) {
            return;
        }
        // Evict stale beam entry if the chunk reloaded a new Item instance with the same UUID.
        Beam existing = byHost.get(item.getUniqueId());
        if (existing != null) {
            if (existing.host.isValid() && existing.display.isValid()) {
                return;
            }
            remove(existing);
        }
        if (!BeamConfig.worldEnabled(item.getWorld().getName())) {
            return;
        }
        if (isCarrier(item.getItemStack())) {
            return;
        }
        Tier tier = TierResolver.resolve(item.getItemStack());
        ItemStack stack = beamItem(tier);
        if (stack == null) {
            return;
        }
        Location loc = item.getLocation();
        ItemDisplay display = create(item.getWorld(), loc, stack, tier);
        // Mount as passenger so clients track item position without server position packets.
        try {
            item.addPassenger(display);
        } catch (RuntimeException ignored) {
            // The host may have been removed in the same tick; the next tick drops the beam.
        }
        Beam beam = new Beam(display, item, tier, Long.MAX_VALUE);
        byHost.put(item.getUniqueId(), beam);
        all.add(beam);
        totalSpawned++;
        refresh(beam);
        if (chime) {
            chime(loc, tier);
        }
    }

    /** Excludes beam carrier items by both CraftEngine ID and item_model component. */
    public static boolean isCarrier(ItemStack item) {
        if (BeamConfig.isCarrierId(CraftEngineHook.itemId(item))) {
            return true;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        return meta.hasItemModel()
                && BeamConfig.isCarrierId(
                        meta.getItemModel() != null ? meta.getItemModel().toString() : null);
    }

    /** Spawns a beam display entity with shared parameters for live drops and test commands. */
    private static ItemDisplay create(World world, Location loc, ItemStack stack, Tier tier) {
        return world.spawn(
                loc,
                ItemDisplay.class,
                d -> {
                    d.setItemStack(stack);
                    // Spawn hidden by default so distant players never receive entity spawn
                    // packets.
                    // Per-player visibility is granted immediately afterward in refresh.
                    d.setVisibleByDefault(false);
                    // Rotate around world Y axis; FIXED billboard preserves thin-plane beam
                    // profile.
                    // Side-angle narrowing is intentional for the beam model.
                    d.setBillboard(Display.Billboard.FIXED);
                    // Zero pitch/yaw so test commands never tilt the beam with the player's look
                    // direction.
                    d.setRotation(0f, 0f);
                    // Use raw model scale; ground offset is applied in transformation below.
                    // Avoid stacking display.ground's extra 4.25/16 translation.
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setInterpolationDuration(
                            BeamConfig.rotationEnabled()
                                    ? (int) BeamConfig.rotationUpdateTicks()
                                    : 0);
                    d.setBrightness(
                            new Display.Brightness(
                                    BeamConfig.brightnessBlock(), BeamConfig.brightnessSky()));
                    d.setViewRange(BeamConfig.viewRange());
                    // Model origin sits at (8,8,8) with ring at y=-8; lift by 1 block so ring sits
                    // on ground.
                    // Without this offset the ring clips underground.
                    d.setTransformation(
                            new Transformation(
                                    new Vector3f(0f, BeamConfig.yOffset(), 0f),
                                    new AxisAngle4f(),
                                    new Vector3f(1f, 1f, 1f),
                                    new AxisAngle4f()));
                    // Non-persistent so crashes leave zero orphaned display entities in chunk
                    // files.
                    d.setPersistent(false);
                    d.getPersistentDataContainer()
                            .set(MARKER_KEY, PersistentDataType.STRING, tier.id());
                });
    }

    /** Clears missing-item warnings after CraftEngine reload and backfills unattached drops. */
    public static void onCeReload() {
        missingTiers.clear();
        attachLoaded();
    }

    private static ItemStack beamItem(Tier tier) {
        ItemStack stack = CraftEngineHook.buildItem(tier.itemId());
        if (stack == null && missingTiers.add(tier.id())) {
            // Warn once per tier to avoid log spam on servers without the CraftEngine pack.
            Log.info(
                    "档位 '"
                            + tier.id()
                            + "' 的光柱物品 '"
                            + tier.itemId()
                            + "' 当前不在 CraftEngine 里, 这一档暂不生成 (CE 包加载后自动恢复).");
        }
        return stack;
    }

    /** Advances target rotation angle periodically for smooth client-side interpolation. */
    private static void rotate() {
        double step =
                Math.PI * 2.0 * BeamConfig.rotationUpdateTicks() / BeamConfig.rotationPeriodTicks();
        for (Beam beam : all) {
            if (!beam.display.isValid()) {
                continue;
            }
            beam.rotationRadians = (beam.rotationRadians + step) % (Math.PI * 2.0);
            Transformation transform = beam.display.getTransformation();
            transform
                    .getLeftRotation()
                    .set(new Quaternionf().rotationY((float) beam.rotationRadians));
            beam.display.setTransformation(transform);
            // Reset interpolation delay each step so subsequent angle transitions stay smooth.
            beam.display.setInterpolationDelay(0);
        }
    }

    // ---- cleanup ----

    /**
     * Handles {@link ItemMergeEvent}: recycles the consumed stack's beam, or transfers it to the
     * surviving stack if the survivor does not have one yet.
     */
    static void onMerge(ItemMergeEvent event) {
        Beam dying = byHost.remove(event.getEntity().getUniqueId());
        if (dying == null) {
            return;
        }
        Item target = event.getTarget();
        if (byHost.containsKey(target.getUniqueId())) {
            remove(dying);
            return;
        }
        dying.host = target;
        byHost.put(target.getUniqueId(), dying);
        // addPassenger detaches from the dying item before mounting onto the survivor.
        try {
            target.addPassenger(dying.display);
        } catch (RuntimeException ignored) {
            // The target may be gone as well.
        }
    }

    private static void removeByHost(UUID hostId) {
        Beam beam = byHost.get(hostId);
        if (beam != null) {
            remove(beam);
        }
    }

    /** Removes the beam display entity; Paper clears per-player visibility tracking automatically. */
    private static void remove(Beam beam) {
        all.remove(beam);
        if (beam.host != null) {
            byHost.remove(beam.host.getUniqueId(), beam);
        }
        try {
            beam.display.remove();
        } catch (RuntimeException ignored) {
            // Already gone.
        }
    }

    /** Periodic maintenance: reaps invalid/expired beams and refreshes per-player visibility. */
    private static void tick() {
        if (all.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        List<Beam> dead = new ArrayList<>();
        for (Beam beam : all) {
            Item host = beam.host;
            boolean hostGone = host != null && !host.isValid();
            if (now >= beam.expireAt || hostGone || !beam.display.isValid()) {
                dead.add(beam);
            }
        }
        for (Beam beam : dead) {
            remove(beam);
        }
        Map<World, List<Viewer>> viewers = new HashMap<>();
        for (Beam beam : all) {
            List<Viewer> inWorld =
                    viewers.computeIfAbsent(beam.display.getWorld(), BeamEngine::viewers);
            Location at = beam.display.getLocation();
            for (Viewer viewer : inWorld) {
                update(viewer, beam, at);
            }
        }
    }

    // ---- visibility & chime ----

    /** Per-pass player snapshot avoiding repeated location and preference lookups per beam. */
    private record Viewer(Player player, Location location, boolean beamsOn) {}

    private static List<Viewer> viewers(World world) {
        List<Viewer> list = new ArrayList<>();
        for (Player player : world.getPlayers()) {
            list.add(new Viewer(player, player.getLocation(), beamsOn(player)));
        }
        return list;
    }

    /** Immediately reveals a newly spawned beam to eligible nearby players. */
    private static void refresh(Beam beam) {
        Location at = beam.display.getLocation();
        for (Viewer viewer : viewers(beam.display.getWorld())) {
            update(viewer, beam, at);
        }
    }

    /** Re-evaluates all active beams for a player after toggling preferences or async preload. */
    public static void refresh(Player player) {
        Viewer viewer = new Viewer(player, player.getLocation(), beamsOn(player));
        for (Beam beam : all) {
            if (!beam.display.isValid()) {
                continue;
            }
            if (beam.display.getWorld().equals(player.getWorld())) {
                update(viewer, beam, beam.display.getLocation());
            } else {
                setVisible(player, beam, false);
            }
        }
    }

    /** Shows beam within view-distance + {@link #SEND_MARGIN}; hides beyond + {@link #HIDE_MARGIN}. */
    private static void update(Viewer viewer, Beam beam, Location at) {
        boolean shown = viewer.player().canSee(beam.display);
        double reach = BeamConfig.viewDistance() + SEND_MARGIN + (shown ? HIDE_MARGIN : 0.0);
        boolean wanted = viewer.beamsOn() && viewer.location().distanceSquared(at) <= reach * reach;
        if (wanted != shown) {
            setVisible(viewer.player(), beam, wanted);
        }
    }

    private static void setVisible(Player player, Beam beam, boolean visible) {
        Plugin plugin = Keystone.plugin();
        try {
            if (visible) {
                player.showEntity(plugin, beam.display);
            } else if (player.canSee(beam.display)) {
                player.hideEntity(plugin, beam.display);
            }
        } catch (RuntimeException ignored) {
            // Keep going for the other beams and players.
        }
    }

    /** Defaults to enabled while async preference preload is still pending ({@code null}). */
    private static boolean beamsOn(Player player) {
        PlayerPrefs prefs = PrefsCache.INSTANCE.peek(player.getUniqueId());
        return prefs == null || prefs.getBeams();
    }

    /**
     * Plays a per-player drop chime deduplicated within {@link #CHIME_RADIUS_SQ} per tick so drop
     * piles play at most once per tier for players with beams and sounds enabled.
     */
    private static void chime(Location loc, Tier tier) {
        if (!BeamConfig.soundEnabled() || tier.sound().isBlank()) {
            return;
        }
        World world = loc.getWorld();
        if (world == null) {
            return;
        }
        int tick = Bukkit.getCurrentTick();
        if (tick != chimeTick) {
            chimeTick = tick;
            chimes.clear();
        }
        for (Chime played : chimes) {
            double dx = played.x() - loc.getX();
            double dy = played.y() - loc.getY();
            double dz = played.z() - loc.getZ();
            if (played.worldId().equals(world.getUID())
                    && played.tier() >= tier.ordinal()
                    && dx * dx + dy * dy + dz * dz <= CHIME_RADIUS_SQ) {
                return;
            }
        }
        chimes.add(new Chime(world.getUID(), loc.getX(), loc.getY(), loc.getZ(), tier.ordinal()));
        double range = BeamConfig.viewDistance();
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distanceSquared(loc) > range * range) {
                continue;
            }
            PlayerPrefs prefs = PrefsCache.INSTANCE.peek(player.getUniqueId());
            if (prefs != null && (!prefs.getBeams() || !prefs.getSounds())) {
                continue;
            }
            try {
                player.playSound(
                        loc,
                        tier.sound(),
                        SoundCategory.PLAYERS,
                        BeamConfig.soundVolume(),
                        BeamConfig.soundPitch());
            } catch (RuntimeException ignored) {
                // An invalid sound id must not stop the beam.
            }
        }
    }

    /** Spawns a temporary 15-second beam at the player's feet for {@code /lootbeam test <tier>}. */
    public static boolean test(Player player, Tier tier) {
        ItemStack stack = beamItem(tier);
        if (stack == null) {
            return false;
        }
        Location loc = player.getLocation();
        ItemDisplay display = create(player.getWorld(), loc, stack, tier);
        Beam beam = new Beam(display, null, tier, System.currentTimeMillis() + TEST_LIFETIME_MS);
        all.add(beam);
        refresh(beam);
        chime(loc, tier);
        return true;
    }
}
