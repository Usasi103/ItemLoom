package dev.itemloom.paper;

import dev.itemloom.api.BoundItemMailbox;
import dev.itemloom.api.ItemLoom;
import dev.itemloom.paper.command.ItemCommands;
import dev.itemloom.paper.integration.ComparisonExpansion;
import dev.itemloom.paper.integration.CraftEngineSource;
import dev.itemloom.paper.integration.MythicDrops;
import dev.itemloom.paper.integration.NiPapiExpansion;
import dev.itemloom.paper.integration.PapiBridge;
import dev.itemloom.paper.binding.BindingModule;
import dev.itemloom.paper.binding.BindingSettings;
import dev.itemloom.paper.binding.ForeignMailbox;
import dev.keystone.Keystone;
import dev.keystone.config.ConfigProblems;
import dev.keystone.lang.Lang;
import dev.keystone.storage.StorageWriter;

import online.toraka.lootbeam.LootBeam;
import online.toraka.lootbeam.command.LootBeamCommand;
import online.toraka.lootbeam.config.BeamLanguage;
import online.toraka.lootbeam.data.PrefsCache;
import online.toraka.lootbeam.data.PrefsStore;
import online.toraka.lootbeam.engine.BeamEngine;
import online.toraka.lootbeam.hook.CraftEngineHook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiFunction;
import java.util.logging.Level;

/** Platform entry owns startup order and guarantees cleanup after partial initialization. */
public final class ItemLoomPlugin extends JavaPlugin {
    private ItemsService items;
    private ItemCommands commands;
    private AutoCloseable mythic;
    private Runnable closePlaceholders;
    private Runnable closeComparisonPlaceholders;
    private AutoCloseable craftEngine;
    private boolean stopped;
    private BindingModule binding;

    @Override
    public void onLoad() {
        Keystone.init(this);
        ConfigProblems.adminPermission("itemloom.admin", "lootbeam.admin");
        ConfigProblems.reloadCommand("/lootbeam reload");
    }

    @Override
    public void onEnable() {
        stopped = false;
        try {
            Path own = getDataFolder().toPath();
            Files.createDirectories(own);
            Path sibling = own.resolveSibling("NeigeItems");
            Path input =
                    !Files.isDirectory(own.resolve("Items"))
                                    && !Files.isDirectory(own.resolve("SX-Item"))
                                    && Files.isDirectory(sibling.resolve("Items"))
                            ? sibling
                            : own;
            boolean papi = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
            BiFunction<Object, String, String> placeholders =
                    papi ? new PapiBridge() : (viewer, text) -> null;
            items = new ItemsService(this, input, placeholders);
            if (papi) {
                closePlaceholders = NiPapiExpansion.install(this, items);
            }
            installBindingConfiguration(own);
            if (!items.reload(Bukkit.getConsoleSender())) {
                Bukkit.getPluginManager().disablePlugin(this);
                return;
            }
            binding.itemIdReader(
                    item -> items.identify(item).map(identity -> identity.id()).orElse(null));
            if (papi) closeComparisonPlaceholders = ComparisonExpansion.install(this, items);
            craftEngine = CraftEngineSource.install(this, items);
            Bukkit.getServicesManager()
                    .register(ItemLoom.class, items, this, ServicePriority.Normal);
            mythic = MythicDrops.install(this, items);
            commands = new ItemCommands(this, items);
            commands.register();
            BindingModule.overlayLegacyLanguage(own.resolveSibling("Soulbind"));
            BindingModule.overlayLegacyLanguage(own.resolveSibling("Malkuth").resolve("binding"));
            Lang.overlay("lootbeam-", BeamLanguage.folder(), true);
            Lang.load();
            binding.registerCommands();
            binding.start();
            LootBeam.enable();
            PrefsStore.setup();
            PrefsCache.listen();
            BeamEngine.listen();
            CraftEngineHook.listen();
            LootBeamCommand.register();
            Bukkit.getScheduler()
                    .runTask(
                            this,
                            () -> {
                                CraftEngineHook.detect();
                                LootBeam.active();
                                ConfigProblems.notifyAdmins();
                            });
            Bukkit.getScheduler().runTask(this, items::serverEnabled);
            getLogger().info("Loaded " + items.ids().size() + " items from " + input);
        } catch (Exception failure) {
            getLogger().log(Level.SEVERE, "ItemLoom initialization failed", failure);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (stopped) {
            return;
        }
        stopped = true;
        try {
            if (binding != null) binding.close();
            org.bukkit.event.HandlerList.unregisterAll(this);
            LootBeam.disable();
            close(commands, "command jobs");
            commands = null;
            Bukkit.getServicesManager().unregisterAll(this);
            Bukkit.getScheduler().cancelTasks(this);
            close(mythic, "Mythic integration");
            close(craftEngine, "CraftEngine item source");
            craftEngine = null;
            if (closeComparisonPlaceholders != null) {
                closeComparisonPlaceholders.run();
                closeComparisonPlaceholders = null;
            }
            mythic = null;
            if (closePlaceholders != null) {
                try {
                    closePlaceholders.run();
                } catch (RuntimeException failure) {
                    getLogger()
                            .log(Level.WARNING, "Could not close placeholder integration", failure);
                } finally {
                    closePlaceholders = null;
                }
            }
        } finally {
            try {
                close(items, "item runtime");
                items = null;
            } finally {
                StorageWriter.shutdown();
                PrefsStore.close();
            }
        }
    }

    private void installBindingConfiguration(Path own) throws java.io.IOException {
        Path target = own.resolve("binding.yml");
        Path legacySoulbind = own.resolveSibling("Soulbind").resolve("config.yml");
        Path legacyMalkuth = own.resolveSibling("Malkuth").resolve("binding.yml");
        if (!Files.exists(target)) {
            Path source = Files.isRegularFile(legacySoulbind) ? legacySoulbind : legacyMalkuth;
            if (source != null && Files.isRegularFile(source)) {
                Files.copy(source, target);
            } else {
                Keystone.releaseResource("binding.yml");
            }
        }
        BindingSettings settings =
                Files.isRegularFile(target)
                        ? BindingSettings.prepare(target)
                        : BindingSettings.defaults();
        // Look up the registered mailbox service per delivery so startup order never strands
        // journaled bound-item returns.
        ForeignMailbox mailbox =
                (id, recipient, item, sender, reason) -> {
                    BoundItemMailbox service =
                            Bukkit.getServicesManager().load(BoundItemMailbox.class);
                    if (service == null) {
                        return ForeignMailbox.Outcome.REJECTED;
                    }
                    return switch (service.enqueue(id, recipient, item, sender, reason)) {
                        case ACCEPTED -> ForeignMailbox.Outcome.ACCEPTED;
                        case REJECTED -> ForeignMailbox.Outcome.REJECTED;
                        case UNCERTAIN -> ForeignMailbox.Outcome.UNCERTAIN;
                    };
                };
        binding =
                new BindingModule(
                        this,
                        settings,
                        own.resolve("binding-returns"),
                        mailbox,
                        sender -> {
                            try {
                                binding.install(BindingSettings.prepare(target));
                                Lang.load();
                                sender.sendMessage("§a绑定配置已重载。");
                            } catch (Exception failure) {
                                sender.sendMessage("§c绑定配置重载失败：" + failure.getMessage());
                            }
                        });
    }

    private void close(AutoCloseable resource, String description) {
        if (resource == null) {
            return;
        }
        try {
            resource.close();
        } catch (Exception failure) {
            getLogger().log(Level.WARNING, "Could not close " + description, failure);
        }
    }
}
