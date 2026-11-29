package ru.sortix.parkourbeat.fog;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.FloatTag;
import com.viaversion.nbt.tag.IntTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.nbt.tag.Tag;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.RegistryEntry;
import com.viaversion.viaversion.api.protocol.AbstractProtocol;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMapping;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMappings;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v1_21_11to26_1.Protocol1_21_11To26_1;
import com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1;
import com.viaversion.viaversion.protocols.v1_21_9to1_21_11.packet.ClientboundPackets1_21_11;
import com.viaversion.viaversion.protocols.v26_1to26_2.Protocol26_1To26_2;
import com.viaversion.viaversion.rewriter.RegistryDataRewriter;
import lombok.NonNull;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ТУМАН ДЛЯ КЛИЕНТА 26.2 С СЕРВЕРА 1.16.
 * <p>
 * В 26.x туман задаётся атрибутами окружения, а атрибуты могут меняться по «часам мира»
 * через таймлайны. Сервер шлёт время каждых часов отдельно, и время можно заморозить.
 * Поэтому при входе в список часов добавляются шесть своих, на каждые - свой таймлайн, а
 * значения тумана передаются как время этих часов:
 * <pre>
 *   pb_fog_on     0 - туман выключен, 1 - цвет тумана сброшен в чёрный (дальше его складывают)
 *   pb_fog_r/g/b  0..255 - прибавка к красному, зелёному, синему
 *   pb_fog_start  0..4096 - начало тумана (берётся наибольшее из своего и этого)
 *   pb_fog_end    100000 - конец: конец тумана = 100000 - время (берётся наименьшее)
 * </pre>
 * Время 0 у всех часов - «тумана нет», ничего не меняется. Таймлайны подключены ко всем
 * типам измерений, поэтому работает в любом мире.
 * <p>
 * ViaVersion переводит пакет времени 1.16 в новый формат на шаге 1.21.11 -> 26.1, туда
 * же к нему дописываются наши часы. Отдельно, когда туман меняется, шлётся пакет только
 * с нашими часами.
 */
public final class FogVia {
    private static final String NS = "parkourbeat:";
    /**
     * Порядок важен: в таком порядке таймлайны стоят у измерения и так же применяются.
     * Небо красит и горизонт (цвет тумана), а туман идёт после и перекрывает его.
     */
    static final String[] CLOCKS = {
        "pb_sky_on", "pb_sky_r", "pb_sky_g", "pb_sky_b",
        "pb_sunset_on", "pb_sunset_a", "pb_sunset_r", "pb_sunset_g", "pb_sunset_b",
        "pb_sun_on", "pb_sun_angle", "pb_moon_on", "pb_moon_angle",
        "pb_fog_on", "pb_fog_r", "pb_fog_g", "pb_fog_b", "pb_fog_start", "pb_fog_end"};
    private static final int SKY = 0, SUNSET = 4, SUN = 9, MOON = 11, FOG = 13;
    /** Насколько горизонт светлее своего неба (как у обычных биомов). */
    private static final float HORIZON_LIGHTEN = 0.25F;
    /**
     * Номера наших часов у конкретного клиента. Номер - это место часов в списке, который
     * клиент получил при входе. Берётся из самого пакета списка, а не угадывается: клиент,
     * который вошёл до обновления плагина (или получил другой список), просто не получит
     * часов, которых у него нет, вместо того чтобы вылететь.
     */
    public static final class ClockIds implements com.viaversion.viaversion.api.connection.StorableObject {
        final int[] ids;

        ClockIds(int[] ids) {
            this.ids = ids;
        }

        boolean complete() {
            for (int id : this.ids) if (id < 0) return false;
            return true;
        }
    }
    static final int END_NEUTRAL = 100_000;
    private static final int START_RANGE = 4096;

