package ru.sortix.parkourbeat.world;

import ru.sortix.parkourbeat.utils.lang.PlayerLang;

import ru.sortix.parkourbeat.utils.lang.Lang;

import lombok.NonNull;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.ActivityManager;
import ru.sortix.parkourbeat.activity.UserActivity;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.data.Settings;
import ru.sortix.parkourbeat.inventory.type.LevelsListMenu;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.levels.LevelsManager;
import ru.sortix.parkourbeat.levels.settings.GameSettings;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Смена ширины уровня: 1, 4 или 8 чанков.
 * <p>
 * Блоки при этом НЕ переносятся, и это не упрощение, а суть решения. Широкая площадка
 * расширяется в обе стороны поровну от исходной полосы (см. {@code Level.widen}), поэтому
 * старая постройка сама оказывается ровно посередине новой - с точностью до блока.
 * Перекладывание миллионов блоков дало бы тот же результат, но потребовало бы вдобавок
 * сдвинуть спавн, путь частиц, барьеры, порталы, зоны и элементы светового шоу: каждая
 * забытая координата - это молча съехавший уровень.
 * <p>
 * Переоткрыть уровень всё же нужно: границы области редактирования считаются один раз,
 * когда уровень загружается в память.
 */
public class LevelWidthSwitcher {
    public static final int NARROW_CHUNKS = 1;
    public static final int WIDE_CHUNKS = 4;
    public static final int HUGE_CHUNKS = 8;

    /** Ширина уровня, приведённая к одному из размеров: 1, 4 или 8. */
    /** Режимы, у которых бывает уровень на 8 чанков. */
    public static boolean allowsHuge(@NonNull ru.sortix.parkourbeat.twod.LevelMode mode) {
        return mode == ru.sortix.parkourbeat.twod.LevelMode.THREE_D || mode.isDigger();
    }

    public static int normalize(int chunkWidth) {
        return chunkWidth >= HUGE_CHUNKS ? HUGE_CHUNKS : chunkWidth >= WIDE_CHUNKS ? WIDE_CHUNKS : NARROW_CHUNKS;
    }

    @NonNull
    public static String getDisplayName(int chunkWidth) {
        int width = normalize(chunkWidth);
        return width == HUGE_CHUNKS ? "&d8 чанков" : width == WIDE_CHUNKS ? "&b4 чанка" : "&f1 чанк";
    }

    /**
     * Где начнётся площадка после смены ширины.
     * <p>
     * Площадка растёт и сужается В ОБЕ СТОРОНЫ поровну (при нечётной разнице лишний
     * чанк уходит влево), поэтому старая постройка остаётся посередине. null - обратно
     * на исходную полосу из конфига: так сужается старый широкий уровень, который
     * когда-то расширялся только вправо и начала у себя не записал.
     */
    @javax.annotation.Nullable
    static Integer targetAreaMinZ(@NonNull Level level, int current, int target) {
        GameSettings gameSettings = level.getLevelSettings().getGameSettings();
        if (gameSettings.getAreaMinZ() == null && target == NARROW_CHUNKS) return null;
        // Записанное начало, а не край площадки: у 8 чанков по краям ещё запас.
        int currentMin = gameSettings.getAreaMinZ() != null
            ? gameSettings.getAreaMinZ()
            : (int) Math.floor(level.getCuboid().getMin().getZ());
        int difference = target - current;
        int side = (Math.abs(difference) + 1) / 2;
        return difference > 0 ? currentMin - side * 16 : currentMin + side * 16;
    }

