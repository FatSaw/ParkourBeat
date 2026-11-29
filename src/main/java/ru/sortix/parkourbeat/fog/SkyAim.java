package ru.sortix.parkourbeat.fog;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.utils.lang.PlayerLang;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * ПОСТАВИТЬ СОЛНЦЕ ИЛИ ЛУНУ ВЗГЛЯДОМ.
 * <p>
 * Меню закрывается, 10 секунд солнце (луна) ходит за прицелом, клик ставит его туда.
 * Солнце и луна ходят только по дуге восток - зенит - запад, поэтому из взгляда
 * берётся наклон в этой плоскости ({@link SkyLook#angleFromLook}): если смотреть
 * на север или юг, светило встанет на той же высоте над горизонтом.
 */
public final class SkyAim implements Listener {
    private static final int DURATION_TICKS = 200;
    /** Первые тики клик не считается: чтобы клик по меню не поставил светило сразу. */
    private static final int GRACE_TICKS = 4;
    private static SkyAim instance;

    private final @NonNull ParkourBeat plugin;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    private SkyAim(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
    }

    private static final class Session {
        final boolean moon;
        final Supplier<SkyLook> base;
        final Consumer<Float> apply;
        final Runnable done;
        int ticks;
        float angle;
        BukkitTask task;

        Session(boolean moon, Supplier<SkyLook> base, Consumer<Float> apply, Runnable done) {
            this.moon = moon;
            this.base = base;
            this.apply = apply;
            this.done = done;
        }
    }

    /** Сейчас игрок ставит светило: инструменты в руке не срабатывают. */
    public static boolean isAiming(@NonNull Player player) {
        return instance != null && instance.sessions.containsKey(player.getUniqueId());
    }

    /**
     * @param base  небо, на котором показывается светило, пока игрок целится
     * @param apply куда записать выбранные градусы
     * @param done  что открыть после (и после клика, и когда время вышло)
     */
    public static void start(@NonNull ParkourBeat plugin, @NonNull Player player, boolean moon,
                             @NonNull Supplier<SkyLook> base, @NonNull Consumer<Float> apply, @NonNull Runnable done) {
        if (instance == null) {
            instance = new SkyAim(plugin);
            Bukkit.getPluginManager().registerEvents(instance, plugin);
        }
        instance.begin(player, new Session(moon, base, apply, done));
    }

    private void begin(@NonNull Player player, @NonNull Session session) {
        Session old = this.sessions.remove(player.getUniqueId());
        if (old != null && old.task != null) old.task.cancel();
        player.closeInventory();
        this.sessions.put(player.getUniqueId(), session);
        session.task = this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, () -> this.tick(player, session), 0L, 1L);
    }

    private void tick(@NonNull Player player, @NonNull Session session) {
        if (!player.isOnline() || this.sessions.get(player.getUniqueId()) != session) {
            session.task.cancel();
            return;
        }
        Vector dir = player.getLocation().getDirection();
        session.angle = SkyLook.angleFromLook(dir.getX(), dir.getY());
        SkyLook base = session.base.get();
        if (base == null) base = SkyLook.EMPTY;
        this.plugin.get(FogManager.class).showSky(player, session.moon ? base.withMoon(session.angle) : base.withSun(session.angle));

        String lang = PlayerLang.of(player);
        if (session.ticks % 10 == 0) {
            String text = session.moon
                ? Tr.t(lang, "Наведись на небо, куда поставить луну", "Look at the sky where the moon should be", "Наведись на небо, куди поставити місяць")
                : Tr.t(lang, "Наведись на небо, куда поставить солнце", "Look at the sky where the sun should be", "Наведись на небо, куди поставити сонце");
            player.showTitle(Title.title(Component.empty(), PbText.of("&f" + text),
                Title.Times.of(Duration.ZERO, Duration.ofMillis(1000), Duration.ofMillis(300))));
        }
        int seconds = (DURATION_TICKS - session.ticks + 19) / 20;
        player.sendActionBar(PbText.of("&f" + Math.round(session.angle) + "°  <i:lmb> &7"
            + Tr.t(lang, "поставить", "place", "поставити") + " &8" + seconds));

        session.ticks++;
        if (session.ticks >= DURATION_TICKS) this.finish(player, false);
    }

    private void finish(@NonNull Player player, boolean apply) {
        Session session = this.sessions.remove(player.getUniqueId());
        if (session == null) return;
        if (session.task != null) session.task.cancel();
        player.clearTitle();
        player.sendActionBar(Component.empty());
        if (apply) {
            session.apply.accept(session.angle);
            ru.sortix.parkourbeat.ui.UiSounds.click(player);
        }
        // Через тик: клик, которым поставили, не должен попасть в открытое меню.
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            if (player.isOnline()) session.done.run();
        });
    }

    private boolean confirm(@NonNull Player player) {
        Session session = this.sessions.get(player.getUniqueId());
        if (session == null) return false;
        if (session.ticks >= GRACE_TICKS) this.finish(player, true);
        return true;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerAnimationEvent event) {
        if (this.confirm(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerInteractEvent event) {
        if (!this.sessions.containsKey(event.getPlayer().getUniqueId())) return;
        event.setCancelled(true);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        if (event.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_AIR
            || event.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
            this.confirm(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull BlockBreakEvent event) {
        if (this.sessions.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void on(@NonNull PlayerQuitEvent event) {
        Session session = this.sessions.remove(event.getPlayer().getUniqueId());
        if (session != null && session.task != null) session.task.cancel();
    }

    @EventHandler
    public void on(@NonNull PlayerChangedWorldEvent event) {
        Session session = this.sessions.remove(event.getPlayer().getUniqueId());
        if (session != null && session.task != null) session.task.cancel();
    }
}
