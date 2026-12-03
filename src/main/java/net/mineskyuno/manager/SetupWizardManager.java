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
        SELECT_SEATS,
        READY_TO_FINISH
    }

    public static final class WizardSession {
        private final String tableId;
        private WizardState state = WizardState.SELECT_CENTER;
        private Location center;
        private final List<Location> seatBlocks = new ArrayList<>();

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

        public @NotNull List<Location> getSeatBlocks() {
            return Collections.unmodifiableList(seatBlocks);
        }

        public boolean addSeat(@NotNull Location loc) {
            if (seatBlocks.size() >= 4) return false;
            for (Location existing : seatBlocks) {
                if (sameBlock(existing, loc)) return false;
            }
            seatBlocks.add(loc.clone());
            return true;
        }

        public boolean canFinish() {
            return center != null && seatBlocks.size() >= 2;
        }

        private static boolean sameBlock(@NotNull Location a, @NotNull Location b) {
            return a.getWorld().equals(b.getWorld())
                    && a.getBlockX() == b.getBlockX()
                    && a.getBlockY() == b.getBlockY()
                    && a.getBlockZ() == b.getBlockZ();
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
            session.setState(WizardState.SELECT_SEATS);
            TextUtil.send(player, plugin.getMessage("table-center-set"));
            SoundUtil.buttonClick(player);
            return true;
        }

        if (session.getState() == WizardState.SELECT_SEATS
                || session.getState() == WizardState.READY_TO_FINISH) {
            if (session.getCenter() != null && sameBlock(session.getCenter(), blockLoc)) {
                TextUtil.send(player, "<prefix><#EF4444>ᴇꜱꜱᴇ ʙʟᴏᴄᴏ ᴇ ᴏ ᴄᴇɴᴛʀᴏ ᴅᴀ ᴍᴇꜱᴀ.");
                return true;
            }
            if (!session.addSeat(blockLoc)) {
                if (session.getSeatBlocks().size() >= 4) {
                    TextUtil.send(player, "<prefix><#EF4444>ᴍᴀxɪᴍᴏ ᴅᴇ 4 ᴀꜱꜱᴇɴᴛᴏꜱ.");
                }
                return true;
            }
            int count = session.getSeatBlocks().size();
            Map<String, String> ph = Map.of("seat", String.valueOf(count), "count", String.valueOf(count));
            TextUtil.send(player, TextUtil.replacePlaceholders(plugin.getMessage("table-seat-set"), ph));
            if (session.canFinish()) {
                session.setState(WizardState.READY_TO_FINISH);
            }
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

        boolean created = tableManager.createTable(
                session.getTableId(),
                session.getCenter(),
                new ArrayList<>(session.getSeatBlocks())
        );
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

    private static boolean sameBlock(@NotNull Location a, @NotNull Location b) {
        return a.getWorld().equals(b.getWorld())
                && a.getBlockX() == b.getBlockX()
                && a.getBlockY() == b.getBlockY()
                && a.getBlockZ() == b.getBlockZ();
    }
}