    private static volatile boolean installed;
    /** Время наших часов для каждого игрока (все нули - тумана нет). */
    private static final Map<UUID, long[]> STATE = new ConcurrentHashMap<>();
    /** Время мира из последнего пакета времени - его же ставим в свой пакет. */
    private static final Map<UUID, Long> GAME_TIME = new ConcurrentHashMap<>();
    /** Всё по нулям: своего неба и тумана нет, часы стоят. */
    private static final long[] NEUTRAL = new long[CLOCKS.length];

    private FogVia() {
    }

    private static volatile String problem = null;

    /** Почему туман не подключился (для меню и консоли). */
    @Nullable
    public static String getProblem() {
        return problem;
    }

    static void setProblem(@Nullable String text) {
        problem = text;
    }

    public static boolean isInstalled() {
        return installed;
    }

    public static synchronized boolean install(@NonNull Logger log) {
        if (installed) return true;
        try {
            Protocol26_1To26_2 last = Via.getManager().getProtocolManager().getProtocol(Protocol26_1To26_2.class);
            Protocol1_21_11To26_1 timeStep = Via.getManager().getProtocolManager().getProtocol(Protocol1_21_11To26_1.class);
            if (last == null || timeStep == null) {
                problem = "в ViaVersion нет шагов до 26.2 (нужна ViaVersion 5.11+ на этом сервере)";
                log.warning("Туман: " + problem);
                return false;
            }
            RegistryDataRewriter registries = last.getRegistryDataRewriter();

            List<RegistryEntry> clocks = new ArrayList<>();
            List<RegistryEntry> timelines = new ArrayList<>();
            for (String clock : CLOCKS) {
                clocks.add(new RegistryEntry(NS + clock, new CompoundTag()));
                timelines.add(new RegistryEntry(NS + clock, timeline(clock)));
            }
            // После перезагрузки плагина в ViaVersion лежат записи прошлой версии: убираем их.
            forgetOwnEntries(registries, "world_clock");
            forgetOwnEntries(registries, "timeline");
            registries.addEntries("world_clock", clocks.toArray(new RegistryEntry[0]));
            registries.addEntries("timeline", timelines.toArray(new RegistryEntry[0]));
            addHandler(registries, "dimension_type", FogVia::attachTimelines);

            hookTime(timeStep);
            hookRegistry(last);
            installed = true;
            problem = null;
            log.info("Туман: ViaVersion подключена (часы и таймлайны для 26.2)");
            return true;
        } catch (Throwable t) {
            problem = t.getClass().getSimpleName() + ": " + t.getMessage();
            log.log(Level.WARNING, "Туман: не удалось подключить ViaVersion, туман выключен", t);
            return false;
        }
    }

    // ------------------------------------------------------------------ реестры

