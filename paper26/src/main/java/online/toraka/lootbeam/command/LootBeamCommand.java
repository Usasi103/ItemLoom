package online.toraka.lootbeam.command;

import static dev.keystone.command.CommandBuilder.argument;
import static dev.keystone.command.CommandBuilder.command;
import static dev.keystone.command.CommandBuilder.literal;

import dev.keystone.config.ReloadTransaction;

import online.toraka.lootbeam.Log;
import online.toraka.lootbeam.config.BeamConfig;
import online.toraka.lootbeam.config.BeamLanguage;
import online.toraka.lootbeam.data.PlayerPrefs;
import online.toraka.lootbeam.data.PrefsCache;
import online.toraka.lootbeam.engine.BeamEngine;
import online.toraka.lootbeam.engine.Tier;
import online.toraka.lootbeam.engine.TierResolver;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionDefault;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /lootbeam}。
 *
 * <p>★ 根命令的权限默认值必须是 TRUE：玩家开关（on/off/sounds）挂在这棵树下——留 OP 的话普通玩家连 {@code /lootbeam off} 都执行不了，
 * 而这恰恰是给不想看特效的人准备的。管理员子命令各自单独声明权限（默认 OP）。
 */
public final class LootBeamCommand {

    private static final String ADMIN = "lootbeam.admin";

    private LootBeamCommand() {}

    public static void register() {
        command("lootbeam")
                .aliases("beam", "lb")
                .permission("lootbeam.use", PermissionDefault.TRUE)
                .executes((sender, ctx, arg) -> Log.lang(sender, "lootbeam-help"))
                // ---------------------------------------------------------------- 玩家
                .then(literal("on").executes(Player.class, (p, ctx, arg) -> toggleBeams(p, true)))
                .then(literal("off").executes(Player.class, (p, ctx, arg) -> toggleBeams(p, false)))
                // /lootbeam sounds —— 光柱留着但不听提示音，和总开关分开。
                .then(
                        literal("sounds")
                                .executes(
                                        Player.class,
                                        (player, ctx, arg) -> {
                                            PlayerPrefs prefs =
                                                    PrefsCache.INSTANCE.editable(player);
                                            if (prefs == null) {
                                                return;
                                            }
                                            prefs.setSounds(!prefs.getSounds());
                                            PrefsCache.INSTANCE.save(prefs);
                                            Log.lang(
                                                    player,
                                                    prefs.getSounds()
                                                            ? "lootbeam-sounds-on"
                                                            : "lootbeam-sounds-off");
                                        }))
                // ---------------------------------------------------------------- 管理员
                .then(
                        literal("reload")
                                .permission(ADMIN, PermissionDefault.OP)
                                .description("重载光柱配置与语言")
                                .executes(
                                        (sender, ctx, arg) -> {
                                            try (ReloadTransaction tx = ReloadTransaction.begin()) {
                                                BeamLanguage.load();
                                                BeamConfig.Candidate next = BeamConfig.prepare();
                                                if (!tx.commit(sender)) {
                                                    return;
                                                }
                                                BeamConfig.install(next);
                                            }
                                            // 已经在场的光柱按旧配置生成：全部回收，再按新配置给地上的物品重建
                                            BeamEngine.start();
                                            Log.lang(
                                                    sender,
                                                    "lootbeam-reload-done",
                                                    BeamConfig.tiers().size(),
                                                    BeamConfig.overrideCount());
                                        }))
                .then(
                        literal("status")
                                .permission(ADMIN, PermissionDefault.OP)
                                .description("查看光柱运行状态")
                                .executes(
                                        (sender, ctx, arg) -> {
                                            Log.lang(
                                                    sender,
                                                    "lootbeam-status-beams",
                                                    BeamConfig.enabled() ? "on" : "off",
                                                    BeamEngine.activeCount(),
                                                    formatDistance(BeamConfig.viewDistance()),
                                                    BeamEngine.totalSpawned());
                                        }))
                // /lootbeam test <档位> —— 在脚下放一根，15 秒后自己消失。
                .then(
                        literal("test")
                                .permission(ADMIN, PermissionDefault.OP)
                                .description("在脚下放一根测试光柱")
                                .then(
                                        argument("tier")
                                                .suggestUnchecked(
                                                        Player.class, (player, ctx) -> tierIds())
                                                .executes(
                                                        Player.class,
                                                        (player, ctx, arg) -> {
                                                            Tier tier =
                                                                    BeamConfig.tierById(
                                                                            ctx.get("tier"));
                                                            if (tier == null) {
                                                                Log.lang(
                                                                        player,
                                                                        "lootbeam-test-unknown",
                                                                        ctx.get("tier"));
                                                                return;
                                                            }
                                                            if (BeamEngine.test(player, tier)) {
                                                                Log.lang(
                                                                        player,
                                                                        "lootbeam-test-spawned",
                                                                        tier.display());
                                                            } else {
                                                                Log.lang(
                                                                        player,
                                                                        "lootbeam-test-failed",
                                                                        tier.itemId());
                                                            }
                                                        })))
                // /lootbeam check —— 报告手里那件东西会判成哪一档，调覆盖表时用。
                .then(
                        literal("check")
                                .permission(ADMIN, PermissionDefault.OP)
                                .description("查看手中物品会判成哪一档")
                                .executes(Player.class, (player, ctx, arg) -> check(player)))
                .register();
    }

    /** 32.0 显示为 32，24.5 保留一位小数。 */
    private static String formatDistance(double blocks) {
        if (blocks == Math.rint(blocks)) {
            return Long.toString((long) blocks);
        }
        return String.format(Locale.ROOT, "%.1f", blocks);
    }

    private static List<String> tierIds() {
        List<String> ids = new ArrayList<>();
        for (Tier tier : BeamConfig.tiers()) {
            ids.add(tier.id());
        }
        return ids;
    }

    private static void check(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType().isAir()) {
            Log.lang(player, "lootbeam-check-empty");
            return;
        }
        if (BeamEngine.isCarrier(item)) {
            Log.lang(player, "lootbeam-check-carrier");
            return;
        }
        TierResolver.Explain report = TierResolver.explain(item);
        Log.lang(
                player,
                "lootbeam-check-result",
                report.tier().display(),
                report.reason(),
                report.detail());
    }

    private static void toggleBeams(Player player, boolean enabled) {
        PlayerPrefs prefs = PrefsCache.INSTANCE.editable(player);
        if (prefs == null) {
            return;
        }
        prefs.setBeams(enabled);
        PrefsCache.INSTANCE.save(prefs);
        BeamEngine.refresh(player);
        Log.lang(player, enabled ? "lootbeam-beams-on" : "lootbeam-beams-off");
    }
}
