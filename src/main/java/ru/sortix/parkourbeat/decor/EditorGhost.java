package ru.sortix.parkourbeat.decor;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.wrappers.EnumWrappers;
import com.comphenix.protocol.wrappers.PlayerInfoData;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import com.comphenix.protocol.wrappers.WrappedDataWatcher;
import com.comphenix.protocol.wrappers.WrappedGameProfile;
import com.comphenix.protocol.wrappers.WrappedSignedProperty;
import com.comphenix.protocol.wrappers.WrappedWatchableObject;
import com.destroystokyo.paper.profile.ProfileProperty;
import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.lifecycle.PluginManager;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ПРИЗРАК НА ТОЧКЕ СПАВНА В РЕДАКТОРЕ.
 * <p>
 * Строитель видит на спавне уровня полупрозрачного себя - там и так, куда смотря,
 * появится игрок. Это игрок-NPC только у клиента строителя (пакеты ProtocolLib):
 * невидимый, но в одной команде (scoreboard team) со строителем, а невидимых
 * союзников клиент рисует полупрозрачными. Сдвинул спавн - призрак переходит туда же.
 * <p>
 * Выключается в меню редактора или командой {@code /decor ghost}.
 */
public class EditorGhost implements PluginManager, Listener {
    private static final int SKIN_LAYERS_INDEX = 16; // 1.16.5
    private static final byte INVISIBLE = 0x20;
    private static final int TEAM_SEE_FRIENDLY_INVISIBLE = 0x02;

