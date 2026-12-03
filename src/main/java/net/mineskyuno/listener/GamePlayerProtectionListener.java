package net.mineskyuno.listener;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.util.TextUtil;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.jetbrains.annotations.NotNull;

public final class GamePlayerProtectionListener implements Listener {

    private final MineSkyUno plugin;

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
        if (event.getView().getTopInventory().getHolder() instanceof net.mineskyuno.gui.HandGUI
                || event.getView().getTopInventory().getHolder() instanceof net.mineskyuno.gui.HostSettingsGUI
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
    public void onDismount(@NotNull EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) return;

        Entity vehicle = event.getDismounted();
        boolean isTableSeat = table.getSeats().stream()
                .anyMatch(s -> s.getArmorStand() != null && s.getArmorStand().equals(vehicle));
        if (!isTableSeat) return;

        table.unsitPlayer(player, true);
        TextUtil.send(player, plugin.getMessage("left-table"));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) return;

        table.unsitPlayer(player, false);
        plugin.getInventoryBackupManager().save();
    }
}