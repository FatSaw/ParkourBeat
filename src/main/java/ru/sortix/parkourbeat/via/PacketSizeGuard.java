package ru.sortix.parkourbeat.via;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.Protocol;
import com.viaversion.viaversion.api.protocol.packet.PacketType;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.packet.provider.PacketTypeMap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * КИКИ «length wider than 21-bit» И «level_particles ... bytes extra».
 * <p>
 * Клиент принимает кадр не длиннее 2 МБ (длина кадра пишется в 3 байта). Если сервер
 * отправил пакет, который даже сжатым больше 2 МБ, клиент рвёт соединение с этой ошибкой.
 * Здесь видно каждый исходящий пакет уже после перевода ViaVersion:
 * <ul>
 *     <li>пакет, который точно не влезет в кадр, не отправляется (вместо кика игрок
 *     просто не получит этот пакет) и пишется в консоль: что это за пакет и сколько весит;</li>
 *     <li>очень большие пакеты (от 512 КБ) тоже пишутся в консоль, чтобы найти виновника;</li>
 *     <li>пакет частиц проверяется уже в формате клиента: лишние байты в конце отрезаются,
 *     нечитаемый пакет не отправляется.</li>
 * </ul>
 */
public final class PacketSizeGuard implements Listener {
    private static final String NAME = "pb-size-guard";
    /** Больше этого клиент не примет: 3 байта varint = 21 бит. */
    private static final int FRAME_LIMIT = (1 << 21) - 1;
    private static final int WARN_SIZE = 512 * 1024;
    private static final AtomicInteger REPORTS = new AtomicInteger();

    private final Logger logger;

    private PacketSizeGuard(@NonNull Logger logger) {
        this.logger = logger;
    }

    public static void install(@NonNull Plugin plugin) {
        PacketSizeGuard guard = new PacketSizeGuard(plugin.getLogger());
        Bukkit.getPluginManager().registerEvents(guard, plugin);
        for (Player player : Bukkit.getOnlinePlayers()) guard.inject(player);
        plugin.getLogger().info("Защита от слишком больших пакетов включена");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerJoinEvent event) {
        this.inject(event.getPlayer());
    }

    private void inject(@NonNull Player player) {
        try {
            UserConnection connection = Via.getAPI().getConnection(player.getUniqueId());
            if (connection == null || connection.getChannel() == null) return;
            Channel channel = connection.getChannel();
            channel.eventLoop().execute(() -> {
                ChannelPipeline pipeline = channel.pipeline();
                Handler handler = new Handler(this.logger, connection, player.getName(), player.getUniqueId());
                // После перезагрузки плагина (PlugMan) в соединении остаётся обработчик старой
                // копии плагина со старыми данными: заменяем его на свой.
                if (pipeline.get(NAME) != null) {
                    pipeline.replace(NAME, NAME, handler);
                    return;
                }
                String via = Via.getManager().getInjector().getEncoderName();
                String anchor = pipeline.get(via) != null ? via : "encoder";
                if (pipeline.get(anchor) == null) return;
                // Перед кодировщиком ViaVersion в списке = после него по пути наружу.
                pipeline.addBefore(anchor, NAME, handler);
            });
        } catch (Throwable t) {
            this.logger.warning("Защита от больших пакетов не встала для " + player.getName() + " (" + t + ")");
        }
    }

    private static final class Handler extends ChannelOutboundHandlerAdapter {
        private final Logger logger;
        private final UserConnection connection;
        private final String player;
        private final java.util.UUID playerId;

        Handler(Logger logger, UserConnection connection, String player, java.util.UUID playerId) {
            this.logger = logger;
            this.connection = connection;
            this.player = player;
            this.playerId = playerId;
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (!(msg instanceof ByteBuf original) || !original.isReadable()) {
                ctx.write(msg, promise);
                return;
            }
            boolean compressedNow = compressedHere(ctx.pipeline());
            ByteBuf buf = original;
            if (!compressedNow) {
                ByteBuf lit = this.patchLight(original);
                if (lit != null) {
                    original.release();
                    msg = buf = original = lit;
                }
            }
            if (!compressedNow && this.particlesId() >= 0) {
                buf = this.checkParticles(original);
                if (buf == null) {
                    original.release();
                    promise.setSuccess();
                    return;
                }
                if (buf != original) {
                    original.release();
                    msg = buf;
                }
            }
            if (buf.readableBytes() < WARN_SIZE) {
                ctx.write(msg, promise);
                return;
            }
            int size = buf.readableBytes();
            boolean compressed = compressedNow;
            int id = -1;
            int frame;
            try {
                if (compressed) {
                    frame = size;
                    id = compressedPacketId(buf);
                } else {
                    id = readVarInt(buf, buf.readerIndex());
                    // Сжатый размер нужен только когда пакет и так за пределом кадра.
                    frame = size > FRAME_LIMIT ? deflatedSize(buf) : size;
                }
            } catch (Exception e) {
                frame = size;
            }
            String what = this.packetName(id) + " (id " + id + ")";
            if (frame > FRAME_LIMIT) {
                report(this.logger, "Игроку " + this.player + " не отправлен пакет " + what + ": " + kb(size)
                    + (compressed ? "" : ", сжатый около " + kb(frame)) + ". Клиент принимает до 2048 КБ, иначе кик length wider than 21-bit");
                buf.release();
                promise.setSuccess();
                return;
            }
            report(this.logger, "Большой пакет игроку " + this.player + ": " + what + ", " + kb(size) + (compressed ? " сжатый" : ""));
            ctx.write(msg, promise);
        }

