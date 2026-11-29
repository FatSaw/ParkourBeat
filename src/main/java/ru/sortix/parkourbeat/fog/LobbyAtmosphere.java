package ru.sortix.parkourbeat.fog;

import lombok.NonNull;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.sortix.parkourbeat.ParkourBeat;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.logging.Level;

/**
 * НЕБО И ТУМАН НА СПАВНЕ: во всех мирах, где нет уровня (лобби и прочие).
 * <p>
 * Хранится в отдельном файле {@code atmosphere.yml}: так config.yml с комментариями
 * не перезаписывается, когда админ что-то меняет командой. Файл можно править и руками,
 * потом {@code /atmosphere reload}.
 */
public final class LobbyAtmosphere {
    public static final String FILE = "atmosphere.yml";

    private final @NonNull ParkourBeat plugin;
    private @NonNull SkyLook sky = SkyLook.EMPTY;
    /** Туман со всеми его настройками, даже когда выключен: включение возвращает прежний. */
    private @NonNull LevelFog fog = FogEditing.DEFAULT;
    private boolean fogEnabled = false;

    public LobbyAtmosphere(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.load();
    }

    @Nullable
    public SkyLook getSky() {
        return this.sky.isEmpty() ? null : this.sky;
    }

    @NonNull
    public SkyLook getSkyOrEmpty() {
        return this.sky;
    }

    /** Туман, который сейчас показывается (null - выключен). */
    @Nullable
    public LevelFog getFog() {
        return this.fogEnabled ? this.fog : null;
    }

    /** Настройки тумана, даже выключенного. */
    @NonNull
    public LevelFog getFogSettings() {
        return this.fog;
    }

    public boolean isFogEnabled() {
        return this.fogEnabled;
    }

    public void setSky(@Nullable SkyLook sky) {
        this.sky = sky == null ? SkyLook.EMPTY : sky;
        this.save();
    }

    public void setFog(@NonNull LevelFog fog) {
        this.fog = fog;
        this.save();
    }

    public void setFogEnabled(boolean enabled) {
        this.fogEnabled = enabled;
        this.save();
    }

    public void reset() {
        this.sky = SkyLook.EMPTY;
        this.fog = FogEditing.DEFAULT;
        this.fogEnabled = false;
        this.save();
    }

    // ------------------------------------------------------------------ файл

    @NonNull
    private File file() {
        return new File(this.plugin.getDataFolder(), FILE);
    }

    public void load() {
        File file = this.file();
        if (!file.isFile()) {
            this.save();
            return;
        }
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection lobby = yaml.getConfigurationSection("lobby");
            if (lobby == null) return;
            Integer skyColor = color(lobby.getString("sky_color"));
            Integer sunsetColor = color(lobby.getString("sunset_color"));
            int percent = (int) Math.round(number(lobby.getString("sunset_brightness"), 78.0D));
            int strength = Math.round(Math.max(0, Math.min(100, percent)) * 255.0F / 100.0F);
            Double sun = numberOrNull(lobby.getString("sun_degrees"));
            Double moon = numberOrNull(lobby.getString("moon_degrees"));
            this.sky = new SkyLook(skyColor, sunsetColor, strength, sun == null ? null : sun.floatValue(),
                moon == null ? null : moon.floatValue());

            ConfigurationSection fogSection = lobby.getConfigurationSection("fog");
            if (fogSection != null) {
                this.fogEnabled = fogSection.getBoolean("enabled", false);
                Integer fogColor = color(fogSection.getString("color"));
                float start = (float) number(fogSection.getString("start"), FogEditing.DEFAULT.getStart());
                float end = (float) number(fogSection.getString("end"), FogEditing.DEFAULT.getEnd());
                this.fog = new LevelFog(fogColor == null ? FogEditing.DEFAULT.getRgb() : fogColor, start, end);
            }
        } catch (Throwable t) {
            this.plugin.getLogger().log(Level.WARNING, "Unable to read " + FILE, t);
        }
    }

    public void save() {
        int percent = Math.round(this.sky.getSunsetStrength() * 100.0F / 255.0F);
        if (this.sky.getSunset() == null && this.sky.getSky() == null && this.sky.getSun() == null && this.sky.getMoon() == null) {
            percent = Math.round(SkyLook.DEFAULT_SUNSET_STRENGTH * 100.0F / 255.0F);
        }
        String text = String.join("\n",
            "# Небо и туман на спавне: во всех мирах, где нет уровня (лобби и прочие).",
            "# Удобнее всего настраивать командой /atmosphere: окно с разделами «Небо» и «Туман».",
            "# Если правишь руками, потом /atmosphere reload.",
            "# Пустые кавычки значат «как обычно».",
            "lobby:",
            "  # цвет неба, например \"#7EC8FF\"",
            "  sky_color: \"" + (this.sky.getSky() == null ? "" : SkyLook.hex(this.sky.getSky())) + "\"",
            "  # цвет заката (полоса у горизонта со стороны солнца)",
            "  sunset_color: \"" + (this.sky.getSunset() == null ? "" : SkyLook.hex(this.sky.getSunset())) + "\"",
            "  # яркость заката, 0..100",
            "  sunset_brightness: " + percent,
            "  # где солнце, в градусах: 0 полдень, 90 закат, 180 полночь, 270 рассвет",
            "  sun_degrees: \"" + (this.sky.getSun() == null ? "" : LevelFog.formatDistance(this.sky.getSun())) + "\"",
            "  # где луна, в тех же градусах",
            "  moon_degrees: \"" + (this.sky.getMoon() == null ? "" : LevelFog.formatDistance(this.sky.getMoon())) + "\"",
            "  fog:",
            "    enabled: " + this.fogEnabled,
            "    color: \"" + SkyLook.hex(this.fog.getRgb()) + "\"",
            "    # с какого расстояния начинается и где становится сплошным, в блоках",
            "    start: " + LevelFog.formatDistance(this.fog.getStart()),
            "    end: " + LevelFog.formatDistance(this.fog.getEnd()),
            "");
        try {
            File file = this.file();
            if (!file.getParentFile().isDirectory()) file.getParentFile().mkdirs();
            Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            this.plugin.getLogger().log(Level.WARNING, "Unable to save " + FILE, e);
        }
    }

    @Nullable
    private static Integer color(@Nullable String value) {
        if (value == null) return null;
        String hex = value.trim();
        if (hex.startsWith("#")) hex = hex.substring(1);
        if (hex.length() != 6) return null;
        try {
            return Integer.parseInt(hex, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double number(@Nullable String value, double fallback) {
        Double parsed = numberOrNull(value);
        return parsed == null ? fallback : parsed;
    }

    @Nullable
    private static Double numberOrNull(@Nullable String value) {
        if (value == null || value.isBlank()) return null;
        try {
            double parsed = Double.parseDouble(value.trim().replace(',', '.').toLowerCase(Locale.ROOT));
            return Double.isFinite(parsed) ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
