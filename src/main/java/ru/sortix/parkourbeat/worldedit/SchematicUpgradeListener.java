package ru.sortix.parkourbeat.worldedit;

import lombok.NonNull;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.Plugin;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.utils.text.PbText;

import javax.annotation.Nullable;
import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Level;

/**
 * Перед {@code //schem load} проверяет файл: если схематика из новой версии (Sponge v3),
 * переписывает её в v2 под сервер, и FAWE загружает её как обычно. Оригинал
 * сохраняется в plugins/ParkourBeat/schematics_26.
 */
public final class SchematicUpgradeListener implements Listener {
    private final @NonNull ParkourBeat plugin;
    private Predicate<String> known;
    private Predicate<String> exists;

    public SchematicUpgradeListener(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerCommandPreprocessEvent event) {
        this.handle(event.getPlayer(), event.getMessage());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull ServerCommandEvent event) {
        this.handle(event.getSender(), "/" + event.getCommand());
    }

    private void handle(@NonNull CommandSender sender, @NonNull String message) {
        String[] parts = message.trim().split("\\s+");
        if (parts.length < 3) return;
        String command = parts[0].replaceFirst("^/+", "").toLowerCase(Locale.ROOT);
        int colon = command.indexOf(':');
        if (colon >= 0) command = command.substring(colon + 1);
        if (!command.equals("schem") && !command.equals("schematic")) return;
        String sub = parts[1].toLowerCase(Locale.ROOT);
        if (!sub.equals("load") && !sub.equals("l")) return;

        Plugin worldEdit = worldEdit();
        if (worldEdit == null) return;
        File base = schematicsDir(worldEdit);
        UUID owner = sender instanceof Player player ? player.getUniqueId() : null;
        List<String> tried = new ArrayList<>();
        for (int i = 2; i < parts.length; i++) {
            String name = parts[i];
            if (name.startsWith("-") || name.contains("://") || name.startsWith("url:")) continue;
            tried.add(name);
            File file = find(base, owner, name);
            if (file == null) continue;
            this.upgrade(sender, base, file);
            return;
        }
        this.plugin.getLogger().info("Схематики: " + tried + " не найдена в " + base.getAbsolutePath());
        if (sender.isOp()) {
            sender.sendMessage(PbText.of("&8• &7" + Tr.t(lang(sender), "ParkourBeat не нашёл файл схематики в ",
                "ParkourBeat did not find the schematic in ", "ParkourBeat не знайшов файл схематики в ") + "&e" + base.getPath()));
        }
    }

    private void upgrade(@NonNull CommandSender sender, @NonNull File base, @NonNull File file) {
        try {
            // base бывает относительным (plugins/...), а file - абсолютным: сравниваем оба абсолютными.
            String relative;
            try {
                relative = base.getCanonicalFile().toPath().relativize(file.getCanonicalFile().toPath()).toString();
            } catch (Exception e) {
                relative = file.getName();
            }
            if (relative.startsWith("..")) relative = file.getName();
            File backup = new File(new File(this.plugin.getDataFolder(), "schematics_26"), relative);
            this.ensurePredicates();
            SchematicUpgrade.Result result = SchematicUpgrade.upgrade(file, backup,
                Bukkit.getUnsafe().getDataVersion(), this.known, this.exists);
            if (result == null) {
                String inside = SchematicUpgrade.describe(file);
                this.plugin.getLogger().info("Схематики: " + relative + " не в формате v3, не трогаю (" + inside + ")");
                if (sender.isOp()) sender.sendMessage(PbText.of("&8• &7" + relative + ": &8" + inside));
                return;
            }
            this.plugin.getLogger().info("Схематика " + relative + " переведена из v3 в v2: состояний " + result.states
                + ", без лишних свойств " + result.trimmed + ", неизвестных " + result.unknown + " " + result.unknownNames
                + ", сущностей не перенесено " + result.droppedEntities);
            if (result.unknown > 0) {
                sender.sendMessage(PbText.of("&8• &7" + Tr.t(lang(sender),
                    "Схематика из новой версии переведена под сервер. Неизвестные блоки станут воздухом: ",
                    "Schematic from a newer version converted for the server. Unknown blocks become air: ",
                    "Схематику з нової версії переведено під сервер. Невідомі блоки стануть повітрям: ")
                    + "&e" + String.join(", ", result.unknownNames).replace("minecraft:", "")));
            } else {
                sender.sendMessage(PbText.of("&8• &7" + Tr.t(lang(sender),
                    "Схематика из новой версии переведена под сервер",
                    "Schematic from a newer version converted for the server",
                    "Схематику з нової версії переведено під сервер")));
            }
        } catch (Throwable t) {
            this.plugin.getLogger().log(Level.WARNING, "Не удалось перевести схематику " + file, t);
            sender.sendMessage(PbText.of("&8• &c" + Tr.t(lang(sender), "Не удалось перевести схематику: ",
                "Could not convert the schematic: ", "Не вдалося перевести схематику: ") + "&7" + t));
        }
    }

