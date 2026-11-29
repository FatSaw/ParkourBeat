package ru.sortix.parkourbeat.commands;

import lombok.NonNull;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.ActivityManager;
import ru.sortix.parkourbeat.activity.UserActivity;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.utils.lang.Lang;
import ru.sortix.parkourbeat.world.TeleportUtils;

import javax.annotation.Nullable;

/**
 * Общее для /lvlspawn и /lvlfinish: быстро прыгнуть к началу или концу уровня,
 * чтобы не лететь через весь уровень. Только для строителя, не во время теста.
 */
final class LevelTeleports {
    private LevelTeleports() {
    }

    @Nullable
    static Level editedLevel(@NonNull ParkourBeat plugin, @NonNull Player player) {
        UserActivity activity = plugin.get(ActivityManager.class).getActivity(player);
        if (!(activity instanceof EditActivity edit) || edit.isTesting()) {
            player.sendMessage(Lang.text(player, "command.lvltp.only_editor"));
            return null;
        }
        return edit.getLevel();
    }

    /** Финиш: у 2D-уровня это конец линии, у остальных последняя точка пути. */
    @Nullable
    static Location finishOf(@NonNull Level level) {
        if (ru.sortix.parkourbeat.twod.TwoDManager.isTwoD(level)) {
            Location spawn = ru.sortix.parkourbeat.twod.TwoDGeometry.resolveCubeSpawn(level);
            Vector forward = ru.sortix.parkourbeat.twod.TwoDGeometry.forwardVector(
                level.getLevelSettings().getDirectionChecker().direction());
            double length;
            try {
                length = level.getLevelSettings().getGameSettings().getTwoDSettings().getLineLength();
            } catch (Throwable t) {
                length = ru.sortix.parkourbeat.twod.TwoDLevelSettings.DEFAULT_LINE_LENGTH;
            }
            return spawn.clone().add(forward.clone().multiply(length));
        }
        Location start = level.getLevelSettings().getStartWaypointLoc();
        Location finish = level.getLevelSettings().getFinishWaypointLoc();
        // путь из одной точки: финиш совпадает со стартом, лететь некуда
        if (finish.distanceSquared(start) < 0.01D) return null;
        return finish.clone();
    }

    static void teleport(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull Location target) {
        Location to = target.clone();
        if (to.getWorld() == null) to.setWorld(player.getWorld());
        // смотреть туда же, куда смотрел
        to.setYaw(player.getLocation().getYaw());
        to.setPitch(player.getLocation().getPitch());
        TeleportUtils.teleportAsync(plugin, player, to);
    }
}
