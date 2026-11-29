package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * ХИТБОКС ИГРОКА НА СЕРВЕРЕ ПОД РАЗМЕР УРОВНЯ.
 * <p>
 * Клиент 26.x с атрибутом scale и ходит, и упирается в блоки уже маленьким (или большим).
 * Сервер 1.16 этого атрибута не знает и считал игрока обычным: маленький пролезал в щель,
 * а сервер видел, что обычный игрок в неё не влезает, и возвращал его назад. Здесь
 * серверу ставится тот же размер: ширина, высота и высота глаз умножаются на scale.
 * <p>
 * Ванильный код сбрасывает размер при каждой смене позы (присел, поплыл, лёг), поэтому
 * размер ставится заново в конце каждого тика, до обработки следующих пакетов движения.
 * Через рефлексию: плагин собирается без ядра.
 */
final class ServerHitbox {
    private static boolean ready;
    private static boolean failed;
    private static Method getHandle;
    private static Method getPose;
    private static Method dimensions;
    private static Method eyeHeight;
    private static Method scaleSize;
    private static Method boxAt;
    private static Method setBox;
    private static Method updateSize;
    private static Field size;
    private static Field headHeight;
    private static Field width;
    private static Field height;

    private ServerHitbox() {
    }

    private static boolean init(@NonNull Player sample, @NonNull Logger log) {
        if (ready) return true;
        if (failed) return false;
        try {
            getHandle = sample.getClass().getMethod("getHandle");
            Object handle = getHandle.invoke(sample);
            String nms = handle.getClass().getPackage().getName();
            Class<?> entity = Class.forName(nms + ".Entity");
            Class<?> human = Class.forName(nms + ".EntityHuman");
            Class<?> pose = Class.forName(nms + ".EntityPose");
            Class<?> entitySize = Class.forName(nms + ".EntitySize");
            Class<?> box = Class.forName(nms + ".AxisAlignedBB");
            getPose = entity.getMethod("getPose");
            dimensions = human.getMethod("a", pose);
            eyeHeight = human.getMethod("b", pose, entitySize);
            scaleSize = entitySize.getMethod("a", float.class);
            boxAt = entitySize.getMethod("a", double.class, double.class, double.class);
            setBox = entity.getMethod("a", box);
            updateSize = entity.getMethod("updateSize");
            size = entity.getDeclaredField("size");
            size.setAccessible(true);
            headHeight = entity.getDeclaredField("headHeight");
            headHeight.setAccessible(true);
            width = entitySize.getField("width");
            height = entitySize.getField("height");
            ready = true;
            return true;
        } catch (Throwable t) {
            failed = true;
            log.log(java.util.logging.Level.WARNING, "Player scale: server hitbox unavailable, only the client sees the size", t);
            return false;
        }
    }

    /** Поставить серверу размер игрока (каждый тик, пока размер не обычный). */
    static void apply(@NonNull Player player, double scale, @NonNull Logger log) {
        if (!init(player, log)) return;
        try {
            Object handle = getHandle.invoke(player);
            Object pose = getPose.invoke(handle);
            Object base = dimensions.invoke(handle, pose);
            float s = (float) scale;
            Object want = scaleSize.invoke(base, s);
            Object now = size.get(handle);
            float eye = (Float) eyeHeight.invoke(handle, pose, base) * s;
            if (now != null && same(now, want) && Math.abs(headHeight.getFloat(handle) - eye) < 1.0E-4F) return;
            size.set(handle, want);
            headHeight.setFloat(handle, eye);
            Location at = player.getLocation();
            setBox.invoke(handle, boxAt.invoke(want, at.getX(), at.getY(), at.getZ()));
        } catch (Throwable ignored) {
        }
    }

    /** Вернуть обычный размер (как его посчитало бы ядро). */
    static void reset(@NonNull Player player, @NonNull Logger log) {
        if (!init(player, log)) return;
        try {
            Object handle = getHandle.invoke(player);
            updateSize.invoke(handle);
            // Ядро при росте оставляет коробку у старого угла - ставим её по центру ног.
            Location at = player.getLocation();
            setBox.invoke(handle, boxAt.invoke(size.get(handle), at.getX(), at.getY(), at.getZ()));
        } catch (Throwable ignored) {
        }
    }

    private static boolean same(@NonNull Object a, @NonNull Object b) throws IllegalAccessException {
        return Math.abs(width.getFloat(a) - width.getFloat(b)) < 1.0E-4F
            && Math.abs(height.getFloat(a) - height.getFloat(b)) < 1.0E-4F;
    }
}
