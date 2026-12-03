package net.mineskyuno.game;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.gui.HandGUI;
import net.mineskyuno.gui.HostSettingsGUI;
import net.mineskyuno.gui.WildColorGUI;
import net.mineskyuno.manager.InventoryBackupManager;
import net.mineskyuno.map.CardTextureGenerator;
import net.mineskyuno.map.TableMapRenderer;
import net.mineskyuno.model.*;
import net.mineskyuno.util.SoundUtil;
import net.mineskyuno.util.TextUtil;
import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Collectors;

public final class GameTable {

    public enum TurnDirection {
        CLOCKWISE,
        COUNTER_CLOCKWISE;

        public @NotNull TurnDirection reverse() {
            return this == CLOCKWISE ? COUNTER_CLOCKWISE : CLOCKWISE;
        }

        public @NotNull String symbol() {
            return this == CLOCKWISE ? "↻" : "↺";
        }
    }

    private static final NamespacedKey TABLE_ENTITY_KEY = new NamespacedKey("mineskyuno", "table_entity");

    private final MineSkyUno plugin;
    private final String id;
    private final Location center;
    private final List<Seat> seats;
    private final TableSettings settings;
    private final Deck drawPile = new Deck();
    private final List<Card> discardPile = new ArrayList<>();
    private final Map<UUID, GamePlayer> players = new LinkedHashMap<>();
    private final TurnManager turnManager;
    private final TableMapRenderer deckRenderer;
    private final TableMapRenderer topRenderer;
    private final int deckMapId;
    private final int topMapId;

    private GameState state = GameState.WAITING;
    private @Nullable UUID hostId;
    private int currentSeatIndex;
    private TurnDirection direction = TurnDirection.CLOCKWISE;
    private @Nullable Card topCard;
    private int pendingDrawStack;
    private @Nullable UUID wildSelectingPlayer;
    private @Nullable BukkitTask displayTask;

    private TextDisplay textDisplay;
    private final List<Entity> tableEntities = new ArrayList<>();

    public GameTable(@NotNull MineSkyUno plugin, @NotNull String id, @NotNull Location center,
                     @NotNull List<Seat> seats, @NotNull TableSettings settings,
                     int deckMapId, int topMapId,
                     @NotNull TableMapRenderer deckRenderer, @NotNull TableMapRenderer topRenderer) {
        this.plugin = plugin;
        this.id = id;
        this.center = center.clone();
        this.seats = new ArrayList<>(seats);
        this.settings = settings;
        this.deckMapId = deckMapId;
        this.topMapId = topMapId;
        this.deckRenderer = deckRenderer;
        this.topRenderer = topRenderer;
        this.turnManager = new TurnManager(plugin, this);
    }

    public @NotNull String getId() {
        return id;
    }

    public @NotNull Location getCenter() {
        return center.clone();
    }

    public @NotNull List<Seat> getSeats() {
        return Collections.unmodifiableList(seats);
    }

    public @NotNull TableSettings getSettings() {
        return settings;
    }

    public @NotNull GameState getState() {
        return state;
    }

    public void setState(@NotNull GameState state) {
        this.state = state;
    }

    public @Nullable UUID getHostId() {
        return hostId;
    }

    public @NotNull TurnDirection getDirection() {
        return direction;
    }

    public int getDeckMapId() {
        return deckMapId;
    }

    public int getTopMapId() {
        return topMapId;
    }

    public @NotNull Map<UUID, GamePlayer> getPlayers() {
        return Collections.unmodifiableMap(players);
    }

    public @Nullable GamePlayer getGamePlayer(@NotNull UUID playerId) {
        return players.get(playerId);
    }

    public boolean hasPlayer(@NotNull UUID playerId) {
        return players.containsKey(playerId);
    }

    public @Nullable Card getTopCard() {
        return topCard;
    }

    public int getPendingDrawStack() {
        return pendingDrawStack;
    }

    public @NotNull TurnManager getTurnManager() {
        return turnManager;
    }