    private static final class Ghost {
        final int entityId = ThreadLocalRandom.current().nextInt(50_000_000, 60_000_000);
        final UUID uuid = UUID.randomUUID();
        final String name = "pbg" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x100000, 0xFFFFFF));
        final String team = "pbghost" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xFFFF));
        World world;
        Location at;
        boolean teamSent;
    }

    private final @NonNull ParkourBeat plugin;
    private final Map<UUID, Ghost> ghosts = new ConcurrentHashMap<>();
    private final BukkitTask task;

    public EditorGhost(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 40L, 10L);
    }

    private void tick() {
        DecorManager decor = this.plugin.get(DecorManager.class);
        for (Player player : Bukkit.getOnlinePlayers()) {
            World world = player.getWorld();
            boolean want = decor.isBuilder(player, world);
            Ghost ghost = this.ghosts.get(player.getUniqueId());
            if (!want) {
                if (ghost != null) this.hide(player);
                continue;
            }
            Level level = decor.levelOf(world);
            if (level == null) continue;
            Location spawn = level.getSpawn().clone();
            spawn.setWorld(world);
            if (ghost != null && ghost.world != world) {
                this.ghosts.remove(player.getUniqueId());
                ghost = null;
            }
            if (ghost == null) {
                ghost = new Ghost();
                ghost.world = world;
                this.show(player, ghost, spawn);
                this.ghosts.put(player.getUniqueId(), ghost);
            } else if (!same(ghost.at, spawn)) {
                this.move(player, ghost, spawn);
            }
        }
    }

    private static boolean same(Location a, Location b) {
        return a != null && a.getX() == b.getX() && a.getY() == b.getY() && a.getZ() == b.getZ()
            && a.getYaw() == b.getYaw() && a.getPitch() == b.getPitch();
    }

    private void show(@NonNull Player viewer, @NonNull Ghost ghost, @NonNull Location at) {
        ghost.at = at.clone();
        try {
            ProtocolManager pm = ProtocolLibrary.getProtocolManager();
            WrappedGameProfile profile = new WrappedGameProfile(ghost.uuid, ghost.name);
            for (ProfileProperty property : viewer.getPlayerProfile().getProperties()) {
                if (property.getName().equals("textures")) {
                    profile.getProperties().put("textures",
                        new WrappedSignedProperty("textures", property.getValue(), property.getSignature()));
                }
            }
            PacketContainer info = pm.createPacket(PacketType.Play.Server.PLAYER_INFO);
            info.getPlayerInfoAction().write(0, EnumWrappers.PlayerInfoAction.ADD_PLAYER);
            info.getPlayerInfoDataLists().write(0, Collections.singletonList(
                new PlayerInfoData(profile, 0, EnumWrappers.NativeGameMode.SURVIVAL, WrappedChatComponent.fromText(""))));
            pm.sendServerPacket(viewer, info);

            // Команда: строитель и призрак - «союзники», невидимый союзник виден полупрозрачным.
            try {
                PacketContainer team = pm.createPacket(PacketType.Play.Server.SCOREBOARD_TEAM);
                team.getStrings().write(0, ghost.team);
                team.getIntegers().write(0, 0); // создать
                team.getIntegers().write(1, TEAM_SEE_FRIENDLY_INVISIBLE);
                team.getStrings().write(1, "never");
                team.getStrings().write(2, "never");
                team.getSpecificModifier(Collection.class).write(0, Arrays.asList(ghost.name, viewer.getName()));
                pm.sendServerPacket(viewer, team);
                ghost.teamSent = true;
            } catch (Throwable t) {
                ghost.teamSent = false;
            }

            PacketContainer spawn = pm.createPacket(PacketType.Play.Server.NAMED_ENTITY_SPAWN);
            spawn.getIntegers().write(0, ghost.entityId);
            spawn.getUUIDs().write(0, ghost.uuid);
            spawn.getDoubles().write(0, at.getX()).write(1, at.getY()).write(2, at.getZ());
            spawn.getBytes().write(0, angle(at.getYaw())).write(1, angle(at.getPitch()));
            pm.sendServerPacket(viewer, spawn);

            this.sendHead(viewer, ghost, at);

            PacketContainer metadata = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
            metadata.getIntegers().write(0, ghost.entityId);
            List<WrappedWatchableObject> values = new ArrayList<>();
            // Без команды невидимый призрак был бы не виден вовсе - тогда пусть будет обычным.
            values.add(new WrappedWatchableObject(new WrappedDataWatcher.WrappedDataWatcherObject(0,
                WrappedDataWatcher.Registry.get(Byte.class)), ghost.teamSent ? INVISIBLE : (byte) 0));
            values.add(new WrappedWatchableObject(new WrappedDataWatcher.WrappedDataWatcherObject(SKIN_LAYERS_INDEX,
                WrappedDataWatcher.Registry.get(Byte.class)), (byte) 0x7F));
            metadata.getWatchableCollectionModifier().write(0, values);
            pm.sendServerPacket(viewer, metadata);

            // Из таба - убрать (скин у сущности остаётся).
            this.plugin.getServer().getScheduler().runTaskLater(this.plugin, () -> {
                if (!viewer.isOnline()) return;
                try {
                    PacketContainer remove = pm.createPacket(PacketType.Play.Server.PLAYER_INFO);
                    remove.getPlayerInfoAction().write(0, EnumWrappers.PlayerInfoAction.REMOVE_PLAYER);
                    remove.getPlayerInfoDataLists().write(0, Collections.singletonList(
                        new PlayerInfoData(profile, 0, EnumWrappers.NativeGameMode.SURVIVAL, WrappedChatComponent.fromText(""))));
                    pm.sendServerPacket(viewer, remove);
                } catch (Throwable ignored) {
                }
            }, 20L);
        } catch (Throwable t) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Editor ghost show failed", t);
        }
    }

    private void move(@NonNull Player viewer, @NonNull Ghost ghost, @NonNull Location at) {
        ghost.at = at.clone();
        try {
            ProtocolManager pm = ProtocolLibrary.getProtocolManager();
            PacketContainer teleport = pm.createPacket(PacketType.Play.Server.ENTITY_TELEPORT);
            teleport.getIntegers().write(0, ghost.entityId);
            teleport.getDoubles().write(0, at.getX()).write(1, at.getY()).write(2, at.getZ());
            teleport.getBytes().write(0, angle(at.getYaw())).write(1, angle(at.getPitch()));
            pm.sendServerPacket(viewer, teleport);
            this.sendHead(viewer, ghost, at);
        } catch (Throwable t) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Editor ghost move failed", t);
        }
    }

    private void sendHead(@NonNull Player viewer, @NonNull Ghost ghost, @NonNull Location at) throws Exception {
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        PacketContainer head = pm.createPacket(PacketType.Play.Server.ENTITY_HEAD_ROTATION);
        head.getIntegers().write(0, ghost.entityId);
        head.getBytes().write(0, angle(at.getYaw()));
        pm.sendServerPacket(viewer, head);
    }

    /** Убрать призрака у строителя (вышел из редактора, выключил). */
    public void hide(@NonNull Player viewer) {
        Ghost ghost = this.ghosts.remove(viewer.getUniqueId());
        if (ghost == null) return;
        try {
            ProtocolManager pm = ProtocolLibrary.getProtocolManager();
            PacketContainer destroy = pm.createPacket(PacketType.Play.Server.ENTITY_DESTROY);
            try {
                destroy.getIntLists().write(0, Collections.singletonList(ghost.entityId));
            } catch (Throwable t) {
                destroy.getIntegerArrays().write(0, new int[]{ghost.entityId});
            }
            pm.sendServerPacket(viewer, destroy);
            if (ghost.teamSent) {
                PacketContainer team = pm.createPacket(PacketType.Play.Server.SCOREBOARD_TEAM);
                team.getStrings().write(0, ghost.team);
                team.getIntegers().write(0, 1); // удалить
                pm.sendServerPacket(viewer, team);
            }
        } catch (Throwable ignored) {
        }
    }

    private static byte angle(float degrees) {
        return (byte) Math.floor(degrees * 256.0F / 360.0F);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerChangedWorldEvent event) {
        // Клиент уже стёр сущность вместе со старым миром; команду убираем сами.
        this.hide(event.getPlayer());
    }

    @EventHandler
    public void on(@NonNull PlayerQuitEvent event) {
        this.ghosts.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void disable() {
        this.task.cancel();
        HandlerList.unregisterAll(this);
        for (Player player : Bukkit.getOnlinePlayers()) this.hide(player);
    }
}
