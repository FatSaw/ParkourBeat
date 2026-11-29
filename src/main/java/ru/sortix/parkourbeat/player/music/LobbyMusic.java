package ru.sortix.parkourbeat.player.music;

import lombok.NonNull;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.ActivityManager;
import ru.sortix.parkourbeat.data.Settings;
import ru.sortix.parkourbeat.lifecycle.PluginManager;
import ru.sortix.parkourbeat.player.music.platform.MusicPackDispatcher;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ФОНОВАЯ МУЗЫКА В ЛОББИ.
 * <p>
 * Трек лежит в базовом ресурспаке ({@value #SOUND}) и играет по кругу, пока игрок в лобби
 * и не выключил музыку кнопкой в хотбаре. Ушёл на уровень, в редактор, смотреть забег -
 * трек останавливается; вернулся - начинается заново.
 * <p>
 * Категория звука та же, что у музыки уровней (AMusic): «Голос/речь». Ползунок «Музыка»
 * у многих стоит на нуле из-за музыки самой игры, а музыку уровней игроки и так слышат.
 * <p>
 * Пак игроку ставит прокси, и пока он качается и применяется, звук включать бесполезно:
 * клиент его ещё не знает, а применение пака обрывает всё, что играло. Поэтому трек
 * стартует после сообщения «пак загружен» (его пересылает прокси) с небольшой паузой,
 * а если сообщения нет - через полминуты после входа. После возвращения с уровня клиент
 * снимает пак уровня и тоже перезагружает ресурсы - трек ждёт несколько секунд.
 */
public final class LobbyMusic implements PluginManager, Listener {
    public static final String SOUND = "parkourbeat:music.lobby";
    private static final SoundCategory CATEGORY = SoundCategory.VOICE;
    /** Длина трека: по ней трек запускается заново. */
    private static final long TRACK_MILLIS = 280_000L;
    /** Если о паке так ничего и не пришло. */
    private static final long PACK_FALLBACK_MILLIS = 30_000L;
    /** Пауза после «пак загружен»: клиент ещё доделывает перезагрузку ресурсов. */
    private static final long AFTER_PACK_MILLIS = 2_500L;
    /** Пауза после прихода в лобби: снимается пак уровня, ресурсы перезагружаются. */
    private static final long AFTER_ENTER_MILLIS = 4_000L;
    /** Защита от частых нажатий кнопки. */
    private static final long TOGGLE_COOLDOWN_MILLIS = 600L;

    private final @NonNull ParkourBeat plugin;
    private final @NonNull NamespacedKey offKey;
    /** Когда трек был запущен у игрока. Нет записи - сейчас не играет. */
    private final Map<UUID, Long> playingSince = new ConcurrentHashMap<>();
    /** Раньше этого момента не начинать (пак ещё грузится, только пришёл в лобби). */
    private final Map<UUID, Long> notBefore = new ConcurrentHashMap<>();
    /** Пак применяется прямо сейчас: ждём сообщения о загрузке (или запасного срока). */
    private final Map<UUID, Long> packLoadingSince = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> wasInLobby = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastToggle = new ConcurrentHashMap<>();
    private final BukkitTask task;

    public LobbyMusic(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.offKey = new NamespacedKey(plugin, "lobby_music_off");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        MusicPackDispatcher.STATUS_LISTENER = this::onPackStatus;
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    public boolean isEnabled(@NonNull Player player) {
        return !player.getPersistentDataContainer().has(this.offKey, PersistentDataType.BYTE);
    }

    /** false - нажали слишком быстро после прошлого раза, ничего не поменялось. */
    public boolean toggle(@NonNull Player player) {
        long now = System.currentTimeMillis();
        Long last = this.lastToggle.get(player.getUniqueId());
        if (last != null && now - last < TOGGLE_COOLDOWN_MILLIS) return false;
        this.lastToggle.put(player.getUniqueId(), now);
        if (this.isEnabled(player)) {
            player.getPersistentDataContainer().set(this.offKey, PersistentDataType.BYTE, (byte) 1);
        } else {
            player.getPersistentDataContainer().remove(this.offKey);
        }
        this.update(player);
        return true;
    }

    private boolean inLobby(@NonNull Player player) {
        if (this.plugin.get(ActivityManager.class).getActivity(player) != null) return false;
        Location lobby = Settings.getLobbySpawn();
        return lobby != null && lobby.getWorld() != null && lobby.getWorld().equals(player.getWorld());
    }

    private void tick() {
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            try {
                this.update(player);
            } catch (Exception ignored) {
            }
        }
    }

    private void update(@NonNull Player player) {
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        boolean lobby = this.inLobby(player);
        if (lobby && !Boolean.TRUE.equals(this.wasInLobby.put(id, lobby))) {
            this.notBefore.merge(id, now + AFTER_ENTER_MILLIS, Math::max);
        } else if (!lobby) {
            this.wasInLobby.put(id, false);
        }

        Long loading = this.packLoadingSince.get(id);
        if (loading != null && now - loading >= PACK_FALLBACK_MILLIS) {
            this.packLoadingSince.remove(id);
            loading = null;
        }
        Long wait = this.notBefore.get(id);
        boolean ready = loading == null && (wait == null || now >= wait);

        boolean want = lobby && this.isEnabled(player);
        Long since = this.playingSince.get(id);
        if (!want) {
            if (since != null) {
                this.playingSince.remove(id);
                player.stopSound(SOUND, CATEGORY);
            }
            return;
        }
        if (!ready) return;
        if (since == null || now - since >= TRACK_MILLIS) {
            if (since != null) player.stopSound(SOUND, CATEGORY);
            player.playSound(player.getLocation(), SOUND, CATEGORY, 1.0F, 1.0F);
            this.playingSince.put(id, now);
        }
    }

    /** Статус ресурспака: от прокси (через MusicPackDispatcher) или от самого сервера. */
    private void onPackStatus(@NonNull UUID id, @NonNull String status) {
        long now = System.currentTimeMillis();
        switch (status) {
            case "ACCEPTED":
            case "DOWNLOADED":
                // Пак качается и сейчас применится - это оборвёт звук, начнём после.
                this.packLoadingSince.putIfAbsent(id, now);
                this.playingSince.remove(id);
                break;
            case "SUCCESSFUL":
            case "SUCCESSFULLY_LOADED":
            case "DECLINED":
            case "FAILED_DOWNLOAD":
            case "FAILED_RELOAD":
            case "INVALID_URL":
            case "DISCARDED":
                this.packLoadingSince.remove(id);
                this.playingSince.remove(id);
                this.notBefore.merge(id, now + AFTER_PACK_MILLIS, Math::max);
                break;
            default:
                break;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        // Базовый пак приходит при входе: ждём его загрузки (или запасного срока).
        this.packLoadingSince.put(id, System.currentTimeMillis());
        this.playingSince.remove(id);
        this.wasInLobby.remove(id);
    }

    @EventHandler
    public void on(@NonNull PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        this.playingSince.remove(id);
        this.notBefore.remove(id);
        this.packLoadingSince.remove(id);
        this.wasInLobby.remove(id);
        this.lastToggle.remove(id);
    }

    @Override
    public void disable() {
        this.task.cancel();
        if (MusicPackDispatcher.STATUS_LISTENER != null) MusicPackDispatcher.STATUS_LISTENER = null;
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            if (this.playingSince.remove(player.getUniqueId()) != null) player.stopSound(SOUND, CATEGORY);
        }
        HandlerList.unregisterAll(this);
    }
}
