package net.mineskyuno.game;

import net.mineskyuno.model.Card;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class GamePlayer {

    private final UUID playerId;
    private final List<Card> hand = new ArrayList<>();
    private boolean calledUno;
    private boolean mustCallUno;
    private int afkTimeouts;

    public GamePlayer(@NotNull UUID playerId) {
        this.playerId = playerId;
    }

    public @NotNull UUID getPlayerId() {
        return playerId;
    }

    public @NotNull List<Card> getHand() {
        return Collections.unmodifiableList(hand);
    }

    public void addCard(@NotNull Card card) {
        hand.add(card);
        updateUnoState();
    }

    public void addCards(@NotNull List<Card> cards) {
        hand.addAll(cards);
        updateUnoState();
    }

    public boolean removeCard(@NotNull Card card) {
        boolean removed = hand.remove(card);
        if (removed) updateUnoState();
        return removed;
    }

    public int handSize() {
        return hand.size();
    }

    public boolean hasCard(@NotNull Card card) {
        return hand.contains(card);
    }

    public void clearHand() {
        hand.clear();
        clearUnoState();
    }

    public boolean isCalledUno() {
        return calledUno;
    }

    public void setCalledUno(boolean calledUno) {
        this.calledUno = calledUno;
    }

    public boolean mustCallUno() {
        return mustCallUno;
    }

    private void updateUnoState() {
        mustCallUno = hand.size() == 1;
        // Pre-call persistente: se o jogador digitou "uno" com 2 cartas, o
        // aviso continua valido ao baixar para 1 carta. So e limpo ao comprar.
        if (hand.size() > 1) {
            calledUno = false;
        }
    }

    public void clearUnoState() {
        mustCallUno = false;
        calledUno = false;
    }

    public int getAfkTimeouts() {
        return afkTimeouts;
    }

    public void incrementAfkTimeouts() {
        afkTimeouts++;
    }

    public void resetAfkTimeouts() {
        afkTimeouts = 0;
    }
}
