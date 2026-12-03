package net.mineskyuno.manager;

import net.mineskyuno.MineSkyUno;
import org.bukkit.GameMode;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class InventoryBackupManager {

    public record PlayerBackup(
            UUID playerId,
            ItemStack[] contents,
            ItemStack[] armor,
            ItemStack offhand,
            int level,
            float exp,
            GameMode gameMode
    ) {
        public static @NotNull PlayerBackup capture(@NotNull Player player) {
            PlayerInventory inv = player.getInventory();
            ItemStack[] contents = cloneArray(inv.getContents());
            ItemStack[] armor = cloneArray(inv.getArmorContents());
            ItemStack offhand = cloneItem(inv.getItemInOffHand());
            return new PlayerBackup(
                    player.getUniqueId(),
                    contents,
                    armor,
                    offhand,
                    player.getLevel(),
                    player.getExp(),
                    player.getGameMode()
            );
        }

        public void restore(@NotNull Player player) {
            player.getInventory().clear();
            player.getInventory().setContents(cloneArray(contents));
            player.getInventory().setArmorContents(cloneArray(armor));
            player.getInventory().setItemInOffHand(cloneItem(offhand));
            player.setLevel(level);
            player.setExp(exp);
            player.setGameMode(gameMode);
        }

        private static ItemStack[] cloneArray(ItemStack[] source) {
            if (source == null) return new ItemStack[0];
            ItemStack[] copy = new ItemStack[source.length];
            for (int i = 0; i < source.length; i++) {
                copy[i] = cloneItem(source[i]);
            }
            return copy;
        }

        private static @Nullable ItemStack cloneItem(@Nullable ItemStack item) {
            return item == null ? null : item.clone();
        }
    }

    private final MineSkyUno plugin;
    private final Map<UUID, PlayerBackup> memoryBackups = new HashMap<>();
    private File backupFile;
    private FileConfiguration backupConfig;

    public InventoryBackupManager(@NotNull MineSkyUno plugin) {
        this.plugin = plugin;
    }

    public void load() {
        backupFile = new File(plugin.getDataFolder(), "player_backups.yml");
        if (!backupFile.exists()) {
            try {
                backupFile.getParentFile().mkdirs();
                backupFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().warning("Nao foi possivel criar player_backups.yml");
            }
        }
        backupConfig = YamlConfiguration.loadConfiguration(backupFile);
        restoreAllFromDisk();
    }

    public void save() {
        if (backupConfig == null || backupFile == null) return;
        backupConfig.getKeys(false).forEach(key -> backupConfig.set(key, null));
        for (Map.Entry<UUID, PlayerBackup> entry : memoryBackups.entrySet()) {
            String path = entry.getKey().toString();
            PlayerBackup b = entry.getValue();
            backupConfig.set(path + ".contents", b.contents());
            backupConfig.set(path + ".armor", b.armor());
            backupConfig.set(path + ".offhand", b.offhand());
            backupConfig.set(path + ".level", b.level());
            backupConfig.set(path + ".exp", b.exp());
            backupConfig.set(path + ".gamemode", b.gameMode().name());
        }
        try {
            backupConfig.save(backupFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Erro ao salvar player_backups.yml");
        }
    }

    public void backup(@NotNull Player player) {
        memoryBackups.put(player.getUniqueId(), PlayerBackup.capture(player));
        save();
    }

    public void restore(@NotNull Player player) {
        PlayerBackup backup = memoryBackups.remove(player.getUniqueId());
        if (backup != null) {
            backup.restore(player);
        }
        removeFromDisk(player.getUniqueId());
        save();
    }

    public boolean hasBackup(@NotNull UUID playerId) {
        return memoryBackups.containsKey(playerId);
    }

    public @Nullable PlayerBackup getBackup(@NotNull UUID playerId) {
        return memoryBackups.get(playerId);
    }

    public void restoreAllOnline() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (memoryBackups.containsKey(player.getUniqueId())) {
                restore(player);
            }
        }
    }

    private void restoreAllFromDisk() {
        if (backupConfig == null) return;
        for (String key : backupConfig.getKeys(false)) {
            try {
                UUID id = UUID.fromString(key);
                Player player = plugin.getServer().getPlayer(id);
                if (player != null && player.isOnline()) {
                    ItemStack[] contents = ((List<ItemStack>) backupConfig.getList(key + ".contents", new ArrayList<>()))
                            .toArray(new ItemStack[0]);
                    ItemStack[] armor = ((List<ItemStack>) backupConfig.getList(key + ".armor", new ArrayList<>()))
                            .toArray(new ItemStack[0]);
                    ItemStack offhand = backupConfig.getItemStack(key + ".offhand");
                    int level = backupConfig.getInt(key + ".level", 0);
                    float exp = (float) backupConfig.getDouble(key + ".exp", 0);
                    GameMode gm = GameMode.valueOf(backupConfig.getString(key + ".gamemode", "SURVIVAL"));
                    PlayerBackup backup = new PlayerBackup(id, contents, armor, offhand, level, exp, gm);
                    backup.restore(player);
                }
                backupConfig.set(key, null);
            } catch (Exception e) {
                plugin.getLogger().warning("Backup invalido: " + key);
            }
        }
        save();
    }

    private void removeFromDisk(@NotNull UUID playerId) {
        if (backupConfig != null) {
            backupConfig.set(playerId.toString(), null);
        }
    }
}