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
 * 光柱的生成、可见性与回收。
 *
 * <h2>每件掉落物一根</h2>
 *
 * 用户 2026-10-03 决定：地上的每件物品都显示自己的光柱，只是离远了不显示。所以这里不合并同一堆掉落、不设区域上限、不按时间提前回收、低 TPS 也不收紧：
 * 光柱跟着掉落物活，物品被捡走、消失或卸载时才回收。区块重新加载、插件启动与 {@code /lootbeam reload} 时，给当时已在地上的物品补上光柱。
 *
 * <h2>离远了不显示</h2>
 *
 * 两层：Display 的 {@code view_range} 让客户端在 view-distance 外不画；服务端另外只把光柱发给 view-distance + {@value
 * #SEND_MARGIN} 格内、开着光柱的玩家（实体默认对所有人不可见，按距离逐人 show / hide）。没有数量上限之后，远处玩家不再收到这些实体包和每半秒的旋转元数据。
 *
 * <h2>残留</h2>
 *
 * ItemDisplay 一律 {@code isPersistent = false}：不写进区块文件，崩服或强杀之后自然消失，不需要「启动扫描 + PDC 标记」那一套善后。PDC
 * 标记仍然打，但只为了人工排查时认得出。
 *
 * <p>光柱是掉落物的乘客，本插件从不给掉落物本身设置名称或 {@code customNameVisible}：掉落物名称是否显示完全由服务器其他配置（CraftEngine 的 {@code
 * default-drop-display}）决定，与 1.5.x 相同。
 */
public final class BeamEngine {

    /** 光柱实体的标记，只用于人工排查（{@code /data get entity} 能看见档位 id）。 */
    @SuppressWarnings("deprecation")
    private static final NamespacedKey MARKER_KEY = new NamespacedKey("lootbeam", "beam");

    /** 服务端提前多少格把光柱发给玩家。客户端到 view-distance 才开始画，提前配对能让骑马、疾跑接近时光柱按时出现，而不是等下一轮可见性检查。 */
    static final double SEND_MARGIN = 16.0;

    /** 已发出的光柱再远出这么多格才收回，免得玩家在边界附近走动时反复发实体包。 */
    static final double HIDE_MARGIN = 8.0;

    /** 可见性检查与兜底回收的周期（tick）。 */
    private static final long TICK_PERIOD = 10L;

    /**
     * ItemSpawnEvent 发生时掉落物还没进世界（Paper 在 addFreshEntity 里、加入实体表之前发这个事件），此刻挂乘客或按 UUID 找它都不可靠，下一 tick
     * 再处理。
     */
    private static final long ATTACH_DELAY_TICKS = 1L;

    /** 同一 tick 内这个距离（格）里已经响过同档或更高档提示音，就不再重复：一堆掉落只响一声。 */
    private static final double CHIME_RADIUS_SQ = 2.5 * 2.5;

    /** /lootbeam test 放的光柱多久消失。 */
    private static final long TEST_LIFETIME_MS = 15_000L;

    static final class Beam {
        final ItemDisplay display;

        /** 宿主掉落物；测试光柱没有宿主，为 null。物品堆合并时会改挂到存活的那一方。 */
        Item host;

        final Tier tier;

        /** 只有测试光柱会到期；挂在掉落物上的光柱跟着宿主走，为 {@link Long#MAX_VALUE}。 */
        final long expireAt;

        double rotationRadians = 0.0;

        Beam(ItemDisplay display, Item host, Tier tier, long expireAt) {
            this.display = display;
            this.host = host;
            this.tier = tier;
            this.expireAt = expireAt;
        }
    }

    /** 本 tick 已经播过的提示音，用于一堆掉落只响一声。 */
    private record Chime(UUID worldId, double x, double y, double z, int tier) {}

    /** 宿主掉落物 -&gt; 光柱。拾取/消失按这张表 O(1) 回收。 */
    private static final HashMap<UUID, Beam> byHost = new HashMap<>();

    /** 所有活跃光柱，tick 遍历和统计用。没有数量上限，回收频繁，用集合做 O(1) 删除。 */
    private static final LinkedHashSet<Beam> all = new LinkedHashSet<>();

    private static final List<Chime> chimes = new ArrayList<>();
    private static int chimeTick = Integer.MIN_VALUE;

    private static Task task;
    private static Task rotationTask;

    private static long totalSpawned = 0L;

    /** 造不出光柱物品的档位，每个只提示一次；CraftEngine 重载后清空重来。 */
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

    /** 清掉旧光柱，按当前配置给所有已加载的掉落物重建，并开始周期任务。 */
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

    /** 回收全部光柱（关服、重载、总开关关闭）。 */
    public static void clearAll() {
        for (Beam beam : List.copyOf(all)) {
            remove(beam);
        }
        all.clear();
        byHost.clear();
    }

    // ------------------------------------------------------------------ 生成

    static void onSpawn(ItemSpawnEvent event) {
        if (!BeamConfig.enabled() || !CraftEngineHook.isAvailable()) {
            return;
        }
        Item item = event.getEntity();
        // /ce 给出的光柱物品本身就是完整特效，不能把它当普通战利品再套白色光柱。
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

    /** 区块里的实体载入：上次卸载时光柱随区块丢掉了，掉落物还在，补回来（不出声）。 */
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

    /** 给所有已加载世界里的掉落物补光柱（启动、重载、CraftEngine 物品就位时）。 */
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
     * 给一件掉落物挂上光柱；已经有了就什么也不做。
     *
     * @param chime 新掉落才出声；补挂（区块载入、启动、重载）不出声。
     */
    private static void attach(Item item, boolean chime) {
        if (!BeamConfig.enabled() || !CraftEngineHook.isAvailable()) {
            return;
        }
        if (!item.isValid()) {
            return;
        }
        // 区块卸载后旧条目要等下一轮检查才回收；同一件物品马上重新载入时，宿主已是新对象，旧条目作废。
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
        // 挂成掉落物的乘客：位置由客户端跟随，不必每 tick 同步位置发包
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

    /** 同时认 CE id 和 item_model，只有模型组件、没有 CE 自定义数据的预览副本也能排除。 */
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

    /** 造一个光柱实体。测试命令也走这里，保证两条路的参数不会各调各的。 */
    private static ItemDisplay create(World world, Location loc, ItemStack stack, Tier tier) {
        return world.spawn(
                loc,
                ItemDisplay.class,
                d -> {
                    d.setItemStack(stack);
                    // 默认谁都看不见，由 refresh 按距离和玩家开关逐人放行；
                    // 在实体进世界之前设置，远处玩家连生成包都收不到。
                    d.setVisibleByDefault(false);
                    // 和 CE 掉落载体一样绕世界 Y 轴自转。VERTICAL 只是朝向相机，不会自己转；
                    // 原模型是薄面，从侧面看变窄也是其原生掉落效果的一部分。
                    d.setBillboard(Display.Billboard.FIXED);
                    // 测试命令传入玩家的位置，不能继承玩家低头/仰头的 pitch 而把整根光柱放倒。
                    d.setRotation(0f, 0f);
                    // 显式使用原模型尺寸。地面偏移已由下面的 transformation 处理，
                    // 不再叠加模型 display.ground 的 4.25/16 格平移。
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setInterpolationDuration(
                            BeamConfig.rotationEnabled()
                                    ? (int) BeamConfig.rotationUpdateTicks()
                                    : 0);
                    d.setBrightness(
                            new Display.Brightness(
                                    BeamConfig.brightnessBlock(), BeamConfig.brightnessSky()));
                    d.setViewRange(BeamConfig.viewRange());
                    // 模型原点在 (8,8,8)，而光环画在模型的 y=-8 上，也就是实体原点下方 1 格；
                    // 不抬起来的话光环埋在地里、光柱一半在地下。
                    d.setTransformation(
                            new Transformation(
                                    new Vector3f(0f, BeamConfig.yOffset(), 0f),
                                    new AxisAngle4f(),
                                    new Vector3f(1f, 1f, 1f),
                                    new AxisAngle4f()));
                    // 不写进区块文件：崩服或强杀之后这些实体自然消失，不用善后
                    d.setPersistent(false);
                    d.getPersistentDataContainer()
                            .set(MARKER_KEY, PersistentDataType.STRING, tier.id());
                });
    }

    /** CraftEngine 重载了：之前缺的物品可能回来了，让每档重新试一次，并给还没有光柱的掉落物补上。 */
    public static void onCeReload() {
        missingTiers.clear();
        attachLoaded();
    }

    private static ItemStack beamItem(Tier tier) {
        ItemStack stack = CraftEngineHook.buildItem(tier.itemId());
        if (stack == null && missingTiers.add(tier.id())) {
            // 一条掉落一条警告会把日志刷爆——裸服上每次掉落都会走到这里。说一次就够了。
            Log.info(
                    "档位 '"
                            + tier.id()
                            + "' 的光柱物品 '"
                            + tier.itemId()
                            + "' 当前不在 CraftEngine 里, 这一档暂不生成 (CE 包加载后自动恢复).");
        }
        return stack;
    }

    /** 一个同步任务更新所有光柱；默认每半秒一个目标角度，其间由客户端平滑插值。 */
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
            // 每段重新触发插值；只设置 duration 不会让后续角度继续平滑过渡。
            beam.display.setInterpolationDelay(0);
        }
    }

    // ------------------------------------------------------------------ 回收

    /**
     * 两堆物品合并：被吞掉的那个（{@link ItemMergeEvent#getEntity}）马上就要死。
     *
     * <p>能叠成一堆的物品组件完全相同，判出来的档位也相同：存活方已有光柱就回收死者那根；存活方还没来得及挂（刚生成、还在等下一 tick），就把死者的光柱改挂过去。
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
        // addPassenger 会先把它从原载具上解下来；原载具随后被移除也就不再牵连它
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

    /** 删掉光柱实体。不必先对看得见它的玩家 hide：实体离开世界（删除或随区块卸载）时，Paper 会清掉每名玩家身上对它的 show 记录。 */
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

    /** 周期任务：回收宿主没了的、实体被外力删掉的、到期的测试光柱，再按距离更新可见性。 */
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

    // ------------------------------------------------------------------ 可见性与音效

    /** 一轮可见性检查里玩家的快照：位置和光柱开关每人只取一次，不随光柱数量重复读取。 */
    private record Viewer(Player player, Location location, boolean beamsOn) {}

    private static List<Viewer> viewers(World world) {
        List<Viewer> list = new ArrayList<>();
        for (Player player : world.getPlayers()) {
            list.add(new Viewer(player, player.getLocation(), beamsOn(player)));
        }
        return list;
    }

    /** 新光柱生成后立刻给附近玩家放行，不等下一轮检查。 */
    private static void refresh(Beam beam) {
        Location at = beam.display.getLocation();
        for (Viewer viewer : viewers(beam.display.getWorld())) {
            update(viewer, beam, at);
        }
    }

    /** 玩家切换开关、偏好重新读到时，把现有光柱对他重新判一遍。 */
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

    /** 开着光柱、在 view-distance + {@link #SEND_MARGIN} 格内的玩家放行；已放行的再远出 {@link #HIDE_MARGIN} 格才收回。 */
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

    /** 偏好还在异步读取（null）时按默认开着处理。 */
    private static boolean beamsOn(Player player) {
        PlayerPrefs prefs = PrefsCache.INSTANCE.peek(player.getUniqueId());
        return prefs == null || prefs.getBeams();
    }

    /**
     * 新掉落的提示音。同一 tick、{@link #CHIME_RADIUS_SQ} 内已经响过同档或更高档就跳过：一次掉一堆（怪物、矿脉、死亡）每档最多响一声，不会叠成一片。
     *
     * <p>逐玩家播而不是 {@code world.playSound}：关掉光柱或关掉音效的人不该听见，而 world 那个版本没法挑人。范围取
     * view-distance，和「看得见光柱的范围」对齐。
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

    /** {@code /lootbeam test <档位>}：在玩家脚下放一根，15 秒后自己消失。 */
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
