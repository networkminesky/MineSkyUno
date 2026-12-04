package net.mineskyuno.model;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Random;

public final class Card {

    private final CardColor color;
    private final CardType type;
    private CardColor chosenColor;

    public Card(@NotNull CardColor color, @NotNull CardType type) {
        this.color = color;
        this.type = type;
    }

    public Card(@NotNull CardColor color, @NotNull CardType type, @Nullable CardColor chosenColor) {
        this.color = color;
        this.type = type;
        this.chosenColor = chosenColor;
    }

  public @NotNull CardColor getColor() {
        return color;
    }

    public @NotNull CardType getType() {
        return type;
    }

    public @Nullable CardColor getChosenColor() {
        return chosenColor;
    }

    public void setChosenColor(@Nullable CardColor chosenColor) {
        this.chosenColor = chosenColor;
    }

    public @NotNull CardColor effectiveColor() {
        if (type.isWild() && chosenColor != null) {
            return chosenColor;
        }
        return color;
    }

    public boolean isPlayableOn(@NotNull Card top) {
        if (type.isWild()) return true;

        // Coringa sem cor valida (por exemplo apos uma selecao perdida) deve
        // aceitar qualquer carta, em vez de travar a partida com "carta invalida".
        if (top.getType().isWild()
                && (top.getChosenColor() == null || top.getChosenColor() == CardColor.WILD)) {
            return true;
        }

        CardColor effective = top.effectiveColor();
        if (color == effective) return true;
        if (type == top.getType()) return true;

        return type.isNumber() && top.getType().isNumber()
                && type.getNumericValue() == top.getType().getNumericValue();
    }

    public @NotNull String textureKey() {
        if (type.isWild()) {
            return type == CardType.WILD ? "WILD" : "WILD_DRAW_FOUR";
        }
        return color.name() + "_" + type.name();
    }

    public @NotNull String serialize() {
        if (chosenColor != null) {
            return color.name() + ":" + type.name() + ":" + chosenColor.name();
        }
        return color.name() + ":" + type.name();
    }

    public static @Nullable Card deserialize(@NotNull String data) {
        String[] parts = data.split(":");
        if (parts.length < 2) return null;
        CardColor color = CardColor.fromString(parts[0]);
        CardType type = CardType.fromString(parts[1]);
        if (color == null || type == null) return null;
        Card card = new Card(color, type);
        if (parts.length >= 3) {
            CardColor chosen = CardColor.fromString(parts[2]);
            card.setChosenColor(chosen);
        }
        return card;
    }

    public static @NotNull Card randomWildColor(@NotNull Card wild, @NotNull Random random) {
        CardColor[] colors = {CardColor.RED, CardColor.BLUE, CardColor.GREEN, CardColor.YELLOW};
        Card copy = new Card(wild.getColor(), wild.getType());
        copy.setChosenColor(colors[random.nextInt(colors.length)]);
        return copy;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Card card)) return false;
        return color == card.color && type == card.type
                && Objects.equals(chosenColor, card.chosenColor);
    }

    @Override
    public int hashCode() {
        return Objects.hash(color, type, chosenColor);
    }

    @Override
    public String toString() {
        String base = color.name() + " " + type.name();
        if (chosenColor != null) {
            base += " (" + chosenColor.name() + ")";
        }
        return base;
    }
}