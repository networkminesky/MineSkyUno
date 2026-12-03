package net.mineskyuno.gui;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.model.TableSettings;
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

public final class HostSettingsGUI implements InventoryHolder {

    private static final int[] TURN_TIMES = {15, 30, 60, -1};
    private static final int[] INITIAL_CARDS = {5, 6, 7, 8, 9, 10};

    private final MineSkyUno plugin;
    private final GameTable table;
    private final Inventory inventory;

    private HostSettingsGUI(@NotNull MineSkyUno plugin, @NotNull GameTable table) {
        this.plugin = plugin;
        this.table = table;
        this.inventory = Bukkit.createInventory(this, 27,
                TextUtil.parse("<#" + TextUtil.PRIMARY + ">" + TextUtil.toSmallCaps("configurar mesa")));
        build();
    }

    public static void open(@NotNull MineSkyUno plugin, @NotNull Player player, @NotNull GameTable table) {
        player.openInventory(new HostSettingsGUI(plugin, table).getInventory());
        SoundUtil.buttonClick(player);
    }

    private void build() {
        TableSettings settings = table.getSettings();
        inventory.setItem(10, clockItem(settings.getTurnTimeSeconds()));
        inventory.setItem(12, cardsItem(settings.getInitialCards()));
        inventory.setItem(14, stackItem(settings.isStackDrawCards()));
        inventory.setItem(16, startItem(table.getPlayers().size()));
    }

    private @NotNull ItemStack clockItem(int current) {
        ItemStack item = new ItemStack(Material.CLOCK);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String label = current < 0 ? TextUtil.toSmallCaps("ilimitado") : current + "s";
            meta.displayName(TextUtil.parse("<#" + TextUtil.PRIMARY + ">" + TextUtil.toSmallCaps("tempo por turno")
                    + " <#52525B>• <#FFFFFF>" + label));
            meta.lore(java.util.List.of(TextUtil.parse("<#" + TextUtil.MUTED + ">" + TextUtil.toSmallCaps("clique para alternar"))));
            item.setItemMeta(meta);
        }
        return item;
    }

    private @NotNull ItemStack cardsItem(int current) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<#" + TextUtil.PRIMARY + ">" + TextUtil.toSmallCaps("cartas iniciais")
                    + " <#52525B>• <#FFFFFF>" + current));
            meta.lore(java.util.List.of(TextUtil.parse("<#" + TextUtil.MUTED + ">" + TextUtil.toSmallCaps("clique para alternar"))));
            item.setItemMeta(meta);
        }
        return item;
    }

    private @NotNull ItemStack stackItem(boolean enabled) {
        ItemStack item = new ItemStack(enabled ? Material.LIME_DYE : Material.GRAY_DYE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String state = enabled ? TextUtil.toSmallCaps("ativado") : TextUtil.toSmallCaps("desativado");
            meta.displayName(TextUtil.parse("<#" + TextUtil.PRIMARY + ">" + TextUtil.toSmallCaps("acumular +2/+4")
                    + " <#52525B>• <#FFFFFF>" + state));
            meta.lore(java.util.List.of(TextUtil.parse("<#" + TextUtil.MUTED + ">" + TextUtil.toSmallCaps("clique para alternar"))));
            item.setItemMeta(meta);
        }
        return item;
    }

    private @NotNull ItemStack startItem(int players) {
        ItemStack item = new ItemStack(Material.EMERALD_BLOCK);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<#" + TextUtil.SUCCESS + ">" + TextUtil.toSmallCaps("iniciar partida")));
            meta.lore(java.util.List.of(
                    TextUtil.parse("<#" + TextUtil.MUTED + ">" + TextUtil.toSmallCaps("jogadores") + ": " + players + "/4")
            ));
            item.setItemMeta(meta);
        }
        return item;
    }

    public void handleClick(@NotNull Player player, int slot) {
        if (!player.getUniqueId().equals(table.getHostId())) return;
        TableSettings settings = table.getSettings();

        switch (slot) {
            case 10 -> {
                int next = nextTurnTime(settings.getTurnTimeSeconds());
                settings.setTurnTimeSeconds(next);
                SoundUtil.buttonClick(player);
            }
            case 12 -> {
                int next = nextInitialCards(settings.getInitialCards());
                settings.setInitialCards(next);
                SoundUtil.buttonClick(player);
            }
            case 14 -> {
                settings.setStackDrawCards(!settings.isStackDrawCards());
                SoundUtil.buttonClick(player);
            }
            case 16 -> {
                table.tryStartGame(player);
                player.closeInventory();
                return;
            }
            default -> {
                return;
            }
        }
        plugin.getTableManager().persistSettings(table);
        build();
    }

    private static int nextTurnTime(int current) {
        for (int i = 0; i < TURN_TIMES.length; i++) {
            if (TURN_TIMES[i] == current) return TURN_TIMES[(i + 1) % TURN_TIMES.length];
        }
        return TURN_TIMES[1];
    }

    private static int nextInitialCards(int current) {
        for (int i = 0; i < INITIAL_CARDS.length; i++) {
            if (INITIAL_CARDS[i] == current) return INITIAL_CARDS[(i + 1) % INITIAL_CARDS.length];
        }
        return 7;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public @NotNull GameTable getTable() {
        return table;
    }
}