    @NonNull
    private static CompoundTag timeline(@NonNull String clock) {
        CompoundTag tag = new CompoundTag();
        tag.putString("clock", NS + clock);
        CompoundTag tracks = new CompoundTag();
        switch (clock) {
            case "pb_sky_on" -> {
                tracks.put("minecraft:visual/sky_color",
                    track("multiply", key(0, new StringTag("#ffffff")), key(1, new StringTag("#000000"))));
                tracks.put("minecraft:visual/fog_color",
                    track("multiply", key(0, new StringTag("#ffffff")), key(1, new StringTag("#000000"))));
            }
            case "pb_sky_r", "pb_sky_g", "pb_sky_b" -> {
                // Время часов: 0 - своего неба нет (ничего не трогать), 1..256 - канал 0..255.
                // Раньше значение шло прямо от 0, и осветление горизонта при «выключенном»
                // небе всё равно добавляло к цвету горизонта +64 серого: чёрное небо на
                // всех уровнях и на спавне становилось серым.
                int shift = clock.endsWith("r") ? 16 : clock.endsWith("g") ? 8 : 0;
                CompoundTag[] sky = new CompoundTag[257];
                CompoundTag[] horizon = new CompoundTag[257];
                sky[0] = key(0, new StringTag("#000000"));
                horizon[0] = key(0, new StringTag("#000000"));
                for (int i = 0; i < 256; i++) {
                    // Светлее в ту же сторону, а не к серому: чёрное небо остаётся чёрным.
                    int light = Math.min(255, Math.round(i * (1.0F + HORIZON_LIGHTEN)));
                    sky[i + 1] = key(i + 1, new StringTag(String.format("#%06x", i << shift)));
                    horizon[i + 1] = key(i + 1, new StringTag(String.format("#%06x", light << shift)));
                }
                tracks.put("minecraft:visual/sky_color", track("add", sky));
                tracks.put("minecraft:visual/fog_color", track("add", horizon));
            }
            case "pb_sunset_on" -> tracks.put("minecraft:visual/sunrise_sunset_color",
                track("multiply", key(0, new StringTag("#ffffffff")), key(1, new StringTag("#00000000"))));
            case "pb_sunset_a" -> {
                // В 26.2 «add» у цвета с прозрачностью принимает только #RRGGBB и не трогает
                // прозрачность. Её ставит «alpha_blend»: поверх обнулённого цвета он даёт ровно
                // #AA000000, а при 0 (#00000000) ничего не меняет.
                CompoundTag[] keys = new CompoundTag[256];
                for (int i = 0; i < 256; i++) keys[i] = key(i, new StringTag(String.format("#%02x000000", i)));
                tracks.put("minecraft:visual/sunrise_sunset_color", track("alpha_blend", keys));
            }
            case "pb_sunset_r", "pb_sunset_g", "pb_sunset_b" -> {
                int shift = clock.endsWith("r") ? 16 : clock.endsWith("g") ? 8 : 0;
                CompoundTag[] keys = new CompoundTag[256];
                for (int i = 0; i < 256; i++) keys[i] = key(i, new StringTag(String.format("#%06x", i << shift)));
                tracks.put("minecraft:visual/sunrise_sunset_color", track("add", keys));
            }
            case "pb_sun_on", "pb_moon_on" -> tracks.put(clock.equals("pb_sun_on") ? "minecraft:visual/sun_angle" : "minecraft:visual/moon_angle",
                track("multiply", key(0, new FloatTag(1.0F)), key(1, new FloatTag(0.0F))));
            case "pb_sun_angle", "pb_moon_angle" -> {
                // Угол: значения между ключами клиент ведёт по короткой дуге, поэтому ключ
                // каждые 90 градусов (иначе 0 -> 360 схлопнулся бы в ноль).
                CompoundTag[] keys = new CompoundTag[5];
                for (int i = 0; i <= 4; i++) keys[i] = key(i * 900, new FloatTag(i * 90.0F));
                tracks.put(clock.equals("pb_sun_angle") ? "minecraft:visual/sun_angle" : "minecraft:visual/moon_angle", track("add", keys));
            }
            case "pb_fog_on" -> tracks.put("minecraft:visual/fog_color",
                track("multiply", key(0, new StringTag("#ffffff")), key(1, new StringTag("#000000"))));
            case "pb_fog_r", "pb_fog_g", "pb_fog_b" -> {
                int shift = clock.endsWith("r") ? 16 : clock.endsWith("g") ? 8 : 0;
                CompoundTag[] keys = new CompoundTag[256];
                for (int i = 0; i < 256; i++) keys[i] = key(i, new StringTag(String.format("#%06x", i << shift)));
                tracks.put("minecraft:visual/fog_color", track("add", keys));
            }
            // 0 - тумана нет (обычное начало не трогать, даже если оно меньше нуля),
            // 1..4097 - начало 0..4096 блоков.
            case "pb_fog_start" -> tracks.put("minecraft:visual/fog_start_distance",
                track("maximum", key(0, new FloatTag(-END_NEUTRAL)), key(1, new FloatTag(0.0F)),
                    key(START_RANGE + 1, new FloatTag(START_RANGE))));
            case "pb_fog_end" -> {
                for (String attribute : new String[]{"minecraft:visual/fog_end_distance",
                    "minecraft:visual/sky_fog_end_distance", "minecraft:visual/cloud_fog_end_distance"}) {
                    tracks.put(attribute, track("minimum",
                        key(0, new FloatTag(END_NEUTRAL)), key(END_NEUTRAL, new FloatTag(0.0F))));
                }
            }
            default -> {
            }
        }
        tag.put("tracks", tracks);
        return tag;
    }

