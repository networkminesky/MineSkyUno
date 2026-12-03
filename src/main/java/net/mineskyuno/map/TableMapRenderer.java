package net.mineskyuno.map;

import net.mineskyuno.model.Card;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Color;
import java.awt.image.BufferedImage;

public final class TableMapRenderer extends MapRenderer {

    public enum MapRole {
        DECK_BACK,
        TOP_CARD
    }

    private final CardTextureGenerator textureGenerator;
    private final MapRole role;
    private volatile boolean dirty = true;
    private volatile @Nullable Card topCard;

    public TableMapRenderer(@NotNull CardTextureGenerator textureGenerator, @NotNull MapRole role) {
        super(false);
        this.textureGenerator = textureGenerator;
        this.role = role;
    }

    public void markDirty() {
        dirty = true;
    }

    public void setTopCard(@Nullable Card card) {
        if (role != MapRole.TOP_CARD) return;
        this.topCard = card;
        dirty = true;
    }

    @Override
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull org.bukkit.entity.Player player) {
        if (!dirty) return;

        BufferedImage image = role == MapRole.DECK_BACK
                ? textureGenerator.getTexture("DECK_BACK")
                : (topCard != null ? textureGenerator.getCardTexture(topCard) : textureGenerator.getTexture("DECK_BACK"));

        drawImageToCanvas(canvas, image);
        dirty = false;
    }

    private void drawImageToCanvas(@NotNull MapCanvas canvas, @NotNull BufferedImage image) {
        int w = Math.min(CardTextureGenerator.SIZE, 128);
        int h = Math.min(CardTextureGenerator.SIZE, 128);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                int rgb = image.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                canvas.setPixelColor(x, y, new Color(r, g, b));
            }
        }
    }
}