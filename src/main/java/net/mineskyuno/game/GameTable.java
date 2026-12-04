package net.mineskyuno.game;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.gui.HostSettingsGUI;
import net.mineskyuno.gui.WildColorGUI;
import net.mineskyuno.manager.InventoryBackupManager;
import net.mineskyuno.map.TableMapRenderer;
import net.mineskyuno.model.*;
import net.mineskyuno.util.SoundUtil;
import net.mineskyuno.util.TextUtil;
import org.bukkit.*;
import net.kyori.adventure.text.Component;
import org.bukkit.block.BlockFace;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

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

    public static final NamespacedKey TABLE_ENTITY_KEY = new NamespacedKey("mineskyuno", "table_entity");

    private final MineSkyUno plugin;
    private final String id;
    private final Location center;
    private final TableSettings settings;
    private final Deck drawPile = new Deck();
    private final List<Card> discardPile = new ArrayList<>();
    private final Map<UUID, GamePlayer> players = new LinkedHashMap<>();
    private final List<UUID> turnOrder = new ArrayList<>();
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
    private @Nullable BukkitTask effectsTask;
    private @Nullable BukkitTask startCountdownTask;
    private int startCountdownRemaining;

    private TextDisplay textDisplay;
    private @Nullable TextDisplay cardLabel;
    private @Nullable TextDisplay stackLabel;
    private @Nullable GlowItemFrame deckFrame;
    private @Nullable GlowItemFrame topFrame;
    private @Nullable UUID glowingPlayer;
    private @Nullable UUID lastNotifiedTurn;
    private double particleAngle;
    private @Nullable BukkitTask cloudTask;
    private final Map<UUID, TextDisplay> handDisplays = new HashMap<>();
    private final List<Entity> effectEntities = new ArrayList<>();
    private final List<Entity> tableEntities = new ArrayList<>();

    public GameTable(@NotNull MineSkyUno plugin, @NotNull String id, @NotNull Location center,
                     @NotNull TableSettings settings,
                     int deckMapId, int topMapId,
                     @NotNull TableMapRenderer deckRenderer, @NotNull TableMapRenderer topRenderer) {
        this.plugin = plugin;
        this.id = id;
        this.center = center.clone();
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

    public int getMaxPlayers() {
        return Math.max(2, plugin.getConfig().getInt("limits.max-players", 6));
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

    public boolean isCountingDown() {
        return startCountdownTask != null;
    }

    public int getStartCountdownRemaining() {
        return startCountdownRemaining;
    }

    public void spawnEntities() {
        World world = center.getWorld();
        if (world == null) return;

        removeOrphanEntities(world);
        cleanupEntities();

        double displayHeight = plugin.getConfig().getDouble("display.text-display-height", 2.5);
        Location displayLoc = center.clone().add(0.5, displayHeight, 0.5);
        textDisplay = world.spawn(displayLoc, TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(false);
            td.setShadowed(true);
            td.setDefaultBackground(false);
            td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            td.setPersistent(true);
            td.getPersistentDataContainer().set(TABLE_ENTITY_KEY, PersistentDataType.STRING, id);
        });
        tableEntities.add(textDisplay);

        deckFrame = spawnMapFrame(world, center.clone().add(-0.25, 1.001, 0.5), deckMapId, BlockFace.UP, true);
        topFrame = spawnMapFrame(world, center.clone().add(0.75, 1.001, 0.5), topMapId, BlockFace.UP, false);

        Location labelLoc = center.clone().add(0.75,
                plugin.getConfig().getDouble("display.card-label-height", 2.0), 0.5);
        cardLabel = world.spawn(labelLoc, TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(false);
            td.setShadowed(true);
            td.setDefaultBackground(false);
            td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            td.setDefaultBackground(false);
            td.setPersistent(true);
            td.getPersistentDataContainer().set(TABLE_ENTITY_KEY, PersistentDataType.STRING, id);
        });
        tableEntities.add(cardLabel);

        stackLabel = world.spawn(center.clone().add(0.5, 1.55, 0.5), TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(false);
            td.setShadowed(true);
            td.setDefaultBackground(false);
            td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            td.setPersistent(true);
            td.getPersistentDataContainer().set(TABLE_ENTITY_KEY, PersistentDataType.STRING, id);
        });
        tableEntities.add(stackLabel);

        for (UUID uid : players.keySet()) {
            Player player = Bukkit.getPlayer(uid);
            if (player != null) spawnHandDisplay(player);
        }

        updateDisplay();
        displayTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateDisplay,
                20L, plugin.getConfig().getInt("display.map-update-ticks", 5) * 4L);
        effectsTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateEffects,
                5L, Math.max(1, plugin.getConfig().getInt("effects.particle-interval", 4)));
    }

    private void removeOrphanEntities(@NotNull World world) {
        Location origin = center.clone().add(0.5, 1.0, 0.5);
        for (Entity entity : world.getNearbyEntities(origin, 16, 16, 16)) {
            String key = entity.getPersistentDataContainer().get(TABLE_ENTITY_KEY, PersistentDataType.STRING);
            if (id.equals(key)) {
                entity.remove();
            }
        }
    }

    private @NotNull GlowItemFrame spawnMapFrame(@NotNull World world, @NotNull Location loc, int mapId,
                                                 @NotNull BlockFace face, boolean deck) {
        GlowItemFrame frame = world.spawn(loc, GlowItemFrame.class, f -> {
            f.setFacingDirection(face, true);
            f.setVisible(false);
            f.setFixed(true);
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
        return frame;
    }

    public boolean isDeckFrame(@Nullable Entity entity) {
        return entity != null && deckFrame != null && deckFrame.equals(entity);
    }

    public boolean isTopFrame(@Nullable Entity entity) {
        return entity != null && topFrame != null && topFrame.equals(entity);
    }

    public void cleanupEntities() {
        if (displayTask != null) {
            displayTask.cancel();
            displayTask = null;
        }
        if (effectsTask != null) {
            effectsTask.cancel();
            effectsTask = null;
        }
        if (cloudTask != null) {
            cloudTask.cancel();
            cloudTask = null;
        }
        for (Entity entity : tableEntities) {
            if (entity != null && !entity.isDead()) {
                entity.remove();
            }
        }
        for (Entity entity : effectEntities) {
            if (entity != null && !entity.isDead()) {
                entity.remove();
            }
        }
        effectEntities.clear();
        tableEntities.clear();
        for (TextDisplay display : handDisplays.values()) {
            if (display != null && !display.isDead()) display.remove();
        }
        handDisplays.clear();
        textDisplay = null;
        cardLabel = null;
        stackLabel = null;
        deckFrame = null;
        topFrame = null;
        lastNotifiedTurn = null;
        clearGlow();
    }

    private static final List<String> DEFAULT_PLAYING_LINES = List.of(
            "<#38BDF8>ᴍɪɴᴇꜱᴋʏ ᴜɴᴏ <#52525B>• <#A1A1AA>%table%",
            "<#A1A1AA>ᴠᴇᴢ: <#FFFFFF>%current% %direction% <#52525B>• <#FACC15>%turn_time%%turn_suffix%",
            "%players_list%"
    );

    private static final List<String> DEFAULT_COUNTDOWN_LINES = List.of(
            "<#38BDF8>ᴍɪɴᴇꜱᴋʏ ᴜɴᴏ <#52525B>• <#A1A1AA>%table%",
            "<#FACC15>ɪɴɪᴄɪᴀ ᴇᴍ %countdown%ꜱ",
            "<#52525B>ᴊᴏɢᴀᴅᴏʀᴇꜱ <#A1A1AA>%players%<#52525B>/<#A1A1AA>%max%"
    );

    private static final List<String> DEFAULT_WAITING_LINES = List.of(
            "<#38BDF8>ᴍɪɴᴇꜱᴋʏ ᴜɴᴏ <#52525B>• <#A1A1AA>%table%",
            "<#A1A1AA>ᴄʟɪǫᴜᴇ ɴᴏ ᴄᴇɴᴛʀᴏ ᴘᴀʀᴀ ᴇɴᴛʀᴀʀ <#52525B>• %players%/%max%"
    );

    public void updateDisplay() {
        if (textDisplay == null || textDisplay.isDead()) return;

        List<String> template;
        if (state == GameState.PLAYING || state == GameState.WILD_COLOR_SELECT) {
            template = lines("display.hologram.playing-lines", DEFAULT_PLAYING_LINES);
        } else if (startCountdownTask != null) {
            template = lines("display.hologram.countdown-lines", DEFAULT_COUNTDOWN_LINES);
        } else {
            template = lines("display.hologram.waiting-lines", DEFAULT_WAITING_LINES);
        }

        Map<String, String> placeholders = hologramPlaceholders();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < template.size(); i++) {
            if (i > 0) text.append('\n');
            text.append(applyPlaceholders(template.get(i), placeholders));
        }

        textDisplay.text(TextUtil.parse(text.toString()));
        topRenderer.setTopCard(topCard);
        updateCardLabel();
        updateStackLabel();
        updateHandDisplays();
    }

    private void updateStackLabel() {
        if (stackLabel == null || stackLabel.isDead()) return;
        if (pendingDrawStack <= 0) {
            stackLabel.text(Component.empty());
            return;
        }
        stackLabel.text(TextUtil.parse("<#FACC15><bold>+" + pendingDrawStack + "</bold> <#A1A1AA>"
                + TextUtil.toSmallCaps("empilhado")));
    }

    private @NotNull List<String> lines(@NotNull String path, @NotNull List<String> defaults) {
        if (!plugin.getConfig().isSet(path)) {
            return defaults;
        }
        return plugin.getConfig().getStringList(path);
    }

    private @NotNull Map<String, String> hologramPlaceholders() {
        Map<String, String> placeholders = new HashMap<>();
        Player current = getCurrentPlayer();
        placeholders.put("table", id);
        placeholders.put("id", id);
        placeholders.put("state", state.name().toLowerCase(Locale.ROOT));
        placeholders.put("players", String.valueOf(players.size()));
        placeholders.put("joined", String.valueOf(players.size()));
        placeholders.put("max", String.valueOf(getMaxPlayers()));
        placeholders.put("countdown", String.valueOf(startCountdownRemaining));
        placeholders.put("current", current != null ? current.getName() : "-");
        placeholders.put("direction", direction.symbol());
        placeholders.put("turn_time", settings.isUnlimitedTime() ? "∞" : String.valueOf(turnManager.getSecondsRemaining()));
        placeholders.put("turn_suffix", settings.isUnlimitedTime() ? "" : "s");
        placeholders.put("players_list", buildPlayersList());
        return placeholders;
    }

    private @NotNull String buildPlayersList() {
        List<UUID> ordered = getOrderedPlayerIds();
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < ordered.size(); i++) {
            UUID uid = ordered.get(i);
            GamePlayer gp = players.get(uid);
            Player p = Bukkit.getPlayer(uid);
            if (gp == null || p == null) continue;
            int size = gp.handSize();
            String marker = size == 1 ? "<#FACC15>[!] " : "";
            builder.append(marker).append("<#A1A1AA>").append(p.getName())
                    .append(" <#52525B>• ").append(size);
            if (i < ordered.size() - 1) builder.append(' ');
        }
        return builder.toString();
    }

    private static @NotNull String applyPlaceholders(@NotNull String template, @NotNull Map<String, String> placeholders) {
        String result = template;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            result = result.replace("%" + entry.getKey() + "%", entry.getValue());
        }
        return result;
    }

    private void updateHandDisplays() {
        for (Map.Entry<UUID, TextDisplay> entry : handDisplays.entrySet()) {
            TextDisplay display = entry.getValue();
            Player player = Bukkit.getPlayer(entry.getKey());
            if (display == null || display.isDead() || player == null) continue;

            float offset = (float) plugin.getConfig().getDouble("display.hand-label-offset", 0.0);
            if (Math.abs(display.getTransformation().getTranslation().y - offset) > 0.001f) {
                display.setTransformation(new Transformation(
                        new Vector3f(0f, offset, 0f),
                        new Quaternionf(),
                        new Vector3f(1f, 1f, 1f),
                        new Quaternionf()));
            }

            GamePlayer gp = players.get(entry.getKey());
            int cards = gp == null ? 0 : gp.handSize();
            display.text(TextUtil.parse("<#FFFFFF>" + cards + " <#A1A1AA>" + TextUtil.toSmallCaps("cartas")));
        }
    }

    private void spawnHandDisplay(@NotNull Player player) {
        World world = center.getWorld();
        if (world == null) return;
        removeHandDisplay(player.getUniqueId());

        float offset = (float) plugin.getConfig().getDouble("display.hand-label-offset", 0.0);
        TextDisplay display = world.spawn(player.getLocation(), TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(true);
            td.setShadowed(true);
            td.setDefaultBackground(false);
            td.setPersistent(true);
            td.getPersistentDataContainer().set(TABLE_ENTITY_KEY, PersistentDataType.STRING, id);
            td.setTransformation(new Transformation(
                    new Vector3f(0f, offset, 0f),
                    new Quaternionf(),
                    new Vector3f(1f, 1f, 1f),
                    new Quaternionf()));
        });
        handDisplays.put(player.getUniqueId(), display);
        if (!player.addPassenger(display)) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!display.isDead() && player.isOnline()) player.addPassenger(display);
            });
        }
    }

    private void removeHandDisplay(@NotNull UUID playerId) {
        TextDisplay display = handDisplays.remove(playerId);
        if (display == null) return;
        if (!display.isDead()) display.remove();
    }

    private void updateCardLabel() {
        if (cardLabel == null || cardLabel.isDead()) return;
        if (topCard == null) {
            cardLabel.text(Component.empty());
            return;
        }
        String color = TextUtil.colorTag(topCard.effectiveColor());
        String symbol = net.mineskyuno.display.CardDisplayManager.symbolFor(topCard.getType());
        cardLabel.text(TextUtil.parse(color + "<bold>" + symbol + "</bold> " + color
                + TextUtil.toSmallCaps(topCard.effectiveColor().displayKey())));
    }

    private void updateEffects() {
        if (state != GameState.PLAYING && state != GameState.WILD_COLOR_SELECT) {
            clearGlow();
            return;
        }

        Player current = getCurrentPlayer();
        UUID currentId = current == null ? null : current.getUniqueId();
        if (!Objects.equals(glowingPlayer, currentId)) {
            clearGlow();
            if (current != null) {
                current.setGlowing(true);
                glowingPlayer = currentId;
            }
        }

        spawnTurnCircleParticle();
        spawnHoverCloud(current);
        updateHandDisplays();
    }

    private void spawnHoverCloud(@Nullable Player current) {
        if (current == null) return;
        World world = current.getWorld();
        double height = plugin.getConfig().getDouble("effects.turn-cloud-height", 4.2);
        Location loc = current.getLocation().add(0, height, 0);
        world.spawnParticle(Particle.CLOUD, loc, 4, 0.3, 0.05, 0.3, 0.005);
    }

    private void spawnTurnCircleParticle() {
        World world = center.getWorld();
        if (world == null) return;

        double radius = plugin.getConfig().getDouble("effects.circle-radius", 1.6);
        double speed = plugin.getConfig().getDouble("effects.circle-speed", 0.22);
        double height = plugin.getConfig().getDouble("effects.circle-height", 1.15);

        particleAngle += speed * (direction == TurnDirection.CLOCKWISE ? 1 : -1);
        double x = center.getX() + 0.5 + Math.cos(particleAngle) * radius;
        double z = center.getZ() + 0.5 + Math.sin(particleAngle) * radius;
        Location loc = new Location(world, x, center.getY() + height, z);

        Particle particle = parseParticle(plugin.getConfig().getString("effects.turn-particle", "END_ROD"));
        world.spawnParticle(particle, loc, 2, 0.02, 0.02, 0.02, 0.0);
    }

    private void playCardEffect(@NotNull CardType type) {
        World world = center.getWorld();
        if (world == null) return;

        Location loc = center.clone().add(0.5, 1.2, 0.5);
        switch (type) {
            case SKIP -> world.spawnParticle(Particle.SMOKE, loc, 24, 0.35, 0.25, 0.35, 0.02);
            case REVERSE -> world.spawnParticle(Particle.ENCHANT, loc, 30, 0.35, 0.35, 0.35, 0.3);
            case DRAW_TWO -> world.spawnParticle(Particle.CRIT, loc, 28, 0.35, 0.3, 0.35, 0.1);
            case WILD -> world.spawnParticle(Particle.WITCH, loc, 34, 0.4, 0.35, 0.4, 0.05);
            case WILD_DRAW_FOUR -> world.spawnParticle(Particle.FLAME, loc, 40, 0.4, 0.35, 0.4, 0.03);
            default -> {
            }
        }
    }

    private void clearGlow() {
        if (glowingPlayer == null) return;
        Player player = Bukkit.getPlayer(glowingPlayer);
        if (player != null) player.setGlowing(false);
        glowingPlayer = null;
    }

    private static @NotNull Particle parseParticle(@Nullable String name) {
        if (name == null) return Particle.END_ROD;
        try {
            return Particle.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return Particle.END_ROD;
        }
    }

    public boolean tryJoinPlayer(@NotNull Player player) {
        UUID uuid = player.getUniqueId();

        if (state == GameState.PLAYING || state == GameState.WILD_COLOR_SELECT) {
            TextUtil.send(player, plugin.getMessage("game-in-progress"));
            SoundUtil.error(player);
            return false;
        }
        if (players.containsKey(uuid)) {
            TextUtil.send(player, plugin.getMessage("already-in-game"));
            return false;
        }
        if (plugin.getTableManager().getPlayerTable(uuid) != null) {
            TextUtil.send(player, plugin.getMessage("already-in-game"));
            return false;
        }
        if (players.size() >= getMaxPlayers()) {
            TextUtil.send(player, plugin.getMessage("table-full"));
            SoundUtil.error(player);
            return false;
        }

        InventoryBackupManager backupManager = plugin.getInventoryBackupManager();
        backupManager.backup(player);

        players.put(uuid, new GamePlayer(uuid));
        if (hostId == null) {
            hostId = uuid;
        }

        player.getInventory().clear();
        giveLobbyItems(player);

        if (state == GameState.WAITING) {
            state = GameState.CONFIGURING;
        }

        SoundUtil.buttonClick(player);

        Map<String, String> ph = Map.of(
                "joined", String.valueOf(players.size()),
                "max", String.valueOf(getMaxPlayers())
        );
        TextUtil.send(player, TextUtil.replacePlaceholders(plugin.getMessage("joined-table"), ph));
        spawnHandDisplay(player);

        maybeAutoStartCountdown();
        updateDisplay();
        return true;
    }

    private void maybeAutoStartCountdown() {
        if (state != GameState.WAITING && state != GameState.CONFIGURING) return;
        if (startCountdownTask != null) return;
        if (players.size() < 3) return;

        int seconds = plugin.getConfig().getInt("countdown.auto-start-seconds", 30);
        beginStartCountdown(seconds);
    }

    public void leaveTable(@NotNull Player player, boolean restoreInventory) {
        UUID leavingId = player.getUniqueId();
        boolean wasCurrent = state == GameState.PLAYING && leavingId.equals(getCurrentPlayerId());
        List<UUID> before = getOrderedPlayerIds();
        int removedIndex = before.indexOf(leavingId);

        GamePlayer gp = players.remove(leavingId);
        if (gp == null) {
            return;
        }
        removeHandDisplay(player.getUniqueId());
        player.closeInventory();

        boolean wasHost = hostId != null && hostId.equals(player.getUniqueId());
        if (wasHost) {
            hostId = players.isEmpty() ? null : players.keySet().iterator().next();
        }

        if (startCountdownTask != null && players.size() < 2) {
            cancelStartCountdown(true);
        }

        if (restoreInventory) {
            plugin.getInventoryBackupManager().restore(player);
        }

        if (state == GameState.PLAYING) {
            if (players.size() < 2) {
                endGame(null);
            } else if (wasCurrent) {
                // Quem saiu era o jogador da vez: passa a vez para o proximo
                // na direcao atual e reinicia o timer para nao penalizar outro.
                pendingDrawStack = 0;
                List<UUID> after = getOrderedPlayerIds();
                int step = direction == TurnDirection.CLOCKWISE ? 1 : -1;
                UUID nextId = before.get(Math.floorMod(removedIndex + step, before.size()));
                int index = after.indexOf(nextId);
                currentSeatIndex = index < 0 ? 0 : index;
                notifyCurrentTurn();
                turnManager.startTurnTimer();
                updateDisplay();
            } else if (removedIndex >= 0 && removedIndex < currentSeatIndex) {
                // Removeu alguem antes do atual: ajusta o indice do turno.
                currentSeatIndex--;
            }
        }

        if (players.isEmpty()) {
            state = GameState.WAITING;
            resetGameData();
        } else if (wasHost) {
            Player newHost = Bukkit.getPlayer(hostId);
            if (newHost != null && (state == GameState.WAITING || state == GameState.CONFIGURING)) {
                giveLobbyItems(newHost);
            }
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
        if (state == GameState.PLAYING || state == GameState.WILD_COLOR_SELECT) return false;

        if (players.size() < 2) {
            TextUtil.send(host, plugin.getMessage("need-more-players"));
            SoundUtil.error(host);
            return false;
        }

        if (startCountdownTask != null) {
            return true;
        }

        int seconds = players.size() >= 3
                ? plugin.getConfig().getInt("countdown.auto-start-seconds", 30)
                : plugin.getConfig().getInt("countdown.two-player-seconds", 30);
        beginStartCountdown(seconds);
        return true;
    }

    public boolean forceStart() {
        if (state == GameState.PLAYING || state == GameState.WILD_COLOR_SELECT) {
            return false;
        }
        if (players.isEmpty()) {
            return false;
        }
        cancelStartCountdown(false);
        return startNow();
    }

    private void beginStartCountdown(int seconds) {
        seconds = Math.max(1, seconds);
        startCountdownRemaining = seconds;

        Map<String, String> ph = Map.of("time", String.valueOf(seconds));
        broadcastMessage(TextUtil.replacePlaceholders(plugin.getMessage("countdown-started"), ph));
        updateDisplay();

        startCountdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != GameState.WAITING && state != GameState.CONFIGURING) {
                cancelStartCountdown(false);
                return;
            }
            if (players.size() < 2) {
                cancelStartCountdown(true);
                return;
            }
            if (startCountdownRemaining <= 0) {
                startNow();
                return;
            }
            startCountdownRemaining--;
            updateDisplay();
            for (UUID uid : players.keySet()) {
                Player p = Bukkit.getPlayer(uid);
                if (p != null) {
                    TextUtil.actionBar(p, "<#FACC15>" + TextUtil.toSmallCaps("inicia em")
                            + " " + startCountdownRemaining + "s");
                }
            }
        }, 20L, 20L);
    }

    private void cancelStartCountdown(boolean notifyPlayers) {
        if (startCountdownTask == null) return;
        startCountdownTask.cancel();
        startCountdownTask = null;
        startCountdownRemaining = 0;
        if (notifyPlayers) {
            broadcastMessage(plugin.getMessage("countdown-cancelled"));
        }
        updateDisplay();
    }

    private boolean startNow() {
        if (players.isEmpty()) return false;

        cancelStartCountdown(false);

        state = GameState.PLAYING;
        drawPile.reset();
        drawPile.shuffle();
        discardPile.clear();
        topCard = null;
        pendingDrawStack = 0;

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
        turnOrder.clear();
        turnOrder.addAll(computeTurnOrder());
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

    public @Nullable UUID getCurrentPlayerId() {
        List<UUID> ordered = getOrderedPlayerIds();
        if (ordered.isEmpty()) return null;
        if (currentSeatIndex < 0 || currentSeatIndex >= ordered.size()) {
            currentSeatIndex = 0;
        }
        return ordered.get(currentSeatIndex);
    }

    public @Nullable Player getCurrentPlayer() {
        UUID id = getCurrentPlayerId();
        return id == null ? null : Bukkit.getPlayer(id);
    }

    public @NotNull List<UUID> getOrderedPlayerIds() {
        if (!turnOrder.isEmpty()) {
            List<UUID> ordered = new ArrayList<>();
            for (UUID uid : turnOrder) {
                if (players.containsKey(uid)) ordered.add(uid);
            }
            if (!ordered.isEmpty()) return ordered;
        }
        return new ArrayList<>(players.keySet());
    }

    private @NotNull List<UUID> computeTurnOrder() {
        Location origin = center.clone().add(0.5, 0.0, 0.5);
        List<UUID> ordered = new ArrayList<>(players.keySet());
        ordered.sort(Comparator.comparingDouble(uid -> {
            Player p = Bukkit.getPlayer(uid);
            if (p == null) return Double.MAX_VALUE;
            Location loc = p.getLocation();
            return Math.atan2(loc.getZ() - origin.getZ(), loc.getX() - origin.getX());
        }));
        return ordered;
    }

    public boolean tryPlayCard(@NotNull Player player, @NotNull Card card) {
        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null || state != GameState.PLAYING) return false;
        if (!player.getUniqueId().equals(getCurrentPlayerId())) {
            TextUtil.send(player, plugin.getMessage("not-your-turn"));
            SoundUtil.error(player);
            return false;
        }
        if (!gp.hasCard(card)) return false;

        if (pendingDrawStack > 0 && !(settings.isStackDrawCards() && canStack(card))) {
            TextUtil.send(player, plugin.getMessage("stack-must-draw"));
            SoundUtil.error(player);
            return false;
        }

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
        if (pendingDrawStack > 0 && !(settings.isStackDrawCards() && canStack(card))) {
            TextUtil.send(player, plugin.getMessage("invalid-card"));
            return false;
        }

        gp.removeCard(card);
        discardPile.add(card);
        topCard = card;
        topRenderer.setTopCard(card);

        SoundUtil.cardPlay(player);
        SoundUtil.cardPlace(player);
        playCardEffect(card.getType());
        turnManager.resetTimeoutCount(player.getUniqueId());

        applyCardEffect(card);

        if (gp.handSize() == 0) {
            endGame(player);
            return true;
        }

        updateHotbar(player);
        updateAllHotbars();

        handleUnoAfterPlay(player, gp);

        resolveTurn(card);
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
        SoundUtil.cardPlace(player);
        playCardEffect(card.getType());

        if (card.getType() == CardType.WILD_DRAW_FOUR) {
            pendingDrawStack += 4;
        }

        if (gp.handSize() == 0) {
            endGame(player);
            return;
        }

        updateHotbar(player);
        updateAllHotbars();

        handleUnoAfterPlay(player, gp);

        resolveTurn(card);
    }

    private void handleUnoAfterPlay(@NotNull Player player, @NotNull GamePlayer gp) {
        if (gp.handSize() == 1) {
            if (!gp.isCalledUno()) {
                forceDrawCard(player, 2);
                TextUtil.send(player, plugin.getMessage("uno-penalty"));
                Map<String, String> ph = Map.of("player", player.getName());
                broadcastMessage(TextUtil.replacePlaceholders(plugin.getMessage("uno-penalty-broadcast"), ph));
                SoundUtil.error(player);
            } else {
                TextUtil.actionBar(player, plugin.getActionBar("uno-called"));
            }
        } else if (gp.handSize() == 2 && !gp.isCalledUno()) {
            TextUtil.send(player, plugin.getMessage("uno-warning"));
            TextUtil.actionBar(player, plugin.getActionBar("uno-reminder"));
        }
    }

    private void applyCardEffect(@NotNull Card card) {
        if (card.getType() == CardType.DRAW_TWO) {
            pendingDrawStack += 2;
        }
    }

    private void resolveTurn(@NotNull Card card) {
        CardType type = card.getType();
        boolean twoPlayers = players.size() <= 2;
        boolean applyPending = !settings.isStackDrawCards();

        switch (type) {
            case SKIP -> {
                Player blocked = getNextPlayerInTurn();
                if (blocked != null) playBlockEffect(blocked);
                moveTurn(2, applyPending);
            }
            case REVERSE -> {
                if (twoPlayers) {
                    // Em 2 jogadores, reverter volta o turno para quem jogou.
                    moveTurn(2, applyPending);
                } else {
                    direction = direction.reverse();
                    playDirectionSound();
                    moveTurn(1, applyPending);
                }
            }
            default -> moveTurn(1, applyPending);
        }
    }

    private @Nullable Player getNextPlayerInTurn() {
        List<UUID> ordered = getOrderedPlayerIds();
        if (ordered.size() < 2) return null;
        int index = currentSeatIndex;
        if (index < 0 || index >= ordered.size()) index = 0;
        int next = direction == TurnDirection.CLOCKWISE
                ? (index + 1) % ordered.size()
                : (index - 1 + ordered.size()) % ordered.size();
        return Bukkit.getPlayer(ordered.get(next));
    }

    private void playDirectionSound() {
        World world = center.getWorld();
        if (world == null) return;
        world.playSound(center.clone().add(0.5, 1.0, 0.5), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.0f, 1.0f);
    }

    private void playBlockEffect(@NotNull Player blocked) {
        World world = blocked.getWorld();
        Location eye = blocked.getEyeLocation();
        Vector flat = eye.getDirection().setY(0);
        if (flat.lengthSquared() < 0.0001) flat = new Vector(0, 0, 1);
        flat.normalize();
        final Vector forward = flat;

        Location spawn = eye.clone().add(forward.clone().multiply(3.0));
        TextDisplay display = world.spawn(spawn, TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(false);
            td.setShadowed(true);
            td.setDefaultBackground(false);
            td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            td.setPersistent(false);
            td.setInterpolationDuration(10);
            td.setInterpolationDelay(0);
            td.setTeleportDuration(10);
            td.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(0.1f, 0.1f, 0.1f),
                    new Quaternionf()));
            td.getPersistentDataContainer().set(TABLE_ENTITY_KEY, PersistentDataType.STRING, id);
        });
        display.text(TextUtil.parse("<#EF4444><bold>⊘</bold>"));
        effectEntities.add(display);

        world.spawnParticle(Particle.CRIT, spawn, 35, 0.4, 0.4, 0.4, 0.15);
        blocked.playSound(blocked.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.0f);

        // Cresce e avanca ate o jogador apos alguns ticks, para a interpolacao
        // ser realmente visivel no cliente.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (display.isDead()) return;
            display.setInterpolationDuration(10);
            display.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(3.0f, 3.0f, 3.0f),
                    new Quaternionf()));
            display.teleport(eye.clone().add(forward.clone().multiply(1.0)));
            world.spawnParticle(Particle.ENCHANT, spawn, 30, 0.5, 0.5, 0.5, 0.2);
        }, 6L);

        // Encolhe e sai depois de ~2s grandes.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (display.isDead()) return;
            display.setInterpolationDuration(6);
            display.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(0.1f, 0.1f, 0.1f),
                    new Quaternionf()));
        }, 42L);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            effectEntities.remove(display);
            if (!display.isDead()) display.remove();
        }, 48L);
    }

    public void advanceTurn() {
        moveTurn(1, !settings.isStackDrawCards());
    }

    private void moveTurn(int steps, boolean applyPending) {
        List<UUID> ordered = getOrderedPlayerIds();
        if (ordered.isEmpty()) return;

        int size = ordered.size();
        for (int i = 0; i < Math.max(0, steps); i++) {
            if (direction == TurnDirection.CLOCKWISE) {
                currentSeatIndex = (currentSeatIndex + 1) % size;
            } else {
                currentSeatIndex = (currentSeatIndex - 1 + size) % size;
            }
        }

        if (applyPending && pendingDrawStack > 0 && state == GameState.PLAYING) {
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
        List<Card> drawn = new ArrayList<>();
        for (int i = 0; i < amount; i++) {
            Card c = drawCardFromPile();
            if (c != null) {
                gp.addCard(c);
                drawn.add(c);
            }
        }
        SoundUtil.cardDraw(player);
        updateHotbar(player);
        TextUtil.send(player, plugin.getMessage("drew-card"));
        if (!drawn.isEmpty()) {
            plugin.getCardDisplayManager().playIncomingCards(this, player, drawn);
        }
        updateDisplay();
    }

    public boolean tryDrawCard(@NotNull Player player) {
        GamePlayer gp = players.get(player.getUniqueId());
        if (gp == null || state != GameState.PLAYING) return false;
        if (!player.getUniqueId().equals(getCurrentPlayerId())) {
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

        if (gp.handSize() == 2 && !gp.isCalledUno()) {
            TextUtil.send(player, plugin.getMessage("uno-warning"));
            TextUtil.actionBar(player, plugin.getActionBar("uno-reminder"));
        }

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

        if (gp.handSize() <= 2) {
            if (!gp.isCalledUno()) {
                gp.setCalledUno(true);
                Map<String, String> ph = Map.of("player", player.getName());
                broadcastMessage(TextUtil.replacePlaceholders(plugin.getMessage("uno-called"), ph));
                SoundUtil.unoCall(player);
            }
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
        leaveTable(player, true);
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
                leaveTable(p, true);
            }
        }

        state = GameState.WAITING;
        resetGameData();
        updateDisplay();
    }

    private void resetGameData() {
        drawPile.reset();
        drawPile.shuffle();
        discardPile.clear();
        topCard = null;
        pendingDrawStack = 0;
        currentSeatIndex = 0;
        direction = TurnDirection.CLOCKWISE;
        wildSelectingPlayer = null;
        lastNotifiedTurn = null;
        turnOrder.clear();
        cancelCloud();
        for (GamePlayer gp : players.values()) {
            gp.clearHand();
        }
        topRenderer.setTopCard(null);
    }

    private void notifyCurrentTurn() {
        Player current = getCurrentPlayer();
        if (current == null) return;

        if (lastNotifiedTurn != null && !lastNotifiedTurn.equals(current.getUniqueId())) {
            Player previous = Bukkit.getPlayer(lastNotifiedTurn);
            if (previous != null) playTurnCloud(previous, current);
        }
        lastNotifiedTurn = current.getUniqueId();

        TextUtil.send(current, plugin.getMessage("your-turn"));
        if (pendingDrawStack > 0) {
            TextUtil.actionBar(current, "<#EF4444>+" + pendingDrawStack + " "
                    + TextUtil.toSmallCaps("pendente") + " <#52525B>• <#FFFFFF>"
                    + TextUtil.toSmallCaps("clique no mapa para comprar ou empilhe +2/+4"));
        } else {
            TextUtil.actionBar(current, plugin.getActionBar("your-turn")
                    .replace("<time>", settings.isUnlimitedTime() ? "∞" : String.valueOf(turnManager.getSecondsRemaining())));
        }
        SoundUtil.buttonClick(current);
        updateAllHotbars();
    }

    private void playTurnCloud(@NotNull Player from, @NotNull Player to) {
        if (cloudTask != null) {
            cloudTask.cancel();
            cloudTask = null;
        }
        int duration = Math.max(1, plugin.getConfig().getInt("effects.turn-cloud-ticks", 20));
        cloudTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            private int tick;

            @Override
            public void run() {
                if (tick > duration || !from.isOnline() || !to.isOnline()
                        || (state != GameState.PLAYING && state != GameState.WILD_COLOR_SELECT)) {
                    cancelCloud();
                    return;
                }

                double progress = tick / (double) duration;
                double height = plugin.getConfig().getDouble("effects.turn-cloud-height", 4.2);
                Vector start = from.getLocation().add(0, height, 0).toVector();
                Vector end = to.getLocation().add(0, height, 0).toVector();
                Vector pos = start.clone().add(end.clone().subtract(start).multiply(progress));
                pos.setY(pos.getY() + Math.sin(progress * Math.PI) * 0.5);

                World world = to.getWorld();
                world.spawnParticle(Particle.CLOUD, pos.getX(), pos.getY(), pos.getZ(), 4, 0.08, 0.08, 0.08, 0.01);
                tick++;
            }
        }, 0L, 1L);
    }

    private void cancelCloud() {
        if (cloudTask != null) {
            cloudTask.cancel();
            cloudTask = null;
        }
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

        // A mao agora e renderizada em displays 3D; a hotbar fica vazia.
        player.getInventory().clear();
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
        player.getInventory().clear();
        if (player.getUniqueId().equals(hostId) && (state == GameState.CONFIGURING || state == GameState.WAITING)) {
            player.getInventory().setItem(8, createActionItem(Material.COMPARATOR,
                    TextUtil.toSmallCaps("configurar mesa")));
        }
    }

    public void broadcastMessage(@NotNull String message) {
        for (UUID uid : players.keySet()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) TextUtil.send(p, message);
        }
    }

    public boolean isTableBlock(@NotNull Location loc) {
        return sameBlock(center, loc);
    }

    public void shutdown() {
        turnManager.clear();
        cancelStartCountdown(false);
        for (UUID uid : new ArrayList<>(players.keySet())) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) leaveTable(p, false);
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
