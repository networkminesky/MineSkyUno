package net.mineskyuno.model;

public enum CardColor {
    RED,
    BLUE,
    GREEN,
    YELLOW,
    WILD;

    public boolean isWild() {
        return this == WILD;
    }

    public String displayKey() {
        return switch (this) {
            case RED -> "vermelho";
            case BLUE -> "azul";
            case GREEN -> "verde";
            case YELLOW -> "amarelo";
            case WILD -> "coringa";
        };
    }

    public static CardColor fromString(String s) {
        try {
            return valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}