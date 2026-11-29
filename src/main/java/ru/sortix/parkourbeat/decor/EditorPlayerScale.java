package ru.sortix.parkourbeat.decor;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v1_20_3to1_20_5.Protocol1_20_3To1_20_5;
import com.viaversion.viaversion.protocols.v1_20_3to1_20_5.data.Attributes1_20_5;
import com.viaversion.viaversion.protocols.v1_20_3to1_20_5.packet.ClientboundPackets1_20_5;
import lombok.NonNull;
import org.bukkit.World;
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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * РАЗМЕР ИГРОКОВ НА УРОВНЕ (атрибут scale).
 * <p>
 * Настройка уровня ({@code GameSettings#playerScale}): действует на всех в мире уровня,
 * то есть на игроков, на тест и на строителей в редакторе. Вне уровней размер обычный.
 * <p>
 * На ядре 1.16.5 такого атрибута нет, поэтому пакет атрибутов собирается сразу в
 * формате 1.20.5 и отдаётся ViaVersion дальше по цепочке. Хитбокс на сервере ставится
 * тот же ({@link ServerHitbox}), иначе сервер возвращал бы игрока там, где он по своему
 * размеру проходит. Античит (GrimAC) этот пакет не видит и считает игрока обычным,
 * поэтому на уровнях с другим размером он к игроку не применяется.
 * <p>
 * Пакет шлётся ТОЛЬКО когда нужен: размер поменяли, игрок зашёл в мир или возродился,
 * зритель только что увидел игрока (пакет появления игрока). Никакой периодической
 * пересылки: частые пакеты атрибутов сбивали предмет на курсоре в творческом меню.
 */
public class EditorPlayerScale implements PluginManager, Listener {
    public static final double MIN = 0.0625D;
    public static final double MAX = 16.0D;

    private final @NonNull ParkourBeat plugin;
    /** Что сейчас показано игроку (нет записи - обычный размер). */
    private final Map<UUID, Double> shown = new ConcurrentHashMap<>();
    private final BukkitTask task;
    private com.comphenix.protocol.events.PacketAdapter spawnListener;
    /** Исключение из античита, пока игрок не обычного размера. */
    private final Map<UUID, org.bukkit.permissions.PermissionAttachment> exempt = new ConcurrentHashMap<>();

    public EditorPlayerScale(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        // Редкая сверка: только чтобы снять размер у ушедших с уровня, если что-то пропустили.
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 100L, 100L);
        try {
            this.spawnListener = new com.comphenix.protocol.events.PacketAdapter(plugin,
                com.comphenix.protocol.events.ListenerPriority.MONITOR,
                com.comphenix.protocol.PacketType.Play.Server.NAMED_ENTITY_SPAWN) {
                @Override
                public void onPacketSending(com.comphenix.protocol.events.PacketEvent event) {
                    if (event.isCancelled() || event.isPlayerTemporary()) return;
                    Player viewer = event.getPlayer();
                    int entityId = event.getPacket().getIntegers().read(0);
                    EditorPlayerScale.this.plugin.getServer().getScheduler().runTask(EditorPlayerScale.this.plugin,
                        () -> EditorPlayerScale.this.onSpawn(viewer, entityId));
                }
            };
            com.comphenix.protocol.ProtocolLibrary.getProtocolManager().addPacketListener(this.spawnListener);
        } catch (Throwable t) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Player scale: spawn hook unavailable", t);
        }
    }

    /** Зритель только что увидел игрока: у клиента он появился с обычным размером. */
    private void onSpawn(@NonNull Player viewer, int entityId) {
        if (!viewer.isOnline()) return;
        for (Player target : viewer.getWorld().getPlayers()) {
            if (target.getEntityId() != entityId) continue;
            Double scale = this.shown.get(target.getUniqueId());
            if (scale != null) send(viewer, entityId, scale);
            return;
        }
    }

    /** Размер игроков на уровне этого мира (1 - вне уровня). */
    public double scaleOf(@NonNull World world) {
        try {
            Level level = this.plugin.get(LevelsManager.class).getLoadedLevel(world);
            if (level == null) return 1.0D;
            return clamp(level.getLevelSettings().getGameSettings().getPlayerScale());
        } catch (Exception e) {
            return 1.0D;
        }
    }

    public static double clamp(double scale) {
        if (Double.isNaN(scale) || scale <= 0) return 1.0D;
        return Math.max(MIN, Math.min(MAX, scale));
    }

    /** Поменяли размер на уровне - сразу всем в его мире. */
    public void refresh(@NonNull World world) {
        for (Player player : world.getPlayers()) this.apply(player, true);
    }

    private void tick() {
        for (Player player : this.plugin.getServer().getOnlinePlayers()) this.apply(player, false);
    }

    /**
     * Переслать размер игроку и всем в его мире, если он поменялся (или force).
     */
    private void apply(@NonNull Player player, boolean force) {
        double want = this.scaleOf(player.getWorld());
        boolean normal = Math.abs(want - 1.0D) < 1.0E-6;
        Double before = normal ? this.shown.remove(player.getUniqueId()) : this.shown.put(player.getUniqueId(), want);
        double was = before == null ? 1.0D : before;
        if (!force && Math.abs(was - want) < 1.0E-6) return;
        if (normal) {
            ServerHitbox.reset(player, this.plugin.getLogger());
        } else {
            ServerHitbox.apply(player, want, this.plugin.getLogger());
        }
        this.updateExempt(player, !normal);
        for (Player viewer : player.getWorld().getPlayers()) {
            if (viewer != player && !viewer.canSee(player)) continue;
            send(viewer, player.getEntityId(), want);
        }
    }

    private static void send(@NonNull Player viewer, int entityId, double scale) {
        try {
            UserConnection connection = Via.getManager().getConnectionManager().getConnectedClient(viewer.getUniqueId());
            if (connection == null || connection.getProtocolInfo() == null
                || connection.getProtocolInfo().getPipeline() == null
                || !connection.getProtocolInfo().getPipeline().contains(Protocol1_20_3To1_20_5.class)) return;
            PacketWrapper packet = PacketWrapper.create(ClientboundPackets1_20_5.UPDATE_ATTRIBUTES, connection);
            packet.write(Types.VAR_INT, entityId);
            packet.write(Types.VAR_INT, 1);
            packet.write(Types.VAR_INT, Attributes1_20_5.keyToId("generic.scale"));
            packet.write(Types.DOUBLE, scale);
            packet.write(Types.VAR_INT, 0);
            packet.scheduleSend(Protocol1_20_3To1_20_5.class);
        } catch (Throwable ignored) {
        }
    }

    /** Новый мир и возрождение пересоздают игрока у клиента: размер надо прислать заново. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerChangedWorldEvent event) {
        this.later(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerRespawnEvent event) {
        this.later(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerJoinEvent event) {
        this.later(event.getPlayer());
    }

    private void later(@NonNull Player player) {
        this.plugin.getServer().getScheduler().runTaskLater(this.plugin, () -> {
            if (!player.isOnline()) return;
            if (this.shown.remove(player.getUniqueId()) != null) {
                ServerHitbox.reset(player, this.plugin.getLogger());
                this.updateExempt(player, false);
            }
            this.apply(player, false);
        }, 5L);
    }

    /**
     * Конец тика, до пакетов движения следующего: ядро сбрасывает размер при смене позы,
     * ставим размер уровня обратно.
     */
    @EventHandler
    public void on(@NonNull com.destroystokyo.paper.event.server.ServerTickEndEvent event) {
        if (this.shown.isEmpty()) return;
        for (Map.Entry<UUID, Double> e : this.shown.entrySet()) {
            Player player = this.plugin.getServer().getPlayer(e.getKey());
            if (player != null && player.isOnline()) ServerHitbox.apply(player, e.getValue(), this.plugin.getLogger());
        }
    }

    private void updateExempt(@NonNull Player player, boolean on) {
        if (this.plugin.getServer().getPluginManager().getPlugin("GrimAC") == null) return;
        org.bukkit.permissions.PermissionAttachment current = this.exempt.get(player.getUniqueId());
        if (on && current == null) {
            this.exempt.put(player.getUniqueId(), player.addAttachment(this.plugin, "grim.exempt", true));
        } else if (!on && current != null) {
            this.exempt.remove(player.getUniqueId());
            try {
                player.removeAttachment(current);
            } catch (Exception ignored) {
            }
        }
    }

    @EventHandler
    public void on(@NonNull PlayerQuitEvent event) {
        this.shown.remove(event.getPlayer().getUniqueId());
        this.exempt.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void disable() {
        this.task.cancel();
        try {
            if (this.spawnListener != null) com.comphenix.protocol.ProtocolLibrary.getProtocolManager().removePacketListener(this.spawnListener);
        } catch (Throwable ignored) {
        }
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            this.updateExempt(player, false);
            if (this.shown.remove(player.getUniqueId()) == null) continue;
            ServerHitbox.reset(player, this.plugin.getLogger());
            for (Player viewer : player.getWorld().getPlayers()) send(viewer, player.getEntityId(), 1.0D);
        }
        HandlerList.unregisterAll(this);
    }
}
