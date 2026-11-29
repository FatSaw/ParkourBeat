package ru.sortix.parkourbeat.levels.settings;

import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import ru.sortix.parkourbeat.fog.LevelFog;
import ru.sortix.parkourbeat.utils.TimeUtils;

import javax.annotation.Nullable;

/**
 * Туман на отрезке трека (таймкоды или точки уровня, как у остальных вставок шоу).
 * На входе и выходе он плавно перетекает из тумана уровня и обратно за {@code fadeMillis}.
 */
@Getter
public class FogCue implements LightShowElement {
    public static final int DEFAULT_LENGTH_MILLIS = 5_000;
    public static final int DEFAULT_FADE_MILLIS = 1_000;
    public static final int MAX_FADE_MILLIS = 30_000;

    @Setter
    private @NonNull LevelFog fog;
    private int startMillis;
    private int endMillis;
    private int fadeMillis;

    public FogCue(int startMillis, int endMillis, @NonNull LevelFog fog, int fadeMillis) {
        this.startMillis = clamp(startMillis);
        this.endMillis = Math.max(this.startMillis, clamp(endMillis));
        this.fog = fog;
        this.setFadeMillis(fadeMillis);
    }

    private static int clamp(int millis) {
        return Math.max(0, Math.min(TimeUtils.MAX_TIMECODE_MILLIS, millis));
    }

    public void setFadeMillis(int fadeMillis) {
        this.fadeMillis = Math.max(0, Math.min(MAX_FADE_MILLIS, fadeMillis));
    }

    /** 0 - тумана этой вставки нет, 1 - он целиком. Между - вход или выход. */
    public double weight(long songTimeMillis) {
        if (songTimeMillis < this.startMillis || songTimeMillis > this.endMillis) return 0.0D;
        if (this.fadeMillis <= 0) return 1.0D;
        double in = (songTimeMillis - this.startMillis) / (double) this.fadeMillis;
        double out = (this.endMillis - songTimeMillis) / (double) this.fadeMillis;
        double w = Math.min(1.0D, Math.min(in, out));
        return w * w * (3.0D - 2.0D * w);
    }

    @Override
    public boolean hasEnd() {
        return true;
    }

    @Override
    public void setStartMillis(int startMillis) {
        this.startMillis = clamp(startMillis);
        if (this.endMillis < this.startMillis) this.endMillis = this.startMillis;
    }

    @Override
    public void setEndMillis(int endMillis) {
        this.endMillis = Math.max(this.startMillis, clamp(endMillis));
    }

    @NonNull
    @Override
    public String getTimecode() {
        return TimeUtils.formatTimecode(this.startMillis);
    }

    @NonNull
    public FogCue copy() {
        return new FogCue(this.startMillis, this.endMillis, this.fog, this.fadeMillis);
    }

    @NonNull
    public String serialize() {
        return this.startMillis + " " + this.endMillis + " " + this.fadeMillis + " " + this.fog.serialize();
    }

    @Nullable
    public static FogCue deserialize(@Nullable String input) {
        if (input == null) return null;
        String[] args = input.trim().split(" ");
        if (args.length < 6) return null;
        try {
            LevelFog fog = LevelFog.deserialize(args[3] + " " + args[4] + " " + args[5]);
            if (fog == null) return null;
            return new FogCue(Integer.parseInt(args[0]), Integer.parseInt(args[1]), fog, Integer.parseInt(args[2]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
