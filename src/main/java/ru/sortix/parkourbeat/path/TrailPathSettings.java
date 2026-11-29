package ru.sortix.parkourbeat.path;

import lombok.NonNull;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Кто видит путь потоком trail вместо пыли (пробный режим).
 * <p>
 * Хранится отдельно в {@code path_trail.yml}: config.yml с комментариями не трогается.
 * Клиентам младше 26.2 trail не отправить, они в любом случае видят пыль.
 */
public final class TrailPathSettings {
    private static final String FILE = "path_trail.yml";
    private static volatile boolean forAll = false;
    private static final Set<UUID> PLAYERS = ConcurrentHashMap.newKeySet();

    private TrailPathSettings() {
    }

    public static boolean isOn(@NonNull Player player) {
        return forAll || PLAYERS.contains(player.getUniqueId());
    }

    public static boolean isForAll() {
        return forAll;
    }

    public static boolean isPersonal(@NonNull Player player) {
        return PLAYERS.contains(player.getUniqueId());
    }

    /** @return включено ли теперь лично у игрока */
    public static boolean togglePersonal(@NonNull ParkourBeat plugin, @NonNull Player player) {
        boolean on;
        if (PLAYERS.remove(player.getUniqueId())) on = false;
        else {
            PLAYERS.add(player.getUniqueId());
            on = true;
        }
        save(plugin);
        return on;
    }

    public static void setForAll(@NonNull ParkourBeat plugin, boolean value) {
        forAll = value;
        save(plugin);
    }

    public static void load(@NonNull ParkourBeat plugin) {
        File file = new File(plugin.getDataFolder(), FILE);
        PLAYERS.clear();
        forAll = false;
        if (!file.isFile()) return;
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            forAll = yaml.getBoolean("all", false);
            for (String id : yaml.getStringList("players")) {
                try {
                    PLAYERS.add(UUID.fromString(id));
                } catch (IllegalArgumentException ignored) {
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Unable to read " + FILE, t);
        }
    }

    private static void save(@NonNull ParkourBeat plugin) {
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().header("Путь потоком trail вместо пыли (пробный режим). Команда /pbpath");
            yaml.set("all", forAll);
            List<String> ids = new ArrayList<>();
            for (UUID id : PLAYERS) ids.add(id.toString());
            yaml.set("players", ids);
            yaml.save(new File(plugin.getDataFolder(), FILE));
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Unable to save " + FILE, t);
        }
    }
}
