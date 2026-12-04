package net.mineskyuno.model;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class Deck {

    private final List<Card> cards = new ArrayList<>();
    private final Random random;

    public Deck() {
        this(new Random());
    }

    public Deck(@NotNull Random random) {
        this.random = random;
        buildStandardDeck();
    }

    private void buildStandardDeck() {
        cards.clear();
        for (CardColor color : List.of(CardColor.RED, CardColor.BLUE, CardColor.GREEN, CardColor.YELLOW)) {
            cards.add(new Card(color, CardType.ZERO));
            for (CardType type : CardType.values()) {
                if (!type.isNumber() || type == CardType.ZERO) continue;
                cards.add(new Card(color, type));
                cards.add(new Card(color, type));
            }
            for (int i = 0; i < 2; i++) {
                cards.add(new Card(color, CardType.SKIP));
                cards.add(new Card(color, CardType.REVERSE));
                cards.add(new Card(color, CardType.DRAW_TWO));
            }
        }
        for (int i = 0; i < 4; i++) {
            cards.add(new Card(CardColor.WILD, CardType.WILD));
            cards.add(new Card(CardColor.WILD, CardType.WILD_DRAW_FOUR));
        }
    }

    public void shuffle() {
        Collections.shuffle(cards, random);
    }

    /**
     * Reconstroi o baralho completo. Usado entre partidas para evitar que o
     * deck esvazie e os jogadores recebam menos cartas que o normal.
     */
    public void reset() {
        buildStandardDeck();
    }

    public @Nullable Card draw() {
        if (cards.isEmpty()) return null;
        return cards.removeFirst();
    }

    public void addToBottom(@NotNull Card card) {
        cards.add(0, card);
    }

    public void addToTop(@NotNull Card card) {
        cards.add(card);
    }

    public int size() {
        return cards.size();
    }

    public boolean isEmpty() {
        return cards.isEmpty();
    }

    public @NotNull List<Card> getCards() {
        return Collections.unmodifiableList(cards);
    }

    public void refillFromDiscard(@NotNull List<Card> discard, @NotNull Card keepTop) {
        List<Card> toRecycle = new ArrayList<>(discard);
        toRecycle.remove(keepTop);
        discard.clear();
        discard.add(keepTop);
        for (Card c : toRecycle) {
            Card fresh = new Card(c.getColor(), c.getType());
            cards.add(fresh);
        }
        shuffle();
    }
}