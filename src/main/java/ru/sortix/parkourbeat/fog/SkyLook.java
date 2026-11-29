package ru.sortix.parkourbeat.fog;

import lombok.NonNull;

import javax.annotation.Nullable;

/**
 * СВОЁ НЕБО: цвет неба, цвет заката и положение солнца.
 * <p>
 * Любое поле может быть пустым - тогда оно обычное, как у выбранного времени суток.
 * <ul>
 *   <li>{@code sky} - цвет неба (у горизонта клиент рисует его чуть светлее);</li>
 *   <li>{@code sunset} - цвет заката, {@code sunsetStrength} - насколько он яркий (0..255);</li>
 *   <li>{@code sun} - положение солнца в градусах: 0 - полдень, 90 - закат на западе,
 *   180 - полночь, 270 - рассвет на востоке. Свет мира от него не меняется;</li>
 *   <li>{@code moon} - положение луны, в тех же градусах (обычно напротив солнца).</li>
 * </ul>
 */
public final class SkyLook {
    public static final SkyLook EMPTY = new SkyLook(null, null, 0, null, null);
    public static final int DEFAULT_SUNSET_STRENGTH = 200;

    private final @Nullable Integer sky;
    private final @Nullable Integer sunset;
    private final int sunsetStrength;
    private final @Nullable Float sun;
    private final @Nullable Float moon;

    public SkyLook(@Nullable Integer sky, @Nullable Integer sunset, int sunsetStrength, @Nullable Float sun) {
        this(sky, sunset, sunsetStrength, sun, null);
    }

    public SkyLook(@Nullable Integer sky, @Nullable Integer sunset, int sunsetStrength, @Nullable Float sun, @Nullable Float moon) {
        this.sky = sky == null ? null : sky & 0xFFFFFF;
        this.sunset = sunset == null ? null : sunset & 0xFFFFFF;
        this.sunsetStrength = Math.max(0, Math.min(255, sunsetStrength));
        this.sun = sun == null || Float.isNaN(sun) ? null : normalizeAngle(sun);
        this.moon = moon == null || Float.isNaN(moon) ? null : normalizeAngle(moon);
    }

    public static float normalizeAngle(float angle) {
        float a = angle % 360.0F;
        return a < 0 ? a + 360.0F : a;
    }

    @Nullable
    public Integer getSky() {
        return this.sky;
    }

    @Nullable
    public Integer getSunset() {
        return this.sunset;
    }

    public int getSunsetStrength() {
        return this.sunsetStrength;
    }

    @Nullable
    public Float getSun() {
        return this.sun;
    }

    @Nullable
    public Float getMoon() {
        return this.moon;
    }

    public boolean isEmpty() {
        return this.sky == null && this.sunset == null && this.sun == null && this.moon == null;
    }

    @NonNull
    public SkyLook withSky(@Nullable Integer sky) {
        return new SkyLook(sky, this.sunset, this.sunsetStrength, this.sun, this.moon);
    }

    @NonNull
    public SkyLook withSunset(@Nullable Integer sunset) {
        int strength = sunset != null && this.sunset == null && this.sunsetStrength == 0 ? DEFAULT_SUNSET_STRENGTH : this.sunsetStrength;
        return new SkyLook(this.sky, sunset, strength, this.sun, this.moon);
    }

    @NonNull
    public SkyLook withSunsetStrength(int strength) {
        return new SkyLook(this.sky, this.sunset, strength, this.sun, this.moon);
    }

    @NonNull
    public SkyLook withSun(@Nullable Float sun) {
        return new SkyLook(this.sky, this.sunset, this.sunsetStrength, sun, this.moon);
    }

    @NonNull
    public SkyLook withMoon(@Nullable Float moon) {
        return new SkyLook(this.sky, this.sunset, this.sunsetStrength, this.sun, moon);
    }

    /**
     * Куда смотрит игрок - в градусы солнца или луны. Солнце и луна ходят по кругу
     * восток - зенит - запад (восток это +X), поэтому берётся только наклон взгляда
     * в этой плоскости: 0 - прямо вверх, 90 - запад, 270 - восток.
     */
    public static float angleFromLook(double dirX, double dirY) {
        if (Math.abs(dirX) < 1.0E-6 && Math.abs(dirY) < 1.0E-6) return 0.0F;
        return normalizeAngle((float) Math.toDegrees(Math.atan2(-dirX, dirY)));
    }

