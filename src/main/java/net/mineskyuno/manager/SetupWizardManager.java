package net.mineskyuno.manager;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.util.SoundUtil;
import net.mineskyuno.util.TextUtil;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class SetupWizardManager {

    public enum WizardState {
        SELECT_CENTER,
        READY_TO_FINISH
    }

    public static final class WizardSession {
        private final String tableId;
        private WizardState state = WizardState.SELECT_CENTER;
        private Location center;

        public WizardSession(@NotNull String tableId) {
            this.tableId = tableId;
        }

        public @NotNull String getTableId() {
            return tableId;
        }

        public @NotNull WizardState getState() {
            return state;
        }

        public void setState(@NotNull WizardState state) {
            this.state = state;
        }

        public @Nullable Location getCenter() {
            return center;
        }

        public void setCenter(@NotNull Location center) {
            this.center = center.clone();
        }

        public boolean canFinish() {
            return center != null;
        }
    }

    private final MineSkyUno plugin;
    private final TableManager tableManager;
    private final Map<UUID, WizardSession> sessions = new HashMap<>();

    public SetupWizardManager(@NotNull MineSkyUno plugin, @NotNull TableManager tableManager) {
        this.plugin = plugin;
        this.tableManager = tableManager;
    }

    public boolean startWizard(@NotNull Player player, @NotNull String tableId) {
        if (tableManager.hasTable(tableId)) {
            TextUtil.send(player, plugin.getMessage("table-exists"));
            return false;
        }
        if (sessions.containsKey(player.getUniqueId())) {
            sessions.remove(player.getUniqueId());
        }
        sessions.put(player.getUniqueId(), new WizardSession(tableId));
        TextUtil.send(player, plugin.getMessage("table-created"));
        SoundUtil.buttonClick(player);
        return true;
    }

    public boolean handleBlockClick(@NotNull Player player, @NotNull Location blockLoc) {
        WizardSession session = sessions.get(player.getUniqueId());
        if (session == null) return false;

        if (session.getState() == WizardState.SELECT_CENTER) {
            session.setCenter(blockLoc);
            session.setState(WizardState.READY_TO_FINISH);
            TextUtil.send(player, plugin.getMessage("table-center-set"));
            SoundUtil.buttonClick(player);
            return true;
        }
        return false;
    }

    public boolean finishWizard(@NotNull Player player) {
        WizardSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            TextUtil.send(player, plugin.getMessage("not-in-setup"));
            return false;
        }
        if (!session.canFinish()) {
            TextUtil.send(player, plugin.getMessage("setup-incomplete"));
            SoundUtil.error(player);
            return false;
        }

        boolean created = tableManager.createTable(session.getTableId(), session.getCenter());
        sessions.remove(player.getUniqueId());

        if (created) {
            Map<String, String> ph = Map.of("id", session.getTableId());
            TextUtil.send(player, TextUtil.replacePlaceholders(plugin.getMessage("table-finished"), ph));
            SoundUtil.gameStart(player);
        }
        return created;
    }

    public void cancelWizard(@NotNull UUID playerId) {
        sessions.remove(playerId);
    }

    public boolean isInWizard(@NotNull UUID playerId) {
        return sessions.containsKey(playerId);
    }

    public @Nullable WizardSession getSession(@NotNull UUID playerId) {
        return sessions.get(playerId);
    }
}
