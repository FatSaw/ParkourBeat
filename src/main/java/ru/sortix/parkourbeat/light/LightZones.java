package ru.sortix.parkourbeat.light;

import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.sortix.parkourbeat.constant.PermissionConstants;
import org.bukkit.plugin.Plugin;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.ActivityManager;
import ru.sortix.parkourbeat.activity.UserActivity;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.levels.LevelsManager;
import ru.sortix.parkourbeat.utils.lang.PlayerLang;
import ru.sortix.parkourbeat.utils.text.PbText;

import javax.annotation.Nullable;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * //setlight -15..15: поправка света в выделении WorldEdit.
 * <p>
 * Области хранятся в настройках уровня, а применяются к пакетам света перед отправкой
 * игроку (см. {@link LightPatcher}). Здесь же для сетевых потоков держится снимок
 * «какие области в каком мире» и «в каком мире игрок».
 */
public final class LightZones implements Listener {
    /** Областей в уровне не больше: каждая проверяется на каждом пакете чанка. */
    public static final int MAX_ZONES = 256;

    private static final Map<String, List<LightZone>> BY_WORLD = new ConcurrentHashMap<>();
    /**
     * Игроки для сетевых потоков. Мир читается у самого игрока в момент отправки: при
     * переходе в другой мир чанки нового мира уходят раньше, чем срабатывает событие смены мира.
     */
    private static final Map<UUID, Player> PLAYERS = new ConcurrentHashMap<>();

    private final @NonNull ParkourBeat plugin;

    private LightZones(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
    }

    public static void install(@NonNull ParkourBeat plugin) {
        LightZones zones = new LightZones(plugin);
        zones.loadFile();
        Bukkit.getPluginManager().registerEvents(zones, plugin);
        for (Player player : Bukkit.getOnlinePlayers()) PLAYERS.put(player.getUniqueId(), player);
    }

    /** Мир уровня загружен или области поменялись. */
    public static void setWorldZones(@NonNull World world, @NonNull List<LightZone> zones) {
        if (zones.isEmpty()) BY_WORLD.remove(world.getName());
        else BY_WORLD.put(world.getName(), Collections.unmodifiableList(new ArrayList<>(zones)));
    }

    /** Для сетевого потока: области мира, где сейчас игрок. Пусто - править нечего. */
    @NonNull
    public static List<LightZone> zonesFor(@NonNull UUID player) {
        if (BY_WORLD.isEmpty()) return Collections.emptyList();
        Player online = PLAYERS.get(player);
        if (online == null) return Collections.emptyList();
        List<LightZone> zones = BY_WORLD.get(online.getWorld().getName());
        return zones == null ? Collections.emptyList() : zones;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerJoinEvent event) {
        PLAYERS.put(event.getPlayer().getUniqueId(), event.getPlayer());
    }

