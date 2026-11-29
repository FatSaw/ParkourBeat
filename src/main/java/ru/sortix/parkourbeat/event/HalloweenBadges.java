package ru.sortix.parkourbeat.event;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.lifecycle.PluginManager;

import javax.annotation.Nullable;
import java.io.File;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * БЕЙДЖ ХЭЛЛОУИНСКОГО ИВЕНТА В ЧАТЕ.
 * <p>
 * Выдаёт админ командой /halloween. У победителя к бейджу привязан его уровень: наведение
 * подсказывает номер, клик открывает уровень. У участника - просто подсказка.
 * Хранится в plugins/ParkourBeat/halloween.yml (ник игрока может быть и не в сети).
 */
public final class HalloweenBadges implements PluginManager {
    public static final TextColor COLOR = TextColor.color(0xF23E11);
    public static final String SYMBOL = "🎃"; // тыква
    /** Значение «участник» в файле: уровня нет. */
    private static final int NO_LEVEL = 0;

    private final @NonNull ParkourBeat plugin;
    private final @NonNull File file;
    /** Игрок -> номер уровня победителя (0 - участник). */
    private final Map<UUID, Integer> badges = new ConcurrentHashMap<>();

    public HalloweenBadges(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "halloween.yml");
        this.load();
    }

    private void load() {
        if (!this.file.isFile()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(this.file);
        for (String key : yml.getKeys(false)) {
            try {
                this.badges.put(UUID.fromString(key), yml.getInt(key, NO_LEVEL));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        for (Map.Entry<UUID, Integer> e : this.badges.entrySet()) yml.set(e.getKey().toString(), e.getValue());
        try {
            yml.save(this.file);
        } catch (Exception e) {
            this.plugin.getLogger().log(Level.WARNING, "Unable to save halloween.yml", e);
        }
    }

    /** @param levelNumber номер уровня победителя или null - участник */
    public void give(@NonNull UUID player, @Nullable Integer levelNumber) {
        this.badges.put(player, levelNumber == null ? NO_LEVEL : levelNumber);
        this.save();
    }

    public boolean remove(@NonNull UUID player) {
        boolean had = this.badges.remove(player) != null;
        if (had) this.save();
        return had;
    }

    public boolean has(@NonNull UUID player) {
        return this.badges.containsKey(player);
    }

    /** Бейдж для чата или null, если его нет. */
    @Nullable
    public Component badge(@NonNull UUID player) {
        Integer level = this.badges.get(player);
        if (level == null) return null;
        Component icon = Component.text(SYMBOL, COLOR).decoration(TextDecoration.BOLD, false)
            .decoration(TextDecoration.ITALIC, false);
        if (level == NO_LEVEL) {
            return icon.hoverEvent(HoverEvent.showText(Component.text("Участник хэллоуинского ивента", COLOR)));
        }
        Component hover = Component.text("Победитель хэллоуинского ивента, построил уровень ", COLOR)
            .append(Component.text("#" + level, NamedTextColor.WHITE))
            .append(Component.text(" (тыкни)", NamedTextColor.GRAY));
        return icon.hoverEvent(HoverEvent.showText(hover))
            .clickEvent(ClickEvent.runCommand("/play " + level));
    }

    @Override
    public void disable() {
    }
}
