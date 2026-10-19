package dev.itemloom.paper.binding;

import static dev.keystone.command.CommandBuilder.argument;
import static dev.keystone.command.CommandBuilder.command;
import static dev.keystone.command.CommandBuilder.literal;

import dev.keystone.command.CommandHelp;
import dev.keystone.lang.Lang;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;

/** Existing commands and permission defaults, registered in Malkuth's lifecycle. */
final class BindingCommands {
    private BindingCommands() {}

    static void register(BindingModule module, Consumer<CommandSender> reload) {
        String bypass = module.settings().bypassPermission();
        if (!bypass.isEmpty() && Bukkit.getPluginManager().getPermission(bypass) == null) {
            Bukkit.getPluginManager()
                    .addPermission(new Permission(bypass, PermissionDefault.FALSE));
        }
        command("soulbind")
                .aliases("sbind", "torakasoulbind")
                .permission("torakasoulbind.use", PermissionDefault.TRUE)
                .executes(CommandHelp.descriptionHelper())
                .then(
                        literal("info")
                                .description("查看手中物品的绑定状态")
                                .executes(
                                        Player.class,
                                        (sender, ctx, arg) -> inspect(module, sender, false)))
                .then(
                        literal("admin")
                                .description("管理命令")
                                .permission("torakasoulbind.admin", PermissionDefault.OP)
                                .then(
                                        literal("reload")
                                                .description("重载配置")
                                                .executes(
                                                        (sender, ctx, arg) -> {
                                                            if (ready(module, sender))
                                                                reload.accept(sender);
                                                        }))
                                .then(
                                        literal("bind")
                                                .description("把手中物品绑定给玩家")
                                                .then(
                                                        argument("player")
                                                                .suggestUnchecked(
                                                                        (sender, ctx) -> names())
                                                                .executes(
                                                                        Player.class,
                                                                        (sender, ctx, arg) ->
                                                                                bind(
                                                                                        module,
                                                                                        sender,
                                                                                        arg))))
                                .then(
                                        literal("unbind")
                                                .description("解除手中物品的绑定")
                                                .executes(
                                                        Player.class,
                                                        (sender, ctx, arg) ->
                                                                unbind(module, sender)))
                                .then(
                                        literal("check")
                                                .description("查看手中物品的检测详情")
                                                .executes(
                                                        Player.class,
                                                        (sender, ctx, arg) ->
                                                                inspect(module, sender, true)))
                                .then(
                                        literal("scan")
                                                .description("扫描背包，补上绑定并移交他人物品")
                                                .executes(
                                                        Player.class,
                                                        (sender, ctx, arg) ->
                                                                scan(module, sender, sender))
                                                .then(
                                                        argument("player")
                                                                .suggestUnchecked(
                                                                        (sender, ctx) -> names())
                                                                .executes(
                                                                        (sender, ctx, arg) -> {
                                                                            Player target =
                                                                                    Bukkit
                                                                                            .getPlayerExact(
                                                                                                    arg);
                                                                            if (target == null) {
                                                                                message(
                                                                                        sender,
                                                                                        "admin-player-offline",
                                                                                        arg);
                                                                            } else {
                                                                                scan(
                                                                                        module,
                                                                                        sender,
                                                                                        target);
                                                                            }
                                                                        })))
                                .then(
                                        literal("recovery")
                                                .description("查看需要核对的绑定物品归还记录")
                                                .executes(
                                                        (sender, ctx, arg) -> {
                                                            if (!ready(module, sender)) return;
                                                            for (ReturnJournal.Entry entry :
                                                                    module.returns().pending()) {
                                                                sender.sendMessage(
                                                                        entry.id()
                                                                                + " "
                                                                                + entry.state()
                                                                                + " "
                                                                                + entry.holder()
                                                                                + " -> "
                                                                                + entry.owner());
                                                            }
                                                            sender.sendMessage(
                                                                    "绑定归还待处理记录："
                                                                            + module.returns()
                                                                                    .pending()
                                                                                    .size());
                                                        })))
                .register();
    }

