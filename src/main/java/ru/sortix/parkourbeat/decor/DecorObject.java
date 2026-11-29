package ru.sortix.parkourbeat.decor;

import lombok.NonNull;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * ОДИН ОБЪЕКТ ДЕКОРА: голограмма (TextDisplay), блок (BlockDisplay) или моб без ИИ.
 * <p>
 * Сервер 1.16.5 таких сущностей не знает, поэтому объекты существуют только у клиентов
 * (пакеты через ViaVersion, см. {@link DecorPackets}). Здесь - только данные: где стоит,
 * как повёрнут и растянут, как выглядит. Хранится в decor.yml (лобби) или в файле
 * уровня (WorldSettings).
 * <p>
 * Точка объекта:
 * <ul>
 *   <li>блок - ЦЕНТР модели: растягивается и вращается вокруг себя;</li>
 *   <li>текст - низ по центру (текст растёт вверх);</li>
 *   <li>моб - ноги.</li>
 * </ul>
 */
public final class DecorObject {
    /**
     * MODEL - готовая модель из BDEngine (много дисплеев, одно целое). ITEM - только
     * часть модели (предмет-дисплей), отдельно такого объекта не бывает.
     */
    public enum Type { TEXT, BLOCK, MOB, MODEL, ITEM, HITBOX }

    /** Как текст поворачивается за камерой (номера - как в протоколе). */
    public enum Billboard { FIXED, VERTICAL, HORIZONTAL, CENTER }

    public enum Align { CENTER, LEFT, RIGHT }

    /** Тёмная полупрозрачная плашка (как у ванильного TextDisplay). */
    public static final int DEFAULT_BACKGROUND = 0x40000000;

    public int id;
    public @NonNull Type type;

    public double x, y, z;
    /** Поворот в градусах: вокруг вертикали, наклон вперёд-назад, крен вбок. */
    public float yaw, pitch, roll;
    /** Масштаб по осям модели (у мобов не работает). */
    public float scaleX = 1F, scaleY = 1F, scaleZ = 1F;

    // ---- текст
    /** Строки через \n, формат PbText: &-цвета, &#RRGGBB, теги иконок <i:name>. */
    public @NonNull String text = "";
    public int lineWidth = 200;
    public int background = DEFAULT_BACKGROUND;
    public int textOpacity = 255;
    public boolean shadow = true;
    public boolean seeThrough = false;
    public @NonNull Align align = Align.CENTER;
    public @NonNull Billboard billboard = Billboard.FIXED;

    // ---- блок
    /** BlockData строкой, как в /setblock: minecraft:pumpkin, minecraft:oak_stairs[facing=east]. */
    public @NonNull String block = "minecraft:stone";

    // ---- моб
    /** Тип моба (как в /summon): pig, zombie, sniffer... */
    public @NonNull String mob = "pig";
    /** Подпись над мобом (пусто - без подписи). */
    public @NonNull String name = "";
    public boolean baby = false;

    // ---- общее
    /** Подсвечиваться, когда игрок смотрит на объект. */
    public boolean glowOnHover = false;
    /** Цвет подсветки RGB. */
    public int glowColor = 0xFFFFFF;
    /** Всегда полная яркость (не темнеет в тени и ночью). */
    public boolean fullBright = false;
    /** Видят только строители уровня (служебные пометки). */
    public boolean builderOnly = false;
    /** Множитель дальности прорисовки (1 = 64 блока). */
    public float viewRange = 1.5F;
    /**
     * Команды по клику игрока (пусто - нет): от лица игрока, {@code console:} в начале -
     * от консоли, {@code %player%} - ник. Для клика у клиента появляется невидимая
     * зона взаимодействия по размеру объекта.
     */
    public @NonNull String clickLeft = "";
    public @NonNull String clickRight = "";
    /** Дальность подсветки при наведении и клика, блоков. */
    public float reach = 60F;

    // ---- модель BDEngine
    /** Модель строкой (gzip + Base64), разбирается при первом показе. */
    public @NonNull String modelData = "";
    /** Ключ анимации, пусто - без анимации. */
    public @NonNull String animation = "";
    public boolean animLoop = true;
    private transient @Nullable ru.sortix.parkourbeat.decor.model.BdeModel modelCache;
    private transient @Nullable String modelCacheData;

    // ---- часть модели (только у объектов показа, не хранится)
    transient @Nullable DecorObject parent;
    transient @Nullable ru.sortix.parkourbeat.decor.model.BdeModel.Part part;
    transient int partIndex = -1;
    /** Положение части: сдвиг, левый поворот, размер, правый поворот (14 чисел). */
    transient @Nullable float[] display;
    /** Яркость части из анимации (null - своя). */
    transient @Nullable Integer brightnessOverride;

