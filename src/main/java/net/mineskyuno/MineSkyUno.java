package net.mineskyuno;

import net.mineskyuno.command.UnoCommand;
import net.mineskyuno.display.CardDisplayManager;
import net.mineskyuno.listener.GamePlayerProtectionListener;
import net.mineskyuno.listener.TableInteractionListener;
import net.mineskyuno.manager.InventoryBackupManager;
import net.mineskyuno.manager.SetupWizardManager;
import net.mineskyuno.manager.TableManager;
import net.mineskyuno.map.CardTextureGenerator;
import net.mineskyuno.util.TextUtil;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class MineSkyUno extends JavaPlugin {

    private static MineSkyUno instance;

    private CardTextureGenerator textureGenerator;
    private TableManager tableManager;
    private InventoryBackupManager inventoryBackupManager;
    private SetupWizardManager setupWizardManager;
    private CardDisplayManager cardDisplayManager;
    private FileConfiguration messagesConfig;

    public static @NotNull MineSkyUno getInstance() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        saveResourceIfMissing("messages.yml");
        saveResourceIfMissing("tables.yml");
        loadMessages();

        textureGenerator = new CardTextureGenerator();
        inventoryBackupManager = new InventoryBackupManager(this);
        tableManager = new TableManager(this, textureGenerator);
        setupWizardManager = new SetupWizardManager(this, tableManager);
        cardDisplayManager = new CardDisplayManager(this);

        inventoryBackupManager.load();
        tableManager.load();
        cardDisplayManager.start();

        UnoCommand unoCommand = new UnoCommand(this);
        PluginCommand cmd = getCommand("mineskyuno");
        if (cmd != null) {
            cmd.setExecutor(unoCommand);
            cmd.setTabCompleter(unoCommand);
        }

        getServer().getPluginManager().registerEvents(new TableInteractionListener(this), this);
        getServer().getPluginManager().registerEvents(new GamePlayerProtectionListener(this), this);

        getLogger().info("MineSkyUno v" + getPluginMeta().getVersion() + " habilitado!");
    }

    @Override
    public void onDisable() {
        if (cardDisplayManager != null) {
            cardDisplayManager.shutdown();
        }
        if (tableManager != null) {
            for (var table : tableManager.getTables()) {
                for (var entry : table.getPlayers().entrySet()) {
                    var player = getServer().getPlayer(entry.getKey());
                    if (player != null && player.isOnline()) {
                        table.leaveTable(player, false);
                    }
                }
                table.cleanupEntities();
            }
            tableManager.shutdown();
        }
        if (inventoryBackupManager != null) {
            inventoryBackupManager.restoreAllOnline();
            inventoryBackupManager.save();
        }
        getLogger().info("MineSkyUno desabilitado.");
        instance = null;
    }

    public void reloadPluginConfig() {
        reloadConfig();
        loadMessages();
        if (cardDisplayManager != null) {
            cardDisplayManager.reload();
        }
    }

    private void loadMessages() {
        File file = new File(getDataFolder(), "messages.yml");
        messagesConfig = YamlConfiguration.loadConfiguration(file);
        try (InputStream stream = getResource("messages.yml")) {
            if (stream != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
                messagesConfig.setDefaults(defaults);
            }
        } catch (IOException ignored) {
        }
    }

    private void saveResourceIfMissing(@NotNull String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) {
            saveResource(name, false);
        }
    }

    public @NotNull String getMessage(@NotNull String key) {
        String path = "messages." + key;
        String raw = messagesConfig.getString(path, "<prefix><#EF4444>" + key);
        String prefix = messagesConfig.getString("prefix", TextUtil.PREFIX_RAW);
        return raw.replace("<prefix>", prefix);
    }

    public @NotNull String getActionBar(@NotNull String key) {
        return messagesConfig.getString("actionbar." + key, "");
    }

    public @NotNull CardTextureGenerator getTextureGenerator() {
        return textureGenerator;
    }

    public @NotNull TableManager getTableManager() {
        return tableManager;
    }

    public @NotNull InventoryBackupManager getInventoryBackupManager() {
        return inventoryBackupManager;
    }

    public @NotNull SetupWizardManager getSetupWizardManager() {
        return setupWizardManager;
    }

    public @NotNull CardDisplayManager getCardDisplayManager() {
        return cardDisplayManager;
    }
}