    private static void bind(BindingModule module, Player player, String name) {
        if (!ready(module, player)) return;
        ItemStack item = held(player, true);
        if (item == null) {
            return;
        }
        Player online = Bukkit.getPlayerExact(name);
        OfflinePlayer target = online == null ? Bukkit.getOfflinePlayerIfCached(name) : online;
        if (target == null) {
            message(player, "admin-player-unknown", name);
            return;
        }
        ItemStack bound = BindingItems.bind(item, target, module.settings());
        player.getInventory().setItemInMainHand(bound);
        message(
                player,
                "admin-bound",
                BindingItems.name(bound),
                target.getName() == null ? name : target.getName());
    }

    private static void unbind(BindingModule module, Player player) {
        if (!ready(module, player)) return;
        ItemStack item = held(player, true);
        if (item == null) {
            return;
        }
        if (!BindingItems.bound(item)) {
            message(player, "admin-not-bound");
            return;
        }
        ItemStack unbound = BindingItems.unbind(item, module.settings());
        player.getInventory().setItemInMainHand(unbound);
        message(player, "admin-unbound", BindingItems.name(unbound));
    }

    private static void inspect(BindingModule module, Player player, boolean details) {
        if (!ready(module, player)) return;
        ItemStack item = held(player, false);
        if (item == null) {
            return;
        }
        message(player, "info-header", BindingItems.name(item));
        List<String> by = BindingItems.markedBy(item, module.settings());
        message(player, by.isEmpty() ? "info-marked-no" : "info-marked-yes", String.join("/", by));
        BindingItems.Owner owner = BindingItems.owner(item);
        if (owner != null) {
            message(player, "info-owner", owner.name(), owner.uuid());
        } else if (BindingItems.bound(item)) {
            player.sendMessage("绑定所有者数据无效，物品已保护，请管理员检查。");
        } else {
            message(player, "info-unbound");
        }
        String id = module.itemId(item);
        if (id != null) {
            message(player, "info-ni-id", id);
        }
        if (!details) {
            return;
        }
        BindingSettings settings = module.settings();
        ItemMeta meta = item.getItemMeta();
        String none = Lang.text(player, "soulbind.admin-check-none");
        String lore =
                meta.lore() == null
                        ? none
                        : meta.lore().stream()
                                .map(BindingItems::plain)
                                .filter(
                                        line ->
                                                settings.markers().stream()
                                                        .anyMatch(line::contains))
                                .findFirst()
                                .orElse(none);
        String name = meta.customName() == null ? none : BindingItems.plain(meta.customName());
        if (settings.markers().stream().noneMatch(name::contains)) {
            name = none;
        }
        String data = BindingItems.customData(item);
        message(player, "admin-check-header", BindingItems.name(item));
        message(player, "admin-check-lore", lore);
        message(player, "admin-check-name", name);
        message(
                player,
                "admin-check-nbt",
                by.contains("nbt") ? String.join(", ", settings.markers()) : none);
        message(
                player,
                "admin-check-nbt-dump",
                data.isEmpty() ? none : data.substring(0, Math.min(data.length(), 400)));
    }

    private static ItemStack held(Player player, boolean modifying) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!BindingItems.present(item)) {
            message(player, "info-empty-hand");
            return null;
        }
        if (modifying && BindingModule.locked(item)) {
            player.sendMessage("物品归还记录尚未确认，暂时不能修改绑定。");
            return null;
        }
        return item;
    }

    private static void scan(BindingModule module, CommandSender sender, Player player) {
        if (!ready(module, sender)) return;
        BindingModule.ScanResult result = module.scan(player, false);
        message(sender, "admin-scanned", player.getName(), result.bound(), result.foreign());
    }

    private static List<String> names() {
        return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
    }

    private static boolean ready(BindingModule module, CommandSender sender) {
        if (module.ready()) return true;
        sender.sendMessage("绑定服务尚未就绪，请稍后再试。");
        return false;
    }

    private static void message(CommandSender sender, String key, Object... arguments) {
        Lang.send(sender, "soulbind." + key, arguments);
    }
}
