package net.mineskyuno.listener;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameState;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.gui.HostSettingsGUI;
import net.mineskyuno.gui.WildColorGUI;
import net.mineskyuno.manager.SetupWizardManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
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
                if (!table.hasPlayer(player.getUniqueId())) {
                    if (table.tryJoinPlayer(player)) {
                        event.setCancelled(true);
                    }
                } else if (player.getUniqueId().equals(table.getHostId())) {
                    table.openHostMenu(player);
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractionClick(@NotNull PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();

        if (event.getRightClicked() instanceof GlowItemFrame frame) {
            for (GameTable table : plugin.getTableManager().getTables()) {
                if (table.isDeckFrame(frame) || table.isTopFrame(frame)) {
                    event.setCancelled(true);
                    if (!table.hasPlayer(player.getUniqueId())
                            && (table.getState() == GameState.WAITING || table.getState() == GameState.CONFIGURING)) {
                        table.tryJoinPlayer(player);
                    } else {
                        table.tryDrawCard(player);
                    }
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onItemInteract(@NotNull PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) return;

        if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_AIR) {
            if (plugin.getCardDisplayManager().tryPlaySelected(player)) {
                event.setCancelled(true);
                return;
            }
            // Sem stack para empilhar, clicar no ar tambem compra o stack pendente.
            if (table.getPendingDrawStack() > 0 && table.tryDrawCard(player)) {
                event.setCancelled(true);
                return;
            }
        }

        if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            Material type = player.getInventory().getItemInMainHand().getType();

            if (type == Material.COMPARATOR && player.getUniqueId().equals(table.getHostId())) {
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
    public void onInventoryClose(@NotNull InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!(event.getInventory().getHolder() instanceof WildColorGUI gui)) return;

        GameTable table = gui.getTable();
        if (table.getState() != GameState.WILD_COLOR_SELECT) return;
        if (!table.hasPlayer(player.getUniqueId())) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (table.getState() == GameState.WILD_COLOR_SELECT
                    && player.isOnline()
                    && table.hasPlayer(player.getUniqueId())) {
                player.openInventory(gui.getInventory());
            }
        });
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
        }
    }
}