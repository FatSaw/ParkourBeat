package ru.sortix.parkourbeat.commands;

import dev.rollczi.litecommands.annotations.argument.Arg;
import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.annotations.context.Context;
import dev.rollczi.litecommands.annotations.execute.Execute;
import dev.rollczi.litecommands.annotations.permission.Permission;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.event.HalloweenBadges;
import ru.sortix.parkourbeat.levels.LevelsManager;
import ru.sortix.parkourbeat.levels.settings.GameSettings;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.Optional;

import static ru.sortix.parkourbeat.constant.PermissionConstants.COMMAND_PERMISSION;

/**
 * /halloween &lt;ник&gt; [уровень] - выдать бейдж ивента (с уровнем - победителю).
 * /halloween remove &lt;ник&gt; - снять.
 */
@Command(name = "halloween")
@RequiredArgsConstructor
public class CommandHalloween {
    private static final String PERMISSION = COMMAND_PERMISSION + "halloween";

    private final ParkourBeat plugin;

    @Execute(name = "remove")
    @Permission(PERMISSION)
    public void remove(@Context CommandSender sender, @Arg String nick) {
        OfflinePlayer target = this.find(sender, nick);
        if (target == null) return;
        boolean had = this.plugin.get(HalloweenBadges.class).remove(target.getUniqueId());
        sender.sendMessage(PbText.of(had ? "&7Бейдж ивента снят с &f" + nick : "&7У &f" + nick + " &7бейджа ивента нет"));
    }

    @Execute
    @Permission(PERMISSION)
    public void give(@Context CommandSender sender, @Arg String nick, @Arg Optional<String> level) {
        OfflinePlayer target = this.find(sender, nick);
        if (target == null) return;
        Integer number = null;
        if (level.isPresent()) {
            String raw = level.get().startsWith("#") ? level.get().substring(1) : level.get();
            GameSettings settings = this.plugin.get(LevelsManager.class).findLevel(raw);
            if (settings == null) {
                sender.sendMessage(PbText.of("&cУровень &f" + level.get() + " &cне найден"));
                return;
            }
            number = settings.getUniqueNumber();
        }
        this.plugin.get(HalloweenBadges.class).give(target.getUniqueId(), number);
        sender.sendMessage(PbText.of("&#f23e11" + HalloweenBadges.SYMBOL + " &f" + nick + (number == null
            ? " &7теперь участник хэллоуинского ивента"
            : " &7теперь победитель хэллоуинского ивента, уровень &f#" + number)));
    }

    @SuppressWarnings("deprecation")
    private OfflinePlayer find(CommandSender sender, String nick) {
        OfflinePlayer online = Bukkit.getPlayerExact(nick);
        if (online != null) return online;
        OfflinePlayer offline = Bukkit.getOfflinePlayer(nick);
        if (!offline.hasPlayedBefore()) {
            sender.sendMessage(PbText.of("&cИгрок &f" + nick + " &cни разу не заходил на сервер"));
            return null;
        }
        return offline;
    }
}
