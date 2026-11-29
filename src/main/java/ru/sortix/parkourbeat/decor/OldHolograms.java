package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * УДАЛЕНИЕ СТАРЫХ ГОЛОГРАММ (не наш декор).
 * <ul>
 *   <li>настоящие сущности с видимой подписью: стойки брони (любые, кроме видимых без
 *   подписи), облака эффектов, прочие невидимые сущности - так делают голограммы
 *   командами и многие плагины;</li>
 *   <li>голограммы DecentHolograms - через его API (если плагин стоит), с удалением
 *   из его файлов.</li>
 * </ul>
 * Голограмма обычно - столбик строк (по сущности на строку), поэтому удаляется весь
 * столбик, в который попал взгляд.
 */
public final class OldHolograms {
    private OldHolograms() {
    }

    /** Строка/голограмма-кандидат. */
    public static final class Found {
        public final Location at;
        public final String what;
        final Runnable remove;

        Found(Location at, String what, Runnable remove) {
            this.at = at;
            this.what = what;
            this.remove = remove;
        }
    }

    /** Удалить голограмму под взглядом (весь столбик строк). */
    public static int removeLooked(@NonNull Player player) {
        List<Found> all = collect(player, 24.0D);
        Location eye = player.getEyeLocation();
        Vector origin = eye.toVector();
        Vector dir = eye.getDirection();
        Found best = null;
        double bestDist = Double.MAX_VALUE;
        for (Found f : all) {
            // расстояние от луча взгляда до вертикального отрезка строки (подпись над точкой)
            double d = rayToSegment(origin, dir, f.at.toVector(), f.at.toVector().add(new Vector(0, 2.2, 0)));
            double along = f.at.toVector().subtract(origin).dot(dir);
            if (along < 0 || d > 0.8D) continue;
            if (d < bestDist) {
                bestDist = d;
                best = f;
            }
        }
        if (best == null) return 0;
        int removed = 0;
        for (Found f : all) {
            double dx = f.at.getX() - best.at.getX(), dz = f.at.getZ() - best.at.getZ();
            if (dx * dx + dz * dz <= 0.36D && Math.abs(f.at.getY() - best.at.getY()) <= 6.0D) {
                f.remove.run();
                removed++;
            }
        }
        return removed;
    }

    /** Удалить все в радиусе. */
    public static int removeNear(@NonNull Player player, double radius) {
        List<Found> all = collect(player, radius);
        for (Found f : all) f.remove.run();
        return all.size();
    }

    /** Что похоже на голограммы рядом (для /holo scanold). */
    @NonNull
    public static List<Found> scan(@NonNull Player player, double radius) {
        return collect(player, radius);
    }

    @NonNull
    private static List<Found> collect(@NonNull Player player, double radius) {
        List<Found> out = new ArrayList<>();
        Location center = player.getLocation();
        for (Entity e : player.getWorld().getNearbyEntities(center, radius, radius, radius)) {
            if (e instanceof Player || !isHologram(e)) continue;
            out.add(new Found(e.getLocation(), e.getType().name().toLowerCase() + " «" + e.getCustomName() + "»", e::remove));
        }
        out.addAll(decentHolograms(player, radius));
        return out;
    }

    private static boolean isHologram(@NonNull Entity e) {
        if (e.getCustomName() == null) return false;
        if (e instanceof ArmorStand) {
            ArmorStand stand = (ArmorStand) e;
            return !stand.isVisible() || stand.isMarker() || stand.isCustomNameVisible();
        }
        if (e instanceof AreaEffectCloud) return true;
        if (e instanceof LivingEntity && ((LivingEntity) e).isInvisible()) return e.isCustomNameVisible();
        return false;
    }

    private static double rayToSegment(@NonNull Vector o, @NonNull Vector d, @NonNull Vector a, @NonNull Vector b) {
        // ближайшие точки двух прямых, отрезок ограничен [0, 1]
        Vector u = d.clone().normalize();
        Vector v = b.clone().subtract(a);
        Vector w = o.clone().subtract(a);
        double uu = 1, uv = u.dot(v), vv = v.dot(v), uw = u.dot(w), vw = v.dot(w);
        double den = uu * vv - uv * uv;
        double s, t;
        if (den < 1.0E-9) {
            s = 0;
            t = vw / vv;
        } else {
            s = (uv * vw - vv * uw) / den;
            t = (uu * vw - uv * uw) / den;
        }
        t = Math.max(0, Math.min(1, t));
        s = Math.max(0, u.dot(a.clone().add(v.clone().multiply(t)).subtract(o)));
        Vector p = o.clone().add(u.clone().multiply(s));
        Vector q = a.clone().add(v.clone().multiply(t));
        return p.distance(q);
    }

    /** DecentHolograms: DecentHologramsAPI.get().getHologramManager().getHolograms(). */
    @NonNull
    private static List<Found> decentHolograms(@NonNull Player player, double radius) {
        List<Found> out = new ArrayList<>();
        if (Bukkit.getPluginManager().getPlugin("DecentHolograms") == null) return out;
        try {
            Class<?> api = Class.forName("eu.decentsoftware.holograms.api.DecentHologramsAPI");
            Object instance = api.getMethod("get").invoke(null);
            Object manager = instance.getClass().getMethod("getHologramManager").invoke(instance);
            Object holograms = manager.getClass().getMethod("getHolograms").invoke(manager);
            if (!(holograms instanceof Collection)) return out;
            for (Object hologram : new ArrayList<>((Collection<?>) holograms)) {
                Location at = location(hologram);
                if (at == null || at.getWorld() != player.getWorld()) continue;
                if (at.distanceSquared(player.getLocation()) > radius * radius) continue;
                Method delete = hologram.getClass().getMethod("delete");
                String name;
                try {
                    name = String.valueOf(hologram.getClass().getMethod("getName").invoke(hologram));
                } catch (Exception e) {
                    name = "?";
                }
                // DecentHolograms держит точку на верхней строке - опускаем к низу столбика
                Location base = at.clone().subtract(0, 1.5, 0);
                out.add(new Found(base, "DecentHolograms «" + name + "»", () -> {
                    try {
                        delete.invoke(hologram);
                    } catch (Exception ignored) {
                    }
                }));
            }
        } catch (Throwable ignored) {
            // другая версия API - просто без DecentHolograms
        }
        return out;
    }

    @Nullable
    private static Location location(@NonNull Object hologram) {
        try {
            Object at = hologram.getClass().getMethod("getLocation").invoke(hologram);
            return at instanceof Location ? (Location) at : null;
        } catch (Exception e) {
            return null;
        }
    }
}
