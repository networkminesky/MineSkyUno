package net.mineskyuno.gui;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GamePlayer;
import net.mineskyuno.game.GameState;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.model.Card;
import net.mineskyuno.util.SoundUtil;
import net.mineskyuno.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public final class HandGUI implements InventoryHolder {

    private final MineSkyUno plugin;
    private final GameTable table;
    private final Player viewer;
    private final Inventory inventory;

    private HandGUI(@NotNull MineSkyUno plugin, @NotNull Player viewer, @NotNull GameTable table) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.table = table;
        this.inventory = Bukkit.createInventory(this, 54,
                TextUtil.parse("<#" + TextUtil.PRIMARY + ">" + TextUtil.toSmallCaps("sua mao")));
        build();
    }

    public static void open(@NotNull MineSkyUno plugin, @NotNull Player player, @NotNull GameTable table) {
        player.openInventory(new HandGUI(plugin, player, table).getInventory());
        SoundUtil.buttonClick(player);
    }

    private void build() {
        GamePlayer gp = table.getGamePlayer(viewer.getUniqueId());
        if (gp == null) return;

        List<Card> hand = gp.getHand();
        var current = table.getCurrentPlayer();
        boolean myTurn = current != null
                && current.getUniqueId().equals(viewer.getUniqueId())
                && table.getState() == GameState.PLAYING;

        for (int i = 0; i < Math.min(hand.size(), 45); i++) {
            Card card = hand.get(i);
            boolean playable = myTurn && table.getTopCard() != null && card.isPlayableOn(table.getTopCard());
            inventory.setItem(i, cardItem(card, playable));
        }

        inventory.setItem(49, exitItem());
    }

    private @NotNull ItemStack cardItem(@NotNull Card card, boolean glint) {
        Material mat = switch (card.getColor()) {
            case RED -> Material.RED_CONCRETE;
            case BLUE -> Material.LIGHT_BLUE_CONCRETE;
            case GREEN -> Material.LIME_CONCRETE;
            case YELLOW -> Material.YELLOW_CONCRETE;
            default -> card.getType() == net.mineskyuno.model.CardType.WILD_DRAW_FOUR
                    ? Material.ENDER_EYE : Material.NETHER_STAR;
        };
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(TextUtil.cardDisplayName(card)));
            meta.setEnchantmentGlintOverride(glint);
            item.setItemMeta(meta);
        }
        return item;
    }

    private @NotNull ItemStack exitItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<#" + TextUtil.ERROR + ">" + TextUtil.toSmallCaps("sair da mesa")));
            item.setItemMeta(meta);
        }
        return item;
    }

    public void handleClick(@NotNull Player player, int slot) {
        if (slot == 49) {
            player.closeInventory();
            table.unsitPlayer(player, true);
            TextUtil.send(player, plugin.getMessage("left-table"));
            SoundUtil.buttonClick(player);
            return;
        }

        GamePlayer gp = table.getGamePlayer(player.getUniqueId());
        if (gp == null) return;

        List<Card> hand = gp.getHand();
        if (slot < 0 || slot >= hand.size() || slot >= 45) return;

        Card card = hand.get(slot);
        if (table.tryPlayCard(player, card)) {
            player.closeInventory();
            table.updateHotbar(player);
        }
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public @NotNull GameTable getTable() {
        return table;
    }
}