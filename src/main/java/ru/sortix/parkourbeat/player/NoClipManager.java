package ru.sortix.parkourbeat.player;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.ActivityManager;
import ru.sortix.parkourbeat.activity.UserActivity;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.item.editor.type.NoClipItem;
import ru.sortix.parkourbeat.lifecycle.PluginManager;
import ru.sortix.parkourbeat.ui.PacketBlockDisplay;
import ru.sortix.parkourbeat.utils.lang.Lang;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * НОКЛИП СТРОИТЕЛЯ.
 * <p>
 * Как это устроено - три части, и нужны все три:
 * <ol>
 *   <li><b>Клиент.</b> Блоки вокруг игрока у него заменяются воздухом (только у него,
 *   мир не меняется), поэтому клиент не упирается в стены и не выталкивает игрока
 *   из блоков.</li>
 *   <li><b>Картинка.</b> Чтобы на месте этих блоков не зияла дыра, там же ставится
 *   BLOCK_DISPLAY того же блока (пакетами через ViaVersion, как в {@link PacketBlockDisplay}).
 *   У дисплея нет хитбокса - сквозь него можно пролететь, а изнутри блока его грани
 *   не рисуются (отсечение задних граней), и сквозь блок видно, как в режиме наблюдателя.
 *   Яркость задаётся вручную по свету соседних блоков: у клиента на месте блока теперь
 *   воздух внутри стены, и без этого дисплей был бы чёрным.</li>
 *   <li><b>Сервер.</b> Ядро 1.16.5 само проверяет каждое движение: если игрок вошёл
 *   в блок, которого перед этим не касался, его телепортирует назад («откидывает»).
 *   Проверка пропускается только при флаге {@code Entity.noclip}, а игрок сбрасывает
 *   этот флаг себе каждый тик ({@code noclip = isSpectator()}). Поэтому флаг ставится
 *   заново в конце каждого тика - уже после сброса и до того, как сервер разберёт
 *   пакеты движения, пришедшие между тиками.</li>
 * </ol>
 * У клиентов без BLOCK_DISPLAY (старше 1.19.4) остаётся прежнее поведение: блоки
 * просто пропадают вокруг игрока.
 */
public class NoClipManager implements PluginManager, Listener {
    /** Отступ от хитбокса игрока, в котором блоки становятся проходимыми. */
    private static final double MARGIN_XZ = 1.0D, MARGIN_Y = 1.0D;
    /** Не больше стольких позиций в зоне - даже на огромной скорости. */
    private static final int MAX_VOLUME = 1500;
    /** Скачок дальше этого за тик - телепорт, а не полёт: упреждение по нему не строим. */
    private static final double TELEPORT_JUMP = 4.0D;
    /** Внутри стены соседи блока тоже сплошные и света нет - тогда светим так. */
    private static final int BURIED_BLOCK_LIGHT = 9, BURIED_SKY_LIGHT = 0;

    private final @NonNull ParkourBeat plugin;
    /** Только главный поток. */
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final BukkitTask task;

    public NoClipManager(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    // ==================== включение / выключение ====================

    public boolean isEnabled(@NonNull Player player) {
        return this.sessions.containsKey(player.getUniqueId());
    }

    /** Переключить без сообщений. @return включён ли ноклип теперь. */
    public boolean toggle(@NonNull Player player) {
        if (this.isEnabled(player)) {
            this.disable(player);
            return false;
        }
        this.enable(player);
        return true;
    }

    /**
     * Переключить из команды или предмета: с проверкой режима, сообщением и звуком.
     */
    public void toggleWithFeedback(@NonNull Player player) {
        if (!this.isEnabled(player) && !canUse(this.plugin, player)) {
            player.sendActionBar(Lang.text(player, "item.editor.noclip.only_editor"));
            return;
        }
        boolean enabled = this.toggle(player);
        player.sendActionBar(Lang.text(player, enabled ? "item.editor.noclip.enabled" : "item.editor.noclip.disabled"));
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.4F, enabled ? 1.6F : 0.9F);
    }

    private void enable(@NonNull Player player) {
        Session session = new Session(player.getWorld().getUID());
        this.sessions.put(player.getUniqueId(), session);
        ServerNoClip.set(player, true);
        NoClipItem.applyState(player, true);
        this.update(player, session);
    }