    @Nullable
    private static String lang(@NonNull CommandSender sender) {
        return ru.sortix.parkourbeat.utils.lang.PlayerLang.of(sender);
    }

    @Nullable
    private static Plugin worldEdit() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit");
        if (plugin == null) plugin = Bukkit.getPluginManager().getPlugin("WorldEdit");
        return plugin != null && plugin.isEnabled() ? plugin : null;
    }

    @NonNull
    private static File schematicsDir(@NonNull Plugin worldEdit) {
        String dir = "schematics";
        for (String config : new String[]{"worldedit-config.yml", "config.yml"}) {
            File file = new File(worldEdit.getDataFolder(), config);
            if (!file.isFile()) continue;
            String value = YamlConfiguration.loadConfiguration(file).getString("saving.dir");
            if (value != null && !value.isBlank()) {
                dir = value;
                break;
            }
        }
        File path = new File(dir);
        return path.isAbsolute() ? path : new File(worldEdit.getDataFolder(), dir);
    }

    @Nullable
    private static File find(@NonNull File base, @Nullable UUID owner, @NonNull String name) {
        List<File> dirs = new ArrayList<>();
        if (owner != null) dirs.add(new File(base, owner.toString()));
        dirs.add(base);
        for (File dir : dirs) {
            for (String ext : new String[]{"", ".schem", ".schematic"}) {
                File file = new File(dir, name + ext);
                try {
                    if (!file.isFile()) continue;
                    // Только внутри папки схематик.
                    if (!file.getCanonicalPath().startsWith(base.getCanonicalPath() + File.separator)) continue;
                    return file.getCanonicalFile();
                } catch (Exception ignored) {
                }
            }
        }
        // Запасной путь: файл с таким именем где-нибудь в подпапках.
        String plain = new File(name).getName();
        java.util.function.Predicate<java.nio.file.Path> match = path -> {
            String file = path.getFileName().toString();
            return file.equals(plain) || file.equals(plain + ".schem") || file.equals(plain + ".schematic");
        };
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(base.toPath(), 4)) {
            return walk.filter(java.nio.file.Files::isRegularFile).filter(match).findFirst().map(java.nio.file.Path::toFile).orElse(null);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Проверки блоков берутся у самого FAWE: в его реестре и старые блоки сервера,
     * и новые из PB Blocks, и он же потом будет читать палитру.
     */
    private void ensurePredicates() {
        if (this.known != null) return;
        Plugin worldEdit = worldEdit();
        try {
            ClassLoader loader = worldEdit.getClass().getClassLoader();
            Class<?> stateClass = Class.forName("com.sk89q.worldedit.world.block.BlockState", true, loader);
            Method get = stateClass.getMethod("get", String.class);
            Class<?> typesClass = Class.forName("com.sk89q.worldedit.world.block.BlockTypes", true, loader);
            Method type = null;
            try {
                type = typesClass.getMethod("get", String.class);
            } catch (NoSuchMethodException ignored) {
            }
            Method typeGet = type;
            this.known = state -> {
                try {
                    return get.invoke(null, state) != null;
                } catch (Throwable t) {
                    return false;
                }
            };
            this.exists = name -> {
                if (typeGet != null) {
                    try {
                        return typeGet.invoke(null, name) != null;
                    } catch (Throwable ignored) {
                    }
                }
                return this.known.test(name);
            };
            return;
        } catch (Throwable t) {
            this.plugin.getLogger().warning("Схематики: проверка блоков через FAWE недоступна (" + t + "), проверяю через сервер");
        }
        this.known = state -> {
            try {
                Bukkit.createBlockData(state);
                return true;
            } catch (Throwable t) {
                return false;
            }
        };
        this.exists = this.known;
    }
}
