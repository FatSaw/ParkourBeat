package ru.sortix.parkourbeat.commands;

import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.annotations.context.Context;
import dev.rollczi.litecommands.annotations.execute.Execute;
import dev.rollczi.litecommands.annotations.permission.Permission;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.player.NoClipManager;

/** То же, что ПКМ призраком в хотбаре строителя. */
@Command(name = "noclip", aliases = {"nc"})
@RequiredArgsConstructor
public class CommandNoClip {
    private final ParkourBeat plugin;

    @Execute
    @Permission("parkourbeat.command.edit")
    public void onCommand(@Context Player player) {
        this.plugin.get(NoClipManager.class).toggleWithFeedback(player);
    }
}
