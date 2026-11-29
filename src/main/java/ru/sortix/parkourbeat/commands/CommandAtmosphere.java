package ru.sortix.parkourbeat.commands;

import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.annotations.context.Context;
import dev.rollczi.litecommands.annotations.execute.Execute;
import dev.rollczi.litecommands.annotations.permission.Permission;
import lombok.RequiredArgsConstructor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.fog.FogManager;
import ru.sortix.parkourbeat.fog.FogVia;
import ru.sortix.parkourbeat.fog.LobbyAtmosphere;
import ru.sortix.parkourbeat.ui.dialog.AtmosphereDialog;
import ru.sortix.parkourbeat.utils.text.PbText;

import static ru.sortix.parkourbeat.constant.PermissionConstants.COMMAND_PERMISSION;

/**
 * /atmosphere - окно «Атмосфера спавна»: небо и туман во всех мирах без уровня.
 * /atmosphere reload - перечитать atmosphere.yml после ручной правки.
 * /atmosphere debug - что сейчас видит сам админ и почему (если туман не доходит).
 */
@Command(name = "atmosphere", aliases = {"atmo"})
@RequiredArgsConstructor
public class CommandAtmosphere {
    private static final String PERMISSION = COMMAND_PERMISSION + "atmosphere";

    private final ParkourBeat plugin;

    @Execute
    @Permission(PERMISSION)
    public void open(@Context Player player) {
        if (AtmosphereDialog.open(this.plugin, player, AtmosphereDialog.Page.MAIN)) return;
        player.sendMessage(PbText.of("&cОкно не открыть: нужен клиент 26.x через ViaVersion."));
        player.sendMessage(PbText.of("&7Можно править файл &fplugins/ParkourBeat/" + LobbyAtmosphere.FILE
            + " &7и потом &f/atmosphere reload"));
    }

    @Execute(name = "reload")
    @Permission(PERMISSION)
    public void reload(@Context CommandSender sender) {
        this.plugin.get(FogManager.class).getLobby().load();
        sender.sendMessage(PbText.of("&a" + LobbyAtmosphere.FILE + " &7перечитан"));
    }

    @Execute(name = "debug")
    @Permission(PERMISSION)
    public void debug(@Context Player player) {
        FogManager fog = this.plugin.get(FogManager.class);
        player.sendMessage(PbText.of("&7enabled: &f" + fog.isEnabled()));
        player.sendMessage(PbText.of("&7сейчас: &f" + fog.describe(player)));
        player.sendMessage(PbText.of("&7via: &f" + FogVia.diagnose(player.getUniqueId())));
    }
}
