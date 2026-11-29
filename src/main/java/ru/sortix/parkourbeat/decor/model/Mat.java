package ru.sortix.parkourbeat.decor.model;

import lombok.NonNull;

/**
 * Матрицы 4x4 (по строкам, как {@code transformation:[16 чисел]} в Minecraft) и
 * разложение матрицы в то, что понимает дисплей: сдвиг, левый поворот, размер, правый
 * поворот (M = T * L * S * R) - так же, как это делает сама игра.
 */
public final class Mat {
    private Mat() {
    }

    @NonNull
    public static float[] identity() {
        return new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    @NonNull
    public static float[] mul(@NonNull float[] a, @NonNull float[] b) {
        float[] out = new float[16];
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) sum += a[r * 4 + k] * b[k * 4 + c];
                out[r * 4 + c] = sum;
            }
        }
        return out;
    }

    /** Поворот (кватернион x y z w) и размер, без сдвига: R * S. */
    @NonNull
    public static float[] rotScale(@NonNull float[] q, float sx, float sy, float sz) {
        float x = q[0], y = q[1], z = q[2], w = q[3];
        float[] r = {
            1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
            2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
            2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)};
        return new float[]{
            r[0] * sx, r[1] * sy, r[2] * sz, 0,
            r[3] * sx, r[4] * sy, r[5] * sz, 0,
            r[6] * sx, r[7] * sy, r[8] * sz, 0,
            0, 0, 0, 1};
    }

    /** Точка через матрицу. */
    @NonNull
    public static float[] apply(@NonNull float[] m, float x, float y, float z) {
        return new float[]{
            m[0] * x + m[1] * y + m[2] * z + m[3],
            m[4] * x + m[5] * y + m[6] * z + m[7],
            m[8] * x + m[9] * y + m[10] * z + m[11]};
    }

    /**
     * Разложить: {tx, ty, tz, lx, ly, lz, lw, sx, sy, sz, rx, ry, rz, rw}.
     * 3x3 часть раскладывается SVD: A = U * S * V^T, левый поворот U, правый V^T.
     */
    @NonNull
    public static float[] decompose(@NonNull float[] m) {
        double[][] a = {
            {m[0], m[1], m[2]},
            {m[4], m[5], m[6]},
            {m[8], m[9], m[10]}};
        // B = A^T A
        double[][] b = new double[3][3];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                double sum = 0;
                for (int k = 0; k < 3; k++) sum += a[k][r] * a[k][c];
                b[r][c] = sum;
            }
        }
        double[][] v = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        jacobi(b, v);
        double[] sigma = new double[3];
        for (int k = 0; k < 3; k++) sigma[k] = Math.sqrt(Math.max(0, b[k][k]));
        if (det(v) < 0) {
            for (int r = 0; r < 3; r++) v[r][2] = -v[r][2];
        }
        // U = A V / sigma
        double[][] u = new double[3][3];
        double maxSigma = Math.max(sigma[0], Math.max(sigma[1], sigma[2]));
        boolean[] ok = new boolean[3];
        for (int k = 0; k < 3; k++) {
            if (sigma[k] <= 1.0E-7 * Math.max(1, maxSigma)) continue;
            for (int r = 0; r < 3; r++) {
                double sum = 0;
                for (int c = 0; c < 3; c++) sum += a[r][c] * v[c][k];
                u[r][k] = sum / sigma[k];
            }
            ok[k] = true;
        }
        fixBasis(u, ok);
        if (det(u) < 0) {
            // отражение: пусть его несёт отрицательный размер
            int k = 2;
            for (int r = 0; r < 3; r++) u[r][k] = -u[r][k];
            sigma[k] = -sigma[k];
        }
        double[] lq = quat(u);
        // R = V^T
        double[][] vt = {
            {v[0][0], v[1][0], v[2][0]},
            {v[0][1], v[1][1], v[2][1]},
            {v[0][2], v[1][2], v[2][2]}};
        double[] rq = quat(vt);
        return new float[]{m[3], m[7], m[11],
            (float) lq[0], (float) lq[1], (float) lq[2], (float) lq[3],
            (float) sigma[0], (float) sigma[1], (float) sigma[2],
            (float) rq[0], (float) rq[1], (float) rq[2], (float) rq[3]};
    }

    /** Достроить недостающие столбцы до ортонормированного базиса. */
    private static void fixBasis(double[][] u, boolean[] ok) {
        int count = (ok[0] ? 1 : 0) + (ok[1] ? 1 : 0) + (ok[2] ? 1 : 0);
        if (count == 0) {
            for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) u[r][c] = r == c ? 1 : 0;
            return;
        }
        if (count == 1) {
            int k = ok[0] ? 0 : ok[1] ? 1 : 2;
            double[] a = col(u, k);
            double[] helper = Math.abs(a[0]) < 0.9 ? new double[]{1, 0, 0} : new double[]{0, 1, 0};
            double[] b = normalize(cross(a, helper));
            int k2 = (k + 1) % 3;
            setCol(u, k2, b);
            ok[k2] = true;
        }
        for (int k = 0; k < 3; k++) {
            if (ok[k]) continue;
            double[] a = col(u, (k + 1) % 3);
            double[] b = col(u, (k + 2) % 3);
            setCol(u, k, normalize(cross(a, b)));
            ok[k] = true;
        }
    }

    private static double[] col(double[][] m, int k) {
        return new double[]{m[0][k], m[1][k], m[2][k]};
    }

    private static void setCol(double[][] m, int k, double[] v) {
        for (int r = 0; r < 3; r++) m[r][k] = v[r];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalize(double[] a) {
        double len = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        if (len < 1.0E-12) return new double[]{1, 0, 0};
        return new double[]{a[0] / len, a[1] / len, a[2] / len};
    }

    private static double det(double[][] m) {
        return m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1])
            - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
            + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
    }

    /** Собственные векторы симметричной 3x3 (Якоби): b становится диагональной, v - векторы по столбцам. */
    private static void jacobi(double[][] b, double[][] v) {
        for (int sweep = 0; sweep < 60; sweep++) {
            double off = Math.abs(b[0][1]) + Math.abs(b[0][2]) + Math.abs(b[1][2]);
            if (off < 1.0E-12) return;
            for (int p = 0; p < 2; p++) {
                for (int q = p + 1; q < 3; q++) {
                    if (Math.abs(b[p][q]) < 1.0E-15) continue;
                    double theta = (b[q][q] - b[p][p]) / (2 * b[p][q]);
                    double t = Math.signum(theta) / (Math.abs(theta) + Math.sqrt(theta * theta + 1));
                    if (theta == 0) t = 1;
                    double c = 1 / Math.sqrt(t * t + 1), s = t * c;
                    for (int k = 0; k < 3; k++) {
                        double bkp = b[k][p], bkq = b[k][q];
                        b[k][p] = c * bkp - s * bkq;
                        b[k][q] = s * bkp + c * bkq;
                    }
                    for (int k = 0; k < 3; k++) {
                        double bpk = b[p][k], bqk = b[q][k];
                        b[p][k] = c * bpk - s * bqk;
                        b[q][k] = s * bpk + c * bqk;
                    }
                    for (int k = 0; k < 3; k++) {
                        double vkp = v[k][p], vkq = v[k][q];
                        v[k][p] = c * vkp - s * vkq;
                        v[k][q] = s * vkp + c * vkq;
                    }
                }
            }
        }
    }

    /** Кватернион (x y z w) из матрицы поворота. */
    private static double[] quat(double[][] m) {
        double trace = m[0][0] + m[1][1] + m[2][2];
        double x, y, z, w;
        if (trace > 0) {
            double s = Math.sqrt(trace + 1.0) * 2;
            w = 0.25 * s;
            x = (m[2][1] - m[1][2]) / s;
            y = (m[0][2] - m[2][0]) / s;
            z = (m[1][0] - m[0][1]) / s;
        } else if (m[0][0] > m[1][1] && m[0][0] > m[2][2]) {
            double s = Math.sqrt(1.0 + m[0][0] - m[1][1] - m[2][2]) * 2;
            w = (m[2][1] - m[1][2]) / s;
            x = 0.25 * s;
            y = (m[0][1] + m[1][0]) / s;
            z = (m[0][2] + m[2][0]) / s;
        } else if (m[1][1] > m[2][2]) {
            double s = Math.sqrt(1.0 + m[1][1] - m[0][0] - m[2][2]) * 2;
            w = (m[0][2] - m[2][0]) / s;
            x = (m[0][1] + m[1][0]) / s;
            y = 0.25 * s;
            z = (m[1][2] + m[2][1]) / s;
        } else {
            double s = Math.sqrt(1.0 + m[2][2] - m[0][0] - m[1][1]) * 2;
            w = (m[1][0] - m[0][1]) / s;
            x = (m[0][2] + m[2][0]) / s;
            y = (m[1][2] + m[2][1]) / s;
            z = 0.25 * s;
        }
        double len = Math.sqrt(x * x + y * y + z * z + w * w);
        return new double[]{x / len, y / len, z / len, w / len};
    }
}