    /**
     * Запускает смену ширины. Вызывается только из основного потока.
     */
    public static void switchWidth(@NonNull ParkourBeat plugin,
                                   @NonNull Level level,
                                   int targetChunkWidth,
                                   @NonNull Player initiator
    ) {
        LevelsManager levelsManager = plugin.get(LevelsManager.class);
        ActivityManager activityManager = plugin.get(ActivityManager.class);

        UUID levelId = level.getUniqueId();
        GameSettings gameSettings = level.getLevelSettings().getGameSettings();

        // Дуэльная карта живёт ровно в четырёх чанках: узкой ей быть нельзя, а другой
        // ширины у неё и не бывает. Менять тут нечего.
        if (gameSettings.isDuelLevel()) {
            send(initiator, "&cШирина дуэльной карты не меняется: ей нужны четыре чанка.");
            return;
        }

        int current = normalize(gameSettings.getChunkWidth());
        int target = normalize(targetChunkWidth);

        // 8 чанков - у обычного 3D-уровня и у «Копателя»: у остальных режимов площадка
        // устроена по-своему (2D-шаблон, куб 360).
        if (target == HUGE_CHUNKS && !allowsHuge(gameSettings.getLevelMode())) {
            send(initiator, ru.sortix.parkourbeat.decor.Tr.t(PlayerLang.of(initiator),
                "&c8 чанков бывает только у обычного 3D и Копателя",
                "&c8 chunks are only for regular 3D and Digger",
                "&c8 чанків буває лише у звичайного 3D і Копача"));
            return;
        }

        if (current == target) {
            send(initiator, Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.1"));
            return;
        }

        if (levelsManager.isLevelLocked(levelId)) {
            send(initiator, Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.2"));
            return;
        }

        World world = level.getWorld();

        // Тестовый забег держит вторую активность поверх редактора - просим завершить,
        // как и при смене мира: разбирать её на ходу лишний источник ошибок.
        List<UUID> editorsToReturn = new ArrayList<>();
        for (Player player : new ArrayList<>(world.getPlayers())) {
            UserActivity activity = activityManager.getActivity(player);
            if (!(activity instanceof EditActivity)) continue;
            if (((EditActivity) activity).isTesting()) {
                send(initiator, Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.3")
                    + (player == initiator ? Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.4") : Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.5") + player.getName()));
                return;
            }
            editorsToReturn.add(player.getUniqueId());
        }

        Integer newAreaMinZ = targetAreaMinZ(level, current, target);

        // Сужение отрезало бы всё, что построено по краям.
        if (target < current && !isBuildInside(level, newAreaMinZ, target)) {
            send(initiator, Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.6"));
            send(initiator, Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.7"));
            return;
        }

        levelsManager.lockLevel(levelId);

        for (Player player : world.getPlayers()) {
            send(player, Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.8") + getDisplayName(target)
                + Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.9"));
        }

        gameSettings.setChunkWidth(target);
        gameSettings.setAreaMinZ(newAreaMinZ);

        // Настройки и блоки пишутся на диск ДО выгрузки мира: дальше мир уходит
        // из памяти, и всё несохранённое было бы потеряно.
        levelsManager.saveLevelSettingsAndBlocks(level);

        Location lobby = Settings.getLobbySpawn();
        List<CompletableFuture<Boolean>> teleports = new ArrayList<>();
        for (Player player : new ArrayList<>(world.getPlayers())) {
            teleports.add(activityManager.switchActivity(player, null, lobby));
        }

        CompletableFuture<Void> playersLeft = teleports.isEmpty()
            ? CompletableFuture.completedFuture(null)
            : CompletableFuture.allOf(teleports.toArray(new CompletableFuture[0]));

        playersLeft.whenComplete((unused, error) -> sync(plugin, () ->
            levelsManager.unloadLevelAsync(levelId, true).thenAccept(unloaded -> sync(plugin, () -> {
                levelsManager.unlockLevel(levelId);

                if (!unloaded) {
                    broadcast(plugin, editorsToReturn,
                        Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.10"));
                } else {
                    broadcast(plugin, editorsToReturn,
                        Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.11") + getDisplayName(target));
                    if (target > current) {
                        broadcast(plugin, editorsToReturn,
                            Lang.raw(PlayerLang.of(initiator), "auto.level_width_switcher.switch_width.12"));
                    }
                }

                returnEditors(plugin, gameSettings, editorsToReturn);
            }))));
    }

    /**
     * Проверка перед сужением: не осталось ли чего-нибудь за пределами центрального чанка.
     * <p>
     * Блоки по всей длине уровня перебирать нельзя - это сотни тысяч проверок, поэтому
     * смотрим на то, что переносит смысл: точки пути и спавн. Постройку по краям игрок
     * увидит сам, а вот молча потерянный путь заметить трудно.
     */
    private static boolean isBuildInside(@NonNull Level level, @javax.annotation.Nullable Integer areaMinZ, int chunks) {
        double minZ;
        double maxZ;
        if (areaMinZ != null) {
            minZ = areaMinZ;
            maxZ = areaMinZ + chunks * 16 - 1;
        } else {
            Cuboid narrow = Settings.getLevelFixedEditableArea()
                .get(level.getLevelSettings().getWorldSettings().getDirection());
            if (narrow == null) return true;
            minZ = narrow.getMin().getZ();
            maxZ = narrow.getMax().getZ();
        }
        // Блок с координатой maxZ ещё внутри: сравниваем с его дальней гранью.
        maxZ += 1.0D;

        for (ru.sortix.parkourbeat.levels.Waypoint waypoint
            : level.getLevelSettings().getWorldSettings().getWaypoints()) {
            double z = waypoint.getLocation().getZ();
            if (z < minZ || z >= maxZ) return false;
        }

        double spawnZ = level.getLevelSettings().getWorldSettings().getSpawn().getZ();
        return spawnZ >= minZ && spawnZ < maxZ;
    }

    private static void returnEditors(@NonNull ParkourBeat plugin,
                                      @NonNull GameSettings gameSettings,
                                      @NonNull List<UUID> editors
    ) {
        for (UUID editorId : editors) {
            Player player = plugin.getServer().getPlayer(editorId);
            if (player == null || !player.isOnline()) continue;
            LevelsListMenu.startEditing(plugin, player, gameSettings, false);
        }
    }

    private static void broadcast(@NonNull ParkourBeat plugin,
                                  @NonNull List<UUID> players,
                                  @NonNull String message) {
        for (UUID playerId : players) {
            Player player = plugin.getServer().getPlayer(playerId);
            if (player == null || !player.isOnline()) continue;
            send(player, message);
        }
    }

    private static void send(@NonNull Player player, @NonNull String message) {
        player.sendMessage(PbText.of(message));
    }

    private static void sync(@NonNull ParkourBeat plugin, @NonNull Runnable runnable) {
        if (plugin.getServer().isPrimaryThread()) {
            runnable.run();
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, runnable);
    }
}
