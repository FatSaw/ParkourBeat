package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import org.bukkit.util.Vector;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/** Повороты (кватернионы) и коробки объектов декора для наведения и выбора. */
final class DecorMath {
    private DecorMath() {
    }

    /**
     * Кватернион (x, y, z, w) поворота: сначала крен вокруг Z, затем наклон вокруг X,
     * затем поворот вокруг вертикали. Угол yaw - как у игрока (0 = на юг).
     */
    @NonNull
    static float[] quaternion(float yawDeg, float pitchDeg, float rollDeg) {
        float[] qy = axis(0, 1, 0, Math.toRadians(-yawDeg));
        float[] qx = axis(1, 0, 0, Math.toRadians(pitchDeg));
        float[] qz = axis(0, 0, 1, Math.toRadians(rollDeg));
        return multiply(multiply(qy, qx), qz);
    }

    @NonNull
    private static float[] axis(double x, double y, double z, double angle) {
        double s = Math.sin(angle / 2.0D);
        return new float[]{(float) (x * s), (float) (y * s), (float) (z * s), (float) Math.cos(angle / 2.0D)};
    }

    @NonNull
    private static float[] multiply(@NonNull float[] a, @NonNull float[] b) {
        return new float[]{
            a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
            a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
            a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
            a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
        };
    }

    /** v' = q * v * q^-1. */
    @NonNull
    static float[] rotate(@NonNull float[] q, float vx, float vy, float vz) {
        float x = q[0], y = q[1], z = q[2], w = q[3];
        float tx = 2 * (y * vz - z * vy);
        float ty = 2 * (z * vx - x * vz);
        float tz = 2 * (x * vy - y * vx);
        return new float[]{
            vx + w * tx + (y * tz - z * ty),
            vy + w * ty + (z * tx - x * tz),
            vz + w * tz + (x * ty - y * tx)
        };
    }

    /**
     * Коробка объекта (minX, minY, minZ, maxX, maxY, maxZ) - примерная, только для
     * наведения курсором: текст считается по числу символов, моб - по типу.
     */
    @NonNull
    static double[] box(@NonNull DecorObject o) {
        if (o.parent != null) return box(o.parent);
        if (o.type == DecorObject.Type.HITBOX) {
            return new double[]{o.x - o.scaleX / 2, o.y, o.z - o.scaleX / 2, o.x + o.scaleX / 2, o.y + o.scaleY, o.z + o.scaleX / 2};
        }
        switch (o.type) {
            case MODEL: {
                ru.sortix.parkourbeat.decor.model.BdeModel model = o.model();
                float[] b = model == null ? new float[]{-0.5F, 0, -0.5F, 0.5F, 1, 0.5F} : model.bounds;
                float[] q = quaternion(o.yaw, o.pitch, o.roll);
                double[] out = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
                for (int i = 0; i < 8; i++) {
                    float[] c = rotate(q, ((i & 1) == 0 ? b[0] : b[3]) * o.scaleX,
                        ((i & 2) == 0 ? b[1] : b[4]) * o.scaleY, ((i & 4) == 0 ? b[2] : b[5]) * o.scaleZ);
                    double[] p = {o.x + c[0], o.y + c[1], o.z + c[2]};
                    for (int k = 0; k < 3; k++) {
                        out[k] = Math.min(out[k], p[k]);
                        out[k + 3] = Math.max(out[k + 3], p[k]);
                    }
                }
                return out;
            }
            case BLOCK: {
                float[] q = quaternion(o.yaw, o.pitch, o.roll);
                double hx = 0, hy = 0, hz = 0;
                for (int sx = -1; sx <= 1; sx += 2) {
                    for (int sy = -1; sy <= 1; sy += 2) {
                        for (int sz = -1; sz <= 1; sz += 2) {
                            float[] c = rotate(q, sx * 0.5F * o.scaleX, sy * 0.5F * o.scaleY, sz * 0.5F * o.scaleZ);
                            hx = Math.max(hx, Math.abs(c[0]));
                            hy = Math.max(hy, Math.abs(c[1]));
                            hz = Math.max(hz, Math.abs(c[2]));
                        }
                    }
                }
                return new double[]{o.x - hx, o.y - hy, o.z - hz, o.x + hx, o.y + hy, o.z + hz};
            }
            case TEXT: {
                String[] lines = DecorPackets.plainLines(o);
                int widest = 1;
                for (String line : lines) widest = Math.max(widest, line.length() * 6);
                double width = Math.min(widest, Math.max(10, o.lineWidth)) * 0.025D * o.scaleX;
                double height = (lines.length * 10 + 2) * 0.025D * o.scaleY;
                double half = Math.max(0.25D, width / 2.0D);
                return new double[]{o.x - half, o.y, o.z - half, o.x + half, o.y + height, o.z + half};
            }
            default: {
                double[] size = mobSize(o.mob);
                double k = (o.baby ? 0.5D : 1.0D) * Math.max(0.0625D, o.scaleY);
                double w = size[0] / 2.0D * k;
                double h = size[1] * k;
                return new double[]{o.x - w, o.y, o.z - w, o.x + w, o.y + h, o.z + w};
            }
        }
    }

