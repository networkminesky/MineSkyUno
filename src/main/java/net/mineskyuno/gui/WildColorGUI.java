package net.mineskyuno.gui;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameState;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.model.Card;
import net.mineskyuno.model.CardColor;
import net.mineskyuno.util.SoundUtil;
import net.mineskyuno.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

public final class WildColorGUI implements InventoryHolder {

    private static final int[] COLOR_SLOTS = {11, 13, 15, 17};
    private static final CardColor[] COLORS = {CardColor.RED, CardColor.BLUE, CardColor.GREEN, CardColor.YELLOW};
    private static final Material[] MATERIALS = {
            Material.RED_CONCRETE, Material.LIGHT_BLUE_CONCRETE, Material.LIME_CONCRETE, Material.YELLOW_CONCRETE
    };

    private final MineSkyUno plugin;
    private final GameTable table;
    private final Card wildCard;
    private final Inventory inventory;
    private BukkitTask timeoutTask;

    private WildColorGUI(@NotNull MineSkyUno plugin, @NotNull GameTable table, @NotNull Card wildCard) {
        this.plugin = plugin;
        this.table = table;
        this.wildCard = wildCard;
        this.inventory = Bukkit.createInventory(this, 27,
                TextUtil.parse("<#" + TextUtil.PRIMARY + ">" + TextUtil.toSmallCaps("escolha a cor")));
        build();
    }

    public static void open(@NotNull MineSkyUno plugin, @NotNull Player player, @NotNull GameTable table, @NotNull Card wildCard) {
        WildColorGUI gui = new WildColorGUI(plugin, table, wildCard);
        player.openInventory(gui.getInventory());
        SoundUtil.buttonClick(player);
        gui.startTimeout(player);
    }

    private void build() {
        for (int i = 0; i < COLORS.length; i++) {
            ItemStack item = new ItemStack(MATERIALS[i]);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse(TextUtil.colorTag(COLORS[i]) + TextUtil.toSmallCaps(COLORS[i].displayKey())));
                item.setItemMeta(meta);
            }
            inventory.setItem(COLOR_SLOTS[i], item);
        }
    }

    private void startTimeout(@NotNull Player player) {
        int timeout = plugin.getConfig().getInt("defaults.wild-color-timeout", 10);
        timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (table.getState() != GameState.WILD_COLOR_SELECT) return;
            if (!player.isOnline()) return;
            CardColor random = COLORS[new Random().nextInt(COLORS.length)];
            table.completeWildPlay(player, wildCard, random);
            player.closeInventory();
        }, timeout * 20L);
    }

    public void handleClick(@NotNull Player player, int slot) {
        if (table.getState() != GameState.WILD_COLOR_SELECT) return;

        for (int i = 0; i < COLOR_SLOTS.length; i++) {
            if (COLOR_SLOTS[i] == slot) {
                if (timeoutTask != null) timeoutTask.cancel();
                SoundUtil.buttonClick(player);
                table.completeWildPlay(player, wildCard, COLORS[i]);
                player.closeInventory();
                return;
            }
        }
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public @NotNull GameTable getTable() {
        return table;
    }

    public @NotNull Card getWildCard() {
        return wildCard;
    }
}