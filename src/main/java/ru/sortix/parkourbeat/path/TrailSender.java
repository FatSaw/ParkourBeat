package ru.sortix.parkourbeat.path;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1;
import com.viaversion.viaversion.protocols.v26_1to26_2.Protocol26_1To26_2;
import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import javax.annotation.Nullable;

/**
 * Частица {@code minecraft:trail} для клиентов 26.2+.
 * <p>
 * Сервер 1.16 такой частицы не знает, поэтому пакет собирается сразу в формате 26.2
 * и вставляется в цепочку ViaVersion после перевода 26.1 → 26.2: дальше он идёт к
 * клиенту как есть. Формат (клиент 26.2, ClientboundLevelParticlesPacket):
 * boolean, boolean, double x y z, float разброс x y z, float скорость, int количество,
 * varint id частицы, затем данные trail: double цель x y z, int цвет, varint длительность.
 */
public final class TrailSender {
    /** id {@code minecraft:trail} в реестре 26.2 (если Via не подскажет свой). */
    private static final int TRAIL_ID_26_2 = 56;
    private static volatile int trailId = -1;

    private TrailSender() {
    }

    /** Соединение игрока, если ему можно слать trail; иначе null (тогда остаётся обычная пыль). */
    @Nullable
    public static UserConnection connection(@NonNull Player player) {
        try {
            if (Bukkit.getPluginManager().getPlugin("ViaVersion") == null) return null;
            UserConnection connection = Via.getAPI().getConnection(player.getUniqueId());
            if (connection == null
                || connection.getProtocolInfo().getClientState() != State.PLAY
                || !connection.getProtocolInfo().getPipeline().contains(Protocol26_1To26_2.class)) {
                return null;
            }
            return connection;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int trailId() {
        int id = trailId;
        if (id >= 0) return id;
        id = TRAIL_ID_26_2;
        try {
            int mapped = Protocol26_1To26_2.MAPPINGS.getParticleMappings().mappedId("trail");
            if (mapped >= 0) id = mapped;
        } catch (Throwable ignored) {
        }
        trailId = id;
        return id;
    }

    public static boolean send(@NonNull UserConnection connection,
                               double x, double y, double z,
                               double tx, double ty, double tz,
                               int rgb, int durationTicks) {
        try {
            PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_1.LEVEL_PARTICLES, connection);
            packet.write(Types.BOOLEAN, true);    // дальше обычного предела
            packet.write(Types.BOOLEAN, false);
            packet.write(Types.DOUBLE, x);
            packet.write(Types.DOUBLE, y);
            packet.write(Types.DOUBLE, z);
            packet.write(Types.FLOAT, 0.0F);
            packet.write(Types.FLOAT, 0.0F);
            packet.write(Types.FLOAT, 0.0F);
            packet.write(Types.FLOAT, 0.0F);
            packet.write(Types.INT, 1);
            packet.write(Types.VAR_INT, trailId());
            packet.write(Types.DOUBLE, tx);
            packet.write(Types.DOUBLE, ty);
            packet.write(Types.DOUBLE, tz);
            packet.write(Types.INT, rgb & 0xFFFFFF);
            packet.write(Types.VAR_INT, Math.max(1, durationTicks));
            packet.scheduleSend(Protocol26_1To26_2.class);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
