package net.mineskyuno.manager;

import net.mineskyuno.MineSkyUno;
import net.mineskyuno.game.GameTable;
import net.mineskyuno.map.CardTextureGenerator;
import net.mineskyuno.map.TableMapRenderer;
import net.mineskyuno.model.Seat;
import net.mineskyuno.model.TableSettings;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.map.MapView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class TableManager {

    private final MineSkyUno plugin;
    private final CardTextureGenerator textureGenerator;
    private final Map<String, GameTable> tables = new LinkedHashMap<>();
    private File tablesFile;
    private FileConfiguration tablesConfig;

    public TableManager(@NotNull MineSkyUno plugin, @NotNull CardTextureGenerator textureGenerator) {
        this.plugin = plugin;
        this.textureGenerator = textureGenerator;
    }

    public void load() {
        tablesFile = new File(plugin.getDataFolder(), "tables.yml");
        if (!tablesFile.exists()) {
            try {
                tablesFile.getParentFile().mkdirs();
                tablesFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().warning("Nao foi possivel criar tables.yml");
            }
        }
        tablesConfig = YamlConfiguration.loadConfiguration(tablesFile);
        tables.clear();

        ConfigurationSection section = tablesConfig.getConfigurationSection("tables");
        if (section == null) return;

        for (String id : section.getKeys(false)) {
            try {
                loadTable(id, section.getConfigurationSection(id));
            } catch (Exception e) {
                plugin.getLogger().warning("Erro ao carregar mesa " + id + ": " + e.getMessage());
            }
        }
    }

    private void loadTable(@NotNull String id, @Nullable ConfigurationSection data) {
        if (data == null) return;

        String worldName = data.getString("world");
        World world = worldName != null ? Bukkit.getWorld(worldName) : null;
        if (world == null) return;

        Location center = new Location(world,
                data.getDouble("center.x"),
                data.getDouble("center.y"),
                data.getDouble("center.z"));

        List<Seat> seats = new ArrayList<>();
        List<Map<?, ?>> seatList = data.getMapList("seats");
        int index = 0;
        for (Map<?, ?> seatMap : seatList) {
            Location blockLoc = new Location(world,
                    ((Number) seatMap.get("x")).doubleValue(),
                    ((Number) seatMap.get("y")).doubleValue(),
                    ((Number) seatMap.get("z")).doubleValue());
            Location sitLoc = blockLoc.clone().add(0.5, -0.5, 0.5);
            seats.add(new Seat(index++, blockLoc, sitLoc));
        }

        TableSettings settings = new TableSettings(
                data.getInt("settings.turn-time", 30),
                data.getInt("settings.initial-cards", 7),
                data.getBoolean("settings.stack-draw", false)
        );

        int deckMapId = data.getInt("maps.deck", -1);
        int topMapId = data.getInt("maps.top", -1);

        if (deckMapId < 0 || topMapId < 0) {
            deckMapId = createPersistentMap(world);
            topMapId = createPersistentMap(world);
        }

        TableMapRenderer deckRenderer = new TableMapRenderer(textureGenerator, TableMapRenderer.MapRole.DECK_BACK);
        TableMapRenderer topRenderer = new TableMapRenderer(textureGenerator, TableMapRenderer.MapRole.TOP_CARD);

        MapView deckView = Bukkit.getMap(deckMapId);
        MapView topView = Bukkit.getMap(topMapId);
        if (deckView != null) {
            deckView.getRenderers().clear();
            deckView.addRenderer(deckRenderer);
        }
        if (topView != null) {
            topView.getRenderers().clear();
            topView.addRenderer(topRenderer);
        }

        GameTable table = new GameTable(plugin, id, center, seats, settings, deckMapId, topMapId, deckRenderer, topRenderer);
        tables.put(id, table);

        if (world.isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4)) {
            table.spawnEntities();
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, table::spawnEntities, 40L);
        }
    }

    public boolean createTable(@NotNull String id, @NotNull Location center, @NotNull List<Location> seatBlocks) {
        if (tables.containsKey(id)) return false;
        World world = center.getWorld();
        if (world == null) return false;

        List<Seat> seats = new ArrayList<>();
        for (int i = 0; i < seatBlocks.size(); i++) {
            Location block = seatBlocks.get(i);
            seats.add(new Seat(i, block, block.clone().add(0.5, -0.5, 0.5)));
        }

        TableSettings settings = new TableSettings(
                plugin.getConfig().getInt("defaults.turn-time", 30),
                plugin.getConfig().getInt("defaults.initial-cards", 7),
                plugin.getConfig().getBoolean("defaults.stack-draw-cards", false)
        );

        int deckMapId = createPersistentMap(world);
        int topMapId = createPersistentMap(world);

        TableMapRenderer deckRenderer = new TableMapRenderer(textureGenerator, TableMapRenderer.MapRole.DECK_BACK);
        TableMapRenderer topRenderer = new TableMapRenderer(textureGenerator, TableMapRenderer.MapRole.TOP_CARD);

        MapView deckView = Bukkit.getMap(deckMapId);
        MapView topView = Bukkit.getMap(topMapId);
        if (deckView != null) {
            deckView.getRenderers().clear();
            deckView.addRenderer(deckRenderer);
        }
        if (topView != null) {
            topView.getRenderers().clear();
            topView.addRenderer(topRenderer);
        }

        GameTable table = new GameTable(plugin, id, center, seats, settings, deckMapId, topMapId, deckRenderer, topRenderer);
        tables.put(id, table);
        table.spawnEntities();
        saveTable(id, table);
        return true;
    }

    private int createPersistentMap(@NotNull World world) {
        MapView view = Bukkit.createMap(world);
        view.setScale(MapView.Scale.CLOSEST);
        view.setTrackingPosition(false);
        view.setUnlimitedTracking(false);
        return view.getId();
    }

    private void saveTable(@NotNull String id, @NotNull GameTable table) {
        String path = "tables." + id;
        Location center = table.getCenter();
        tablesConfig.set(path + ".world", center.getWorld().getName());
        tablesConfig.set(path + ".center.x", center.getBlockX());
        tablesConfig.set(path + ".center.y", center.getBlockY());
        tablesConfig.set(path + ".center.z", center.getBlockZ());
        tablesConfig.set(path + ".maps.deck", table.getDeckMapId());
        tablesConfig.set(path + ".maps.top", table.getTopMapId());
        tablesConfig.set(path + ".settings.turn-time", table.getSettings().getTurnTimeSeconds());
        tablesConfig.set(path + ".settings.initial-cards", table.getSettings().getInitialCards());
        tablesConfig.set(path + ".settings.stack-draw", table.getSettings().isStackDrawCards());

        List<Map<String, Object>> seatData = new ArrayList<>();
        for (Seat seat : table.getSeats()) {
            Location loc = seat.getBlockLocation();
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("x", loc.getBlockX());
            map.put("y", loc.getBlockY());
            map.put("z", loc.getBlockZ());
            seatData.add(map);
        }
        tablesConfig.set(path + ".seats", seatData);
    }

    public void save() {
        if (tablesConfig == null || tablesFile == null) return;
        for (String id : tables.keySet()) {
            saveTable(id, tables.get(id));
        }
        try {
            tablesConfig.save(tablesFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Erro ao salvar tables.yml");
        }
    }

    public boolean deleteTable(@NotNull String id) {
        GameTable table = tables.remove(id);
        if (table == null) return false;
        table.shutdown();
        tablesConfig.set("tables." + id, null);
        save();
        return true;
    }

    public boolean hasTable(@NotNull String id) {
        return tables.containsKey(id);
    }

    public @Nullable GameTable getTable(@NotNull String id) {
        return tables.get(id);
    }

    public @Nullable GameTable getTableAt(@NotNull Location loc) {
        for (GameTable table : tables.values()) {
            if (table.isTableBlock(loc)) return table;
        }
        return null;
    }

    public @Nullable GameTable getPlayerTable(@NotNull UUID playerId) {
        for (GameTable table : tables.values()) {
            if (table.hasPlayer(playerId)) return table;
        }
        return null;
    }

    public @NotNull Collection<GameTable> getTables() {
        return Collections.unmodifiableCollection(tables.values());
    }

    public @NotNull List<String> getTableIds() {
        return new ArrayList<>(tables.keySet());
    }

    public void shutdown() {
        for (GameTable table : tables.values()) {
            table.shutdown();
        }
        save();
    }

    public void persistSettings(@NotNull GameTable table) {
        saveTable(table.getId(), table);
    }
}