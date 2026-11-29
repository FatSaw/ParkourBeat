package ru.sortix.parkourbeat.path;

import lombok.NonNull;
import org.bukkit.Color;
import org.bukkit.Location;
import ru.sortix.parkourbeat.levels.Waypoint;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * ПУТЬ ИЗ ПОТОКА ЧАСТИЦ TRAIL.
 * <p>
 * Геометрия та же, что у пыли: точки строителя (с точностью до пикселя), прямые между
 * ними, прыжок кубической кривой Безье с опорами на 25% и 75% пути, поднятыми на высоту
 * прыжка, кольцо прыжка радиусом 0.3 в точке отрыва. Отличия:
 * <ul>
 *   <li>углы между двумя прямыми скругляются (точки отрыва и приземления не трогаются);</li>
 *   <li>весь путь висит на 0.2 над точками, и дуга прыжка тоже, без ступеньки на отрыве;</li>
 *   <li>вместо точек - отрезки, по которым летят частицы trail: три струйки трубкой.</li>
 * </ul>
 * Каждые 2 тика из начала каждого отрезка вылетает новая частица, время пролёта кратно
 * 2 тикам: поэтому на стыках поток не рвётся.
 */
public final class TrailPath {
    public static final double LIFT = 0.2;
    private static final double NODE_STEP = 0.8;
    private static final double SPEED = 0.08;          // блоков за тик
    private static final double CORNER_RADIUS = 0.6;
    private static final double SEGMENT_LENGTH = 0.25; // шаг дуги прыжка, как у пыли
    private static final double RING_RADIUS = 0.3;
    private static final int RING_CHORDS = 12;

    /** Одна струйка между двумя узлами. group 0 вылетает в чётные тики, 1 - в нечётные. */
    public static final class Emission {
        public final double x, y, z, tx, ty, tz;
        public final int duration;
        public final int rgb;
        public final boolean jump;
        public final int group;

        Emission(double[] a, double[] b, int duration, int rgb, boolean jump, int group) {
            this.x = a[0]; this.y = a[1]; this.z = a[2];
            this.tx = b[0]; this.ty = b[1]; this.tz = b[2];
            this.duration = duration;
            this.rgb = rgb;
            this.jump = jump;
            this.group = group;
        }
    }

    private final List<Emission> emissions;

    private TrailPath(@NonNull List<Emission> emissions) {
        this.emissions = emissions;
    }

    @NonNull
    public List<Emission> getEmissions() {
        return this.emissions;
    }

    // ------------------------------------------------------------------ построение

    private static final class Pt {
        final double[] p;
        final int rgb;

        Pt(double[] p, int rgb) {
            this.p = p;
            this.rgb = rgb;
        }
    }

    @NonNull
    public static TrailPath build(@NonNull List<Waypoint> waypoints, @Nullable Predicate<Location> hidden) {
        List<Emission> out = new ArrayList<>();
        int n = waypoints.size();
        if (n < 2) return new TrailPath(out);

        double[][] w = new double[n][];
        for (int i = 0; i < n; i++) {
            Location l = waypoints.get(i).getLocation();
            w[i] = new double[]{l.getX(), l.getY() + LIFT, l.getZ()};
        }

        // радиусы скругления углов: только между двумя прямыми
        double[] radius = new double[n];
        for (int i = 1; i < n - 1; i++) {
            if (waypoints.get(i - 1).getHeight() > 0 || waypoints.get(i).getHeight() > 0) continue;
            double lp = dist(w[i - 1], w[i]), ln = dist(w[i], w[i + 1]);
            if (lp < 1e-6 || ln < 1e-6) continue;
            double[] dp = dir(w[i - 1], w[i]), dn = dir(w[i], w[i + 1]);
            double cos = dp[0] * dn[0] + dp[1] * dn[1] + dp[2] * dn[2];
            if (cos > Math.cos(Math.toRadians(4))) continue;      // почти прямо: не трогаем
            radius[i] = Math.min(CORNER_RADIUS, Math.min(lp, ln) * 0.45);
        }

        List<List<Pt>> runs = new ArrayList<>();
        List<Pt> run = new ArrayList<>();
        for (int i = 0; i < n - 1; i++) {
            Waypoint wp = waypoints.get(i);
            if (hidden != null && hidden.test(wp.getLocation())) {
                if (run.size() > 1) runs.add(run);
                run = new ArrayList<>();
                continue;
            }
            int rgb = wp.getColor().asRGB();
            double[] a = w[i], b = w[i + 1];
            double h = wp.getHeight();
            if (h > 0) {
                Color jc = wp.getJumpColor();
                int jumpRgb = jc != null ? jc.asRGB() : invert(rgb);
                addRing(out, waypoints.get(i).getLocation(), jumpRgb);

                double[] d = sub(b, a);
                double[] c1 = {a[0] + d[0] * 0.25, a[1] + d[1] * 0.25 + h, a[2] + d[2] * 0.25};
                double[] c2 = {a[0] + d[0] * 0.75, a[1] + d[1] * 0.75 + h, a[2] + d[2] * 0.75};
                double len = Math.sqrt(dist(a, b) * dist(a, b) + h * h);
                int seg = Math.max(1, (int) Math.ceil(len / SEGMENT_LENGTH));
                for (int k = 0; k <= seg; k++) add(run, new Pt(bezier(a, c1, c2, b, k / (double) seg), rgb));
            } else {
                double[] dv = dir(a, b);
                double from = radius[i], to = dist(a, b) - radius[i + 1];
                if (to < from) to = from;
                add(run, new Pt(along(a, dv, from), rgb));
                add(run, new Pt(along(a, dv, to), rgb));
                if (radius[i + 1] > 0) {
                    // скругление в точке i+1: квадратичная кривая от «за r до угла» к «через r после»
                    double[] dn = dir(b, w[i + 2]);
                    double[] p0 = along(b, dv, -radius[i + 1]);
                    double[] p2 = along(b, dn, radius[i + 1]);
                    int nextRgb = waypoints.get(i + 1).getColor().asRGB();
                    for (int k = 1; k < 6; k++) {
                        double t = k / 6.0, u = 1 - t;
                        double[] q = new double[3];
                        for (int j = 0; j < 3; j++) q[j] = u * u * p0[j] + 2 * u * t * b[j] + t * t * p2[j];
                        add(run, new Pt(q, k < 3 ? rgb : nextRgb));
                    }
                }
            }
        }
        if (run.size() > 1) runs.add(run);

        for (List<Pt> r : runs) addFlow(out, r);
        return new TrailPath(out);
    }