    public void disable(@NonNull Player player) {
        Session session = this.sessions.remove(player.getUniqueId());
        if (session == null) return;
        ServerNoClip.set(player, false);
        this.restoreAll(player, session, player.getWorld().getUID().equals(session.world));
        NoClipItem.applyState(player, false);
    }

    /** Можно ли сейчас включить: строит и не тестирует (в том числе 2D-тест). */
    private static boolean canUse(@NonNull ParkourBeat plugin, @NonNull Player player) {
        UserActivity activity = plugin.get(ActivityManager.class).getActivity(player);
        if (!(activity instanceof EditActivity) || activity.isTesting()) return false;
        try {
            ru.sortix.parkourbeat.twod.TwoDGame game =
                plugin.get(ru.sortix.parkourbeat.twod.TwoDManager.class).getGame(player);
            if (game != null && game.isActive()) return false;
        } catch (Throwable ignored) {
        }
        return true;
    }

    // ==================== каждый тик ====================

    private void tick() {
        if (this.sessions.isEmpty()) return;
        for (UUID uuid : new ArrayList<>(this.sessions.keySet())) {
            Session session = this.sessions.get(uuid);
            if (session == null) continue;
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                this.sessions.remove(uuid);
                continue;
            }
            if (!canUse(this.plugin, player)) {
                // начал тест или вышел из редактора - выключаем молча
                this.disable(player);
                continue;
            }
            try {
                this.update(player, session);
                if (++session.iconTick >= 10) {
                    session.iconTick = 0;
                    NoClipItem.applyState(player, true);
                }
            } catch (Throwable t) {
                this.plugin.getLogger().log(Level.WARNING, "NoClip tick failed for " + player.getName(), t);
            }
        }
    }

    /**
     * Флаг ставится в КОНЦЕ тика: игрок только что сбросил его у себя в тике, а пакеты
     * движения сервер разбирает между тиками - то есть уже с поставленным флагом.
     */
    @EventHandler
    public void onTickEnd(ServerTickEndEvent event) {
        if (this.sessions.isEmpty()) return;
        for (UUID uuid : this.sessions.keySet()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) ServerNoClip.set(player, true);
        }
    }

    private void update(@NonNull Player player, @NonNull Session session) {
        World world = player.getWorld();
        if (!world.getUID().equals(session.world)) return; // смену мира разбирает обработчик

        Location loc = player.getLocation();
        double vx = 0, vy = 0, vz = 0;
        if (session.hasLast) {
            vx = loc.getX() - session.lastX;
            vy = loc.getY() - session.lastY;
            vz = loc.getZ() - session.lastZ;
            if (vx * vx + vy * vy + vz * vz > TELEPORT_JUMP * TELEPORT_JUMP) {
                vx = vy = vz = 0;
            }
        }
        session.lastX = loc.getX();
        session.lastY = loc.getY();
        session.lastZ = loc.getZ();
        session.hasLast = true;

        // Пока пакет «тут воздух» дойдёт до клиента, тот успеет пролететь ещё немного:
        // зона вытягивается вперёд по движению на время пинга.
        int ping = 0;
        try {
            ping = this.plugin.get(PingManager.class).getPing(player);
        } catch (Throwable ignored) {
        }
        int ahead = Math.max(2, Math.min(8, 2 + ping / 50));

        BoundingBox base = player.getBoundingBox().clone().expand(MARGIN_XZ, MARGIN_Y, MARGIN_XZ);
        BoundingBox area;
        do {
            area = base.clone().expandDirectional(vx * ahead, vy * ahead, vz * ahead);
        } while (volume(area) > MAX_VOLUME && --ahead > 0);
        if (volume(area) > MAX_VOLUME) area = base;

        // Идёт по земле - пол под ногами не трогаем, иначе провалится. Сквозь стены
        // ходить всё равно можно, а сквозь пол - только в полёте.
        boolean keepFloor = !player.isFlying();
        double feetY = loc.getY();

        Map<Long, BlockData> wanted = new HashMap<>();
        int minX = floor(area.getMinX()), maxX = floor(area.getMaxX());
        int minY = Math.max(0, floor(area.getMinY())), maxY = Math.min(world.getMaxHeight() - 1, floor(area.getMaxY()));
        int minZ = floor(area.getMinZ()), maxZ = floor(area.getMaxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (!shouldHide(block)) continue;
                    if (keepFloor && block.getBoundingBox().getMaxY() <= feetY + 0.05D) continue;
                    wanted.put(key(x, y, z), block.getBlockData());
                }
            }
        }

        // 1. Отлетел - вернуть настоящий блок. Блок поменялся (строитель что-то поставил) -
        //    обновить картинку и снова спрятать: сервер уже прислал клиенту новый блок.
        Iterator<Map.Entry<Long, Hidden>> it = session.hidden.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Hidden> entry = it.next();
            long key = entry.getKey();
            Hidden hidden = entry.getValue();
            BlockData now = wanted.remove(key);
            if (now == null) {
                this.restore(player, world, key, hidden);
                it.remove();
            } else if (!now.equals(hidden.data)) {
                if (hidden.display != null) hidden.display.hide();
                entry.setValue(this.hide(player, world, key, now));
            }
        }

        // 2. Подлетел - спрятать.
        for (Map.Entry<Long, BlockData> entry : wanted.entrySet()) {
            session.hidden.put(entry.getKey(), this.hide(player, world, entry.getKey(), entry.getValue()));
        }

        // 3. Подстраховка: если сервер сам переслал клиенту блок вплотную к игроку
        //    (WorldEdit поставил тот же блок, перезагрузка чанка), клиент снова в него
        //    упрётся. Изредка повторяем «воздух» для блоков, которых игрок касается.
        if (++session.resendTick >= 10) {
            session.resendTick = 0;
            BoundingBox near = player.getBoundingBox().clone().expand(0.6D);
            for (long key : session.hidden.keySet()) {
                int x = keyX(key), y = keyY(key), z = keyZ(key);
                if (near.overlaps(new BoundingBox(x, y, z, x + 1, y + 1, z + 1))) {
                    player.sendBlockChange(new Location(world, x, y, z), AIR);
                }
            }
        }
    }

    private static final BlockData AIR = Material.AIR.createBlockData();

    /** Прячется всё, во что можно упереться. Цветы, трава, вода - и так проходимы. */
    private static boolean shouldHide(@NonNull Block block) {
        Material type = block.getType();
        if (type.isAir() || block.isPassable()) return false;
        // Голова игрока после «воздуха» вернулась бы у клиента без скина.
        String name = type.name();
        return !name.endsWith("_HEAD") && !name.endsWith("_SKULL");
    }

    @NonNull
    private Hidden hide(@NonNull Player player, @NonNull World world, long key, @NonNull BlockData data) {
        int x = keyX(key), y = keyY(key), z = keyZ(key);
        PacketBlockDisplay display = null;
        if (data.getMaterial() != Material.BARRIER) { // барьер невидим - и рисовать нечего
            int[] light = lightAround(world, x, y, z);
            display = PacketBlockDisplay.show(player, data, x + 0.5D, y + 0.5D, z + 0.5D, 0, light[0], light[1]);
        }
        // сначала картинка, потом воздух - чтобы не мигала дыра
        player.sendBlockChange(new Location(world, x, y, z), AIR);
        return new Hidden(data, display);
    }

    private void restore(@NonNull Player player, @NonNull World world, long key, @NonNull Hidden hidden) {
        int x = keyX(key), y = keyY(key), z = keyZ(key);
        if (world.isChunkLoaded(x >> 4, z >> 4)) {
            // настоящий блок из мира - вдруг его уже поменяли
            player.sendBlockChange(new Location(world, x, y, z), world.getBlockAt(x, y, z).getBlockData());
        }
        if (hidden.display != null) hidden.display.hide();
    }

    /**
     * @param sameWorld false - игрок уже в другом мире: блоки слать нельзя (они легли бы
     *                  в новый мир по тем же координатам), убираем только картинки
     */
    private void restoreAll(@NonNull Player player, @NonNull Session session, boolean sameWorld) {
        if (player.isOnline()) {
            World world = player.getWorld();
            for (Map.Entry<Long, Hidden> entry : session.hidden.entrySet()) {
                if (sameWorld) {
                    this.restore(player, world, entry.getKey(), entry.getValue());
                } else if (entry.getValue().display != null) {
                    entry.getValue().display.hide();
                }
            }
        }
        session.hidden.clear();
        session.hasLast = false;
    }

    /**
     * Свет, как его видят грани блока в настоящем мире: самый яркий из соседей,
     * которые не закрыты сплошным блоком. {block, sky}.
     */
    private static int[] lightAround(@NonNull World world, int x, int y, int z) {
        int block = -1, sky = -1;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] d : dirs) {
            int ny = y + d[1];
            if (ny < 0 || ny >= world.getMaxHeight()) continue;
            int nx = x + d[0], nz = z + d[2];
            if (!world.isChunkLoaded(nx >> 4, nz >> 4)) continue;
            Block neighbor = world.getBlockAt(nx, ny, nz);
            if (neighbor.getType().isOccluding()) continue;
            block = Math.max(block, neighbor.getLightFromBlocks());
            sky = Math.max(sky, neighbor.getLightFromSky());
        }
        if (block < 0) return new int[]{BURIED_BLOCK_LIGHT, BURIED_SKY_LIGHT};
        return new int[]{block, sky};
    }

    // ==================== события ====================

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // клиент уходит целиком - слать ему ничего не нужно
        this.sessions.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        Session session = this.sessions.get(player.getUniqueId());
        if (session == null || event.getTo() == null) return;
        if (event.getTo().getWorld() != null && event.getTo().getWorld() != event.getFrom().getWorld()) {
            this.disable(player);
            return;
        }
        // В том же мире ноклип остаётся: старые блоки возвращаем, новые спрячутся в следующем тике.
        this.restoreAll(player, session, true);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        this.disable(event.getPlayer());
    }

    @Override
    public void disable() {
        this.task.cancel();
        HandlerList.unregisterAll(this);
        for (UUID uuid : new ArrayList<>(this.sessions.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) this.disable(player);
        }
        this.sessions.clear();
    }

    // ==================== вспомогательное ====================

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    private static long volume(@NonNull BoundingBox box) {
        return (long) (floor(box.getMaxX()) - floor(box.getMinX()) + 1)
            * (floor(box.getMaxY()) - floor(box.getMinY()) + 1)
            * (floor(box.getMaxZ()) - floor(box.getMinZ()) + 1);
    }

    // упаковка как у BlockPosition.asLong: x 26 бит, z 26 бит, y 12 бит
    private static long key(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
    }

    private static int keyX(long key) {
        return (int) (key >> 38);
    }

    private static int keyY(long key) {
        return (int) (key << 52 >> 52);
    }

    private static int keyZ(long key) {
        return (int) (key << 26 >> 38);
    }

    private static final class Session {
        final UUID world;
        final Map<Long, Hidden> hidden = new HashMap<>();
        double lastX, lastY, lastZ;
        boolean hasLast;
        int resendTick, iconTick;

        Session(@NonNull UUID world) {
            this.world = world;
        }
    }

    private static final class Hidden {
        final BlockData data;
        final PacketBlockDisplay display;

        Hidden(@NonNull BlockData data, PacketBlockDisplay display) {
            this.data = data;
            this.display = display;
        }
    }

    /**
     * Флаг {@code noclip} у NMS-сущности игрока (1.16.5: {@code Entity.noclip}).
     * Ищется по имени в иерархии классов; не нашёлся - пишем в лог один раз и живём без
     * него (тогда сервер будет откидывать, но ничего не сломается).
     */
    private static final class ServerNoClip {
        private static Method getHandle;
        private static Field field;
        private static boolean failed;

        static void set(@NonNull Player player, boolean value) {
            if (failed) return;
            try {
                if (getHandle == null) getHandle = player.getClass().getMethod("getHandle");
                Object handle = getHandle.invoke(player);
                if (field == null) field = find(handle.getClass());
                field.setBoolean(handle, value);
            } catch (Throwable t) {
                failed = true;
                Bukkit.getLogger().log(Level.WARNING,
                    "[ParkourBeat] NoClip: unable to set server-side noclip flag, players will be pulled back", t);
            }
        }

        private static Field find(Class<?> cls) throws NoSuchFieldException {
            List<String> names = List.of("noclip", "noPhysics");
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (String name : names) {
                    try {
                        Field f = c.getDeclaredField(name);
                        if (f.getType() != boolean.class) continue;
                        f.setAccessible(true);
                        return f;
                    } catch (NoSuchFieldException ignored) {
                    }
                }
            }
            throw new NoSuchFieldException("noclip in " + cls.getName());
        }
    }
}