    /** Растёт при каждой правке - так зрители узнают, что объект надо переслать. */
    public transient int version = 0;

    /** Разобранная модель (null - не модель или данные битые). */
    @Nullable
    public ru.sortix.parkourbeat.decor.model.BdeModel model() {
        if (this.type != Type.MODEL || this.modelData.isEmpty()) return null;
        if (this.modelCache != null && this.modelData.equals(this.modelCacheData)) return this.modelCache;
        try {
            this.modelCache = ru.sortix.parkourbeat.decor.model.BdeModel.deserialize(this.modelData);
        } catch (Exception e) {
            this.modelCache = null;
        }
        this.modelCacheData = this.modelData;
        return this.modelCache;
    }

    public void setModel(@NonNull ru.sortix.parkourbeat.decor.model.BdeModel model) {
        this.modelData = model.serialize();
        this.modelCache = model;
        this.modelCacheData = this.modelData;
    }

    public DecorObject(@NonNull Type type) {
        this.type = type;
    }

    public void touch() {
        this.version++;
    }

    @NonNull
    public DecorObject copy() {
        DecorObject c = new DecorObject(this.type);
        c.id = this.id;
        c.x = this.x;
        c.y = this.y;
        c.z = this.z;
        c.yaw = this.yaw;
        c.pitch = this.pitch;
        c.roll = this.roll;
        c.scaleX = this.scaleX;
        c.scaleY = this.scaleY;
        c.scaleZ = this.scaleZ;
        c.text = this.text;
        c.lineWidth = this.lineWidth;
        c.background = this.background;
        c.textOpacity = this.textOpacity;
        c.shadow = this.shadow;
        c.seeThrough = this.seeThrough;
        c.align = this.align;
        c.billboard = this.billboard;
        c.block = this.block;
        c.mob = this.mob;
        c.name = this.name;
        c.baby = this.baby;
        c.glowOnHover = this.glowOnHover;
        c.glowColor = this.glowColor;
        c.fullBright = this.fullBright;
        c.builderOnly = this.builderOnly;
        c.viewRange = this.viewRange;
        c.clickLeft = this.clickLeft;
        c.clickRight = this.clickRight;
        c.reach = this.reach;
        c.modelData = this.modelData;
        c.modelCache = this.modelCache;
        c.modelCacheData = this.modelCacheData;
        c.animation = this.animation;
        c.animLoop = this.animLoop;
        return c;
    }

    /** Вернуть объекту состояние снимка (для отмены). Номер и тип не трогаются. */
    public void assign(@NonNull DecorObject s) {
        this.x = s.x;
        this.y = s.y;
        this.z = s.z;
        this.yaw = s.yaw;
        this.pitch = s.pitch;
        this.roll = s.roll;
        this.scaleX = s.scaleX;
        this.scaleY = s.scaleY;
        this.scaleZ = s.scaleZ;
        this.text = s.text;
        this.lineWidth = s.lineWidth;
        this.background = s.background;
        this.textOpacity = s.textOpacity;
        this.shadow = s.shadow;
        this.seeThrough = s.seeThrough;
        this.align = s.align;
        this.billboard = s.billboard;
        this.block = s.block;
        this.mob = s.mob;
        this.name = s.name;
        this.baby = s.baby;
        this.glowOnHover = s.glowOnHover;
        this.glowColor = s.glowColor;
        this.fullBright = s.fullBright;
        this.builderOnly = s.builderOnly;
        this.viewRange = s.viewRange;
        this.clickLeft = s.clickLeft;
        this.clickRight = s.clickRight;
        this.reach = s.reach;
        this.modelData = s.modelData;
        this.modelCache = s.modelCache;
        this.modelCacheData = s.modelCacheData;
        this.animation = s.animation;
        this.animLoop = s.animLoop;
        this.touch();
    }

    // ================================================================ хранение

