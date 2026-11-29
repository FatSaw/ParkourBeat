package ru.sortix.parkourbeat.levels.dao.files;

import lombok.NonNull;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import ru.sortix.parkourbeat.levels.DirectionChecker;
import ru.sortix.parkourbeat.levels.Waypoint;
import ru.sortix.parkourbeat.levels.settings.GlowingBarrier;
import ru.sortix.parkourbeat.levels.settings.LightShowSettings;
import ru.sortix.parkourbeat.levels.settings.WorldSettings;
import ru.sortix.parkourbeat.utils.ConfigUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class WorldSettingsDAO {
    public void write(@NonNull WorldSettings worldSettings, @NonNull ConfigurationSection section) {

        section.set("environment", ConfigUtils.serializeEnum(worldSettings.getEnvironment()));

        section.set("direction", ConfigUtils.serializeEnum(worldSettings.getDirection()));

        section.set("spawn", ConfigUtils.serializeLocation(false, worldSettings.getSpawn()));

        section.set(
            "waypoints",
            worldSettings.getWaypoints().stream()
                .map(ConfigUtils::serializeWaypoint)
                .collect(Collectors.toList()));

        // Второй путь пишется только у дуэльных карт: у всех остальных список пуст,
        // и лишний ключ в файле уровня появляться не должен.
        section.set(
            "waypoints_2",
            worldSettings.getSecondWaypoints().isEmpty()
                ? null
                : worldSettings.getSecondWaypoints().stream()
                .map(ConfigUtils::serializeWaypoint)
                .collect(Collectors.toList()));

        worldSettings.getLightShow().write(section);

        List<String> serializedBarriers = new ArrayList<>();
        for (GlowingBarrier barrier : worldSettings.getGlowingBarriers()) {
            serializedBarriers.add(barrier.serialize());
        }
        section.set("glowing_barriers", serializedBarriers);
        section.set("particle_view_distance", worldSettings.getParticleViewDistance());
        section.set("glow_view_distance", worldSettings.getGlowViewDistance());
        List<String> lightZones = new ArrayList<>();
        for (ru.sortix.parkourbeat.light.LightZone zone : worldSettings.getLightZones()) lightZones.add(zone.serialize());
        section.set("light_zones", lightZones.isEmpty() ? null : lightZones);

        List<java.util.Map<String, Object>> decor = new ArrayList<>();
        for (ru.sortix.parkourbeat.decor.DecorObject object : worldSettings.getDecor()) decor.add(object.serialize());
        section.set("decor", decor.isEmpty() ? null : decor);
    }

    @NonNull
    public WorldSettings read(@NonNull ConfigurationSection section) {

        World.Environment environment
            = ConfigUtils.parseEnum(World.Environment.class, section, "environment");

        DirectionChecker.Direction direction
            = ConfigUtils.parseEnum(DirectionChecker.Direction.class, section, "direction");

        Location spawn = ConfigUtils.parseLocation(false, section.getString("spawn"));

        List<Waypoint> waypoints = new ArrayList<>();
        for (String waypoint : section.getStringList("waypoints")) {
            waypoints.add(ConfigUtils.parseWaypoint(waypoint));
        }

        WorldSettings result = new WorldSettings(environment, direction, spawn, waypoints);

        List<Waypoint> secondWaypoints = new ArrayList<>();
        for (String waypoint : section.getStringList("waypoints_2")) {
            secondWaypoints.add(ConfigUtils.parseWaypoint(waypoint));
        }
        result.setSecondWaypoints(secondWaypoints);

        result.setLightShow(LightShowSettings.read(section));

        List<GlowingBarrier> barriers = new ArrayList<>();
        for (String serialized : section.getStringList("glowing_barriers")) {
            GlowingBarrier barrier = GlowingBarrier.deserialize(serialized);
            if (barrier != null) barriers.add(barrier);
        }
        result.setGlowingBarriers(barriers);
        result.setParticleViewDistance(section.getDouble(
            "particle_view_distance", WorldSettings.DEFAULT_PARTICLE_VIEW_DISTANCE));
        result.setGlowViewDistance(section.getDouble(
            "glow_view_distance", WorldSettings.DEFAULT_GLOW_VIEW_DISTANCE));

        for (java.util.Map<?, ?> map : section.getMapList("decor")) {
            ru.sortix.parkourbeat.decor.DecorObject object = ru.sortix.parkourbeat.decor.DecorObject.deserialize(map);
            if (object != null) result.getDecor().add(object);
        }
        for (String serialized : section.getStringList("light_zones")) {
            ru.sortix.parkourbeat.light.LightZone zone = ru.sortix.parkourbeat.light.LightZone.deserialize(serialized);
            if (zone != null) result.getLightZones().add(zone);
        }

        return result;
    }
}