    @NonNull
    private static CompoundTag track(@NonNull String modifier, @NonNull CompoundTag... keyframes) {
        CompoundTag track = new CompoundTag();
        ListTag<CompoundTag> list = new ListTag<>(CompoundTag.class);
        for (CompoundTag keyframe : keyframes) list.add(keyframe);
        track.put("keyframes", list);
        track.putString("modifier", modifier);
        return track;
    }

    @NonNull
    private static CompoundTag key(int ticks, @NonNull Tag value) {
        CompoundTag keyframe = new CompoundTag();
        keyframe.put("ticks", new IntTag(ticks));
        keyframe.put("value", value);
        return keyframe;
    }

    @SuppressWarnings("unchecked")
    private static void attachTimelines(@NonNull String key, @NonNull CompoundTag dimension) {
        Tag existing = dimension.get("timelines");
        ListTag<StringTag> list;
        if (existing instanceof ListTag<?> tags) {
            list = new ListTag<>(StringTag.class);
            for (Tag tag : tags) if (tag instanceof StringTag string) list.add(string);
        } else if (existing == null) {
            list = new ListTag<>(StringTag.class);
        } else {
            return; // ссылка на тег: такие измерения из 1.16 не приходят, не трогаем
        }
        ListTag<StringTag> result = new ListTag<>(StringTag.class);
        for (StringTag tag : list) if (!tag.getValue().startsWith(NS)) result.add(tag);
        for (String clock : CLOCKS) result.add(new StringTag(NS + clock));
        dimension.put("timelines", result);
    }

    @SuppressWarnings("unchecked")
    private static void forgetOwnEntries(@NonNull RegistryDataRewriter rewriter, @NonNull String registry) throws Exception {
        Field field = RegistryDataRewriter.class.getDeclaredField("toAdd");
        field.setAccessible(true);
        Map<String, List<RegistryEntry>> toAdd = (Map<String, List<RegistryEntry>>) field.get(rewriter);
        List<RegistryEntry> list = toAdd.get(registry);
        if (list != null) list.removeIf(entry -> entry.key().startsWith(NS));
    }