    @NonNull
    public static String hex(int rgb) {
        return String.format("#%06X", rgb & 0xFFFFFF);
    }

    /** Положение солнца, которое клиент сам показал бы в это время суток (без плавности). */
    public static float vanillaSunAngle(long dayTime) {
        return normalizeAngle((dayTime - 6000L) / 24000.0F * 360.0F);
    }

    /**
     * Плавный переход. Пустое поле с одной стороны берётся «как есть у неба сейчас»:
     * цвет из {@code vanillaSky}, солнце из {@code vanillaSun}, закат с нулевой яркостью.
     */
    @NonNull
    public static SkyLook lerp(@Nullable SkyLook from, @Nullable SkyLook to, double progress,
                               int vanillaSky, float vanillaSun) {
        SkyLook a = from == null ? EMPTY : from;
        SkyLook b = to == null ? EMPTY : to;
        if (progress <= 0.0D) return a;
        if (progress >= 1.0D) return b;
        float t = (float) progress;

        Integer sky = null;
        if (a.sky != null || b.sky != null) {
            sky = lerpRgb(a.sky != null ? a.sky : vanillaSky, b.sky != null ? b.sky : vanillaSky, t);
        }
        Integer sunset = null;
        int strength = 0;
        if (a.sunset != null || b.sunset != null) {
            int ca = a.sunset != null ? a.sunset : b.sunset;
            int cb = b.sunset != null ? b.sunset : a.sunset;
            sunset = lerpRgb(ca, cb, t);
            int sa = a.sunset != null ? a.sunsetStrength : 0;
            int sb = b.sunset != null ? b.sunsetStrength : 0;
            strength = Math.round(sa + (sb - sa) * t);
        }
        Float sun = null;
        if (a.sun != null || b.sun != null) {
            float fa = a.sun != null ? a.sun : vanillaSun;
            float fb = b.sun != null ? b.sun : vanillaSun;
            float delta = ((fb - fa) % 360.0F + 540.0F) % 360.0F - 180.0F;
            sun = fa + delta * t;
        }
        Float moon = null;
        if (a.moon != null || b.moon != null) {
            float vanillaMoon = normalizeAngle(vanillaSun + 180.0F);
            float fa = a.moon != null ? a.moon : vanillaMoon;
            float fb = b.moon != null ? b.moon : vanillaMoon;
            float delta = ((fb - fa) % 360.0F + 540.0F) % 360.0F - 180.0F;
            moon = fa + delta * t;
        }
        return new SkyLook(sky, sunset, strength, sun, moon);
    }

    public static int lerpRgb(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    @NonNull
    public String serialize() {
        return (this.sky == null ? "-" : String.valueOf(this.sky)) + " "
            + (this.sunset == null ? "-" : String.valueOf(this.sunset)) + " "
            + this.sunsetStrength + " "
            + (this.sun == null ? "-" : String.valueOf(this.sun)) + " "
            + (this.moon == null ? "-" : String.valueOf(this.moon));
    }

    @Nullable
    public static SkyLook deserialize(@Nullable String input) {
        if (input == null || input.isBlank()) return null;
        String[] args = input.trim().split(" ");
        if (args.length < 4) return null;
        try {
            return new SkyLook(
                args[0].equals("-") ? null : Integer.parseInt(args[0]),
                args[1].equals("-") ? null : Integer.parseInt(args[1]),
                Integer.parseInt(args[2]),
                args[3].equals("-") ? null : Float.parseFloat(args[3]),
                args.length < 5 || args[4].equals("-") ? null : Float.parseFloat(args[4]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof SkyLook other)) return false;
        return java.util.Objects.equals(this.sky, other.sky) && java.util.Objects.equals(this.sunset, other.sunset)
            && this.sunsetStrength == other.sunsetStrength && java.util.Objects.equals(this.sun, other.sun)
            && java.util.Objects.equals(this.moon, other.moon);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(this.sky, this.sunset, this.sunsetStrength, this.sun, this.moon);
    }
}
