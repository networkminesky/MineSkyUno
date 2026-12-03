package net.mineskyuno.model;

import org.jetbrains.annotations.NotNull;

public final class TableSettings {

    private int turnTimeSeconds;
    private int initialCards;
    private boolean stackDrawCards;

    public TableSettings() {
        this.turnTimeSeconds = 30;
        this.initialCards = 7;
        this.stackDrawCards = false;
    }

    public TableSettings(int turnTimeSeconds, int initialCards, boolean stackDrawCards) {
        this.turnTimeSeconds = turnTimeSeconds;
        this.initialCards = initialCards;
        this.stackDrawCards = stackDrawCards;
    }

    public int getTurnTimeSeconds() {
        return turnTimeSeconds;
    }

    public void setTurnTimeSeconds(int turnTimeSeconds) {
        this.turnTimeSeconds = turnTimeSeconds;
    }

    public boolean isUnlimitedTime() {
        return turnTimeSeconds < 0;
    }

    public int getInitialCards() {
        return initialCards;
    }

    public void setInitialCards(int initialCards) {
        this.initialCards = initialCards;
    }

    public boolean isStackDrawCards() {
        return stackDrawCards;
    }

    public void setStackDrawCards(boolean stackDrawCards) {
        this.stackDrawCards = stackDrawCards;
    }

    public @NotNull String turnTimeLabel() {
        if (isUnlimitedTime()) return "ɪʟɪᴍɪᴛᴀᴅᴏ";
        return turnTimeSeconds + "ꜱ";
    }
}