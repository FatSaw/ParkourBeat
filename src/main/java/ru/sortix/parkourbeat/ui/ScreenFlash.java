package ru.sortix.parkourbeat.ui;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v1_21_11to26_1.Protocol1_21_11To26_1;
import com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1;
import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.Duration;

/**
 * ВСПЫШКА НА ВЕСЬ ЭКРАН.
 * <p>
 * В шрифте ресурспака символ {@link #GLYPH} - огромный белый прямоугольник (см.
 * build_fog.py: высота 512, середина ровно в центре экрана). Показанный заголовком
 * (title, масштаб 4) он закрывает любой экран. Цвет - это цвет текста, поэтому подходит
 * любой: белый, чёрный, любой из палитры. Появление и исчезновение - родные
 * fade in / fade out заголовка, клиент сам их плавно рисует.
 * <p>
 * Клиентам 26.x заголовок уходит готовым пакетом через ViaVersion: так у текста можно
 * убрать тень. С тенью белая вспышка на затухании темнела бы в серую.
 */
public final class ScreenFlash {
    public static final char GLYPH = '';

    /** До какого момента (System.currentTimeMillis) у игрока идёт вспышка. */
    private static final java.util.Map<java.util.UUID, Long> ACTIVE_UNTIL = new java.util.concurrent.ConcurrentHashMap<>();

    private ScreenFlash() {
    }

    /**
     * Идёт ли сейчас у игрока вспышка. Заголовок на экране один, поэтому всё, что
     * показывается заголовком во время игры (очки за прыжок), на это время уступает.
     */
    /** Вспышка стёрта с экрана (например, на старте забега). */
    public static void forget(@NonNull Player player) {
        ACTIVE_UNTIL.remove(player.getUniqueId());
    }

    public static boolean isActive(@NonNull Player player) {
        Long until = ACTIVE_UNTIL.get(player.getUniqueId());
        if (until == null) return false;
        if (System.currentTimeMillis() < until) return true;
        ACTIVE_UNTIL.remove(player.getUniqueId(), until);
        return false;
    }

    public static void show(@NonNull Player player, int rgb, int inMillis, int holdMillis, int outMillis) {
        int in = ticks(inMillis);
        int hold = ticks(holdMillis);
        int out = ticks(outMillis);
        if (in + hold + out <= 0) hold = 1;
        ACTIVE_UNTIL.put(player.getUniqueId(), System.currentTimeMillis() + (in + hold + out) * 50L);
        if (sendVia(player, rgb, in, hold, out)) return;
        player.showTitle(Title.title(
            Component.text(String.valueOf(GLYPH)).color(TextColor.color(rgb & 0xFFFFFF)),
            Component.empty(),
            Title.Times.of(Duration.ofMillis(in * 50L), Duration.ofMillis(hold * 50L), Duration.ofMillis(out * 50L))));
    }

    private static int ticks(int millis) {
        return Math.max(0, Math.round(millis / 50.0F));
    }

    private static boolean sendVia(@NonNull Player player, int rgb, int in, int hold, int out) {
        try {
            if (Bukkit.getPluginManager().getPlugin("ViaVersion") == null) return false;
            UserConnection connection = Via.getAPI().getConnection(player.getUniqueId());
            if (connection == null
                || connection.getProtocolInfo().getClientState() != State.PLAY
                || !connection.getProtocolInfo().getPipeline().contains(Protocol1_21_11To26_1.class)) {
                return false;
            }

            PacketWrapper times = PacketWrapper.create(ClientboundPackets26_1.SET_TITLES_ANIMATION, connection);
            times.write(Types.INT, in);
            times.write(Types.INT, hold);
            times.write(Types.INT, out);
            times.scheduleSend(Protocol1_21_11To26_1.class);

            CompoundTag empty = new CompoundTag();
            empty.putString("text", "");
            PacketWrapper subtitle = PacketWrapper.create(ClientboundPackets26_1.SET_SUBTITLE_TEXT, connection);
            subtitle.write(Types.TAG, empty);
            subtitle.scheduleSend(Protocol1_21_11To26_1.class);

            PacketWrapper title = PacketWrapper.create(ClientboundPackets26_1.SET_TITLE_TEXT, connection);
            title.write(Types.TAG, component(rgb));
            title.scheduleSend(Protocol1_21_11To26_1.class);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Текст вспышки: символ-прямоугольник нужного цвета и без тени. */
    @NonNull
    public static CompoundTag component(int rgb) {
        CompoundTag tag = new CompoundTag();
        tag.putString("text", String.valueOf(GLYPH));
        tag.putString("color", String.format("#%06X", rgb & 0xFFFFFF));
        tag.putInt("shadow_color", 0);
        return tag;
    }
}