    public void spawnEntities() {
        World world = center.getWorld();
        if (world == null) return;

        cleanupEntities();

        double displayHeight = plugin.getConfig().getDouble("display.text-display-height", 2.5);
        Location displayLoc = center.clone().add(0.5, displayHeight, 0.5);
        textDisplay = world.spawn(displayLoc, TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(true);
            td.setShadowed(true);
            td.setDefaultBackground(false);
            td.setPersistent(true);
            td.getPersistentDataContainer().set(TABLE_ENTITY_KEY, PersistentDataType.STRING, id);
        });
        tableEntities.add(textDisplay);

        spawnMapFrame(world, center.clone().add(-0.25, 1.001, 0.5), deckMapId, BlockFace.UP, true);
        spawnMapFrame(world, center.clone().add(0.75, 1.001, 0.5), topMapId, BlockFace.UP, false);

        for (Seat seat : seats) {
            spawnSeatEntity(world, seat);
        }

        updateDisplay();
        displayTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateDisplay,
                20L, plugin.getConfig().getInt("display.map-update-ticks", 5) * 4L);
    }

    private void spawnMapFrame(@NotNull World world, @NotNull Location loc, int mapId,
                               @NotNull BlockFace face, boolean deck) {
        GlowItemFrame frame = world.spawn(loc, GlowItemFrame.class, f -> {
            f.setFacingDirection(face, true);
            f.setVisible(false);
            f.setFixed(true);
            f.setInvulnerable(true);
            f.setGravity(false);
            f.getPersistentDataContainer().set(TABLE_ENTITY_KEY, PersistentDataType.STRING, id);
            ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
            MapMeta meta = (MapMeta) mapItem.getItemMeta();
            if (meta != null) {
                meta.setMapView(Bukkit.getMap(mapId));
                mapItem.setItemMeta(meta);
            }
            f.setItem(mapItem);
        });
        tableEntities.add(frame);
    }

    private void spawnSeatEntity(@NotNull World world, @NotNull Seat seat) {
        Location blockLoc = seat.getBlockLocation();
        Location centerPoint = center.clone().add(0.5, 0, 0.5);
        Location sitLoc = blockLoc.clone().add(0.5, -0.5, 0.5);

        Vector toCenter = centerPoint.toVector().subtract(sitLoc.toVector());
        float yaw = (float) Math.toDegrees(Math.atan2(-toCenter.getX(), toCenter.getZ()));

        sitLoc.setYaw(yaw);
        sitLoc.setPitch(0);

        ArmorStand stand = world.spawn(sitLoc, ArmorStand.class, as -> {
            as.setMarker(true);
            as.setSmall(true);
            as.setInvisible(true);
            as.setGravity(false);
            as.setBasePlate(false);
            as.setArms(false);
            as.setInvulnerable(true);
            as.setPersistent(true);
            as.getPersistentDataContainer().set(TABLE_ENTITY_KEY, PersistentDataType.STRING, id);
        });
        seat.setSitLocation(sitLoc);
        seat.setArmorStand(stand);
        tableEntities.add(stand);
    }

    public void cleanupEntities() {
        if (displayTask != null) {
            displayTask.cancel();
            displayTask = null;
        }
        for (Entity entity : tableEntities) {
            if (entity != null && !entity.isDead()) {
                entity.remove();
            }
        }
        tableEntities.clear();
        textDisplay = null;
        for (Seat seat : seats) {
            seat.setArmorStand(null);
        }
    }

    public void updateDisplay() {
        if (textDisplay == null || textDisplay.isDead()) return;

        StringBuilder sb = new StringBuilder();
        sb.append("<#38BDF8>").append(TextUtil.toSmallCaps("minesky uno"));
        sb.append(" <#52525B>• <#A1A1AA>").append(id);

        if (state == GameState.PLAYING || state == GameState.WILD_COLOR_SELECT) {
            Player current = getCurrentPlayer();
            String dir = direction.symbol();
            sb.append("\n<#A1A1AA>").append(TextUtil.toSmallCaps("vez"));
            sb.append(": <#FFFFFF>");
            if (current != null) sb.append(current.getName());
            sb.append(" ").append(dir);

            if (!settings.isUnlimitedTime() && turnManager.getSecondsRemaining() >= 0) {
                sb.append(" <#52525B>• <#FACC15>").append(turnManager.getSecondsRemaining()).append("s");
            }

            sb.append("\n");
            List<UUID> ordered = getOrderedPlayerIds();
            for (UUID uid : ordered) {
                GamePlayer gp = players.get(uid);
                Player p = Bukkit.getPlayer(uid);
                if (gp == null || p == null) continue;
                int size = gp.handSize();
                String marker = size == 1 ? "<#FACC15>[!] " : "";
                sb.append(marker).append("<#A1A1AA>").append(p.getName())
                        .append(" <#52525B>• ").append(size);
                if (ordered.indexOf(uid) < ordered.size() - 1) sb.append(" ");
            }
        } else {
            int seated = (int) seats.stream().filter(Seat::isOccupied).count();
            sb.append("\n<#A1A1AA>").append(TextUtil.toSmallCaps("aguardando"))
                    .append(" <#52525B>• ").append(seated).append("/").append(seats.size());
        }

        textDisplay.text(TextUtil.parse(sb.toString().replace("\n", "\n")));
        topRenderer.setTopCard(topCard);
    }

    public boolean trySitPlayer(@NotNull Player player, @NotNull Seat seat) {
        if (seat.isOccupied()) {
            TextUtil.send(player, plugin.getMessage("table-full"));
            SoundUtil.error(player);
            return false;
        }
        if (players.containsKey(player.getUniqueId())) {
            TextUtil.send(player, plugin.getMessage("already-in-game"));
            return false;
        }

        InventoryBackupManager backupManager = plugin.getInventoryBackupManager();
        backupManager.backup(player);

        ArmorStand stand = seat.getArmorStand();
        if (stand == null || stand.isDead()) {
            TextUtil.send(player, plugin.getMessage("table-not-found"));
            return false;
        }

        seat.setOccupant(player.getUniqueId());
        GamePlayer gp = new GamePlayer(player.getUniqueId(), seat);
        players.put(player.getUniqueId(), gp);

        if (hostId == null) {
            hostId = player.getUniqueId();
        }

        player.getInventory().clear();
        giveLobbyItems(player);

        Bukkit.getScheduler().runTask(plugin, () -> stand.addPassenger(player));

        if (state == GameState.WAITING) {
            state = GameState.CONFIGURING;
        }

        SoundUtil.buttonClick(player);
        updateDisplay();
        return true;
    }

    public void unsitPlayer(@NotNull Player player, boolean restoreInventory) {
        GamePlayer gp = players.remove(player.getUniqueId());
        if (gp != null) {
            gp.getSeat().clear();
            gp.getSeat().setOccupant(null);
        } else {
            for (Seat seat : seats) {
                if (player.getUniqueId().equals(seat.getOccupantId())) {
                    seat.clear();
                    seat.setOccupant(null);
                    break;
                }
            }
        }

        if (hostId != null && hostId.equals(player.getUniqueId())) {
            hostId = players.isEmpty() ? null : players.keySet().iterator().next();
        }

        if (restoreInventory) {
            plugin.getInventoryBackupManager().restore(player);
        }

        if (state == GameState.PLAYING) {
            if (players.size() < 2) {
                endGame(null);
            } else {
                if (getCurrentPlayer() == null || !players.containsKey(getCurrentSeatPlayerId())) {
                    advanceTurn();
                }
            }
        }

        if (players.isEmpty()) {
            state = GameState.WAITING;
            resetGameData();
        } else if (state == GameState.CONFIGURING && players.size() == 1) {
            state = GameState.CONFIGURING;
        }

        updateDisplay();
    }

    public void openHostMenu(@NotNull Player player) {
        if (!player.getUniqueId().equals(hostId)) return;
        if (state != GameState.CONFIGURING && state != GameState.WAITING) return;
        HostSettingsGUI.open(plugin, player, this);
    }

    public boolean tryStartGame(@NotNull Player host) {
        if (!host.getUniqueId().equals(hostId)) return false;
        if (players.size() < 2) {
            TextUtil.send(host, plugin.getMessage("need-more-players"));
            SoundUtil.error(host);
            return false;
        }

        state = GameState.PLAYING;
        drawPile.shuffle();

        for (GamePlayer gp : players.values()) {
            gp.clearHand();
            List<Card> dealt = new ArrayList<>();
            for (int i = 0; i < settings.getInitialCards(); i++) {
                Card c = drawCardFromPile();
                if (c != null) dealt.add(c);
            }
            for (Card c : dealt) gp.addCard(c);
        }

        Card first;
        do {
            first = drawCardFromPile();
            if (first == null) {
                drawPile.shuffle();
                first = drawCardFromPile();
            }
        } while (first != null && first.getType().isWild());

        if (first == null) {
            first = new Card(CardColor.RED, CardType.ONE);
        }

        topCard = first;
        discardPile.add(first);
        currentSeatIndex = 0;
        direction = TurnDirection.CLOCKWISE;
        pendingDrawStack = 0;

        for (UUID uid : players.keySet()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) {
                updateHotbar(p);
                SoundUtil.gameStart(p);
            }
        }

        broadcastMessage(plugin.getMessage("game-started"));
        turnManager.startTurnTimer();
        updateDisplay();
        notifyCurrentTurn();
        return true;
    }

    public @Nullable UUID getCurrentSeatPlayerId() {
        List<UUID> ordered = getOrderedPlayerIds();
        if (ordered.isEmpty()) return null;
        if (currentSeatIndex < 0 || currentSeatIndex >= ordered.size()) {
            currentSeatIndex = 0;
        }
        return ordered.get(currentSeatIndex);
    }

    public @Nullable Player getCurrentPlayer() {
        UUID id = getCurrentSeatPlayerId();
        return id == null ? null : Bukkit.getPlayer(id);
    }

    public @NotNull List<UUID> getOrderedPlayerIds() {
        return seats.stream()
                .filter(Seat::isOccupied)
                .map(Seat::getOccupantId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    public boolean tryPlayCard(@NotNull Player player, @NotNull Card card) {
        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null || state != GameState.PLAYING) return false;
        if (!player.getUniqueId().equals(getCurrentSeatPlayerId())) {
            TextUtil.send(player, plugin.getMessage("not-your-turn"));
            SoundUtil.error(player);
            return false;
        }
        if (!gp.hasCard(card)) return false;
        if (topCard != null && !card.isPlayableOn(topCard)) {
            if (pendingDrawStack > 0 && settings.isStackDrawCards()) {
                if (canStack(card)) {
                    // allowed stack
                } else {
                    TextUtil.send(player, plugin.getMessage("invalid-card"));
                    SoundUtil.error(player);
                    return false;
                }
            } else if (pendingDrawStack > 0) {
                TextUtil.send(player, plugin.getMessage("invalid-card"));
                SoundUtil.error(player);
                return false;
            } else {
                TextUtil.send(player, plugin.getMessage("invalid-card"));
                SoundUtil.error(player);
                return false;
            }
        }

        if (card.getType().isWild()) {
            gp.removeCard(card);
            discardPile.add(card);
            wildSelectingPlayer = player.getUniqueId();
            state = GameState.WILD_COLOR_SELECT;
            turnManager.cancelTimer();
            WildColorGUI.open(plugin, player, this, card);
            updateHotbar(player);
            return true;
        }

        return executePlay(player, gp, card);
    }

    private boolean canStack(@NotNull Card card) {
        if (!settings.isStackDrawCards() || pendingDrawStack == 0) return false;
        return card.getType() == CardType.DRAW_TWO || card.getType() == CardType.WILD_DRAW_FOUR;
    }

    private boolean executePlay(@NotNull Player player, @NotNull GamePlayer gp, @NotNull Card card) {
        if (pendingDrawStack > 0 && settings.isStackDrawCards() && canStack(card)) {
            pendingDrawStack += card.getType() == CardType.DRAW_TWO ? 2 : 4;
        } else if (pendingDrawStack > 0) {
            TextUtil.send(player, plugin.getMessage("invalid-card"));
            return false;
        }

        gp.removeCard(card);
        discardPile.add(card);
        topCard = card;
        topRenderer.setTopCard(card);

        SoundUtil.cardPlay(player);
        turnManager.resetTimeoutCount(player.getUniqueId());

        applyCardEffect(card);

        if (gp.handSize() == 0) {
            endGame(player);
            return true;
        }

        updateHotbar(player);
        updateAllHotbars();

        if (gp.handSize() == 1) {
            gp.clearUnoState();
            TextUtil.actionBar(player, plugin.getActionBar("uno-reminder").replace("<key>", "F"));
        }

        if (!advanceAfterPlay(card)) {
            turnManager.startTurnTimer();
        }
        updateDisplay();
        return true;
    }

    public void completeWildPlay(@NotNull Player player, @NotNull Card card, @NotNull CardColor chosen) {
        card.setChosenColor(chosen);
        topCard = card;
        topRenderer.setTopCard(card);
        wildSelectingPlayer = null;
        state = GameState.PLAYING;

        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null) return;

        SoundUtil.cardPlay(player);

        if (card.getType() == CardType.WILD_DRAW_FOUR) {
            pendingDrawStack += 4;
        }

        if (gp.handSize() == 0) {
            endGame(player);
            return;
        }

        updateHotbar(player);
        updateAllHotbars();

        if (gp.handSize() == 1) {
            gp.clearUnoState();
            TextUtil.actionBar(player, plugin.getActionBar("uno-reminder").replace("<key>", "F"));
        }

        advanceTurn();
        turnManager.startTurnTimer();
        updateDisplay();
    }

    private void applyCardEffect(@NotNull Card card) {
        int playerCount = players.size();
        CardType type = card.getType();

        switch (type) {
            case SKIP -> {
                advanceTurn();
            }
            case REVERSE -> {
                if (playerCount == 2) {
                    advanceTurn();
                } else {
                    direction = direction.reverse();
                }
            }
            case DRAW_TWO -> {
                if (settings.isStackDrawCards() && pendingDrawStack > 0) {
                    pendingDrawStack += 2;
                } else {
                    pendingDrawStack += 2;
                    advanceTurn();
                    applyPendingDraw();
                }
                return;
            }
            case WILD_DRAW_FOUR -> {
                return;
            }
            default -> {
            }
        }
    }

    private boolean advanceAfterPlay(@NotNull Card card) {
        CardType type = card.getType();
        if (type == CardType.DRAW_TWO && !settings.isStackDrawCards()) {
            advanceTurn();
            applyPendingDraw();
            return true;
        }
        if (type == CardType.SKIP || (type == CardType.REVERSE && players.size() == 2)) {
            notifyCurrentTurn();
            turnManager.startTurnTimer();
            return true;
        }
        if (type == CardType.REVERSE && players.size() > 2) {
            notifyCurrentTurn();
            turnManager.startTurnTimer();
            return true;
        }
        advanceTurn();
        return true;
    }

    public void advanceTurn() {
        List<UUID> ordered = getOrderedPlayerIds();
        if (ordered.isEmpty()) return;

        int size = ordered.size();
        if (direction == TurnDirection.CLOCKWISE) {
            currentSeatIndex = (currentSeatIndex + 1) % size;
        } else {
            currentSeatIndex = (currentSeatIndex - 1 + size) % size;
        }

        if (pendingDrawStack > 0 && state == GameState.PLAYING) {
            applyPendingDraw();
        } else {
            notifyCurrentTurn();
            turnManager.startTurnTimer();
        }
        updateDisplay();
    }

    private void applyPendingDraw() {
        Player current = getCurrentPlayer();
        if (current == null) {
            advanceTurn();
            return;
        }
        forceDrawCard(current, pendingDrawStack);
        pendingDrawStack = 0;
        advanceTurn();
    }

    public void forceDrawCard(@NotNull Player player, int amount) {
        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null) return;
        for (int i = 0; i < amount; i++) {
            Card c = drawCardFromPile();
            if (c != null) gp.addCard(c);
        }
        SoundUtil.cardDraw(player);
        updateHotbar(player);
        TextUtil.send(player, plugin.getMessage("drew-card"));
    }

    public boolean tryDrawCard(@NotNull Player player) {
        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null || state != GameState.PLAYING) return false;
        if (!player.getUniqueId().equals(getCurrentSeatPlayerId())) {
            TextUtil.send(player, plugin.getMessage("not-your-turn"));
            return false;
        }

        if (pendingDrawStack > 0) {
            forceDrawCard(player, pendingDrawStack);
            pendingDrawStack = 0;
            advanceTurn();
            return true;
        }

        Card drawn = drawCardFromPile();
        if (drawn == null) return false;
        gp.addCard(drawn);
        SoundUtil.cardDraw(player);
        TextUtil.send(player, plugin.getMessage("drew-card"));
        updateHotbar(player);

        if (drawn.isPlayableOn(topCard != null ? topCard : drawn)) {
            TextUtil.actionBar(player, "<#38BDF8>" + TextUtil.toSmallCaps("carta jogavel — clique direito"));
            return true;
        }

        advanceTurn();
        return true;
    }

    private @Nullable Card drawCardFromPile() {
        Card card = drawPile.draw();
        if (card == null && !discardPile.isEmpty() && topCard != null) {
            drawPile.refillFromDiscard(discardPile, topCard);
            card = drawPile.draw();
        }
        return card;
    }

    public void handleUnoCall(@NotNull Player player) {
        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null) return;

        if (gp.handSize() == 1 && gp.mustCallUno() && !gp.isCalledUno()) {
            gp.setCalledUno(true);
            gp.clearUnoState();
            Map<String, String> ph = Map.of("player", player.getName());
            broadcastMessage(TextUtil.replacePlaceholders(plugin.getMessage("uno-called"), ph));
            SoundUtil.unoCall(player);
            return;
        }

        for (Map.Entry<UUID, GamePlayer> entry : players.entrySet()) {
            if (entry.getKey().equals(player.getUniqueId())) continue;
            GamePlayer other = entry.getValue();
            if (other.handSize() == 1 && other.mustCallUno() && !other.isCalledUno()) {
                Player accused = Bukkit.getPlayer(entry.getKey());
                if (accused != null) {
                    forceDrawCard(accused, 2);
                    Map<String, String> ph = Map.of("player", accused.getName());
                    broadcastMessage(TextUtil.replacePlaceholders(plugin.getMessage("uno-accused"), ph));
                    other.clearUnoState();
                    SoundUtil.error(accused);
                }
                return;
            }
        }
    }

    public void removePlayerFromGame(@NotNull Player player, boolean afk) {
        if (afk) {
            Map<String, String> ph = Map.of("player", player.getName());
            broadcastMessage(TextUtil.replacePlaceholders(plugin.getMessage("player-afk-removed"), ph));
        }
        unsitPlayer(player, true);
    }

    public void endGame(@Nullable Player winner) {
        state = GameState.ENDED;
        turnManager.cancelTimer();

        if (winner != null) {
            Map<String, String> ph = Map.of("winner", winner.getName());
            broadcastMessage(TextUtil.replacePlaceholders(plugin.getMessage("game-ended"), ph));
            SoundUtil.gameEnd(winner);
        }

        List<UUID> toRestore = new ArrayList<>(players.keySet());
        for (UUID uid : toRestore) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) {
                unsitPlayer(p, true);
            }
        }

        state = GameState.WAITING;
        resetGameData();
        updateDisplay();
    }

    private void resetGameData() {
        drawPile.shuffle();
        discardPile.clear();
        topCard = null;
        pendingDrawStack = 0;
        currentSeatIndex = 0;
        direction = TurnDirection.CLOCKWISE;
        wildSelectingPlayer = null;
        for (GamePlayer gp : players.values()) {
            gp.clearHand();
        }
        topRenderer.setTopCard(null);
    }

    private void notifyCurrentTurn() {
        Player current = getCurrentPlayer();
        if (current == null) return;
        TextUtil.send(current, plugin.getMessage("your-turn"));
        TextUtil.actionBar(current, plugin.getActionBar("your-turn")
                .replace("<time>", settings.isUnlimitedTime() ? "∞" : String.valueOf(turnManager.getSecondsRemaining())));
        SoundUtil.buttonClick(current);
        updateAllHotbars();
    }

    public void updateAllHotbars() {
        for (UUID uid : players.keySet()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) updateHotbar(p);
        }
    }

    public void updateHotbar(@NotNull Player player) {
        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null) return;

        player.getInventory().clear();
        List<Card> hand = new ArrayList<>(gp.getHand());
        boolean myTurn = player.getUniqueId().equals(getCurrentSeatPlayerId()) && state == GameState.PLAYING;

        for (int i = 0; i < 7; i++) {
            if (i < hand.size()) {
                Card card = hand.get(i);
                boolean playable = myTurn && topCard != null && card.isPlayableOn(topCard)
                        && (pendingDrawStack == 0 || canStack(card));
                player.getInventory().setItem(i, createCardItem(card, playable));
            }
        }

        player.getInventory().setItem(7, createActionItem(Material.BOOK, TextUtil.toSmallCaps("comprar carta")));
        player.getInventory().setItem(8, createActionItem(Material.CHEST,
                hand.size() > 7 ? TextUtil.toSmallCaps("ver mao") : TextUtil.toSmallCaps("opcoes")));
    }

    private @NotNull ItemStack createCardItem(@NotNull Card card, boolean glint) {
        Material mat = materialForColor(card.getColor(), card.getType());
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(TextUtil.cardDisplayName(card)));
            meta.setEnchantmentGlintOverride(glint);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static @NotNull Material materialForColor(@NotNull CardColor color, @NotNull CardType type) {
        if (type == CardType.WILD) return Material.NETHER_STAR;
        if (type == CardType.WILD_DRAW_FOUR) return Material.ENDER_EYE;
        return switch (color) {
            case RED -> Material.RED_CONCRETE;
            case BLUE -> Material.LIGHT_BLUE_CONCRETE;
            case GREEN -> Material.LIME_CONCRETE;
            case YELLOW -> Material.YELLOW_CONCRETE;
            default -> Material.PAPER;
        };
    }

    private @NotNull ItemStack createActionItem(@NotNull Material material, @NotNull String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<#" + TextUtil.MUTED + ">" + name));
            item.setItemMeta(meta);
        }
        return item;
    }

    private void giveLobbyItems(@NotNull Player player) {
        if (player.getUniqueId().equals(hostId) && (state == GameState.CONFIGURING || state == GameState.WAITING)) {
            player.getInventory().setItem(4, createActionItem(Material.COMPARATOR, TextUtil.toSmallCaps("configurar mesa")));
        }
    }

    public @Nullable Card cardFromHotbarSlot(@NotNull Player player, int slot) {
        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null || slot < 0 || slot > 6) return null;
        List<Card> hand = gp.getHand();
        if (slot >= hand.size()) return null;
        return hand.get(slot);
    }

    public void openHandGui(@NotNull Player player) {
        HandGUI.open(plugin, player, this);
    }

    public void broadcastMessage(@NotNull String message) {
        for (UUID uid : players.keySet()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) TextUtil.send(p, message);
        }
    }

    public boolean isTableBlock(@NotNull Location loc) {
        if (sameBlock(center, loc)) return true;
        return seats.stream().anyMatch(s -> s.isBlockAt(loc));
    }

    public @Nullable Seat getSeatAtBlock(@NotNull Location loc) {
        return seats.stream().filter(s -> s.isBlockAt(loc)).findFirst().orElse(null);
    }

    public void shutdown() {
        turnManager.clear();
        for (UUID uid : new ArrayList<>(players.keySet())) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) unsitPlayer(p, false);
        }
        cleanupEntities();
    }

    private static boolean sameBlock(@NotNull Location a, @NotNull Location b) {
        return a.getWorld().equals(b.getWorld())
                && a.getBlockX() == b.getBlockX()
                && a.getBlockY() == b.getBlockY()
                && a.getBlockZ() == b.getBlockZ();
    }
}