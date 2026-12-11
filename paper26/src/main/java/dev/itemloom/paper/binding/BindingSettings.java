package dev.itemloom.paper.binding;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Immutable, read-only migration candidate for the deployed Soulbind configuration. */
public record BindingSettings(
        List<String> markers,
        boolean detectLore,
        boolean detectNbt,
        boolean detectName,
        boolean bindOnSlotChange,
        boolean bindOnPickup,
        boolean bindOnCursor,
        boolean bindNotify,
        boolean loreEnabled,
        String loreLine,
        boolean protectContainers,
        boolean protectPickup,
        boolean protectArmorStand,
        boolean blockHopperTransfer,
        boolean blockHopperPickup,
        ForeignAction foreignAction,
        boolean foreignIgnoreCreative,
        String mailSender,
        String mailReason,
        MessageMode denyMode,
        MessageMode denyGuiMode,
        long denyCooldownMillis,
        String bypassPermission) {

    public enum ForeignAction {
        RETURN,
        DROP,
        KEEP
    }

    public enum MessageMode {
        ACTIONBAR,
        CHAT,
        NONE
    }

    public BindingSettings {
        markers = List.copyOf(markers);
    }

    public static BindingSettings defaults() {
        return parse(Map.of(), "binding defaults");
    }

    /** Does not create, upgrade, rename or rewrite the legacy file. */
    public static BindingSettings prepare(Path file) throws IOException {
        Object loaded =
                new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file));
        if (!(loaded instanceof Map<?, ?> map)) throw new IllegalArgumentException("配置文件必须是键值节点");
        return parse(map, file.toString());
    }

    public static BindingSettings parse(Map<?, ?> root, String source) {
        Values v = new Values(root, source);
        v.keys(
                root,
                "",
                Set.of(
                        "markers",
                        "detect",
                        "bind",
                        "protect",
                        "foreign-item",
                        "malkuth",
                        "deny-message",
                        "bypass-permission",
                        "___version___"));
        v.section("detect", Set.of("lore", "nbt", "name"));
        v.section("bind", Set.of("on-slot-change", "on-pickup", "on-cursor", "notify", "lore"));
        v.section("bind.lore", Set.of("enabled", "line"));
        v.section(
                "protect",
                Set.of("containers", "pickup", "armor-stand", "hopper-transfer", "hopper-pickup"));
        v.section(
                "foreign-item", Set.of("action", "ignore-creative", "mail-sender", "mail-reason"));
        v.section("malkuth", Set.of("enabled", "validate-config"));
        v.section("deny-message", Set.of("mode", "gui-mode", "cooldown"));
        // These two settings controlled the removed event bridge. Validate their types, but
        // the integrated trading boundary always enforces ownership and configured markers.
        v.bool("malkuth.enabled", true);
        v.bool("malkuth.validate-config", true);
        List<String> markers = new ArrayList<>();
        Object raw = v.get("markers");
        if (raw == null) {
            markers.add("不可交易");
        } else if (raw instanceof List<?> list) {
            for (Object value : list) {
                if (!(value instanceof String word) || word.isBlank()) {
                    throw v.error("markers", "标记必须是非空文本");
                }
                markers.add(word.strip());
            }
        } else {
            throw v.error("markers", "期望文本列表");
        }
        String bypass = v.text("bypass-permission", "torakasoulbind.bypass");
        if (!bypass.isEmpty() && !bypass.matches("[A-Za-z0-9_.-]+")) {
            throw v.error("bypass-permission", "权限节点格式无效");
        }
        return new BindingSettings(
                List.copyOf(new LinkedHashSet<>(markers)),
                v.bool("detect.lore", true),
                v.bool("detect.nbt", true),
                v.bool("detect.name", false),
                v.bool("bind.on-slot-change", true),
                v.bool("bind.on-pickup", true),
                v.bool("bind.on-cursor", true),
                v.bool("bind.notify", true),
                v.bool("bind.lore.enabled", false),
                v.text("bind.lore.line", "&8✦ 灵魂绑定 &7{player}"),
                v.bool("protect.containers", true),
                v.bool("protect.pickup", true),
                v.bool("protect.armor-stand", true),
                v.bool("protect.hopper-transfer", false),
                v.bool("protect.hopper-pickup", false),
                v.enumeration("foreign-item.action", "return", ForeignAction.class),
                v.bool("foreign-item.ignore-creative", true),
                v.text("foreign-item.mail-sender", "系统"),
                v.text("foreign-item.mail-reason", "灵魂绑定物品归还"),
                v.enumeration("deny-message.mode", "actionbar", MessageMode.class),
                v.enumeration("deny-message.gui-mode", "chat", MessageMode.class),
                v.ticks("deny-message.cooldown", 40),
                bypass);
    }

    private record Values(Map<?, ?> root, String source) {
        Object get(String path) {
            Object value = root;
            for (String part : path.split("\\.")) {
                if (!(value instanceof Map<?, ?> map)) {
                    return null;
                }
                value = map.get(part);
            }
            return value;
        }

        void section(String path, Set<String> allowed) {
            Object value = get(path);
            if (value == null) {
                return;
            }
            if (!(value instanceof Map<?, ?> map)) {
                throw error(path, "期望配置段");
            }
            keys(map, path, allowed);
        }

        void keys(Map<?, ?> map, String path, Set<String> allowed) {
            for (Object key : map.keySet()) {
                if (!(key instanceof String name) || !allowed.contains(name)) {
                    throw error(path, "未知配置键 " + key);
                }
            }
        }

        boolean bool(String path, boolean fallback) {
            Object value = get(path);
            if (value == null) {
                return fallback;
            }
            if (!(value instanceof Boolean result)) {
                throw error(path, "期望 true/false");
            }
            return result;
        }

        String text(String path, String fallback) {
            Object value = get(path);
            if (value == null) {
                return fallback;
            }
            if (!(value instanceof String result)) {
                throw error(path, "期望文本");
            }
            return result;
        }

        long ticks(String path, long fallback) {
            Object value = get(path);
            if (value == null) {
                return fallback * 50L;
            }
            try {
                if (!(value instanceof Number)) {
                    throw new ArithmeticException();
                }
                long ticks = new java.math.BigDecimal(value.toString()).longValueExact();
                if (ticks < 0) {
                    throw new ArithmeticException();
                }
                return Math.multiplyExact(ticks, 50L);
            } catch (ArithmeticException | NumberFormatException failure) {
                throw error(path, "期望非负整数 tick");
            }
        }

        <E extends Enum<E>> E enumeration(String path, String fallback, Class<E> type) {
            try {
                return Enum.valueOf(type, text(path, fallback).toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException failure) {
                throw error(path, "无效选项");
            }
        }

        IllegalArgumentException error(String path, String reason) {
            return new IllegalArgumentException(source + ":" + path + ": " + reason);
        }
    }
}
