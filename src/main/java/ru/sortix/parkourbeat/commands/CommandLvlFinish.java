package ru.sortix.parkourbeat.commands;

import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.annotations.context.Context;
import dev.rollczi.litecommands.annotations.execute.Execute;
import dev.rollczi.litecommands.annotations.permission.Permission;
import lombok.RequiredArgsConstructor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.utils.lang.Lang;

/** Телепорт строителя на финиш уровня. */
@Command(name = "lvlfinish")
@RequiredArgsConstructor
public class CommandLvlFinish {
    private final ParkourBeat plugin;

    @Execute
    @Permission("parkourbeat.command.edit")
    public void onCommand(@Context Player player) {
        Level level = LevelTeleports.editedLevel(this.plugin, player);
        if (level == null) return;
        Location finish = LevelTeleports.finishOf(level);
        if (finish == null) {
            player.sendMessage(Lang.text(player, "command.lvltp.no_finish"));
            return;
        }
        LevelTeleports.teleport(this.plugin, player, finish);
    }
}
