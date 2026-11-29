package ru.sortix.parkourbeat.fog;

import lombok.NonNull;

import javax.annotation.Nullable;

/**
 * ТУМАН: цвет и два расстояния.
 * <p>
 * {@code start} - где туман начинается, {@code end} - где он полностью закрывает всё.
 * Чем ближе они друг к другу, тем резче край («жёсткость»): 0..40 - мягкая дымка,
 * 30..32 - стена.
 */
public final class LevelFog {
    public static final float MAX_DISTANCE = 4096.0F;
    /** «Тумана нет» при плавных переходах: так далеко, что его не видно. */
    public static final float INVISIBLE_DISTANCE = 512.0F;

    private final int rgb;
    private final float start;
    private final float end;

    public LevelFog(int rgb, float start, float end) {
        this.rgb = rgb & 0xFFFFFF;
        float s = clamp(start);
        float e = clamp(end);
        if (e < s + 0.5F) e = Math.min(MAX_DISTANCE, s + 0.5F);
        this.start = s;
        this.end = e;
    }

    private static float clamp(float value) {
        if (Float.isNaN(value)) return 0.0F;
        return Math.max(0.0F, Math.min(MAX_DISTANCE, value));
    }

    public int getRgb() {
        return this.rgb;
    }

    public float getStart() {
        return this.start;
    }

    public float getEnd() {
        return this.end;
    }

    @NonNull
    public LevelFog withRgb(int rgb) {
        return new LevelFog(rgb, this.start, this.end);
    }

    @NonNull
    public LevelFog withStart(float start) {
        return new LevelFog(this.rgb, start, Math.max(this.end, start + 0.5F));
    }

    @NonNull
    public LevelFog withEnd(float end) {
        return new LevelFog(this.rgb, Math.min(this.start, Math.max(0.0F, end - 0.5F)), end);
    }

    @NonNull
    public String hex() {
        return String.format("#%06X", this.rgb);
    }

    @NonNull
    public static String formatDistance(float value) {
        if (Math.abs(value - Math.round(value)) < 0.05F) return String.valueOf(Math.round(value));
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    /**
     * Плавный переход между двумя состояниями. null - тумана нет: он тогда считается
     * очень далёким того же цвета, что и второй, чтобы цвет не прыгал.
     */
    @Nullable
    public static LevelFog lerp(@Nullable LevelFog from, @Nullable LevelFog to, double progress) {
        if (progress <= 0.0D) return from;
        if (progress >= 1.0D) return to;
        if (from == null && to == null) return null;
        LevelFog a = from != null ? from : new LevelFog(to.rgb, INVISIBLE_DISTANCE, INVISIBLE_DISTANCE + 1);
        LevelFog b = to != null ? to : new LevelFog(a.rgb, INVISIBLE_DISTANCE, INVISIBLE_DISTANCE + 1);
        float t = (float) progress;
        int r = Math.round(((a.rgb >> 16) & 0xFF) + (((b.rgb >> 16) & 0xFF) - ((a.rgb >> 16) & 0xFF)) * t);
        int g = Math.round(((a.rgb >> 8) & 0xFF) + (((b.rgb >> 8) & 0xFF) - ((a.rgb >> 8) & 0xFF)) * t);
        int bl = Math.round((a.rgb & 0xFF) + ((b.rgb & 0xFF) - (a.rgb & 0xFF)) * t);
        return new LevelFog((r << 16) | (g << 8) | bl,
            a.start + (b.start - a.start) * t,
            a.end + (b.end - a.end) * t);
    }

    @NonNull
    public String serialize() {
        return this.rgb + " " + this.start + " " + this.end;
    }

    @Nullable
    public static LevelFog deserialize(@Nullable String input) {
        if (input == null || input.isBlank()) return null;
        String[] args = input.trim().split(" ");
        if (args.length < 3) return null;
        try {
            return new LevelFog(Integer.parseInt(args[0]), Float.parseFloat(args[1]), Float.parseFloat(args[2]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof LevelFog other)) return false;
        return this.rgb == other.rgb && this.start == other.start && this.end == other.end;
    }

    @Override
    public int hashCode() {
        return (this.rgb * 31 + Float.hashCode(this.start)) * 31 + Float.hashCode(this.end);
    }
}
