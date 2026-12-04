package net.mineskyuno.display;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3f;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import net.kyori.adventure.text.Component;
import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GamePlayer;
import net.mineskyuno.game.GameState;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.model.Card;
import net.mineskyuno.model.CardType;
import net.mineskyuno.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Renders each player's hand as packet-only ItemDisplay/TextDisplay/Interaction
 * entities in front of the viewer. Nothing is ever sent to other players, so
 * every hand is completely private.
 */
public final class CardDisplayManager {

    // 26.3 display entity metadata indices
    private static final int META_INTERP_DELAY = 8;
    private static final int META_INTERP_DURATION = 9;
    private static final int META_TELEPORT_DURATION = 10;
    private static final int META_TRANSLATION = 11;
    private static final int META_SCALE = 12;
    private static final int META_BILLBOARD = 15;
    private static final int META_VIEW_RANGE = 17;
    private static final int META_ITEM = 23;
    private static final int META_ITEM_DISPLAY = 24;
    private static final int META_TEXT = 23;
    private static final int META_TEXT_LINE_WIDTH = 24;
    private static final int META_TEXT_BACKGROUND = 25;
    private static final int META_TEXT_OPACITY = 26;
    private static final int META_TEXT_FLAGS = 27;
    private static final int META_INTERACTION_WIDTH = 8;
    private static final int META_INTERACTION_HEIGHT = 9;
    private static final int META_INTERACTION_RESPONSIVE = 10;

    private static final byte BILLBOARD_CENTER = 3;
    private static final int TEXT_DEFAULT_BACKGROUND = 0x40000000;
    // 0x01 shadow | 0x02 see-through | 0x04 default background; center alignment = 0
    private static final byte TEXT_FLAGS = 0x02;

    private final MineSkyUno plugin;
    private final AtomicInteger entityIds = new AtomicInteger(Integer.MAX_VALUE - 1_000_000);
    private final Set<Integer> interactionIds = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Map<UUID, PlayerView> views = new HashMap<>();
    private final List<FlyingCard> animations = new ArrayList<>();
    private final PacketListenerAbstract interactListener;
    private @Nullable BukkitTask task;
    private int tick;

    private Config config;

    public CardDisplayManager(@NotNull MineSkyUno plugin) {
        this.plugin = plugin;
        this.config = Config.load(plugin);
        this.interactListener = new PacketListenerAbstract() {
            @Override
            public void onPacketReceive(@NotNull PacketReceiveEvent event) {
                if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
                Player player = event.getPlayer();
                if (player == null || !player.isOnline()) return;
                int entityId = new WrapperPlayClientInteractEntity(event).getEntityId();
                if (!interactionIds.contains(entityId)) return;
                event.setCancelled(true);
                Bukkit.getScheduler().runTask(plugin, () -> handleInteract(player, entityId));
            }
        };
    }

