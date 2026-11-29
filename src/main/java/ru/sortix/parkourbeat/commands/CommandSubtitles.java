package ru.sortix.parkourbeat.commands;

import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.annotations.context.Context;
import dev.rollczi.litecommands.annotations.execute.Execute;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.player.PlayerSettingsManager;
import ru.sortix.parkourbeat.utils.lang.Lang;

/** Включить или выключить субтитры песен. То же, что «Субтитры» в настройках интерфейса. */
@Command(name = "subtitles")
@RequiredArgsConstructor
public class CommandSubtitles {
    private final ParkourBeat plugin;

    @Execute
    public void onCommand(@Context Player player) {
        PlayerSettingsManager settings = this.plugin.get(PlayerSettingsManager.class);
        boolean hide = !settings.areSubtitlesHidden(player.getUniqueId());
        settings.setSubtitlesHidden(player.getUniqueId(), hide);
        settings.save();
        player.sendMessage(Lang.text(player, hide ? "subtitles.disabled" : "subtitles.enabled"));
        ru.sortix.parkourbeat.ui.UiSounds.toggle(player);
    }
}