    @NonNull
    public Map<String, Object> serialize() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", this.id);
        map.put("type", this.type.name());
        map.put("x", this.x);
        map.put("y", this.y);
        map.put("z", this.z);
        map.put("yaw", (double) this.yaw);
        map.put("pitch", (double) this.pitch);
        map.put("roll", (double) this.roll);
        map.put("scale", this.scaleX + " " + this.scaleY + " " + this.scaleZ);
        switch (this.type) {
            case TEXT:
                map.put("text", this.text);
                map.put("line_width", this.lineWidth);
                map.put("background", String.format("%08X", this.background));
                map.put("text_opacity", this.textOpacity);
                map.put("shadow", this.shadow);
                map.put("see_through", this.seeThrough);
                map.put("align", this.align.name());
                map.put("billboard", this.billboard.name());
                break;
            case BLOCK:
                map.put("block", this.block);
                break;
            case MOB:
                map.put("mob", this.mob);
                map.put("name", this.name);
                map.put("baby", this.baby);
                break;
            case MODEL:
                map.put("name", this.name);
                map.put("animation", this.animation);
                map.put("anim_loop", this.animLoop);
                map.put("model", this.modelData);
                break;
            default:
                break;
        }
        map.put("glow_on_hover", this.glowOnHover);
        map.put("glow_color", String.format("%06X", this.glowColor & 0xFFFFFF));
        map.put("full_bright", this.fullBright);
        map.put("builder_only", this.builderOnly);
        map.put("view_range", (double) this.viewRange);
        if (!this.clickLeft.isEmpty()) map.put("click_left", this.clickLeft);
        if (!this.clickRight.isEmpty()) map.put("click_right", this.clickRight);
        if (this.reach != 60F) map.put("reach", (double) this.reach);
        return map;
    }

    @Nullable
    public static DecorObject deserialize(@Nullable Map<?, ?> map) {
        if (map == null) return null;
        Type type = parseEnum(Type.class, map.get("type"), null);
        if (type == null) return null;
        DecorObject o = new DecorObject(type);
        o.id = (int) num(map.get("id"), 0);
        o.x = num(map.get("x"), 0);
        o.y = num(map.get("y"), 0);
        o.z = num(map.get("z"), 0);
        o.yaw = (float) num(map.get("yaw"), 0);
        o.pitch = (float) num(map.get("pitch"), 0);
        o.roll = (float) num(map.get("roll"), 0);
        Object scale = map.get("scale");
        if (scale != null) {
            String[] parts = String.valueOf(scale).trim().split(" +");
            try {
                o.scaleX = Float.parseFloat(parts[0]);
                o.scaleY = parts.length > 1 ? Float.parseFloat(parts[1]) : o.scaleX;
                o.scaleZ = parts.length > 2 ? Float.parseFloat(parts[2]) : o.scaleX;
            } catch (NumberFormatException ignored) {
            }
        }
        o.text = str(map.get("text"), "");
        o.lineWidth = (int) num(map.get("line_width"), 200);
        o.background = (int) hex(map.get("background"), DEFAULT_BACKGROUND);
        o.textOpacity = (int) num(map.get("text_opacity"), 255);
        o.shadow = bool(map.get("shadow"), true);
        o.seeThrough = bool(map.get("see_through"), false);
        o.align = parseEnum(Align.class, map.get("align"), Align.CENTER);
        o.billboard = parseEnum(Billboard.class, map.get("billboard"), Billboard.FIXED);
        o.block = str(map.get("block"), "minecraft:stone");
        o.mob = str(map.get("mob"), "pig");
        o.name = str(map.get("name"), "");
        o.baby = bool(map.get("baby"), false);
        o.glowOnHover = bool(map.get("glow_on_hover"), false);
        o.glowColor = (int) hex(map.get("glow_color"), 0xFFFFFF);
        o.fullBright = bool(map.get("full_bright"), false);
        o.builderOnly = bool(map.get("builder_only"), false);
        o.viewRange = (float) num(map.get("view_range"), 1.5D);
        o.clickLeft = str(map.get("click_left"), "");
        o.clickRight = str(map.get("click_right"), "");
        o.reach = (float) num(map.get("reach"), 60D);
        o.modelData = str(map.get("model"), "");
        o.animation = str(map.get("animation"), "");
        o.animLoop = bool(map.get("anim_loop"), true);
        if (type == Type.ITEM || type == Type.HITBOX) return null;
        return o;
    }

    private static double num(@Nullable Object value, double fallback) {
        if (value instanceof Number number) return number.doubleValue();
        if (value == null) return fallback;
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long hex(@Nullable Object value, long fallback) {
        if (value == null) return fallback;
        if (value instanceof Number number) return number.longValue();
        String s = String.valueOf(value).trim();
        if (s.startsWith("#")) s = s.substring(1);
        try {
            return Long.parseLong(s, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean bool(@Nullable Object value, boolean fallback) {
        if (value instanceof Boolean b) return b;
        if (value == null) return fallback;
        return Boolean.parseBoolean(String.valueOf(value).trim());
    }

    @NonNull
    private static String str(@Nullable Object value, @NonNull String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static <E extends Enum<E>> E parseEnum(@NonNull Class<E> type, @Nullable Object value, E fallback) {
        if (value == null) return fallback;
        try {
            return Enum.valueOf(type, String.valueOf(value).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
