package ru.sortix.parkourbeat.levels.settings;

import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import ru.sortix.parkourbeat.utils.TimeUtils;

import javax.annotation.Nullable;

/**
 * ВСПЫШКА НА ВЕСЬ ЭКРАН по таймкоду: экран заливается цветом и гаснет.
 * <p>
 * Появление, держится, исчезновение - в миллисекундах (в игре округляется до тика,
 * 50 мс). Цвет любой: белый, чёрный, любой из палитры.
 */
@Getter
public class ScreenFlashCue implements LightShowElement {
    public static final int DEFAULT_IN_MILLIS = 100;
    public static final int DEFAULT_HOLD_MILLIS = 100;
    public static final int DEFAULT_OUT_MILLIS = 600;
    public static final int MAX_PART_MILLIS = 20_000;
    public static final int WHITE = 0xFFFFFF;
    public static final int BLACK = 0x000000;

    private int startMillis;
    private int inMillis;
    private int holdMillis;
    private int outMillis;
    @Setter
    private int rgb;

    public ScreenFlashCue(int startMillis, int inMillis, int holdMillis, int outMillis, int rgb) {
        this.startMillis = clamp(startMillis);
        this.setInMillis(inMillis);
        this.setHoldMillis(holdMillis);
        this.setOutMillis(outMillis);
        this.rgb = rgb & 0xFFFFFF;
    }

    private static int clamp(int millis) {
        return Math.max(0, Math.min(TimeUtils.MAX_TIMECODE_MILLIS, millis));
    }

    private static int part(int millis) {
        return Math.max(0, Math.min(MAX_PART_MILLIS, millis));
    }

    public void setInMillis(int millis) {
        this.inMillis = part(millis);
    }

    public void setHoldMillis(int millis) {
        this.holdMillis = part(millis);
    }

    public void setOutMillis(int millis) {
        this.outMillis = part(millis);
    }

    /** Сколько вспышка длится целиком. */
    public int getTotalMillis() {
        return this.inMillis + this.holdMillis + this.outMillis;
    }

    @Override
    public void setStartMillis(int startMillis) {
        this.startMillis = clamp(startMillis);
    }

    @Override
    public int getEndMillis() {
        return this.startMillis + this.getTotalMillis();
    }

    @NonNull
    @Override
    public String getTimecode() {
        return TimeUtils.formatTimecode(this.startMillis);
    }

    @NonNull
    public ScreenFlashCue copy() {
        return new ScreenFlashCue(this.startMillis, this.inMillis, this.holdMillis, this.outMillis, this.rgb);
    }

    @NonNull
    public String serialize() {
        return this.startMillis + " " + this.inMillis + " " + this.holdMillis + " " + this.outMillis
            + " " + String.format("%06X", this.rgb & 0xFFFFFF);
    }

    @Nullable
    public static ScreenFlashCue deserialize(@Nullable String input) {
        if (input == null) return null;
        String[] args = input.trim().split(" ");
        if (args.length < 5) return null;
        try {
            return new ScreenFlashCue(Integer.parseInt(args[0]), Integer.parseInt(args[1]),
                Integer.parseInt(args[2]), Integer.parseInt(args[3]), Integer.parseInt(args[4], 16));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
