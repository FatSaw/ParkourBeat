package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.ActivityManager;
import ru.sortix.parkourbeat.activity.UserActivity;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.levels.LevelsManager;
import ru.sortix.parkourbeat.lifecycle.PluginManager;

import javax.annotation.Nullable;
import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ДЕКОР: голограммы, блоки и мобы, которые существуют только у клиентов.
 * <p>
 * Где лежат объекты:
 * <ul>
 *   <li>в мире уровня - в настройках уровня ({@code WorldSettings#getDecor}), их ставят
 *       строители в редакторе;</li>
 *   <li>в любом другом мире (лобби) - в {@code decor.yml}, их ставят админы.</li>
 * </ul>
 * Каждому игроку раз в полсекунды досылаются объекты его мира в радиусе
 * {@link #VIEW_RADIUS} и убираются дальние. Правка объекта (рост {@code version})
 * пересылается тем, кто его видит. Подсветка при наведении - по своему лучу: у дисплеев
 * нет хитбокса, так что сервер узнаёт, куда смотрит игрок, только сам.
 * <p>
 * Дополнительные «виртуальные» объекты (рамки action-зон для строителей и т.п.) дают
 * источники {@link Source} - они показываются тем же механизмом.
 */
public class DecorManager implements PluginManager, Listener {
    public static final double VIEW_RADIUS = 96.0D;
    private static final double HOVER_DISTANCE = 32.0D;
    /** Подсветка выбранного в редакторе объекта (жёлтая). */
    public static final int SELECTION_COLOR = 0xFFD84A;

    /** Источник дополнительных объектов для конкретного игрока. Ключи должны быть стабильны. */
    public interface Source {
        void collect(@NonNull Player viewer, @NonNull World world, @NonNull Map<String, DecorObject> out);
    }

    private static final class Shown {
        final int entityId;
        final UUID uuid = UUID.randomUUID();
        DecorObject object;
        int version;
        DecorObject.Type type;
        /** Тип моба при показе: сменился - моба надо создать заново (тип сущности не меняется). */
        String mob;
        @Nullable Integer highlight;

        Shown(int entityId, DecorObject object) {
            this.entityId = entityId;
            this.object = object;
            this.version = object.version;
            this.type = object.type;
            this.mob = object.mob;
        }
    }

    private static final class View {
        final Map<String, Shown> shown = new HashMap<>();
        @Nullable String hovered;
        /** Объект с командой под взглядом (клик по «курсору» выполнит её). */
        @Nullable DecorObject clickTarget;
        /** Невидимая зона клика перед глазами игрока, пока он смотрит на объект с командой. */
        final int cursorId = 49_500_000 + ThreadLocalRandom.current().nextInt(400_000);
        final UUID cursorUuid = UUID.randomUUID();
        boolean cursorShown;
    }

    private final @NonNull ParkourBeat plugin;
    private final File file;
    /** Объекты вне уровней: имя мира -> список. */
    private final Map<String, List<DecorObject>> staticScenes = new HashMap<>();
    private final Map<UUID, View> views = new ConcurrentHashMap<>();
    /** Кто что выбрал в редакторе декора (подсвечивается только ему). Последний - главный. */
    private final Map<UUID, List<DecorObject>> selections = new ConcurrentHashMap<>();
    private final List<Source> sources = new ArrayList<>();
    private final BukkitTask syncTask;
    private final BukkitTask hoverTask;
    private final BukkitTask animTask;
    private final ModelRuntime models = new ModelRuntime(this);
    private com.comphenix.protocol.events.PacketAdapter clickListener;
    private boolean staticDirty = false;
    private int nextEntityId = 40_000_000 + ThreadLocalRandom.current().nextInt(1_000_000);
    private int saveCountdown = 0;

    public DecorManager(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "decor.yml");
        this.load();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.syncTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::syncAll, 20L, 10L);
        this.hoverTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::hoverAll, 21L, 2L);
        this.hookClicks();
        this.animTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            try {
                this.models.tick();
            } catch (Throwable t) {
                this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Decor model animation failed", t);
            }
        }, 22L, 1L);
    }

    // ================================================================ объекты

    /** Объекты мира (живой список - правки сразу видны). */
    @NonNull
    public List<DecorObject> objects(@NonNull World world) {
        Level level = this.levelOf(world);
        if (level != null) return level.getLevelSettings().getWorldSettings().getDecor();
        return this.staticScenes.computeIfAbsent(world.getName(), k -> new ArrayList<>());
    }

    @Nullable
    public Level levelOf(@NonNull World world) {
        try {
            return this.plugin.get(LevelsManager.class).getLoadedLevel(world);
        } catch (Exception e) {
            return null;
        }
    }

    @NonNull
    public DecorObject add(@NonNull World world, @NonNull DecorObject object) {
        List<DecorObject> list = this.objects(world);
        int id = 1;
        for (DecorObject o : list) id = Math.max(id, o.id + 1);
        object.id = id;
        object.touch();
        list.add(object);
        this.changed(world);
        return object;
    }

    public void remove(@NonNull World world, @NonNull DecorObject object) {
        this.objects(world).remove(object);
        for (List<DecorObject> list : this.selections.values()) list.removeIf(o -> o == object);
        this.changed(world);
    }

    /** Объект поменяли - переслать зрителям и (для лобби) сохранить. */
    public void update(@NonNull World world, @NonNull DecorObject object) {
        object.touch();
        this.changed(world);
    }

    private void changed(@NonNull World world) {
        if (this.levelOf(world) == null) {
            this.staticDirty = true;
            this.saveCountdown = 10; // через ~5 секунд после последней правки
        }
    }

    public void registerSource(@NonNull Source source) {
        this.sources.add(source);
    }

    /** Выбрать только этот объект (null - снять выбор). */
    public void select(@NonNull Player player, @Nullable DecorObject object) {
        if (object == null) this.selections.remove(player.getUniqueId());
        else this.selections.put(player.getUniqueId(), new ArrayList<>(List.of(object)));
    }

    /** Выбрать сразу несколько (пусто - снять выбор). */
    public void selectAll(@NonNull Player player, @NonNull Collection<DecorObject> objects) {
        if (objects.isEmpty()) this.selections.remove(player.getUniqueId());
        else this.selections.put(player.getUniqueId(), new ArrayList<>(objects));
    }

    /** Добавить к выбору или убрать из него. true - теперь выбран. */
    public boolean toggleSelect(@NonNull Player player, @NonNull DecorObject object) {
        List<DecorObject> list = this.selections.computeIfAbsent(player.getUniqueId(), k -> new ArrayList<>());
        if (list.removeIf(o -> o == object)) {
            if (list.isEmpty()) this.selections.remove(player.getUniqueId());
            return false;
        }
        list.add(object);
        return true;
    }

    /** Все выбранные объекты этого мира (удалённые выпадают сами). */
    @NonNull
    public List<DecorObject> getSelected(@NonNull Player player) {
        List<DecorObject> list = this.selections.get(player.getUniqueId());
        if (list == null) return new ArrayList<>();
        List<DecorObject> alive = this.objects(player.getWorld());
        list.removeIf(o -> alive.stream().noneMatch(a -> a == o));
        if (list.isEmpty()) this.selections.remove(player.getUniqueId());
        return new ArrayList<>(list);
    }

    /** Главный выбранный объект (последний выбранный). */
    @Nullable
    public DecorObject getSelection(@NonNull Player player) {
        List<DecorObject> list = this.getSelected(player);
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    private boolean isSelected(@Nullable List<DecorObject> selected, @NonNull DecorObject o) {
        if (selected == null) return false;
        for (DecorObject s : selected) if (s == o) return true;
        return false;
    }

    /** Объект мира, на который смотрит игрок (ближайший по лучу, не за стеной). */
    @Nullable
    public DecorObject lookedAt(@NonNull Player player, double maxDistance) {
        Location eye = player.getEyeLocation();
        Vector origin = eye.toVector();
        Vector dir = eye.getDirection();
        double limit = maxDistance;
        try {
            RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, dir, maxDistance);
            if (hit != null) limit = hit.getHitPosition().distance(origin) + 0.3D;
        } catch (Exception ignored) {
        }
        DecorObject best = null;
        double bestDistance = Double.MAX_VALUE;
        for (DecorObject o : this.objects(player.getWorld())) {
            if (o.builderOnly && !this.isBuilder(player, player.getWorld())) continue;
            Double t = DecorMath.rayBox(origin, dir, DecorMath.box(o), limit);
            if (t != null && t < bestDistance) {
                bestDistance = t;
                best = o;
            }
        }
        return best;
    }

    /** Ближайший объект мира в радиусе (если на объект не навестись - он внутри блока и т.п.). */
    @Nullable
    public DecorObject nearest(@NonNull Player player, double radius) {
        Location at = player.getLocation();
        DecorObject best = null;
        double bestDistance = radius * radius;
        for (DecorObject o : this.objects(player.getWorld())) {
            double dx = o.x - at.getX(), dy = o.y - at.getY(), dz = o.z - at.getZ();
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestDistance) {
                bestDistance = d;
                best = o;
            }
        }
        return best;
    }

    /** Строитель этого уровня, который сейчас редактирует (не тестирует). */
    public boolean isBuilder(@NonNull Player player, @NonNull World world) {
        UserActivity activity = this.plugin.get(ActivityManager.class).getActivity(player);
        return activity instanceof EditActivity edit && !edit.isTesting() && edit.getLevel().getWorld() == world;
    }

    // ================================================================ показ

    private void syncAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                this.sync(player);
            } catch (Throwable t) {
                this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Decor sync failed for " + player.getName(), t);
            }
        }
        if (this.staticDirty && --this.saveCountdown <= 0) this.save();
    }

    /** Досылка/уборка объектов одному игроку. */
    public void sync(@NonNull Player player) {
        if (!DecorPackets.canShowTo(player)) return;
        View view = this.views.computeIfAbsent(player.getUniqueId(), k -> new View());
        World world = player.getWorld();
        Location at = player.getLocation();

        Map<String, DecorObject> wanted = new LinkedHashMap<>();
        boolean builder = this.isBuilder(player, world);
        boolean levelWorld = this.levelOf(world) != null;
        String prefix = levelWorld ? "L:" : "S:";
        for (DecorObject o : this.objects(world)) {
            if (o.builderOnly && !builder) continue;
            if (!near(o, at)) continue;
            if (o.type == DecorObject.Type.MODEL) {
                String key = prefix + o.id;
                List<DecorObject> parts = this.models.parts(o, world, key);
                for (int i = 0; i < parts.size(); i++) wanted.put(key + "/p" + i, parts.get(i));
                continue;
            }
            wanted.put(prefix + o.id, o);
        }
        for (Source source : this.sources) {
            try {
                Map<String, DecorObject> extra = new LinkedHashMap<>();
                source.collect(player, world, extra);
                for (Map.Entry<String, DecorObject> e : extra.entrySet()) {
                    if (near(e.getValue(), at)) wanted.put("V:" + e.getKey(), e.getValue());
                }
            } catch (Throwable t) {
                this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Decor source failed", t);
            }
        }

        // убрать лишние
        List<Integer> remove = new ArrayList<>();
        for (Iterator<Map.Entry<String, Shown>> it = view.shown.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Shown> e = it.next();
            DecorObject now = wanted.get(e.getKey());
            Shown shown = e.getValue();
            if (now == null || now.type != shown.type
                || (now.type == DecorObject.Type.MOB && !now.mob.equals(shown.mob))) {
                remove.add(shown.entityId);
                it.remove();
            }
        }
        if (!remove.isEmpty()) DecorPackets.remove(player, toArray(remove));

        // показать новые и переслать изменённые
        List<DecorObject> selected = this.selections.get(player.getUniqueId());
        for (Map.Entry<String, DecorObject> e : wanted.entrySet()) {
            DecorObject o = e.getValue();
            Shown shown = view.shown.get(e.getKey());
            Integer highlight = this.highlightFor(view, e.getKey(), o, selected);
            if (shown == null) {
                shown = new Shown(this.nextEntityId++, o);
                        if (this.nextEntityId > 49_000_000) this.nextEntityId = 40_000_000;
                if (DecorPackets.spawn(player, shown.entityId, shown.uuid, o, highlight)) {
                    shown.highlight = highlight;
                    view.shown.put(e.getKey(), shown);
                }
                continue;
            }
            if (shown.object != o || shown.version != o.version) {
                // Мобу «правка» типа и т.п. уже обработана выше - здесь только данные.
                shown.object = o;
                shown.version = o.version;
                shown.highlight = highlight;
                DecorPackets.update(player, shown.entityId, o, highlight);
            } else if (!Objects.equals(shown.highlight, highlight)) {
                shown.highlight = highlight;
                DecorPackets.highlight(player, shown.entityId, o, highlight);
            }
        }
    }

    private static boolean near(@NonNull DecorObject o, @NonNull Location at) {
        double dx = o.x - at.getX(), dz = o.z - at.getZ();
        return dx * dx + dz * dz <= VIEW_RADIUS * VIEW_RADIUS;
    }

    @Nullable
    private Integer highlightFor(@NonNull View view, @NonNull String key, @NonNull DecorObject o,
                                 @Nullable List<DecorObject> selected) {
        DecorObject root = o.parent != null ? o.parent : o;
        if (this.isSelected(selected, root)) return SELECTION_COLOR;
        if (root.glowOnHover && rootKey(key).equals(view.hovered)) return root.glowColor & 0xFFFFFF;
        return null;
    }

    private final Map<UUID, Long> lastClick = new ConcurrentHashMap<>();

    /** Игрок кликнул по сущности с номером id (из пакета): если это зона клика декора - команда. */
    private void onEntityClick(@NonNull Player player, int entityId, boolean left) {
        View view = this.views.get(player.getUniqueId());
        if (view == null || entityId != view.cursorId) return;
        DecorObject target = view.clickTarget;
        if (target == null) return;
        long now = System.currentTimeMillis();
        Long last = this.lastClick.get(player.getUniqueId());
        if (last != null && now - last < 250L) return;
        this.lastClick.put(player.getUniqueId(), now);
        String command = left ? target.clickLeft : target.clickRight;
        if (command.isEmpty()) command = left ? target.clickRight : target.clickLeft; // одна команда на оба клика
        if (command.isEmpty()) return;
        String cmd = command.replace("%player%", player.getName()).trim();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        if (cmd.toLowerCase(java.util.Locale.ROOT).startsWith("console:")) {
            String asConsole = cmd.substring("console:".length()).trim();
            if (asConsole.startsWith("/")) asConsole = asConsole.substring(1);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), asConsole);
        } else {
            player.performCommand(cmd);
        }
    }

    private void hookClicks() {
        try {
            this.clickListener = new com.comphenix.protocol.events.PacketAdapter(this.plugin,
                com.comphenix.protocol.events.ListenerPriority.LOWEST, com.comphenix.protocol.PacketType.Play.Client.USE_ENTITY) {
                @Override
                public void onPacketReceiving(com.comphenix.protocol.events.PacketEvent event) {
                    if (event.isPlayerTemporary()) return;
                    int id = event.getPacket().getIntegers().read(0);
                    if (id < 40_000_000 || id >= 50_000_000) return; // не наш декор
                    event.setCancelled(true);
                    boolean left;
                    try {
                        left = event.getPacket().getEntityUseActions().read(0) == com.comphenix.protocol.wrappers.EnumWrappers.EntityUseAction.ATTACK;
                    } catch (Throwable t) {
                        left = event.getPacket().getEnumEntityUseActions().read(0).getAction()
                            == com.comphenix.protocol.wrappers.EnumWrappers.EntityUseAction.ATTACK;
                    }
                    Player player = event.getPlayer();
                    boolean isLeft = left;
                    DecorManager.this.plugin.getServer().getScheduler().runTask(DecorManager.this.plugin, () -> {
                        if (player.isOnline()) DecorManager.this.onEntityClick(player, id, isLeft);
                    });
                }
            };
            com.comphenix.protocol.ProtocolLibrary.getProtocolManager().addPacketListener(this.clickListener);
        } catch (Throwable t) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Decor click hook unavailable", t);
        }
    }

    /** Ключ объекта без номера части модели. */
    @NonNull
    private static String rootKey(@NonNull String key) {
        int at = key.indexOf('/');
        return at < 0 ? key : key.substring(0, at);
    }

    /** Кадр анимации части модели - всем, кто её видит. */
    void animatePart(@NonNull World world, @NonNull String key, @NonNull DecorObject part, int interpolation, boolean blockChanged) {
        for (Player player : world.getPlayers()) {
            View view = this.views.get(player.getUniqueId());
            if (view == null) continue;
            Shown shown = view.shown.get(key);
            if (shown == null || shown.object != part) continue;
            DecorPackets.animate(player, shown.entityId, part, interpolation, blockChanged);
        }
    }

    /** Анимацию модели - с начала. */
    public void restartAnimation(@NonNull DecorObject model) {
        this.models.restart(model);
    }

    private void hoverAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            View view = this.views.get(player.getUniqueId());
            if (view == null || view.shown.isEmpty()) continue;
            try {
                this.hover(player, view);
            } catch (Throwable ignored) {
            }
        }
    }

    private static final double MAX_REACH = 128.0D;

    private static boolean clickable(@NonNull DecorObject o) {
        return !o.clickLeft.isEmpty() || !o.clickRight.isEmpty();
    }

    private void hover(@NonNull Player player, @NonNull View view) {
        Location eye = player.getEyeLocation();
        Vector origin = eye.toVector();
        Vector dir = eye.getDirection();
        double blockLimit = MAX_REACH;
        RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, dir, MAX_REACH);
        if (hit != null) blockLimit = hit.getHitPosition().distance(origin) + 0.05D;

        // части моделей - по своим объектам
        Map<String, List<DecorObject>> parts = new HashMap<>();
        Map<String, DecorObject> roots = new LinkedHashMap<>();
        for (Map.Entry<String, Shown> e : view.shown.entrySet()) {
            DecorObject o = e.getValue().object;
            DecorObject root = o.parent != null ? o.parent : o;
            if (!root.glowOnHover && !clickable(root)) continue;
            String key = rootKey(e.getKey());
            roots.put(key, root);
            if (o.parent != null) parts.computeIfAbsent(key, k -> new ArrayList<>()).add(o);
        }
        String best = null;
        DecorObject bestObject = null;
        double bestDistance = Double.MAX_VALUE;
        for (Map.Entry<String, DecorObject> e : roots.entrySet()) {
            DecorObject root = e.getValue();
            double limit = Math.min(blockLimit, Math.max(1.0D, root.reach));
            Double t = DecorMath.rayExact(root, parts.get(e.getKey()), origin, dir, limit);
            if (t != null && t < bestDistance) {
                bestDistance = t;
                best = e.getKey();
                bestObject = root;
            }
        }

        // зона клика перед глазами: клиент бьёт по ней и шлёт пакет, даже с пустой рукой
        boolean editing = this.plugin.get(DecorEditMode.class).isActive(player);
        view.clickTarget = bestObject != null && clickable(bestObject) && !editing ? bestObject : null;
        this.updateCursor(player, view, eye, dir);

        String glow = bestObject != null && bestObject.glowOnHover ? best : null;
        if (Objects.equals(glow, view.hovered)) return;
        view.hovered = glow;
        List<DecorObject> selected = this.selections.get(player.getUniqueId());
        for (Map.Entry<String, Shown> e : view.shown.entrySet()) {
            Shown shown = e.getValue();
            Integer highlight = this.highlightFor(view, e.getKey(), shown.object, selected);
            if (!Objects.equals(shown.highlight, highlight)) {
                shown.highlight = highlight;
                DecorPackets.highlight(player, shown.entityId, shown.object, highlight);
            }
        }
    }

    private void updateCursor(@NonNull Player player, @NonNull View view, @NonNull Location eye, @NonNull Vector dir) {
        if (view.clickTarget == null) {
            if (view.cursorShown) {
                DecorPackets.remove(player, new int[]{view.cursorId});
                view.cursorShown = false;
            }
            return;
        }
        DecorObject cursor = new DecorObject(DecorObject.Type.HITBOX);
        Vector at = eye.toVector().add(dir.clone().multiply(1.2D));
        cursor.scaleX = 0.7F;
        cursor.scaleY = 0.7F;
        cursor.x = at.getX();
        cursor.y = at.getY() - 0.35D;
        cursor.z = at.getZ();
        if (!view.cursorShown) {
            view.cursorShown = DecorPackets.spawn(player, view.cursorId, view.cursorUuid, cursor, null);
        } else {
            DecorPackets.move(player, view.cursorId, cursor);
        }
    }

    /** Подсветка выбора поменялась - не ждать следующей синхронизации. */
    public void refreshHighlights(@NonNull Player player) {
        View view = this.views.get(player.getUniqueId());
        if (view == null) return;
        List<DecorObject> selected = this.selections.get(player.getUniqueId());
        for (Map.Entry<String, Shown> e : view.shown.entrySet()) {
            Shown shown = e.getValue();
            Integer highlight = this.highlightFor(view, e.getKey(), shown.object, selected);
            if (!Objects.equals(shown.highlight, highlight)) {
                shown.highlight = highlight;
                DecorPackets.highlight(player, shown.entityId, shown.object, highlight);
            }
        }
    }

    /** Забыть всё показанное (клиент сменил мир) и на всякий случай стереть у него. */
    private void reset(@NonNull Player player) {
        View view = this.views.remove(player.getUniqueId());
        if (view == null) return;
        if (view.cursorShown) DecorPackets.remove(player, new int[]{view.cursorId});
        if (view.shown.isEmpty()) return;
        List<Integer> ids = new ArrayList<>();
        for (Shown shown : view.shown.values()) ids.add(shown.entityId);
        DecorPackets.remove(player, toArray(ids));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerChangedWorldEvent event) {
        this.reset(event.getPlayer());
        this.selections.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerRespawnEvent event) {
        this.reset(event.getPlayer());
    }

    @EventHandler
    public void on(@NonNull PlayerQuitEvent event) {
        this.views.remove(event.getPlayer().getUniqueId());
        this.selections.remove(event.getPlayer().getUniqueId());
    }

    private static int[] toArray(@NonNull List<Integer> list) {
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    // ================================================================ decor.yml

    private void load() {
        if (!this.file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.file);
        for (String world : yaml.getKeys(false)) {
            List<DecorObject> list = new ArrayList<>();
            for (Map<?, ?> map : yaml.getMapList(world)) {
                DecorObject o = DecorObject.deserialize(map);
                if (o != null) list.add(o);
            }
            this.staticScenes.put(world, list);
        }
    }

    public void save() {
        this.staticDirty = false;
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<String, List<DecorObject>> e : this.staticScenes.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            List<Map<String, Object>> list = new ArrayList<>();
            for (DecorObject o : e.getValue()) list.add(o.serialize());
            yaml.set(e.getKey(), list);
        }
        try {
            yaml.save(this.file);
        } catch (Exception ex) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Unable to save decor.yml", ex);
        }
    }

    @Override
    public void disable() {
        this.syncTask.cancel();
        this.hoverTask.cancel();
        this.animTask.cancel();
        try {
            if (this.clickListener != null) com.comphenix.protocol.ProtocolLibrary.getProtocolManager().removePacketListener(this.clickListener);
        } catch (Throwable ignored) {
        }
        HandlerList.unregisterAll(this);
        if (this.staticDirty) this.save();
        for (Player player : Bukkit.getOnlinePlayers()) this.reset(player);
    }
}
