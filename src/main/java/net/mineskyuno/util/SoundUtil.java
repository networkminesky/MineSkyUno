package net.mineskyuno.util;

import net.mineskyuno.MineSkyUno;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class SoundUtil {

    private SoundUtil() {}

    public static void play(@NotNull Player player, @NotNull String configKey) {
        String path = "sounds." + configKey;
        String soundName = MineSkyUno.getInstance().getConfig().getString(path, "UI_BUTTON_CLICK");
        try {
            Sound sound = Sound.valueOf(soundName);
            player.playSound(player.getLocation(), sound, 0.6f, 1.2f);
        } catch (IllegalArgumentException ignored) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        }
    }

    public static void cardPlay(@NotNull Player player) {
        play(player, "card-play");
    }

    public static void cardPlace(@NotNull Player player) {
        play(player, "card-place");
    }

    public static void cardDraw(@NotNull Player player) {
        play(player, "card-draw");
    }

    public static void buttonClick(@NotNull Player player) {
        play(player, "button-click");
    }

    public static void unoCall(@NotNull Player player) {
        play(player, "uno-call");
    }

    public static void error(@NotNull Player player) {
        play(player, "error");
    }

    public static void gameStart(@NotNull Player player) {
        play(player, "game-start");
    }

    public static void gameEnd(@NotNull Player player) {
        play(player, "game-end");
    }
}