    public void start() {
        if (!isPacketEventsReady()) {
            plugin.getLogger().warning("PacketEvents nao encontrado - as cartas em display nao funcionarao.");
            return;
        }
        PacketEvents.getAPI().getEventManager().registerListener(interactListener);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 1L, 1L);
    }

    public void reload() {
        this.config = Config.load(plugin);
        for (PlayerView view : new ArrayList<>(views.values())) {
            Player player = Bukkit.getPlayer(view.playerId);
            if (player != null) destroyView(view, player);
        }
        views.clear();
        interactionIds.clear();
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (isPacketEventsReady()) {
            try {
                PacketEvents.getAPI().getEventManager().unregisterListener(interactListener);
            } catch (Throwable ignored) {
            }
        }
        for (PlayerView view : new ArrayList<>(views.values())) {
            Player player = Bukkit.getPlayer(view.playerId);
            if (player != null) destroyView(view, player);
        }
        views.clear();
        interactionIds.clear();
        for (FlyingCard flying : animations) {
            for (Player viewer : flying.viewers) {
                if (viewer.isOnline()) {
                    send(viewer, new WrapperPlayServerDestroyEntities(flying.itemId, flying.textId));
                }
            }
        }
        animations.clear();
    }

    public void onQuit(@NotNull Player player) {
        PlayerView view = views.remove(player.getUniqueId());
        if (view != null) destroyView(view, player);
    }

    private static boolean isPacketEventsReady() {
        try {
            return PacketEvents.getAPI() != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void tickAll() {
        tick++;
        boolean layoutTick = tick % Math.max(1, config.updateInterval) == 0;

        for (Player player : Bukkit.getOnlinePlayers()) {
            GameTable table = plugin.getTableManager().getPlayerTable(player.getUniqueId());
            boolean active = table != null
                    && (table.getState() == GameState.PLAYING || table.getState() == GameState.WILD_COLOR_SELECT);

            PlayerView view = views.get(player.getUniqueId());
            if (!active) {
                if (view != null) {
                    views.remove(player.getUniqueId());
                    destroyView(view, player);
                }
                continue;
            }

            if (view == null || view.table != table) {
                if (view != null) destroyView(view, player);
                view = new PlayerView(player.getUniqueId(), table);
                views.put(player.getUniqueId(), view);
            }

            reconcile(view, player, table);
            if (layoutTick && !view.cards.isEmpty()) {
                updateSelection(view, player, table);
                layout(view, player, table);
            }
        }

        tickAnimations();
    }

    private void reconcile(@NotNull PlayerView view, @NotNull Player player, @NotNull GameTable table) {
        GamePlayer gp = table.getGamePlayer(player.getUniqueId());
        List<Card> hand = gp == null ? List.of() : new ArrayList<>(gp.getHand());

        while (view.cards.size() > hand.size()) {
            Visual visual = view.cards.remove(view.cards.size() - 1);
            destroyVisual(player, visual);
            if (view.selectedId == visual.interactionId) view.selectedId = -1;
        }

        for (int i = 0; i < hand.size(); i++) {
            Card card = hand.get(i);
            if (i >= view.cards.size()) {
                view.cards.add(spawnVisual(player, card));
            } else if (!view.cards.get(i).card.equals(card)) {
                Visual visual = view.cards.get(i);
                visual.card = card;
                send(player, meta(visual.itemId,
                        new EntityData<>(META_ITEM, EntityDataTypes.ITEMSTACK, itemFor(card)),
                        new EntityData<>(META_ITEM_DISPLAY, EntityDataTypes.BYTE, (byte) 0)));
                send(player, meta(visual.textId,
                        new EntityData<>(META_TEXT, EntityDataTypes.ADV_COMPONENT, textFor(card))));
            }
        }
    }

    private void layout(@NotNull PlayerView view, @NotNull Player player, @NotNull GameTable table) {
        if (view.cards.isEmpty()) return;

        Location eye = player.getEyeLocation();
        Location base = player.getLocation();
        double reanchor = config.moveReanchorDistance;
        if (Double.isNaN(view.anchorYaw) || view.anchorOrigin == null
                || base.toVector().distanceSquared(view.anchorOrigin) > reanchor * reanchor) {
            view.anchorYaw = base.getYaw();
            view.anchorOrigin = base.toVector();
        }

        double yawRad = Math.toRadians(view.anchorYaw);
        Vector forward = new Vector(-Math.sin(yawRad), 0, Math.cos(yawRad));
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());

        boolean current = player.getUniqueId().equals(table.getCurrentPlayerId());
        boolean turn = table.getState() == GameState.PLAYING && current;
        boolean wildSelect = table.getState() == GameState.WILD_COLOR_SELECT;
        double lower = turn ? 0 : (wildSelect ? config.wildSelectLower : config.notTurnLower);
        double sizeFactor = (turn || (wildSelect && current)) ? 1.0 : config.notTurnScale;
        double minY = player.getLocation().getY() + config.minAboveFeet;

        int perRow = Math.max(1, config.maxPerRow);
        int rows = (int) Math.ceil(view.cards.size() / (double) perRow);

        for (int row = 0; row < rows; row++) {
            int start = row * perRow;
            int end = Math.min(view.cards.size(), start + perRow);
            int count = end - start;
            double arc = Math.toRadians(config.arcSpacingDegrees);
            double total = (count - 1) * arc;

            for (int j = 0; j < count; j++) {
                Visual visual = view.cards.get(start + j);
                double angle = -total / 2.0 + j * arc;

                double x = eye.getX() + forward.getX() * Math.cos(angle) * config.distance
                        + right.getX() * Math.sin(angle) * config.distance;
                double z = eye.getZ() + forward.getZ() * Math.cos(angle) * config.distance
                        + right.getZ() * Math.sin(angle) * config.distance;
                double y = Math.max(eye.getY() + config.heightOffset - lower + row * config.rowHeight, minY);

                boolean selected = turn && visual.interactionId == view.selectedId;
                double scale = (selected ? config.selectedScale : config.cardScale) * sizeFactor;

                visual.position = new Vector(x, y, z);
                move(player, visual, x, y, z, scale);
            }
        }
    }

    private void move(@NotNull Player player, @NotNull Visual visual, double x, double y, double z, double scale) {
        Vector pos = new Vector(x, y, z);
        Vector towardPlayer = new Vector(player.getEyeLocation().getX() - x, 0, player.getEyeLocation().getZ() - z);
        if (towardPlayer.lengthSquared() > 0.0001) towardPlayer.normalize().multiply(config.textFrontOffset);
        double textX = x + towardPlayer.getX();
        double textY = y + config.textHeightOffset;
        double textZ = z + towardPlayer.getZ();

        if (visual.lastPos == null || visual.lastPos.distanceSquared(pos) > 0.00005) {
            send(player, new WrapperPlayServerEntityTeleport(visual.itemId, new Vector3d(x, y, z), 0f, 0f, false));
            send(player, new WrapperPlayServerEntityTeleport(visual.textId, new Vector3d(textX, textY, textZ), 0f, 0f, false));
            send(player, new WrapperPlayServerEntityTeleport(visual.interactionId, new Vector3d(x, y + config.interactionYOffset, z), 0f, 0f, false));
            visual.lastPos = pos;
        }

        if (visual.lastScale != scale) {
            float textScale = (float) (config.textScale * (scale / Math.max(0.0001, config.cardScale)));
            float ratio = (float) (scale / Math.max(0.0001, config.cardScale));
            send(player, meta(visual.itemId,
                    new EntityData<>(META_SCALE, EntityDataTypes.VECTOR3F,
                            new Vector3f((float) (scale * config.cardWidthFactor),
                                    (float) (scale * config.cardHeightFactor),
                                    (float) (scale * config.cardDepthFactor)))));
            send(player, meta(visual.textId,
                    new EntityData<>(META_SCALE, EntityDataTypes.VECTOR3F, new Vector3f(textScale, textScale, textScale))));
            send(player, meta(visual.interactionId,
                    new EntityData<>(META_INTERACTION_WIDTH, EntityDataTypes.FLOAT, (float) config.interactionWidth * ratio),
                    new EntityData<>(META_INTERACTION_HEIGHT, EntityDataTypes.FLOAT, (float) config.interactionHeight * ratio)));
            visual.lastScale = scale;
        }
    }

    private void updateSelection(@NotNull PlayerView view, @NotNull Player player, @NotNull GameTable table) {
        boolean turn = table.getState() == GameState.PLAYING
                && player.getUniqueId().equals(table.getCurrentPlayerId());

        int best = -1;
        double bestDot = Math.cos(Math.toRadians(config.selectionAngle));
        if (turn) {
            Vector look = player.getEyeLocation().getDirection().normalize();
            Vector eye = player.getEyeLocation().toVector();
            for (Visual visual : view.cards) {
                if (visual.position == null) continue;
                Vector dir = visual.position.clone().subtract(eye);
                if (dir.lengthSquared() < 0.0001) continue;
                double dot = dir.normalize().dot(look);
                if (dot > bestDot) {
                    bestDot = dot;
                    best = visual.interactionId;
                }
            }
        }

        if (best != view.selectedId) {
            view.selectedId = best;
        }
    }

    private void handleInteract(@NotNull Player player, int entityId) {
        PlayerView view = views.get(player.getUniqueId());
        if (view == null) return;

        Visual clicked = null;
        for (Visual visual : view.cards) {
            if (visual.interactionId == entityId) {
                clicked = visual;
                break;
            }
        }
        if (clicked != null) {
            playVisual(player, view, clicked);
        }
    }

    /**
     * Fallback for when the client does not send the interaction packet for the
     * packet-only entity: right-clicking thin air plays the card currently
     * highlighted by the player's look direction.
     */
    public boolean tryPlaySelected(@NotNull Player player) {
        PlayerView view = views.get(player.getUniqueId());
        if (view == null || view.selectedId == -1) return false;
        for (Visual visual : view.cards) {
            if (visual.interactionId == view.selectedId) {
                return playVisual(player, view, visual);
            }
        }
        return false;
    }

    private boolean playVisual(@NotNull Player player, @NotNull PlayerView view, @NotNull Visual clicked) {
        GameTable table = view.table;
        if (table.getState() != GameState.PLAYING) return false;

        Vector from = clicked.position != null ? clicked.position.clone() : player.getEyeLocation().toVector();
        Card card = clicked.card;
        if (!table.tryPlayCard(player, card)) return false;

        playCardAnimation(table, from, card);
        view.selectedId = -1;
        reconcile(view, player, table);
        return true;
    }

    private void playCardAnimation(@NotNull GameTable table, @NotNull Vector from, @NotNull Card card) {
        if (!config.animationEnabled) return;

        int copies = 1;
        if (card.getType() == CardType.DRAW_TWO) copies = 2;
        if (card.getType() == CardType.WILD_DRAW_FOUR) copies = 4;

        Location center = table.getCenter().add(0.75, 1.15, 0.5);
        Vector to = center.toVector();
        List<Player> viewers = new ArrayList<>(Bukkit.getOnlinePlayers());

        for (int i = 0; i < copies; i++) {
            double spread = (i - (copies - 1) / 2.0) * 0.15;
            Vector offset = new Vector(spread, 0, 0);
            animations.add(new FlyingCard(viewers, card, from.clone().add(offset), to.clone().add(offset), config.animationTicks + i));
        }
    }

    /**
     * Mostra as cartas saindo do mapa em direcao ao jogador que foi forcado a
     * comprar (stack de +2/+4, penalidades etc.). Visivel para todos.
     */
    public void playIncomingCards(@NotNull GameTable table, @NotNull Player target, @NotNull List<Card> cards) {
        if (!config.animationEnabled || cards.isEmpty()) return;

        List<Player> viewers = new ArrayList<>(Bukkit.getOnlinePlayers());
        Location map = table.getCenter().add(0.75, 1.15, 0.5);
        Vector to = target.getEyeLocation().toVector().add(new Vector(0, 0.25, 0));
        int shown = Math.min(cards.size(), 12);

        for (int i = 0; i < shown; i++) {
            double spread = (i - (shown - 1) / 2.0) * 0.12;
            Vector offset = new Vector(spread, 0, 0);
            animations.add(new FlyingCard(viewers, cards.get(i),
                    map.toVector().add(offset), to.clone().add(offset), config.animationTicks + i));
        }
    }

    private void tickAnimations() {
        Iterator<FlyingCard> iterator = animations.iterator();
        while (iterator.hasNext()) {
            FlyingCard flying = iterator.next();
            flying.elapsed++;
            if (flying.elapsed > flying.duration) {
                for (Player viewer : flying.viewers) {
                    if (viewer.isOnline()) {
                        send(viewer, new WrapperPlayServerDestroyEntities(flying.itemId, flying.textId));
                    }
                }
                iterator.remove();
                continue;
            }

            double progress = flying.elapsed / (double) flying.duration;
            double eased = 1 - Math.pow(1 - progress, 3);
            double x = flying.from.getX() + (flying.to.getX() - flying.from.getX()) * eased;
            double y = flying.from.getY() + (flying.to.getY() - flying.from.getY()) * eased
                    + Math.sin(progress * Math.PI) * 0.6;
            double z = flying.from.getZ() + (flying.to.getZ() - flying.from.getZ()) * eased;

            for (Player viewer : flying.viewers) {
                if (!viewer.isOnline()) continue;
                send(viewer, new WrapperPlayServerEntityTeleport(flying.itemId, new Vector3d(x, y, z), 0f, 0f, false));
                send(viewer, new WrapperPlayServerEntityTeleport(flying.textId, new Vector3d(x, y + 0.22, z), 0f, 0f, false));
            }
        }
    }

    private @NotNull Visual spawnVisual(@NotNull Player player, @NotNull Card card) {
        Visual visual = new Visual();
        visual.card = card;
        visual.itemId = entityIds.incrementAndGet();
        visual.textId = entityIds.incrementAndGet();
        visual.interactionId = entityIds.incrementAndGet();
        interactionIds.add(visual.interactionId);

        Location eye = player.getEyeLocation();
        Vector forward = eye.getDirection().setY(0);
        if (forward.lengthSquared() < 0.0001) forward = new Vector(0, 0, 1);
        forward.normalize();
        double x = eye.getX() + forward.getX() * config.distance;
        double y = eye.getY() + config.heightOffset;
        double z = eye.getZ() + forward.getZ() * config.distance;

        spawn(player, visual.itemId, EntityTypes.ITEM_DISPLAY, x, y, z);
        spawn(player, visual.textId, EntityTypes.TEXT_DISPLAY, x, y + config.textHeightOffset, z);
        spawn(player, visual.interactionId, EntityTypes.INTERACTION, x, y + config.interactionYOffset, z);

        send(player, meta(visual.itemId,
                new EntityData<>(META_INTERP_DELAY, EntityDataTypes.INT, 0),
                new EntityData<>(META_INTERP_DURATION, EntityDataTypes.INT, config.interpolationDuration),
                new EntityData<>(META_TELEPORT_DURATION, EntityDataTypes.INT, config.teleportDuration),
                new EntityData<>(META_TRANSLATION, EntityDataTypes.VECTOR3F, new Vector3f(0f, 0f, 0f)),
                new EntityData<>(META_SCALE, EntityDataTypes.VECTOR3F,
                        new Vector3f((float) (config.cardScale * config.cardWidthFactor),
                                (float) (config.cardScale * config.cardHeightFactor),
                                (float) (config.cardScale * config.cardDepthFactor))),
                new EntityData<>(META_BILLBOARD, EntityDataTypes.BYTE, BILLBOARD_CENTER),
                new EntityData<>(META_VIEW_RANGE, EntityDataTypes.FLOAT, 10.0f),
                new EntityData<>(META_ITEM, EntityDataTypes.ITEMSTACK, itemFor(card)),
                new EntityData<>(META_ITEM_DISPLAY, EntityDataTypes.BYTE, (byte) 0)));

        send(player, meta(visual.textId,
                new EntityData<>(META_INTERP_DELAY, EntityDataTypes.INT, 0),
                new EntityData<>(META_INTERP_DURATION, EntityDataTypes.INT, config.interpolationDuration),
                new EntityData<>(META_TELEPORT_DURATION, EntityDataTypes.INT, config.teleportDuration),
                new EntityData<>(META_SCALE, EntityDataTypes.VECTOR3F, new Vector3f((float) config.textScale, (float) config.textScale, (float) config.textScale)),
                new EntityData<>(META_BILLBOARD, EntityDataTypes.BYTE, BILLBOARD_CENTER),
                new EntityData<>(META_VIEW_RANGE, EntityDataTypes.FLOAT, 10.0f),
                new EntityData<>(META_TEXT, EntityDataTypes.ADV_COMPONENT, textFor(card)),
                new EntityData<>(META_TEXT_LINE_WIDTH, EntityDataTypes.INT, 64),
                new EntityData<>(META_TEXT_BACKGROUND, EntityDataTypes.INT, TEXT_DEFAULT_BACKGROUND),
                new EntityData<>(META_TEXT_OPACITY, EntityDataTypes.BYTE, (byte) -1),
                new EntityData<>(META_TEXT_FLAGS, EntityDataTypes.BYTE, TEXT_FLAGS)));

        send(player, meta(visual.interactionId,
                new EntityData<>(META_INTERACTION_WIDTH, EntityDataTypes.FLOAT, (float) config.interactionWidth),
                new EntityData<>(META_INTERACTION_HEIGHT, EntityDataTypes.FLOAT, (float) config.interactionHeight),
                new EntityData<>(META_INTERACTION_RESPONSIVE, EntityDataTypes.BOOLEAN, true)));

        visual.lastPos = new Vector(x, y, z);
        visual.lastScale = config.cardScale;
        visual.position = new Vector(x, y, z);
        return visual;
    }

    private void spawn(@NotNull Player player, int entityId, @NotNull EntityType type, double x, double y, double z) {
        send(player, new WrapperPlayServerSpawnEntity(entityId, Optional.of(UUID.randomUUID()), type,
                new Vector3d(x, y, z), 0f, 0f, 0f, 0, Optional.empty()));
    }

    private void destroyView(@NotNull PlayerView view, @NotNull Player player) {
        if (view.cards.isEmpty()) return;
        int[] ids = new int[view.cards.size() * 3];
        int i = 0;
        for (Visual visual : view.cards) {
            ids[i++] = visual.itemId;
            ids[i++] = visual.textId;
            ids[i++] = visual.interactionId;
            interactionIds.remove(visual.interactionId);
        }
        send(player, new WrapperPlayServerDestroyEntities(ids));
        view.cards.clear();
    }

    private void destroyVisual(@NotNull Player player, @NotNull Visual visual) {
        interactionIds.remove(visual.interactionId);
        send(player, new WrapperPlayServerDestroyEntities(visual.itemId, visual.textId, visual.interactionId));
    }

    private static @NotNull ItemStack itemFor(@NotNull Card card) {
        String name = switch (card.getColor()) {
            case RED -> "minecraft:red_concrete";
            case BLUE -> "minecraft:light_blue_concrete";
            case GREEN -> "minecraft:lime_concrete";
            case YELLOW -> "minecraft:yellow_concrete";
            case WILD -> "minecraft:black_concrete";
        };
        ItemType type = ItemTypes.getByName(name);
        if (type == null) type = ItemTypes.STONE;
        return ItemStack.builder().type(type).amount(1).build();
    }

    private static @NotNull Component textFor(@NotNull Card card) {
        String symbol = symbolFor(card.getType());
        String color = switch (card.getColor()) {
            case RED -> "<#" + TextUtil.ERROR + ">";
            case BLUE -> "<#" + TextUtil.PRIMARY + ">";
            case GREEN -> "<#" + TextUtil.SUCCESS + ">";
            case YELLOW -> "<#" + TextUtil.WARNING + ">";
            case WILD -> "<#" + TextUtil.NEUTRAL + ">";
        };
        return TextUtil.parse("<bold>" + color + symbol + "</bold>");
    }

    public static @NotNull String symbolFor(@NotNull CardType type) {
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

    private void send(@NotNull Player player, @NotNull PacketWrapper<?> packet) {
        try {
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, packet);
        } catch (Throwable throwable) {
            plugin.getLogger().warning("Falha ao enviar pacote de carta: " + throwable.getMessage());
        }
    }

    private static @NotNull WrapperPlayServerEntityMetadata meta(int entityId, EntityData<?>... data) {
        return new WrapperPlayServerEntityMetadata(entityId, List.of(data));
    }

    private static final class PlayerView {
        private final UUID playerId;
        private final GameTable table;
        private final List<Visual> cards = new ArrayList<>();
        private int selectedId = -1;
        private double anchorYaw = Double.NaN;
        private @Nullable Vector anchorOrigin;

        private PlayerView(@NotNull UUID playerId, @NotNull GameTable table) {
            this.playerId = playerId;
            this.table = table;
        }
    }

    private static final class Visual {
        private Card card;
        private int itemId;
        private int textId;
        private int interactionId;
        private @Nullable Vector position;
        private @Nullable Vector lastPos;
        private double lastScale = -1;
    }

    private final class FlyingCard {
        private final List<Player> viewers;
        private final int itemId;
        private final int textId;
        private final Vector from;
        private final Vector to;
        private final int duration;
        private int elapsed;

        private FlyingCard(@NotNull List<Player> viewers, @NotNull Card card, @NotNull Vector from, @NotNull Vector to, int duration) {
            this.viewers = viewers;
            this.itemId = entityIds.incrementAndGet();
            this.textId = entityIds.incrementAndGet();
            this.from = from;
            this.to = to;
            this.duration = Math.max(1, duration);

            for (Player viewer : viewers) {
                if (!viewer.isOnline()) continue;
                spawn(viewer, itemId, EntityTypes.ITEM_DISPLAY, from.getX(), from.getY(), from.getZ());
                spawn(viewer, textId, EntityTypes.TEXT_DISPLAY, from.getX(), from.getY() + 0.22, from.getZ());

                send(viewer, meta(itemId,
                        new EntityData<>(META_INTERP_DELAY, EntityDataTypes.INT, 0),
                        new EntityData<>(META_INTERP_DURATION, EntityDataTypes.INT, 1),
                        new EntityData<>(META_TELEPORT_DURATION, EntityDataTypes.INT, 1),
                        new EntityData<>(META_SCALE, EntityDataTypes.VECTOR3F,
                                new Vector3f((float) (config.cardScale * config.cardWidthFactor),
                                        (float) (config.cardScale * config.cardHeightFactor),
                                        (float) (config.cardScale * config.cardDepthFactor))),
                        new EntityData<>(META_BILLBOARD, EntityDataTypes.BYTE, BILLBOARD_CENTER),
                        new EntityData<>(META_VIEW_RANGE, EntityDataTypes.FLOAT, 10.0f),
                        new EntityData<>(META_ITEM, EntityDataTypes.ITEMSTACK, itemFor(card)),
                        new EntityData<>(META_ITEM_DISPLAY, EntityDataTypes.BYTE, (byte) 0)));
                send(viewer, meta(textId,
                        new EntityData<>(META_INTERP_DELAY, EntityDataTypes.INT, 0),
                        new EntityData<>(META_INTERP_DURATION, EntityDataTypes.INT, 1),
                        new EntityData<>(META_TELEPORT_DURATION, EntityDataTypes.INT, 1),
                        new EntityData<>(META_SCALE, EntityDataTypes.VECTOR3F, new Vector3f((float) config.textScale, (float) config.textScale, (float) config.textScale)),
                        new EntityData<>(META_BILLBOARD, EntityDataTypes.BYTE, BILLBOARD_CENTER),
                        new EntityData<>(META_VIEW_RANGE, EntityDataTypes.FLOAT, 10.0f),
                        new EntityData<>(META_TEXT, EntityDataTypes.ADV_COMPONENT, textFor(card)),
                        new EntityData<>(META_TEXT_LINE_WIDTH, EntityDataTypes.INT, 64),
                        new EntityData<>(META_TEXT_BACKGROUND, EntityDataTypes.INT, TEXT_DEFAULT_BACKGROUND),
                        new EntityData<>(META_TEXT_OPACITY, EntityDataTypes.BYTE, (byte) -1),
                        new EntityData<>(META_TEXT_FLAGS, EntityDataTypes.BYTE, TEXT_FLAGS)));
            }
        }
    }

    private static final class Config {
        private int updateInterval;
        private double distance;
        private double heightOffset;
        private double notTurnLower;
        private double rowHeight;
        private double minAboveFeet;
        private double arcSpacingDegrees;
        private double selectionAngle;
        private int maxPerRow;
        private int teleportDuration;
        private int interpolationDuration;
        private double cardScale;
        private double selectedScale;
        private double textScale;
        private double textHeightOffset;
        private double textFrontOffset;
        private double interactionWidth;
        private double interactionHeight;
        private double interactionYOffset;
        private boolean animationEnabled;
        private int animationTicks;
        private double notTurnScale;
        private double wildSelectLower;
        private double cardWidthFactor;
        private double cardHeightFactor;
        private double cardDepthFactor;
        private double moveReanchorDistance;

        private static @NotNull Config load(@NotNull MineSkyUno plugin) {
            Config c = new Config();
            var cfg = plugin.getConfig();
            c.updateInterval = cfg.getInt("card-display.update-interval", 2);
            c.distance = cfg.getDouble("card-display.distance", 2.8);
            c.heightOffset = cfg.getDouble("card-display.height-offset", -0.1);
            c.notTurnLower = cfg.getDouble("card-display.not-turn-lower", 0.55);
            c.rowHeight = cfg.getDouble("card-display.row-height", 0.42);
            c.minAboveFeet = cfg.getDouble("card-display.min-above-feet", 0.35);
            c.arcSpacingDegrees = cfg.getDouble("card-display.arc-spacing-degrees", 9.0);
            c.selectionAngle = cfg.getDouble("card-display.selection-angle", 11.0);
            c.maxPerRow = cfg.getInt("card-display.max-per-row", 7);
            c.teleportDuration = cfg.getInt("card-display.teleport-duration", 2);
            c.interpolationDuration = cfg.getInt("card-display.interpolation-duration", 2);
            c.cardScale = cfg.getDouble("card-display.card-scale", 0.55);
            c.selectedScale = cfg.getDouble("card-display.selected-scale", 0.8);
            c.textScale = cfg.getDouble("card-display.text-scale", 0.45);
            c.textHeightOffset = cfg.getDouble("card-display.text-height-offset", 0.16);
            c.textFrontOffset = cfg.getDouble("card-display.text-front-offset", 0.12);
            c.interactionWidth = cfg.getDouble("card-display.interaction-width", 0.65);
            c.interactionHeight = cfg.getDouble("card-display.interaction-height", 0.65);
            c.interactionYOffset = cfg.getDouble("card-display.interaction-y-offset", 0.0);
            c.animationEnabled = cfg.getBoolean("card-display.animation.enabled", true);
            c.animationTicks = cfg.getInt("card-display.animation.duration-ticks", 20);
            c.notTurnScale = cfg.getDouble("card-display.not-turn-scale", 0.55);
            c.wildSelectLower = cfg.getDouble("card-display.wild-select-lower", 0.85);
            c.cardWidthFactor = cfg.getDouble("card-display.card-width-factor", 0.62);
            c.cardHeightFactor = cfg.getDouble("card-display.card-height-factor", 1.0);
            c.cardDepthFactor = cfg.getDouble("card-display.card-depth-factor", 0.12);
            c.moveReanchorDistance = cfg.getDouble("card-display.move-reanchor-distance", 0.85);
            return c;
        }
    }
}
