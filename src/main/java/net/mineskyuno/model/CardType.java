package net.mineskyuno.model;

public enum CardType {
    ZERO(0, "0"),
    ONE(1, "1"),
    TWO(2, "2"),
    THREE(3, "3"),
    FOUR(4, "4"),
    FIVE(5, "5"),
    SIX(6, "6"),
    SEVEN(7, "7"),
    EIGHT(8, "8"),
    NINE(9, "9"),
    SKIP(-1, "pular"),
    REVERSE(-2, "inverter"),
    DRAW_TWO(-3, "+2"),
    WILD(-4, "coringa"),
    WILD_DRAW_FOUR(-5, "+4");

    private final int numericValue;
    private final String key;

    CardType(int numericValue, String key) {
        this.numericValue = numericValue;
        this.key = key;
    }

    public int getNumericValue() {
        return numericValue;
    }

    public String getKey() {
        return key;
    }

    public boolean isNumber() {
        return numericValue >= 0;
    }

    public boolean isAction() {
        return this == SKIP || this == REVERSE || this == DRAW_TWO;
    }

    public boolean isWild() {
        return this == WILD || this == WILD_DRAW_FOUR;
    }

    public static CardType fromNumber(int n) {
        return switch (n) {
            case 0 -> ZERO;
            case 1 -> ONE;
            case 2 -> TWO;
            case 3 -> THREE;
            case 4 -> FOUR;
            case 5 -> FIVE;
            case 6 -> SIX;
            case 7 -> SEVEN;
            case 8 -> EIGHT;
            case 9 -> NINE;
            default -> null;
        };
    }

    public static CardType fromString(String s) {
        return switch (s.toLowerCase()) {
            case "0" -> ZERO;
            case "1" -> ONE;
            case "2" -> TWO;
            case "3" -> THREE;
            case "4" -> FOUR;
            case "5" -> FIVE;
            case "6" -> SIX;
            case "7" -> SEVEN;
            case "8" -> EIGHT;
            case "9" -> NINE;
            case "skip", "pular" -> SKIP;
            case "reverse", "inverter" -> REVERSE;
            case "draw_two", "+2" -> DRAW_TWO;
            case "wild", "coringa" -> WILD;
            case "wild_draw_four", "+4" -> WILD_DRAW_FOUR;
            default -> {
                try {
                    yield valueOf(s.toUpperCase());
                } catch (IllegalArgumentException e) {
                    yield null;
                }
            }
        };
    }
}