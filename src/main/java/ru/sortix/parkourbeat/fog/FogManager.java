package ru.sortix.parkourbeat.fog;

import lombok.NonNull;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.scheduler.BukkitTask;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.levels.LevelsManager;
import ru.sortix.parkourbeat.lifecycle.PluginManager;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Кто какой туман сейчас видит.
 * <p>
 * Каждый тик: если проигрыватель светового шоу (забег, предпросмотр в редакторе) в этот
 * тик сказал, какой туман показать, - показываем его. Иначе - туман уровня, на котором
 * стоит игрок (настройка из секции «Декор»), или никакого. Отправляется только при
 * изменении. После смены мира клиент заводит часы заново, поэтому туман досылается.
 */
public final class FogManager implements PluginManager, Listener {
    private static final int RESEND_AFTER_WORLD_CHANGE_TICKS = 5;

    private final @NonNull ParkourBeat plugin;
    private volatile boolean enabled;
    private final boolean wanted;
    private final Map<UUID, LevelFog> override = new ConcurrentHashMap<>();
    private final Map<UUID, Long> overrideTick = new ConcurrentHashMap<>();
    private final Map<UUID, SkyLook> skyOverride = new ConcurrentHashMap<>();
    private final Map<UUID, Long> skyOverrideTick = new ConcurrentHashMap<>();
    private final Map<UUID, Object> sent = new ConcurrentHashMap<>();
    private final Map<UUID, Long> resendAt = new ConcurrentHashMap<>();
    private final BukkitTask task;
    private final @NonNull LobbyAtmosphere lobby;
    private long tick;

    private static final Object NONE = new Object();

    public FogManager(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.lobby = new LobbyAtmosphere(plugin);
        plugin.getConfig().addDefault("fog.enabled", true);
        this.wanted = plugin.getConfig().getBoolean("fog.enabled", true);
        if (!this.wanted) FogVia.setProblem("fog.enabled: false в config.yml");
        this.tryEnable();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        // ViaVersion могла ещё не всё подготовить: пробуем ещё раз, когда сервер запустится.
        if (!this.enabled) plugin.getServer().getScheduler().runTaskLater(plugin, this::tryEnable, 40L);
    }

    /** Подключить туман к ViaVersion, если ещё не подключён. */
    public boolean tryEnable() {
        if (this.enabled) return true;
        if (!this.wanted) return false;
        if (this.plugin.getServer().getPluginManager().getPlugin("ViaVersion") == null) {
            FogVia.setProblem("ViaVersion не установлена на этом сервере");
            return false;
        }
        this.enabled = FogVia.install(this.plugin.getLogger());
        return this.enabled;
    }

    public boolean isEnabled() {
        return this.enabled || this.tryEnable();
    }

    /** Показать туман в этот тик (вызывается каждый тик, пока нужен). null - без тумана. */
    public void show(@NonNull Player player, @Nullable LevelFog fog) {
        UUID id = player.getUniqueId();
        if (fog == null) this.override.remove(id);
        else this.override.put(id, fog);
        this.overrideTick.put(id, this.tick);
    }

    /** Показать своё небо в этот тик. null - обычное. */
    public void showSky(@NonNull Player player, @Nullable SkyLook sky) {
        UUID id = player.getUniqueId();
        if (sky == null || sky.isEmpty()) this.skyOverride.remove(id);
        else this.skyOverride.put(id, sky);
        this.skyOverrideTick.put(id, this.tick);
    }

    /** Небо и туман спавна (все миры без уровня). */
    @NonNull
    public LobbyAtmosphere getLobby() {
        return this.lobby;
    }

    @Nullable
    private SkyLook levelSky(@NonNull Player player) {
        Level level = this.plugin.get(LevelsManager.class).getLoadedLevel(player.getWorld());
        return level == null ? this.lobby.getSky() : level.getLightShow().getBaseSkyLook();
    }

    @Nullable
    private LevelFog levelFog(@NonNull Player player) {
        Level level = this.plugin.get(LevelsManager.class).getLoadedLevel(player.getWorld());
        return level == null ? this.lobby.getFog() : level.getLightShow().getBaseFog();
    }

    /** Что игрок видит прямо сейчас (для /atmosphere debug). */
    @NonNull
    public String describe(@NonNull Player player) {
        UUID id = player.getUniqueId();
        Long at = this.overrideTick.get(id);
        Long skyAt = this.skyOverrideTick.get(id);
        LevelFog fog = at != null && this.tick - at <= 1 ? this.override.get(id) : this.levelFog(player);
        SkyLook sky = skyAt != null && this.tick - skyAt <= 1 ? this.skyOverride.get(id) : this.levelSky(player);
        return "fog=" + (fog == null ? "-" : fog.serialize()) + (at != null && this.tick - at <= 1 ? " (show)" : " (base)")
            + " sky=" + (sky == null ? "-" : sky.serialize()) + (skyAt != null && this.tick - skyAt <= 1 ? " (show)" : " (base)");
    }

    private void tick() {
        this.tick++;
        if (!this.enabled) return;
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            LevelFog want;
            Long at = this.overrideTick.get(id);
            if (at != null && this.tick - at <= 1) {
                want = this.override.get(id);
            } else {
                this.overrideTick.remove(id);
                this.override.remove(id);
                want = this.levelFog(player);
            }
            SkyLook sky;
            Long skyAt = this.skyOverrideTick.get(id);
            if (skyAt != null && this.tick - skyAt <= 1) {
                sky = this.skyOverride.get(id);
            } else {
                this.skyOverrideTick.remove(id);
                this.skyOverride.remove(id);
                sky = this.levelSky(player);
            }
            if (sky != null && sky.isEmpty()) sky = null;
            Object key = java.util.Arrays.asList(want == null ? NONE : want, sky == null ? NONE : sky);
            Long resend = this.resendAt.get(id);
            boolean force = resend != null && this.tick >= resend;
            if (force) this.resendAt.remove(id);
            if (!force && Objects.equals(this.sent.get(id), key)) continue;
            this.sent.put(id, key);
            FogVia.send(id, want, sky);
        }
    }

    private void scheduleResend(@NonNull Player player) {
        this.sent.remove(player.getUniqueId());
        this.resendAt.put(player.getUniqueId(), this.tick + RESEND_AFTER_WORLD_CHANGE_TICKS);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerJoinEvent event) {
        this.scheduleResend(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerChangedWorldEvent event) {
        this.scheduleResend(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerRespawnEvent event) {
        this.scheduleResend(event.getPlayer());
    }

    @EventHandler
    public void on(@NonNull PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        this.override.remove(id);
        this.overrideTick.remove(id);
        this.skyOverride.remove(id);
        this.skyOverrideTick.remove(id);
        this.sent.remove(id);
        this.resendAt.remove(id);
        FogVia.forget(id);
    }

    @Override
    public void disable() {
        this.task.cancel();
        if (this.enabled) {
            for (Player player : this.plugin.getServer().getOnlinePlayers()) FogVia.send(player.getUniqueId(), null, null);
        }
        HandlerList.unregisterAll(this);
    }
}
