package ru.sortix.parkourbeat.item;

import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import javax.annotation.Nullable;
import java.lang.reflect.Method;

/**
 * Цвет предмета для слоя, который красит клиент (наконечник маркера пути).
 * <p>
 * На 1.16 цвет есть только у кожаной брони, но в NBT {@code display.color} можно
 * положить любому предмету: ViaVersion переносит его клиенту 26.x как {@code dyed_color},
 * а модель в ресурспаке красит им свой слой (tint {@code minecraft:dye}).
 * Через ItemMeta Bukkit этот тег у обычных предметов теряет, поэтому пишем прямо в NBT.
 */
public final class ItemTint {
    private static boolean ready;
    private static Method asNmsCopy, asCraftMirror, getOrCreateTag, getTag, getCompound, set, setInt, hasKey, getInt;

    private ItemTint() {
    }

    private static boolean init() {
        if (ready) return asNmsCopy != null;
        ready = true;
        try {
            String craft = Bukkit.getServer().getClass().getPackage().getName();
            Class<?> craftStack = Class.forName(craft + ".inventory.CraftItemStack");
            asNmsCopy = craftStack.getMethod("asNMSCopy", ItemStack.class);
            Class<?> nmsStack = asNmsCopy.getReturnType();
            asCraftMirror = craftStack.getMethod("asCraftMirror", nmsStack);
            getOrCreateTag = nmsStack.getMethod("getOrCreateTag");
            getTag = nmsStack.getMethod("getTag");
            Class<?> compound = getOrCreateTag.getReturnType();
            Class<?> base = Class.forName(compound.getPackage().getName() + ".NBTBase");
            getCompound = compound.getMethod("getCompound", String.class);
            set = compound.getMethod("set", String.class, base);
            setInt = compound.getMethod("setInt", String.class, int.class);
            hasKey = compound.getMethod("hasKey", String.class);
            getInt = compound.getMethod("getInt", String.class);
            return true;
        } catch (Throwable t) {
            asNmsCopy = null;
            return false;
        }
    }

    /** Копия предмета с цветом {@code rgb}; если не вышло, сам предмет. */
    @NonNull
    public static ItemStack withColor(@NonNull ItemStack stack, int rgb) {
        if (!init()) return stack;
        try {
            Object nms = asNmsCopy.invoke(null, stack);
            Object tag = getOrCreateTag.invoke(nms);
            Object display = getCompound.invoke(tag, "display");
            setInt.invoke(display, "color", rgb & 0xFFFFFF);
            set.invoke(tag, "display", display);
            return (ItemStack) asCraftMirror.invoke(null, nms);
        } catch (Throwable t) {
            return stack;
        }
    }

    /** Цвет предмета или null, если его нет. */
    @Nullable
    public static Integer colorOf(@Nullable ItemStack stack) {
        if (stack == null || !init()) return null;
        try {
            Object nms = asNmsCopy.invoke(null, stack);
            Object tag = getTag.invoke(nms);
            if (tag == null || !(boolean) hasKey.invoke(tag, "display")) return null;
            Object display = getCompound.invoke(tag, "display");
            if (!(boolean) hasKey.invoke(display, "color")) return null;
            return ((int) getInt.invoke(display, "color")) & 0xFFFFFF;
        } catch (Throwable t) {
            return null;
        }
    }
}
