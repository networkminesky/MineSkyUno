package net.mineskyuno.game;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameTable.TurnDirection;
import net.mineskyuno.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TurnManager {

    private final MineSkyUno plugin;
    private final GameTable table;
    private int secondsRemaining;
    private @Nullable BukkitTask timerTask;
    private final Map<UUID, Integer> consecutiveTimeouts = new HashMap<>();

    public TurnManager(@NotNull MineSkyUno plugin, @NotNull GameTable table) {
        this.plugin = plugin;
        this.table = table;
    }

    public void startTurnTimer() {
        cancelTimer();
        if (table.getSettings().isUnlimitedTime()) {
            secondsRemaining = -1;
            return;
        }
        secondsRemaining = table.getSettings().getTurnTimeSeconds();
        timerTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (table.getState() != GameState.PLAYING && table.getState() != GameState.WILD_COLOR_SELECT) {
                cancelTimer();
                return;
            }
            if (secondsRemaining <= 0) {
                handleTimeout();
                return;
            }
            secondsRemaining--;
            table.updateDisplay();
            Player current = table.getCurrentPlayer();
            if (current != null) {
                TextUtil.actionBar(current, "<#38BDF8>ꜱᴜᴀ ᴠᴇᴢ • " + secondsRemaining + "ꜱ");
            }
        }, 20L, 20L);
    }

    public void cancelTimer() {
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
    }

    public int getSecondsRemaining() {
        return secondsRemaining;
    }

    public void resetTimeoutCount(@NotNull UUID playerId) {
        consecutiveTimeouts.remove(playerId);
    }

    private void handleTimeout() {
        Player current = table.getCurrentPlayer();
        if (current == null) {
            table.advanceTurn();
            return;
        }
        UUID id = current.getUniqueId();
        int count = consecutiveTimeouts.getOrDefault(id, 0) + 1;
        consecutiveTimeouts.put(id, count);

        if (count >= 2) {
            table.removePlayerFromGame(current, true);
            consecutiveTimeouts.remove(id);
            return;
        }

        table.forceDrawCard(current, 1);
        Map<String, String> ph = Map.of("player", current.getName());
        table.broadcastMessage(TextUtil.replacePlaceholders(
                plugin.getMessage("player-timeout"), ph));
        table.advanceTurn();
    }

    public @NotNull TurnDirection getDirection() {
        return table.getDirection();
    }

    public void clear() {
        cancelTimer();
        consecutiveTimeouts.clear();
    }
}