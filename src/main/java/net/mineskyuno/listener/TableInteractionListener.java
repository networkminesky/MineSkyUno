package net.mineskyuno.listener;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameState;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.gui.HandGUI;
import net.mineskyuno.gui.HostSettingsGUI;
import net.mineskyuno.gui.WildColorGUI;
import net.mineskyuno.manager.SetupWizardManager;
import net.mineskyuno.model.Card;
import net.mineskyuno.model.Seat;
import net.mineskyuno.util.SoundUtil;
import net.mineskyuno.util.TextUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

public final class TableInteractionListener implements Listener {

    private final MineSkyUno plugin;

    public TableInteractionListener(@NotNull MineSkyUno plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockInteract(@NotNull PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        if (block == null) return;

        SetupWizardManager wizard = plugin.getSetupWizardManager();
        if (wizard.isInWizard(player.getUniqueId())) {
            if (wizard.handleBlockClick(player, block.getLocation())) {
                event.setCancelled(true);
            }
            return;
        }

        GameTable table = plugin.getTableManager().getTableAt(block.getLocation());
        if (table == null) return;

        if (sameBlock(block.getLocation(), table.getCenter())) {
            if (table.getState() == GameState.CONFIGURING || table.getState() == GameState.WAITING) {
                if (player.getUniqueId().equals(table.getHostId())) {
                    table.openHostMenu(player);
                    event.setCancelled(true);
                }
            }
            return;
        }

        Seat seat = table.getSeatAtBlock(block.getLocation());
        if (seat != null && !seat.isOccupied()) {
            if (table.trySitPlayer(player, seat)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onItemInteract(@NotNull PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) return;

        if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            int slot = player.getInventory().getHeldItemSlot();
            Material type = player.getInventory().getItemInMainHand().getType();

            if (slot >= 0 && slot <= 6) {
                Card card = table.cardFromHotbarSlot(player, slot);
                if (card != null && table.tryPlayCard(player, card)) {
                    event.setCancelled(true);
                }
            } else if (slot == 7) {
                table.tryDrawCard(player);
                event.setCancelled(true);
            } else if (slot == 8 || type == Material.CHEST || type == Material.BOOK) {
                table.openHandGui(player);
                event.setCancelled(true);
            } else if (type == Material.COMPARATOR && player.getUniqueId().equals(table.getHostId())) {
                table.openHostMenu(player);
                event.setCancelled(true);
            }
        }
    }

    private static boolean sameBlock(@NotNull org.bukkit.Location a, @NotNull org.bukkit.Location b) {
        return a.getWorld().equals(b.getWorld())
                && a.getBlockX() == b.getBlockX()
                && a.getBlockY() == b.getBlockY()
                && a.getBlockZ() == b.getBlockZ();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        InventoryHolder holder = event.getInventory().getHolder();

        if (holder instanceof HostSettingsGUI gui) {
            event.setCancelled(true);
            gui.handleClick(player, event.getRawSlot());
            return;
        }
        if (holder instanceof WildColorGUI gui) {
            event.setCancelled(true);
            gui.handleClick(player, event.getRawSlot());
            return;
        }
        if (holder instanceof HandGUI gui) {
            event.setCancelled(true);
            gui.handleClick(player, event.getRawSlot());
        }
    }
}