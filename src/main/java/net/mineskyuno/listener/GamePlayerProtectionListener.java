package net.mineskyuno.listener;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.util.SoundUtil;
import net.mineskyuno.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class GamePlayerProtectionListener implements Listener {

    private final MineSkyUno plugin;
    private final Map<UUID, Long> lastLeavePrompt = new HashMap<>();

    public GamePlayerProtectionListener(@NotNull MineSkyUno plugin) {
        this.plugin = plugin;
    }

    private boolean isAtTable(@NotNull Player player) {
        return plugin.getTableManager().getPlayerTable(player.getUniqueId()) != null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(@NotNull PlayerDropItemEvent event) {
        if (isAtTable(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!isAtTable(player)) return;
        if (event.getView().getTopInventory().getHolder() instanceof net.mineskyuno.gui.HostSettingsGUI
                || event.getView().getTopInventory().getHolder() instanceof net.mineskyuno.gui.WildColorGUI) {
            return;
        }
        if (event.getClickedInventory() == player.getInventory()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (isAtTable(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        if (isAtTable(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        if (isAtTable(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHand(@NotNull PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) return;
        event.setCancelled(true);
        table.handleUnoCall(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(@NotNull EntityDamageEvent event) {
        Entity entity = event.getEntity();
        if (!entity.getPersistentDataContainer().has(GameTable.TABLE_ENTITY_KEY, PersistentDataType.STRING)) {
            return;
        }
        event.setCancelled(true);

        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Player player) {
            GameTable table = findFrameTable(entity);
            if (table != null) {
                if (!table.hasPlayer(player.getUniqueId())
                        && (table.getState() == net.mineskyuno.game.GameState.WAITING
                        || table.getState() == net.mineskyuno.game.GameState.CONFIGURING)) {
                    table.tryJoinPlayer(player);
                } else {
                    table.tryDrawCard(player);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(@NotNull HangingBreakEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(GameTable.TABLE_ENTITY_KEY, PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    private @Nullable GameTable findFrameTable(@NotNull Entity entity) {
        for (GameTable table : plugin.getTableManager().getTables()) {
            if (table.isDeckFrame(entity) || table.isTopFrame(entity)) {
                return table;
            }
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(@NotNull AsyncChatEvent event) {
        Player player = event.getPlayer();
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (!plain.equalsIgnoreCase("uno")) return;

        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) return;

        Bukkit.getScheduler().runTask(plugin, () -> table.handleUnoCall(player));
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onMove(@NotNull PlayerMoveEvent event) {
        Player player = event.getPlayer();
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) return;

        Location to = event.getTo();
        if (to == null) return;

        Location center = table.getCenter().add(0.5, 0.0, 0.5);
        double maxDistance = plugin.getConfig().getDouble("limits.max-distance", 10.0);

        boolean wrongWorld = to.getWorld() == null || !to.getWorld().equals(center.getWorld());
        if (!wrongWorld && to.distanceSquared(center) <= maxDistance * maxDistance) {
            return;
        }

        Location back = table.getCenter().add(0.5, 1.0, 0.5);
        back.setYaw(player.getLocation().getYaw());
        back.setPitch(player.getLocation().getPitch());
        player.teleport(back);

        long now = System.currentTimeMillis();
        long last = lastLeavePrompt.getOrDefault(player.getUniqueId(), 0L);
        if (now - last > 4000L) {
            lastLeavePrompt.put(player.getUniqueId(), now);
            TextUtil.send(player, plugin.getMessage("leave-reminder"));
            SoundUtil.error(player);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onCommandPreprocess(@NotNull PlayerCommandPreprocessEvent event) {
        String message = event.getMessage();
        if (message == null || !message.regionMatches(true, 0, "/sair", 0, 5)) return;
        if (message.length() > 5 && !Character.isWhitespace(message.charAt(5))) return;

        event.setCancelled(true);

        Player player = event.getPlayer();
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) {
            TextUtil.send(player, plugin.getMessage("not-in-game"));
            return;
        }

        table.leaveTable(player, true);
        lastLeavePrompt.remove(player.getUniqueId());
        TextUtil.send(player, plugin.getMessage("left-table"));
        SoundUtil.buttonClick(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        lastLeavePrompt.remove(player.getUniqueId());
        plugin.getCardDisplayManager().onQuit(player);
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) return;

        table.leaveTable(player, false);
        plugin.getInventoryBackupManager().save();
    }
}