    /** Ширина и высота моба (примерно, для наведения). */
    @NonNull
    private static double[] mobSize(@NonNull String mob) {
        String key = mob.toLowerCase(Locale.ROOT).replace("minecraft:", "");
        if (key.endsWith("boat") || key.endsWith("raft")) return new double[]{1.4, 0.6};
        if (key.endsWith("minecart")) return new double[]{1.0, 0.7};
        if (key.equals("end_crystal")) return new double[]{2.0, 2.0};
        switch (key) {
            case "chicken": case "parrot": case "bat": case "rabbit": case "silverfish": case "endermite":
            case "cod": case "salmon": case "tropical_fish": case "pufferfish": case "frog": case "tadpole":
            case "bee": case "vex": case "allay":
                return new double[]{0.5, 0.7};
            case "pig": case "sheep": case "wolf": case "fox": case "cat": case "ocelot": case "turtle":
            case "axolotl": case "spider": case "cave_spider": case "panda": case "goat": case "polar_bear":
                return new double[]{1.0, 1.0};
            case "cow": case "mooshroom": case "horse": case "donkey": case "mule": case "skeleton_horse":
            case "zombie_horse": case "llama": case "trader_llama": case "strider": case "hoglin": case "zoglin":
                return new double[]{1.3, 1.6};
            case "camel": case "sniffer": case "ravager":
                return new double[]{1.9, 2.0};
            case "iron_golem": case "enderman": case "warden": case "wither_skeleton":
                return new double[]{1.2, 2.8};
            case "ghast":
                return new double[]{4.0, 4.0};
            case "giant":
                return new double[]{3.6, 12.0};
            case "slime": case "magma_cube":
                return new double[]{1.0, 1.0};
            default:
                return new double[]{0.7, 1.9};
        }
    }

    /**
     * Точное попадание луча по самому объекту: у блока - по повёрнутому и растянутому
     * кубу, у модели - по каждой её части (а не по общей коробке). Остальное - по коробке.
     */
    @Nullable
    static Double rayExact(@NonNull DecorObject o, @Nullable List<DecorObject> parts,
                           @NonNull Vector origin, @NonNull Vector dir, double maxDistance) {
        if (o.type == DecorObject.Type.MODEL && parts != null && !parts.isEmpty()) {
            Double best = null;
            for (DecorObject part : parts) {
                if (part.display == null) continue;
                float lo = part.type == DecorObject.Type.BLOCK ? 0F : -0.5F;
                float hi = part.type == DecorObject.Type.BLOCK ? 1F : 0.5F;
                Double t = rayDisplay(origin, dir, part.x, part.y, part.z, part.display, lo, hi, maxDistance);
                if (t != null && (best == null || t < best)) best = t;
            }
            return best;
        }
        if (o.type == DecorObject.Type.BLOCK) {
            float[] q = quaternion(o.yaw, o.pitch, o.roll);
            float[] c = rotate(q, 0.5F * o.scaleX, 0.5F * o.scaleY, 0.5F * o.scaleZ);
            float[] d = {-c[0], -c[1], -c[2], q[0], q[1], q[2], q[3], o.scaleX, o.scaleY, o.scaleZ, 0, 0, 0, 1};
            return rayDisplay(origin, dir, o.x, o.y, o.z, d, 0F, 1F, maxDistance);
        }
        return rayBox(origin, dir, box(o), maxDistance);
    }

    /** Луч против куба [lo, hi]^3 дисплея с положением d (сдвиг, левый поворот, размер, правый поворот). */
    @Nullable
    private static Double rayDisplay(@NonNull Vector origin, @NonNull Vector dir, double ex, double ey, double ez,
                                     @NonNull float[] d, float lo, float hi, double maxDistance) {
        float[] p = {(float) (origin.getX() - ex - d[0]), (float) (origin.getY() - ey - d[1]), (float) (origin.getZ() - ez - d[2])};
        float[] v = {(float) dir.getX(), (float) dir.getY(), (float) dir.getZ()};
        float[] lInv = {-d[3], -d[4], -d[5], d[6]};
        float[] rInv = {-d[10], -d[11], -d[12], d[13]};
        p = rotate(lInv, p[0], p[1], p[2]);
        v = rotate(lInv, v[0], v[1], v[2]);
        for (int k = 0; k < 3; k++) {
            float s = d[7 + k];
            // плоские части (толщина почти 0) считаем толщиной хотя бы в 0.05
            if (Math.abs(s) < 0.05F) s = s < 0 ? -0.05F : 0.05F;
            p[k] /= s;
            v[k] /= s;
        }
        p = rotate(rInv, p[0], p[1], p[2]);
        v = rotate(rInv, v[0], v[1], v[2]);
        double tMin = 0.0D, tMax = maxDistance;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(v[axis]) < 1.0E-9) {
                if (p[axis] < lo || p[axis] > hi) return null;
                continue;
            }
            double t1 = (lo - p[axis]) / v[axis];
            double t2 = (hi - p[axis]) / v[axis];
            if (t1 > t2) {
                double t = t1;
                t1 = t2;
                t2 = t;
            }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin > tMax) return null;
        }
        return tMin;
    }

    /** Расстояние по лучу до коробки, null - луч мимо. */
    @Nullable
    static Double rayBox(@NonNull Vector origin, @NonNull Vector dir, @NonNull double[] box, double maxDistance) {
        double tMin = 0.0D, tMax = maxDistance;
        double[] o = {origin.getX(), origin.getY(), origin.getZ()};
        double[] d = {dir.getX(), dir.getY(), dir.getZ()};
        for (int axis = 0; axis < 3; axis++) {
            double min = box[axis], max = box[axis + 3];
            if (Math.abs(d[axis]) < 1.0E-9D) {
                if (o[axis] < min || o[axis] > max) return null;
                continue;
            }
            double t1 = (min - o[axis]) / d[axis];
            double t2 = (max - o[axis]) / d[axis];
            if (t1 > t2) {
                double t = t1;
                t1 = t2;
                t2 = t;
            }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin > tMax) return null;
        }
        return tMin;
    }
}
