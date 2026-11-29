package ru.sortix.parkourbeat.commands;

import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.annotations.context.Context;
import dev.rollczi.litecommands.annotations.execute.Execute;
import dev.rollczi.litecommands.annotations.permission.Permission;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.path.TrailPathSettings;
import ru.sortix.parkourbeat.utils.text.PbText;

import static ru.sortix.parkourbeat.constant.PermissionConstants.COMMAND_PERMISSION;

/**
 * Пробный путь потоком trail.
 * <p>
 * {@code /pbpath} - включить или выключить у себя; {@code /pbpath all} - у всех игроков.
 */
@Command(name = "pbpath", aliases = {"pathtrail"})
public class CommandPathTrail {
    private final ParkourBeat plugin;

    public CommandPathTrail(ParkourBeat plugin) {
        this.plugin = plugin;
    }

    @Execute
    @Permission(COMMAND_PERMISSION + "pathtrail")
    public void onSelf(@Context Player player) {
        boolean on = TrailPathSettings.togglePersonal(this.plugin, player);
        player.sendMessage(PbText.of(on
            ? "&aПуть потоком включён у тебя. Нужен клиент 26.2 или новее."
            : "&eПуть потоком выключен у тебя" + (TrailPathSettings.isForAll() ? " (но он включён у всех: /pbpath all)" : "")));
    }

    @Execute(name = "all")
    @Permission(COMMAND_PERMISSION + "pathtrail.all")
    public void onAll(@Context Player player) {
        boolean on = !TrailPathSettings.isForAll();
        TrailPathSettings.setForAll(this.plugin, on);
        player.sendMessage(PbText.of(on ? "&aПуть потоком включён у всех игроков" : "&eПуть потоком у всех выключен"));
    }
}
