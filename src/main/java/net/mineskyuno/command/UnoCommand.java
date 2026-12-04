package net.mineskyuno.command;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.util.SoundUtil;
import net.mineskyuno.util.TextUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class UnoCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of("create", "finish", "delete", "list", "leave", "forcestart", "reload");

    private final MineSkyUno plugin;

    public UnoCommand(@NotNull MineSkyUno plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }

        String sub = args[0].toLowerCase();
        return switch (sub) {
            case "create" -> handleCreate(sender, args);
            case "finish" -> handleFinish(sender);
            case "delete" -> handleDelete(sender, args);
            case "list" -> handleList(sender);
            case "leave" -> handleLeave(sender);
            case "forcestart" -> handleForceStart(sender, args);
            case "reload" -> handleReload(sender);
            default -> {
                sendUsage(sender);
                yield true;
            }
        };
    }

    private boolean handleCreate(@NotNull CommandSender sender, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            TextUtil.send(sender, plugin.getMessage("player-only"));
            return true;
        }
        if (!sender.hasPermission("mineskyuno.admin")) {
            TextUtil.send(sender, plugin.getMessage("no-permission"));
            return true;
        }
        if (args.length < 2) {
            TextUtil.send(sender, "<prefix><#EF4444>ᴜꜱᴏ: /uno create (id)");
            return true;
        }
        plugin.getSetupWizardManager().startWizard(player, args[1]);
        return true;
    }

    private boolean handleFinish(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            TextUtil.send(sender, plugin.getMessage("player-only"));
            return true;
        }
        if (!sender.hasPermission("mineskyuno.admin")) {
            TextUtil.send(sender, plugin.getMessage("no-permission"));
            return true;
        }
        plugin.getSetupWizardManager().finishWizard(player);
        return true;
    }

    private boolean handleDelete(@NotNull CommandSender sender, @NotNull String[] args) {
        if (!sender.hasPermission("mineskyuno.admin")) {
            TextUtil.send(sender, plugin.getMessage("no-permission"));
            return true;
        }
        if (args.length < 2) {
            TextUtil.send(sender, "<prefix><#EF4444>ᴜꜱᴏ: /uno delete (id)");
            return true;
        }
        String id = args[1];
        if (plugin.getTableManager().deleteTable(id)) {
            Map<String, String> ph = Map.of("id", id);
            TextUtil.send(sender, TextUtil.replacePlaceholders(plugin.getMessage("table-deleted"), ph));
        } else {
            TextUtil.send(sender, plugin.getMessage("table-not-found"));
        }
        return true;
    }

    private boolean handleList(@NotNull CommandSender sender) {
        List<String> ids = plugin.getTableManager().getTableIds();
        if (ids.isEmpty()) {
            TextUtil.send(sender, "<prefix><#A1A1AA>" + TextUtil.toSmallCaps("nenhuma mesa cadastrada."));
        } else {
            TextUtil.send(sender, "<prefix><#38BDF8>" + TextUtil.toSmallCaps("mesas")
                    + " <#52525B>│ <#FFFFFF>" + String.join(", ", ids));
        }
        return true;
    }

    private boolean handleLeave(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            TextUtil.send(sender, plugin.getMessage("player-only"));
            return true;
        }
        GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        if (table == null) {
            TextUtil.send(player, plugin.getMessage("not-in-game"));
            return true;
        }
        table.leaveTable(player, true);
        TextUtil.send(player, plugin.getMessage("left-table"));
        SoundUtil.buttonClick(player);
        return true;
    }

    private boolean handleForceStart(@NotNull CommandSender sender, @NotNull String[] args) {
        if (!sender.hasPermission("mineskyuno.admin")) {
            TextUtil.send(sender, plugin.getMessage("no-permission"));
            return true;
        }

        GameTable table;
        if (args.length >= 2) {
            table = plugin.getTableManager().getTable(args[1]);
        } else if (sender instanceof Player player) {
            table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
        } else {
            table = null;
        }

        if (table == null) {
            TextUtil.send(sender, plugin.getMessage("table-not-found"));
            return true;
        }

        if (table.forceStart()) {
            Map<String, String> ph = Map.of("id", table.getId());
            TextUtil.send(sender, TextUtil.replacePlaceholders(plugin.getMessage("force-start-success"), ph));
        } else {
            TextUtil.send(sender, plugin.getMessage("force-start-failed"));
            if (sender instanceof Player player) {
                SoundUtil.error(player);
            }
        }
        return true;
    }

    private boolean handleReload(@NotNull CommandSender sender) {
        if (!sender.hasPermission("mineskyuno.admin")) {
            TextUtil.send(sender, plugin.getMessage("no-permission"));
            return true;
        }
        plugin.reloadPluginConfig();
        TextUtil.send(sender, plugin.getMessage("reload-success"));
        return true;
    }

    private void sendUsage(@NotNull CommandSender sender) {
        TextUtil.send(sender, "<prefix><#A1A1AA>/uno (create|finish|delete|list|leave|forcestart|reload)");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return filter(SUBCOMMANDS, args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("delete")) {
            return filter(plugin.getTableManager().getTableIds(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("forcestart")) {
            return filter(plugin.getTableManager().getTableIds(), args[1]);
        }
        return List.of();
    }

    private static @NotNull List<String> filter(@NotNull List<String> options, @NotNull String prefix) {
        String lower = prefix.toLowerCase();
        return options.stream().filter(s -> s.toLowerCase().startsWith(lower)).collect(Collectors.toCollection(ArrayList::new));
    }
}