        /** Сжатие ("compress") стоит ближе к выходу, чем мы: значит, пакет к нам приходит ещё несжатым. */
        private static boolean compressedHere(ChannelPipeline pipeline) {
            List<String> names = pipeline.names();
            int compress = names.indexOf("compress");
            int self = names.indexOf(NAME);
            return compress >= 0 && self >= 0 && compress > self;
        }

        /** Последний шаг перевода (без базовых протоколов): его выход и есть формат клиента. */
        private Protocol<?, ?, ?, ?> lastStep() {
            Protocol<?, ?, ?, ?> last = null;
            // Список шагов в порядке прохождения пакета к клиенту: последний - ближе всех к клиенту.
            for (Protocol<?, ?, ?, ?> protocol : this.connection.getProtocolInfo().getPipeline()
                .pipes(null, false, com.viaversion.viaversion.api.protocol.packet.Direction.CLIENTBOUND)) {
                if (!protocol.isBaseProtocol()) last = protocol;
            }
            return last;
        }

        private int chunkId = -2, lightId = -2;

        /** //setlight: свет в пакетах чанка и обновления света (см. LightPatcher). */
        private ByteBuf patchLight(ByteBuf buf) {
            java.util.List<ru.sortix.parkourbeat.light.LightZone> zones =
                ru.sortix.parkourbeat.light.LightZones.zonesFor(this.playerId);
            if (zones.isEmpty()) return null;
            if (this.chunkId == -2) this.resolveLightIds();
            if (this.chunkId < 0) return null;
            int id = readVarInt(buf, buf.readerIndex());
            if (id != this.chunkId && id != this.lightId) return null;
            try {
                return ru.sortix.parkourbeat.light.LightPatcher.patch(buf, id == this.chunkId, zones);
            } catch (Throwable t) {
                report(this.logger, "Свет для " + this.player + " не поправлен (" + t + "), ушёл обычный");
                return null;
            }
        }

        private void resolveLightIds() {
            try {
                // Карты высот без NBT - с 1.21.5; формат известен до 26.3.
                com.viaversion.viaversion.api.protocol.version.ProtocolVersion version =
                    this.connection.getProtocolInfo().protocolVersion();
                if (version.olderThan(com.viaversion.viaversion.api.protocol.version.ProtocolVersion.v1_21_5)
                    || version.newerThan(com.viaversion.viaversion.api.protocol.version.ProtocolVersion.v26_3)) {
                    this.chunkId = this.lightId = -1;
                    return;
                }
                Protocol<?, ?, ?, ?> last = this.lastStep();
                Map<State, ? extends PacketTypeMap<?>> types = last == null ? null : last.getPacketTypesProvider().mappedClientboundPacketTypes();
                PacketTypeMap<?> play = types == null ? null : types.get(State.PLAY);
                PacketType chunk = play == null ? null : play.typeByName("LEVEL_CHUNK_WITH_LIGHT");
                PacketType light = play == null ? null : play.typeByName("LIGHT_UPDATE");
                if (chunk == null || light == null) return; // цепочка ещё не собрана, попробуем позже
                this.chunkId = chunk.getId();
                this.lightId = light.getId();
            } catch (Throwable t) {
                this.chunkId = this.lightId = -1;
            }
        }

        private int particlesId = -2;
        private Protocol<?, ?, ?, ?> particlesStep;
        private boolean particlesFirst;

        /** id пакета частиц у этого клиента (или -1, если версия без перевода). */
        private int particlesId() {
            if (this.particlesId != -2) return this.particlesId;
            int id = -1;
            try {
                Protocol<?, ?, ?, ?> last = this.lastStep();
                Map<State, ? extends PacketTypeMap<?>> types = last == null ? null : last.getPacketTypesProvider().mappedClientboundPacketTypes();
                PacketTypeMap<?> play = types == null ? null : types.get(State.PLAY);
                PacketType type = play == null ? null : play.typeByName("LEVEL_PARTICLES");
                // Порядок полей известен для 1.21.4 - 26.3; в других версиях пакет не трогаем.
                com.viaversion.viaversion.api.protocol.version.ProtocolVersion version =
                    this.connection.getProtocolInfo().protocolVersion();
                boolean known = version.newerThanOrEqualTo(com.viaversion.viaversion.api.protocol.version.ProtocolVersion.v1_21_4)
                    && version.olderThanOrEqualTo(com.viaversion.viaversion.api.protocol.version.ProtocolVersion.v26_3);
                if (known && type != null && last.mappedTypes() != null && last.mappedTypes().particle() != null) {
                    id = type.getId();
                    this.particlesStep = last;
                    this.particlesFirst = version.newerThanOrEqualTo(com.viaversion.viaversion.api.protocol.version.ProtocolVersion.v26_3);
                }
            } catch (Throwable ignored) {
            }
            // Пока цепочка не собрана (вход), не запоминаем «нет перевода».
            if (id >= 0) this.particlesId = id;
            return id;
        }

