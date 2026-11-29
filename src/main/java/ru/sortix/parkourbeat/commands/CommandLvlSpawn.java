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
import ru.sortix.parkourbeat.world.TeleportUtils;

/** Телепорт строителя на спавн уровня. */
@Command(name = "lvlspawn")
@RequiredArgsConstructor
public class CommandLvlSpawn {
    private final ParkourBeat plugin;

    @Execute
    @Permission("parkourbeat.command.edit")
    public void onCommand(@Context Player player) {
        Level level = LevelTeleports.editedLevel(this.plugin, player);
        if (level == null) return;
        Location spawn = level.getSpawn();
        if (spawn == null) return;
        // у спавна свой взгляд - вдоль уровня, его и берём
        TeleportUtils.teleportAsync(this.plugin, player, spawn);
    }
}