    /** Добавить обработчик, не потеряв тот, что уже стоит у ViaVersion. */
    @SuppressWarnings("unchecked")
    private static void addHandler(@NonNull RegistryDataRewriter rewriter, @NonNull String registry,
                                   @NonNull BiConsumer<String, CompoundTag> handler) throws Exception {
        // В ViaVersion 5.11 обработчик - BiConsumer, в 5.12 - свой интерфейс TagHandler
        // (наследник BiConsumer). Поэтому метод и тип ищутся на месте, а обработчик
        // создаётся под тот тип, который ждёт установленная версия.
        java.lang.reflect.Method add = null;
        for (java.lang.reflect.Method method : rewriter.getClass().getMethods()) {
            if (method.getName().equals("addHandler") && method.getParameterCount() == 2
                && method.getParameterTypes()[0] == String.class) {
                add = method;
                break;
            }
        }
        if (add == null) throw new NoSuchMethodException("RegistryDataRewriter.addHandler");
        Class<?> type = add.getParameterTypes()[1];

        Field field = RegistryDataRewriter.class.getDeclaredField("registryEntryHandlers");
        field.setAccessible(true);
        Map<String, ?> handlers = (Map<String, ?>) field.get(rewriter);
        Object previous = handlers.get(registry);

        Object proxy = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
            (self, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return switch (method.getName()) {
                        case "equals" -> self == args[0];
                        case "hashCode" -> System.identityHashCode(self);
                        default -> "FogVia.handler";
                    };
                }
                if (method.isDefault()) return java.lang.reflect.InvocationHandler.invokeDefault(self, method, args);
                if (args != null && args.length == 2) {
                    if (previous instanceof BiConsumer<?, ?> before) ((BiConsumer<Object, Object>) before).accept(args[0], args[1]);
                    if (args[0] instanceof String key && args[1] instanceof CompoundTag tag) handler.accept(key, tag);
                }
                return null;
            });
        add.invoke(rewriter, registry, proxy);
    }

    // ------------------------------------------------------------------ пакет времени

    private static void hookTime(@NonNull Protocol1_21_11To26_1 protocol) throws Exception {
        Field field = AbstractProtocol.class.getDeclaredField("clientboundMappings");
        field.setAccessible(true);
        PacketMappings mappings = (PacketMappings) field.get(protocol);
        PacketMapping mapping = mappings.mappedPacket(State.PLAY, ClientboundPackets1_21_11.SET_TIME.getId());
        if (mapping == null) throw new IllegalStateException("no SET_TIME mapping");
        PacketHandler current = mapping.handler();
        if (current instanceof TimeHook) return;
        // Хук от прошлой загрузки плагина (другой загрузчик классов): снимаем его.
        if (current != null && current.getClass().getName().equals(TimeHook.class.getName())) {
            Field original = current.getClass().getDeclaredField("original");
            original.setAccessible(true);
            current = (PacketHandler) original.get(current);
        }
        mapping.setHandler(new TimeHook(current));
    }

    /** Запомнить, под какими номерами клиент получил наши часы. */
    private static void hookRegistry(@NonNull Protocol26_1To26_2 protocol) throws Exception {
        Field field = AbstractProtocol.class.getDeclaredField("clientboundMappings");
        field.setAccessible(true);
        PacketMappings mappings = (PacketMappings) field.get(protocol);
        int packetId = protocol.getPacketTypesProvider().unmappedClientboundType(State.CONFIGURATION, "REGISTRY_DATA").getId();
        PacketMapping mapping = mappings.mappedPacket(State.CONFIGURATION, packetId);
        if (mapping == null) throw new IllegalStateException("no REGISTRY_DATA mapping");
        PacketHandler current = mapping.handler();
        if (current instanceof RegistryHook) return;
        if (current != null && current.getClass().getName().equals(RegistryHook.class.getName())) {
            Field original = current.getClass().getDeclaredField("original");
            original.setAccessible(true);
            current = (PacketHandler) original.get(current);
        }
        mapping.setHandler(new RegistryHook(current));
    }

    private static final class RegistryHook implements PacketHandler {
        private final @Nullable PacketHandler original;

        RegistryHook(@Nullable PacketHandler original) {
            this.original = original;
        }

        @Override
        public void handle(PacketWrapper wrapper) throws com.viaversion.viaversion.exception.InformativeException {
            if (this.original != null) this.original.handle(wrapper);
            try {
                String key = wrapper.get(Types.STRING, 0);
                if (key == null || !(key.equals("world_clock") || key.equals("minecraft:world_clock"))) return;
                RegistryEntry[] entries = wrapper.get(Types.REGISTRY_ENTRY_ARRAY, 0);
                int[] ids = new int[CLOCKS.length];
                java.util.Arrays.fill(ids, -1);
                for (int i = 0; i < entries.length; i++) {
                    String name = entries[i].key();
                    for (int c = 0; c < CLOCKS.length; c++) {
                        if (name.equals(NS + CLOCKS[c])) ids[c] = i;
                    }
                }
                wrapper.user().put(new ClockIds(ids));
            } catch (Throwable ignored) {
            }
        }
    }

    @Nullable
    private static ClockIds clockIds(@NonNull UserConnection user) {
        try {
            ClockIds ids = user.get(ClockIds.class);
            if (ids == null) ids = recoverClockIds(user);
            return ids != null && ids.complete() ? ids : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * НОМЕРА ЧАСОВ ПОСЛЕ ПЕРЕЗАГРУЗКИ ПЛАГИНА.
     * <p>
     * Номера записываются один раз, при входе игрока. После перезагрузки плагина
     * (PlugMan) запись остаётся от прошлой загрузки: класс тот же по имени, но другой
     * для Java, и по новому классу её не найти. Тогда небо и туман молча переставали
     * доходить до всех, кто зашёл до перезагрузки, пока они не перезайдут. Здесь
     * старая запись находится по имени класса и переносится в новую.
     */
    @Nullable
    private static ClockIds recoverClockIds(@NonNull UserConnection user) {
        try {
            Object stored = user.getClass().getMethod("getStoredObjects").invoke(user);
            if (!(stored instanceof Map<?, ?> map)) return null;
            for (Map.Entry<?, ?> entry : new java.util.ArrayList<>(map.entrySet())) {
                Object value = entry.getValue();
                if (value == null || value.getClass() == ClockIds.class) continue;
                if (!value.getClass().getName().equals(ClockIds.class.getName())) continue;
                Field field = value.getClass().getDeclaredField("ids");
                field.setAccessible(true);
                int[] old = (int[]) field.get(value);
                map.remove(entry.getKey());
                if (old == null || old.length != CLOCKS.length) return null;
                ClockIds ids = new ClockIds(old.clone());
                user.put(ids);
                return ids;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static final class TimeHook implements PacketHandler {
        private final @Nullable PacketHandler original;

        TimeHook(@Nullable PacketHandler original) {
            this.original = original;
        }

        @Override
        public void handle(PacketWrapper wrapper) throws com.viaversion.viaversion.exception.InformativeException {
            if (this.original != null) this.original.handle(wrapper);
            try {
                UUID id = wrapper.user().getProtocolInfo().getUuid();
                if (id == null) return;
                GAME_TIME.put(id, wrapper.get(Types.LONG, 0));
                // Нули шлются и когда тумана нет: иначе часы клиента (после входа или смены
                // мира) идут сами, через 12 секунд таймлайны доходят до своих последних
                // ключей и небо с туманом становятся белыми (белая пелена при выключенном тумане).
                long[] state = STATE.getOrDefault(id, NEUTRAL);
                ClockIds ids = clockIds(wrapper.user());
                if (ids == null) return;
                // После ViaVersion в пакете: время мира, число часов, затем сами часы.
                int count = wrapper.get(Types.VAR_INT, 0);
                wrapper.set(Types.VAR_INT, 0, count + CLOCKS.length);
                writeClocks(wrapper, ids, state);
            } catch (Throwable ignored) {
                // туман не обновится до следующего пакета, но время мира дойдёт как есть
            }
        }
    }

    private static void writeClocks(@NonNull PacketWrapper wrapper, @NonNull ClockIds ids, long @NonNull [] state) {
        for (int i = 0; i < CLOCKS.length; i++) {
            wrapper.write(Types.VAR_INT, ids.ids[i]);
            wrapper.write(Types.VAR_LONG, state[i]);
            wrapper.write(Types.FLOAT, 0.0F);
            wrapper.write(Types.FLOAT, 0.0F);
        }
    }

    // ------------------------------------------------------------------ отправка

    /** Время наших часов для неба и тумана (null - своего нет). */
    static long @NonNull [] encode(@Nullable LevelFog fog, @Nullable SkyLook sky) {
        long[] state = new long[CLOCKS.length];
        if (sky != null && sky.getSky() != null) {
            int rgb = sky.getSky();
            state[SKY] = 1;
            state[SKY + 1] = ((rgb >> 16) & 0xFF) + 1;
            state[SKY + 2] = ((rgb >> 8) & 0xFF) + 1;
            state[SKY + 3] = (rgb & 0xFF) + 1;
        }
        if (sky != null && sky.getSunset() != null) {
            int rgb = sky.getSunset();
            state[SUNSET] = 1;
            state[SUNSET + 1] = sky.getSunsetStrength();
            state[SUNSET + 2] = (rgb >> 16) & 0xFF;
            state[SUNSET + 3] = (rgb >> 8) & 0xFF;
            state[SUNSET + 4] = rgb & 0xFF;
        }
        if (sky != null && sky.getSun() != null) {
            state[SUN] = 1;
            state[SUN + 1] = Math.round(SkyLook.normalizeAngle(sky.getSun()) * 10.0F) % 3600;
        }
        if (sky != null && sky.getMoon() != null) {
            state[MOON] = 1;
            state[MOON + 1] = Math.round(SkyLook.normalizeAngle(sky.getMoon()) * 10.0F) % 3600;
        }
        if (fog != null) {
            state[FOG] = 1;
            state[FOG + 1] = (fog.getRgb() >> 16) & 0xFF;
            state[FOG + 2] = (fog.getRgb() >> 8) & 0xFF;
            state[FOG + 3] = fog.getRgb() & 0xFF;
            state[FOG + 4] = Math.round(Math.max(0.0F, Math.min(START_RANGE, fog.getStart()))) + 1;
            state[FOG + 5] = END_NEUTRAL - Math.round(Math.max(0.0F, Math.min(END_NEUTRAL, fog.getEnd())));
        }
        return state;
    }

    /** Поставить игроку туман. Шлётся сразу и дописывается к каждому пакету времени. */
    static void send(@NonNull UUID id, @Nullable LevelFog fog, @Nullable SkyLook sky) {
        if (!installed) return;
        long[] state = encode(fog, sky);
        boolean neutral = true;
        for (long value : state) if (value != 0) neutral = false;
        if (neutral) STATE.remove(id);
        else STATE.put(id, state);
        UserConnection connection = Via.getAPI().getConnection(id);
        if (connection == null) return;
        if (connection.getProtocolInfo().getClientState() != State.PLAY) return;
        if (!connection.getProtocolInfo().getPipeline().contains(Protocol26_1To26_2.class)) return;
        ClockIds ids = clockIds(connection);
        if (ids == null) return;
        try {
            PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_1.SET_TIME, connection);
            packet.write(Types.LONG, GAME_TIME.getOrDefault(id, 0L));
            packet.write(Types.VAR_INT, CLOCKS.length);
            writeClocks(packet, ids, state);
            packet.scheduleSend(Protocol1_21_11To26_1.class);
        } catch (Throwable ignored) {
        }
    }

    /** Почему туман может не доходить до игрока (для /atmosphere debug). */
    @NonNull
    public static String diagnose(@NonNull UUID id) {
        StringBuilder out = new StringBuilder();
        out.append("installed=").append(installed);
        if (problem != null) out.append(" problem=").append(problem);
        try {
            UserConnection connection = Via.getAPI().getConnection(id);
            if (connection == null) return out.append(" connection=none").toString();
            out.append(" state=").append(connection.getProtocolInfo().getClientState());
            out.append(" client26_2=").append(connection.getProtocolInfo().getPipeline().contains(Protocol26_1To26_2.class));
            Object raw;
            try {
                raw = connection.get(ClockIds.class);
            } catch (Throwable t) {
                raw = "stale(" + t.getClass().getSimpleName() + ")";
            }
            if (raw instanceof ClockIds ids) {
                out.append(" clocks=").append(ids.complete() ? "ok" : "incomplete");
            } else {
                out.append(" clocks=").append(raw == null ? "none" : raw);
            }
        } catch (Throwable t) {
            out.append(" error=").append(t);
        }
        long[] state = STATE.get(id);
        out.append(" sent=").append(state == null ? "neutral" : java.util.Arrays.toString(state));
        return out.toString();
    }

    static void forget(@NonNull UUID id) {
        STATE.remove(id);
        GAME_TIME.remove(id);
    }
}
