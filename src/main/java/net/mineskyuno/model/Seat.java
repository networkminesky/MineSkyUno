package net.mineskyuno.model;

import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public final class Seat {

    private final int index;
    private final Location blockLocation;
    private Location sitLocation;
    private ArmorStand armorStand;
    private UUID occupantId;

    public Seat(int index, @NotNull Location blockLocation, @NotNull Location sitLocation) {
        this.index = index;
        this.blockLocation = blockLocation.clone();
        this.sitLocation = sitLocation.clone();
    }

    public int getIndex() {
        return index;
    }

    public @NotNull Location getBlockLocation() {
        return blockLocation.clone();
    }

    public @NotNull Location getSitLocation() {
        return sitLocation.clone();
    }

    public void setSitLocation(@NotNull Location sitLocation) {
        this.sitLocation = sitLocation.clone();
    }

    public @Nullable ArmorStand getArmorStand() {
        return armorStand;
    }

    public void setArmorStand(@Nullable ArmorStand armorStand) {
        this.armorStand = armorStand;
    }

    public boolean isOccupied() {
        return occupantId != null;
    }

    public @Nullable UUID getOccupantId() {
        return occupantId;
    }

    public void setOccupant(@Nullable UUID playerId) {
        this.occupantId = playerId;
    }

    public boolean isBlockAt(@NotNull Location loc) {
        return blockLocation.getBlockX() == loc.getBlockX()
                && blockLocation.getBlockY() == loc.getBlockY()
                && blockLocation.getBlockZ() == loc.getBlockZ()
                && blockLocation.getWorld().equals(loc.getWorld());
    }

    public @Nullable Player getOccupant() {
        if (occupantId == null) return null;
        return org.bukkit.Bukkit.getPlayer(occupantId);
    }

    public void clear() {
        occupantId = null;
        if (armorStand != null && !armorStand.isDead()) {
            armorStand.getPassengers().forEach(armorStand::removePassenger);
        }
    }
}