        /**
         * Пакет частиц в формате клиента 26.x: заголовок, частица, и больше ничего.
         * Лишние байты в конце клиент не прощает («found N bytes extra»), поэтому они
         * отрезаются; частицу, которую не прочитать, лучше не отправлять совсем.
         * @return что отправить (тот же буфер, обрезанный, или null - не отправлять)
         */
        private ByteBuf checkParticles(ByteBuf buf) {
            int start = buf.readerIndex();
            int packetId = readVarInt(buf, start);
            if (packetId != this.particlesId()) return buf;
            ByteBuf view = buf.duplicate();
            try {
                readVarIntAndSkip(view);
                com.viaversion.viaversion.api.minecraft.Particle particle;
                if (this.particlesFirst) {
                    // 26.3: частица, 2 boolean, 3 double, 6 float, varint количество, varint разброс.
                    particle = this.particlesStep.mappedTypes().particle().read(view);
                    view.skipBytes(2 + 3 * 8 + 6 * 4);
                    readVarIntAndSkip(view);
                    readVarIntAndSkip(view);
                } else {
                    // 1.21.4 - 26.2: 2 boolean, 3 double, 4 float, int, потом частица.
                    view.skipBytes(2 + 3 * 8 + 4 * 4 + 4);
                    particle = this.particlesStep.mappedTypes().particle().read(view);
                }
                int extra = view.readableBytes();
                if (extra == 0) return buf;
                report(this.logger, "Частица " + particle.id() + " игроку " + this.player + ": лишние " + extra
                    + " байт в конце пакета, отрезаны (иначе кик found " + extra + " bytes extra)");
                return buf.retainedSlice(start, view.readerIndex() - start);
            } catch (Throwable t) {
                report(this.logger, "Пакет частиц игроку " + this.player + " не читается (" + t + "), не отправлен вместо кика");
                return null;
            }
        }

        private String packetName(int id) {
            try {
                Protocol<?, ?, ?, ?> last = this.lastStep();
                if (last == null) return "?";
                Map<State, ? extends PacketTypeMap<?>> types = last.getPacketTypesProvider().mappedClientboundPacketTypes();
                PacketTypeMap<?> play = types == null ? null : types.get(State.PLAY);
                PacketType type = play == null ? null : play.typeById(id);
                return type == null ? "?" : type.getName();
            } catch (Throwable t) {
                return "?";
            }
        }
    }

    private static void readVarIntAndSkip(ByteBuf buf) {
        for (int i = 0; i < 5; i++) {
            if ((buf.readByte() & 0x80) == 0) return;
        }
    }

    private static int compressedPacketId(ByteBuf buf) throws DataFormatException {
        int index = buf.readerIndex();
        int dataLength = readVarInt(buf, index);
        int headerLength = varIntLength(dataLength);
        if (dataLength == 0) return readVarInt(buf, index + headerLength);
        byte[] head = new byte[Math.min(64, buf.readableBytes() - headerLength)];
        buf.getBytes(index + headerLength, head);
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(head);
            byte[] out = new byte[5];
            int n = inflater.inflate(out);
            int value = 0;
            for (int i = 0; i < n; i++) {
                value |= (out[i] & 0x7F) << (7 * i);
                if ((out[i] & 0x80) == 0) return value;
            }
            return -1;
        } finally {
            inflater.end();
        }
    }

    private static int deflatedSize(ByteBuf buf) {
        byte[] data = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), data);
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
        try {
            deflater.setInput(data);
            deflater.finish();
            byte[] out = new byte[65536];
            int total = 0;
            while (!deflater.finished()) total += deflater.deflate(out);
            return total + 5;
        } finally {
            deflater.end();
        }
    }

    private static int readVarInt(ByteBuf buf, int index) {
        int value = 0;
        for (int i = 0; i < 5; i++) {
            byte b = buf.getByte(index + i);
            value |= (b & 0x7F) << (7 * i);
            if ((b & 0x80) == 0) return value;
        }
        return -1;
    }

    private static int varIntLength(int value) {
        int n = 1;
        while ((value & ~0x7F) != 0) {
            value >>>= 7;
            n++;
        }
        return n;
    }

    private static String kb(int bytes) {
        return (bytes / 1024) + " КБ";
    }

    private static void report(Logger logger, String message) {
        int n = REPORTS.incrementAndGet();
        if (n <= 50) logger.warning(message + (n == 50 ? " (дальше молчу)" : ""));
    }
}