    @EventHandler
    public void on(@NonNull PlayerQuitEvent event) {
        PLAYERS.remove(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ миры не-уровней

    /** Области в мирах, которые не уровни (спавн, лобби): plugins/ParkourBeat/light_zones.yml. */
    private final Map<String, List<LightZone>> fileZones = new ConcurrentHashMap<>();

    private File file() {
        return new File(this.plugin.getDataFolder(), "light_zones.yml");
    }

    private void loadFile() {
        File file = this.file();
        if (!file.isFile()) return;
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection worlds = config.getConfigurationSection("worlds");
        if (worlds == null) return;
        for (String name : worlds.getKeys(false)) {
            List<LightZone> zones = new ArrayList<>();
            for (String line : worlds.getStringList(name)) {
                LightZone zone = LightZone.deserialize(line);
                if (zone != null) zones.add(zone);
            }
            this.fileZones.put(name, zones);
            World world = Bukkit.getWorld(name);
            if (world != null) setWorldZones(world, zones);
        }
    }

    private void saveFile() {
        YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<String, List<LightZone>> entry : this.fileZones.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            List<String> lines = new ArrayList<>();
            for (LightZone zone : entry.getValue()) lines.add(zone.serialize());
            config.set("worlds." + entry.getKey(), lines);
        }
        try {
            config.save(this.file());
        } catch (Exception e) {
            this.plugin.getLogger().warning("Не удалось сохранить light_zones.yml: " + e);
        }
    }

    @EventHandler
    public void on(@NonNull WorldLoadEvent event) {
        List<LightZone> zones = this.fileZones.get(event.getWorld().getName());
        if (zones != null) setWorldZones(event.getWorld(), zones);
    }

    // ------------------------------------------------------------------ куда пишем

    /** Список областей мира и как его сохранить. */
    private static final class Target {
        final World world;
        final List<LightZone> zones;
        final Runnable save;

        Target(World world, List<LightZone> zones, Runnable save) {
            this.world = world;
            this.zones = zones;
            this.save = save;
        }
    }

    /**
     * Уровень - в режиме строителя (как и любая другая правка уровня). Любой другой мир
     * (спавн, лобби) - с правом на правку лобби.
     */
    @Nullable
    private Target target(@NonNull Player player, @NonNull World world, @NonNull String lang) {
        Level levelOfWorld = this.plugin.get(LevelsManager.class).getLoadedLevel(world);
        if (levelOfWorld != null) {
            UserActivity activity = this.plugin.get(ActivityManager.class).getActivity(player);
            if (!(activity instanceof EditActivity) || activity.getLevel() != levelOfWorld) {
                send(player, "&c" + Tr.t(lang, "Свет уровня меняется в режиме строителя",
                    "Level light is changed in builder mode", "Світло рівня змінюється в режимі будівельника"));
                return null;
            }
            if (!levelOfWorld.isLevelAccessibleForEditing(player, true, true)) return null;
            UUID levelId = levelOfWorld.getUniqueId();
            return new Target(world, levelOfWorld.getLevelSettings().getWorldSettings().getLightZones(),
                () -> this.plugin.get(LevelsManager.class).saveLevelSettings(levelId));
        }
        if (!player.hasPermission(PermissionConstants.EDIT_LOBBY)) {
            send(player, "&c" + Tr.t(lang, "Нет прав менять свет в этом мире", "No permission to change light in this world",
                "Немає прав змінювати світло в цьому світі"));
            return null;
        }
        List<LightZone> zones = this.fileZones.computeIfAbsent(world.getName(), k -> new ArrayList<>());
        return new Target(world, zones, this::saveFile);
    }

    // ------------------------------------------------------------------ отмена

    /** Состояние областей мира до и после одной //setlight. */
    private static final class Change {
        final String world;
        final List<LightZone> before, after;
        final LightZone area;

        Change(String world, List<LightZone> before, List<LightZone> after, LightZone area) {
            this.world = world;
            this.before = before;
            this.after = after;
            this.area = area;
        }
    }

    private static final int HISTORY = 20;
    private final Map<UUID, Deque<Change>> undo = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<Change>> redo = new ConcurrentHashMap<>();
    /**
     * Последнее действие игрока с WorldEdit было //setlight: тогда //undo и //redo относятся к свету.
     * Любая другая команда WorldEdit или поставленный/сломанный блок сбрасывают отметку.
     */
    private final Set<UUID> lightIsLast = ConcurrentHashMap.newKeySet();

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void on(@NonNull BlockPlaceEvent event) {
        this.lightIsLast.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void on(@NonNull BlockBreakEvent event) {
        this.lightIsLast.remove(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ команды

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void on(@NonNull PlayerCommandPreprocessEvent event) {
        String[] parts = event.getMessage().trim().split("\\s+");
        String label = parts[0].toLowerCase(Locale.ROOT);
        Player player = event.getPlayer();
        if (label.equals("//setlight") || label.equals("/setlight")) {
            event.setCancelled(true);
            this.run(player, parts);
            return;
        }
        if (!label.startsWith("//")) return;
        boolean undoCommand = label.equals("//undo") || label.equals("//redo");
        if (undoCommand && parts.length == 1 && this.lightIsLast.contains(player.getUniqueId())) {
            event.setCancelled(true);
            this.history(player, label.equals("//undo"));
            return;
        }
        // Любая другая правка WorldEdit: дальше //undo относится к ней.
        if (!undoCommand) this.lightIsLast.remove(player.getUniqueId());
    }

    private void history(@NonNull Player player, boolean back) {
        String lang = PlayerLang.of(player);
        Deque<Change> from = (back ? this.undo : this.redo).get(player.getUniqueId());
        Change change = from == null ? null : from.pollFirst();
        if (change == null) {
            send(player, "&c" + (back ? Tr.t(lang, "Нечего отменять", "Nothing to undo", "Нічого скасовувати")
                : Tr.t(lang, "Нечего вернуть", "Nothing to redo", "Нічого повернути")));
            return;
        }
        World world = Bukkit.getWorld(change.world);
        Target target = world == null ? null : this.target(player, world, lang);
        if (target == null) return;
        target.zones.clear();
        target.zones.addAll(back ? change.before : change.after);
        setWorldZones(world, target.zones);
        target.save.run();
        refresh(world, change.area);
        push(back ? this.redo : this.undo, player.getUniqueId(), change);
        send(player, "&7" + (back ? Tr.t(lang, "Свет отменён", "Light undone", "Світло скасовано")
            : Tr.t(lang, "Свет возвращён", "Light redone", "Світло повернуто")));
    }

    private static void push(@NonNull Map<UUID, Deque<Change>> map, @NonNull UUID player, @NonNull Change change) {
        Deque<Change> deque = map.computeIfAbsent(player, k -> new ArrayDeque<>());
        deque.addFirst(change);
        while (deque.size() > HISTORY) deque.pollLast();
    }

    private void run(@NonNull Player player, @NonNull String[] parts) {
        String lang = PlayerLang.of(player);
        Integer offset = null;
        if (parts.length == 2) {
            try {
                offset = Integer.parseInt(parts[1].replace("+", ""));
            } catch (NumberFormatException ignored) {
            }
        }
        if (offset == null || offset < -15 || offset > 15) {
            send(player, "&7" + Tr.t(lang, "Использование: ", "Usage: ", "Використання: ") + "&e//setlight <-15..15>");
            return;
        }
        World world = player.getWorld();
        Target target = this.target(player, world, lang);
        if (target == null) return;

        int[] box = this.selection(player, world);
        if (box == null) {
            send(player, "&c" + Tr.t(lang, "Сначала выдели область WorldEdit", "Select an area with WorldEdit first",
                "Спочатку виділи область WorldEdit"));
            return;
        }

        LightZone zone = new LightZone(box[0], box[1], box[2], box[3], box[4], box[5], offset);
        List<LightZone> before = new ArrayList<>(target.zones);
        List<LightZone> zones = target.zones;
        // Старые области, которые новая закрывает целиком, больше ни на что не влияют.
        zones.removeIf(old -> old.coveredBy(zone));
        // Ноль на пустом месте - это и есть обычный свет, хранить его незачем.
        if (offset != 0 || zones.stream().anyMatch(old -> overlaps(old, zone))) {
            if (zones.size() >= MAX_ZONES) {
                zones.clear();
                zones.addAll(before);
                send(player, "&c" + Tr.t(lang, "Слишком много областей света, максимум ", "Too many light areas, max ",
                    "Забагато областей світла, максимум ") + MAX_ZONES);
                return;
            }
            zones.add(zone);
        }
        setWorldZones(world, zones);
        target.save.run();
        refresh(world, zone);

        push(this.undo, player.getUniqueId(), new Change(world.getName(), before, new ArrayList<>(zones), zone));
        Deque<Change> redoStack = this.redo.get(player.getUniqueId());
        if (redoStack != null) redoStack.clear();
        this.lightIsLast.add(player.getUniqueId());

        send(player, "&7" + Tr.t(lang, "Свет в выделении: ", "Light in the selection: ", "Світло у виділенні: ")
            + "&f" + (offset > 0 ? "+" : "") + offset);
    }

    private static boolean overlaps(@NonNull LightZone a, @NonNull LightZone b) {
        return a.maxX >= b.minX && a.minX <= b.maxX && a.maxY >= b.minY && a.minY <= b.maxY
            && a.maxZ >= b.minZ && a.minZ <= b.maxZ;
    }

    /** Переотправить свет чанков области всем, кто в мире: пакеты пройдут через правку. */
    private static void refresh(@NonNull World world, @NonNull LightZone zone) {
        Set<Long> chunks = new HashSet<>();
        for (int cx = zone.minX >> 4; cx <= zone.maxX >> 4; cx++) {
            for (int cz = zone.minZ >> 4; cz <= zone.maxZ >> 4; cz++) {
                if (chunks.size() > 4096) break;
                chunks.add(ru.sortix.parkourbeat.world.BiomeRefresher.chunkKey(cx, cz));
            }
        }
        if (ru.sortix.parkourbeat.world.BiomeRefresher.isAvailable()) {
            ru.sortix.parkourbeat.world.BiomeRefresher.refreshChunksForAll(world, chunks);
        }
    }

    /**
     * Выделение WorldEdit/FAWE игрока в этом мире: {minX, minY, minZ, maxX, maxY, maxZ}.
     * <p>
     * Методы берутся у публичных типов API (Region, BlockVector3, LocalSession): у FAWE
     * сами объекты бывают непубличных классов, и вызов через их класс падает с отказом в доступе.
     */
    @Nullable
    private int[] selection(@NonNull Player player, @NonNull World world) {
        Plugin worldEdit = Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit");
        if (worldEdit == null) worldEdit = Bukkit.getPluginManager().getPlugin("WorldEdit");
        if (worldEdit == null) return null;
        try {
            ClassLoader loader = worldEdit.getClass().getClassLoader();
            Class<?> weClass = Class.forName("com.sk89q.worldedit.WorldEdit", true, loader);
            Class<?> adapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter", true, loader);
            Class<?> sessionOwner = Class.forName("com.sk89q.worldedit.session.SessionOwner", true, loader);
            Class<?> sessionManager = Class.forName("com.sk89q.worldedit.session.SessionManager", true, loader);
            Class<?> localSession = Class.forName("com.sk89q.worldedit.LocalSession", true, loader);
            Class<?> weWorldClass = Class.forName("com.sk89q.worldedit.world.World", true, loader);
            Class<?> regionClass = Class.forName("com.sk89q.worldedit.regions.Region", true, loader);
            Class<?> vectorClass = Class.forName("com.sk89q.worldedit.math.BlockVector3", true, loader);

            // Сессия: сначала через сам плагин (WorldEditPlugin.getSession), затем через менеджер сессий.
            Object session = null;
            try {
                session = worldEdit.getClass().getMethod("getSession", Player.class).invoke(worldEdit, player);
            } catch (NoSuchMethodException ignored) {
            }
            if (session == null) {
                Object we = weClass.getMethod("getInstance").invoke(null);
                Object sessions = weClass.getMethod("getSessionManager").invoke(we);
                Object wePlayer = adapter.getMethod("adapt", Player.class).invoke(null, player);
                session = sessionManager.getMethod("get", sessionOwner).invoke(sessions, wePlayer);
            }
            if (session == null) return null;

            Object region = null;
            Throwable failure = null;
            try {
                Object weWorld = adapter.getMethod("adapt", World.class).invoke(null, world);
                region = localSession.getMethod("getSelection", weWorldClass).invoke(session, weWorld);
            } catch (java.lang.reflect.InvocationTargetException e) {
                failure = e.getCause();
            }
            if (region == null) {
                // FAWE: выделение в «своём» мире сессии.
                try {
                    region = localSession.getMethod("getSelection").invoke(session);
                } catch (NoSuchMethodException ignored) {
                } catch (java.lang.reflect.InvocationTargetException e) {
                    if (failure == null) failure = e.getCause();
                }
            }
            if (region == null) {
                if (failure != null && failure.getClass().getSimpleName().equals("IncompleteRegionException")) return null;
                if (failure != null) throw failure;
                return null;
            }
            if (region == null) return null;
            Object min = regionClass.getMethod("getMinimumPoint").invoke(region);
            Object max = regionClass.getMethod("getMaximumPoint").invoke(region);
            int[] a = point(vectorClass, min), b = point(vectorClass, max);
            return new int[]{a[0], a[1], a[2], b[0], b[1], b[2]};
        } catch (Throwable t) {
            Throwable cause = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
            this.plugin.getLogger().warning("//setlight: не удалось взять выделение WorldEdit у " + player.getName() + ": " + cause);
            return null;
        }
    }

    private static int[] point(@NonNull Class<?> vectorClass, @NonNull Object vector) throws Exception {
        int[] result = new int[3];
        String[] names = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            java.lang.reflect.Method method;
            try {
                method = vectorClass.getMethod("getBlock" + names[i]);
            } catch (NoSuchMethodException e) {
                method = vectorClass.getMethod("get" + names[i]);
            }
            result[i] = ((Number) method.invoke(vector)).intValue();
        }
        return result;
    }

    private static void send(@NonNull Player player, @NonNull String text) {
        player.sendMessage(PbText.of("&8• " + text));
    }
}
