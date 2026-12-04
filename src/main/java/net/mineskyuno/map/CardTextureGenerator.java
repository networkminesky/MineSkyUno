package net.mineskyuno.map;

import net.mineskyuno.model.Card;
import net.mineskyuno.model.CardColor;
import net.mineskyuno.model.CardType;
import net.mineskyuno.util.TextUtil;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

public final class CardTextureGenerator {

    public static final int SIZE = 128;

    private final Map<String, BufferedImage> cache = new HashMap<>();
    private final Map<CardColor, Color> paletteColors;

    public CardTextureGenerator() {
        paletteColors = new EnumMap<>(CardColor.class);
        paletteColors.put(CardColor.RED, new Color(180, 50, 50));
        paletteColors.put(CardColor.BLUE, new Color(55, 95, 180));
        paletteColors.put(CardColor.GREEN, new Color(50, 140, 60));
        paletteColors.put(CardColor.YELLOW, new Color(210, 185, 45));
        paletteColors.put(CardColor.WILD, new Color(40, 40, 45));
        preRenderAll();
    }

    private void preRenderAll() {
        cache.put("DECK_BACK", renderDeckBack());
        for (CardColor color : CardColor.values()) {
            if (color == CardColor.WILD) continue;
            for (CardType type : CardType.values()) {
                if (type.isWild()) continue;
                if (color != CardColor.WILD || !type.isWild()) {
                    Card card = new Card(color, type);
                    cache.put(card.textureKey(), renderCard(card));
                }
            }
        }
        cache.put("WILD", renderCard(new Card(CardColor.WILD, CardType.WILD)));
        cache.put("WILD_DRAW_FOUR", renderCard(new Card(CardColor.WILD, CardType.WILD_DRAW_FOUR)));
    }

    public @NotNull BufferedImage getTexture(@NotNull String key) {
        return cache.getOrDefault(key, cache.get("DECK_BACK"));
    }

    public @NotNull BufferedImage getCardTexture(@NotNull Card card) {
        return getTexture(card.textureKey());
    }

    private @NotNull BufferedImage renderDeckBack() {
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

        g.setColor(new Color(30, 30, 35));
        g.fillRect(0, 0, SIZE, SIZE);
        g.setColor(Color.WHITE);
        g.drawRect(2, 2, SIZE - 5, SIZE - 5);

        g.setColor(new Color(56, 189, 248));
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        drawCentered(g, TextUtil.toSmallCaps("minesky"), SIZE / 2 - 8);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        drawCentered(g, TextUtil.toSmallCaps("uno"), SIZE / 2 + 12);

        g.dispose();
        return img;
    }

    private @NotNull BufferedImage renderCard(@NotNull Card card) {
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

        CardColor color = card.getColor();
        Color bg = paletteColors.getOrDefault(color, Color.DARK_GRAY);
        if (card.getType().isWild()) {
            // Visual de coringa: quatro quadrantes das cores do UNO (evita o
            // padrao preto/vermelho/amarelo que lembra a bandeira da Alemanha).
            int half = SIZE / 2;
            g.setColor(paletteColors.get(CardColor.RED));
            g.fillRect(0, 0, half, half);
            g.setColor(paletteColors.get(CardColor.BLUE));
            g.fillRect(half, 0, half, half);
            g.setColor(paletteColors.get(CardColor.GREEN));
            g.fillRect(0, half, half, half);
            g.setColor(paletteColors.get(CardColor.YELLOW));
            g.fillRect(half, half, half, half);
        } else {
            g.setColor(bg);
            g.fillRect(0, 0, SIZE, SIZE);
        }

        g.setColor(Color.WHITE);
        g.drawRect(2, 2, SIZE - 5, SIZE - 5);

        String symbol = symbolFor(card.getType());
        g.setFont(new Font("SansSerif", Font.BOLD, 36));
        g.setColor(Color.WHITE);
        drawCentered(g, symbol, SIZE / 2 + 6);

        // Barra de orientacao para 6/9 (evita confusao ao girar a carta)
        if (card.getType() == CardType.SIX || card.getType() == CardType.NINE) {
            int barWidth = 30;
            g.fillRect((SIZE - barWidth) / 2, SIZE / 2 + 14, barWidth, 4);
        }

        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        g.drawString(symbol, 8, 20);
        g.drawString(symbol, SIZE - 24, SIZE - 8);
        if (card.getType() == CardType.SIX || card.getType() == CardType.NINE) {
            g.fillRect(SIZE - 26, SIZE - 5, 14, 3);
        }

        g.dispose();
        return img;
    }

    private static @NotNull String symbolFor(@NotNull CardType type) {
        if (type.isNumber()) return String.valueOf(type.getNumericValue());
        return switch (type) {
            case SKIP -> "⊘";
            case REVERSE -> "⇄";
            case DRAW_TWO -> "+2";
            case WILD -> "★";
            case WILD_DRAW_FOUR -> "+4";
            default -> "?";
        };
    }

    private static void drawCentered(Graphics2D g, String text, int y) {
        int w = g.getFontMetrics().stringWidth(text);
        g.drawString(text, (SIZE - w) / 2, y);
    }
}