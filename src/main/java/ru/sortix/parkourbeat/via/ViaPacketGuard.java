package ru.sortix.parkourbeat.via;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.protocol.AbstractProtocol;
import com.viaversion.viaversion.api.protocol.Protocol;
import com.viaversion.viaversion.api.protocol.packet.PacketType;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMapping;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMappings;
import com.viaversion.viaversion.api.protocol.packet.provider.PacketTypeMap;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import lombok.NonNull;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * ЗАЩИТА ОТ КИКОВ НА ДАННЫХ СУЩНОСТЕЙ И ЧАСТИЦАХ.
 * <p>
 * Сервер 1.16.5, игроки 26.2: каждый пакет проходит через три десятка переводов ViaVersion.
 * Если какой-то перевод падает на странных данных (блок PB Blocks, частица без данных,
 * данные сущности под чужим номером), ViaVersion кидает исключение, и игрока выкидывает.
 * Здесь каждый шаг перевода для set_entity_data и level_particles обёрнут: ошибка - пакет
 * просто не уходит этому игроку (одна частица или одно обновление сущности), а не кик.
 * <p>
 * Первые случаи пишутся в консоль, чтобы было видно, какой пакет ломается.
 */
public final class ViaPacketGuard {
    private static final Set<String> ENTITY_DATA = Set.of("SET_ENTITY_DATA", "ENTITY_METADATA");
    private static final Set<String> PARTICLES = Set.of("LEVEL_PARTICLES", "SPAWN_PARTICLE");
    private static final AtomicInteger REPORTS = new AtomicInteger();

    private ViaPacketGuard() {
    }

    public static void install(@NonNull Logger logger) {
        int wrapped = 0;
        try {
            Field mappingsField = AbstractProtocol.class.getDeclaredField("clientboundMappings");
            mappingsField.setAccessible(true);
            for (Protocol<?, ?, ?, ?> protocol : Via.getManager().getProtocolManager().getProtocols()) {
                if (!(protocol instanceof AbstractProtocol) || protocol.getPacketTypesProvider() == null) continue;
                Map<State, ? extends PacketTypeMap<?>> types = protocol.getPacketTypesProvider().unmappedClientboundPacketTypes();
                PacketTypeMap<?> play = types == null ? null : types.get(State.PLAY);
                if (play == null) continue;
                PacketMappings mappings = (PacketMappings) mappingsField.get(protocol);
                if (mappings == null) continue;
                String step = protocol.getClass().getSimpleName();
                for (PacketType type : play.types()) {
                    String name = type.getName();
                    boolean entityData = ENTITY_DATA.contains(name);
                    if (!entityData && !PARTICLES.contains(name)) continue;
                    PacketMapping mapping = mappings.mappedPacket(State.PLAY, type.getId());
                    if (mapping == null || mapping.handler() == null || mapping.handler() instanceof Guard) continue;
                    mapping.setHandler(new Guard(unwrapOld(mapping.handler()), step + " " + name, logger));
                    wrapped++;
                }
            }
            logger.info("ViaVersion: защита от киков на данных сущностей и частицах включена (" + wrapped + " шагов)");
        } catch (Throwable t) {
            logger.warning("ViaVersion: защита от киков не включилась (" + t + ")");
        }
    }

    /**
     * Обёртка от прошлой копии плагина (до перезагрузки через PlugMan) - другой класс с тем же
     * именем: снимаем её, чтобы не оборачивать обёртку и не держать старую копию в памяти.
     */
    private static PacketHandler unwrapOld(PacketHandler handler) {
        try {
            while (handler != null && handler.getClass().getName().equals(Guard.class.getName())) {
                Field inner = handler.getClass().getDeclaredField("inner");
                inner.setAccessible(true);
                handler = (PacketHandler) inner.get(handler);
            }
        } catch (Throwable ignored) {
        }
        return handler;
    }

    private static final class Guard implements PacketHandler {
        private final PacketHandler inner;
        private final String where;
        private final Logger logger;

        Guard(PacketHandler inner, String where, Logger logger) {
            this.inner = inner;
            this.where = where;
            this.logger = logger;
        }

        @Override
        public void handle(PacketWrapper wrapper) {
            try {
                this.inner.handle(wrapper);
            } catch (Exception e) {
                report(this.logger, this.where + ": перевод упал (" + e + "), пакет не отправлен вместо кика");
                wrapper.cancel();
            }
        }
    }

    private static void report(Logger logger, String message) {
        int n = REPORTS.incrementAndGet();
        if (n <= 20) logger.warning(message + (n == 20 ? " (дальше молчу)" : ""));
    }
}