    private static void addFlow(@NonNull List<Emission> out, @NonNull List<Pt> pts) {
        // узлы: все точки пути плюс промежуточные через ~0.8 блока
        List<Pt> nodes = new ArrayList<>();
        for (int i = 0; i < pts.size() - 1; i++) {
            Pt a = pts.get(i), b = pts.get(i + 1);
            int k = Math.max(1, (int) Math.round(dist(a.p, b.p) / NODE_STEP));
            for (int s = 0; s < k; s++) nodes.add(new Pt(lerp(a.p, b.p, s / (double) k), a.rgb));
        }
        nodes.add(pts.get(pts.size() - 1));
        double[][] lanes = {{-0.02, 0.0, 0}, {0.02, 0.0, 1}};
        for (int i = 0; i < nodes.size() - 1; i++) {
            Pt a = nodes.get(i), b = nodes.get(i + 1);
            double len = dist(a.p, b.p);
            if (len < 1e-4) continue;
            int duration = Math.max(2, 2 * (int) Math.round(len / SPEED / 2.0));
            double[] sa = side(nodes, i), sb = side(nodes, i + 1);
            for (double[] lane : lanes) {
                double[] pa = {a.p[0] + sa[0] * lane[0], a.p[1] + lane[1], a.p[2] + sa[1] * lane[0]};
                double[] pb = {b.p[0] + sb[0] * lane[0], b.p[1] + lane[1], b.p[2] + sb[1] * lane[0]};
                out.add(new Emission(pa, pb, duration, a.rgb, false, (int) lane[2]));
            }
        }
    }

    private static void addRing(@NonNull List<Emission> out, @NonNull Location center, int rgb) {
        double[][] c = new double[RING_CHORDS][];
        for (int i = 0; i < RING_CHORDS; i++) {
            double a = 2 * Math.PI * i / RING_CHORDS;
            c[i] = new double[]{center.getX() + RING_RADIUS * Math.cos(a), center.getY() + 0.05,
                center.getZ() + RING_RADIUS * Math.sin(a)};
        }
        // все хорды каждые 2 тика, пролёт 2 тика: круг крутится без разрывов
        for (int i = 0; i < RING_CHORDS; i++) out.add(new Emission(c[i], c[(i + 1) % RING_CHORDS], 2, rgb, true, 0));
    }

    // ------------------------------------------------------------------ математика

    private static void add(@NonNull List<Pt> run, @NonNull Pt p) {
        if (!run.isEmpty() && dist(run.get(run.size() - 1).p, p.p) < 1e-6) return;
        run.add(p);
    }

    private static double[] side(@NonNull List<Pt> nodes, int i) {
        double[] a = nodes.get(Math.max(0, i - 1)).p, b = nodes.get(Math.min(nodes.size() - 1, i + 1)).p;
        double dx = b[0] - a[0], dz = b[2] - a[2], h = Math.hypot(dx, dz);
        if (h < 1e-9) return new double[]{1, 0};
        return new double[]{-dz / h, dx / h};
    }

    private static int invert(int rgb) {
        return (~rgb) & 0xFFFFFF;
    }

    private static double[] bezier(double[] p0, double[] p1, double[] p2, double[] p3, double t) {
        double u = 1 - t;
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) {
            r[i] = u * u * u * p0[i] + 3 * u * u * t * p1[i] + 3 * u * t * t * p2[i] + t * t * t * p3[i];
        }
        return r;
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double dist(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double[] dir(double[] a, double[] b) {
        double l = dist(a, b);
        if (l < 1e-12) return new double[]{0, 0, 0};
        return new double[]{(b[0] - a[0]) / l, (b[1] - a[1]) / l, (b[2] - a[2]) / l};
    }

    private static double[] along(double[] a, double[] d, double t) {
        return new double[]{a[0] + d[0] * t, a[1] + d[1] * t, a[2] + d[2] * t};
    }

    private static double[] lerp(double[] a, double[] b, double t) {
        return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }
}
