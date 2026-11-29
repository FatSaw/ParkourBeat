package ru.sortix.parkourbeat.ui;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import ru.sortix.parkourbeat.levels.LevelDifficulty;
import ru.sortix.parkourbeat.utils.lang.PlayerLang;

import javax.annotation.Nullable;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Переход при заходе на уровень.
 * <p>
 * В титл кладётся один огромный сплошной символ из РП, он закрывает весь экран.
 * Плавность даёт сам клиент: появление и угасание титла.
 * <pre>
 *   плавное затемнение -> темно, в это время телепорт -> плавное проявление
 * </pre>
 * Поверх, в сабтайтле, - куб сложности, её плашка и название уровня. Без звука.
 */
public final class LevelTransition {
    private LevelTransition() {
    }

    /** Сплошной тёмный кадр во весь экран (РП: font/pb/transition_solid.png). */
    private static final char SOLID = '\ue3c0';
    /** Затемнение и проявление: плавно, на клиенте, без кадров. */
    private static final int FADE_IN_TICKS = 10;
    private static final int FADE_OUT_TICKS = 16;

    /** Минимум, сколько экран держится закрытым: секунда, чтобы успеть прочитать сабтайтл. */
    private static final int HOLD_MIN_TICKS = 20;
    /** Страховка: если уровень грузится бесконечно, открываем экран всё равно. */
    private static final int HOLD_MAX_TICKS = 200;
    /** После телепорта ещё пара тиков, чтобы клиент успел дорисовать чанки. */
    private static final int SETTLE_TICKS = 4;

    private static final Map<UUID, BukkitRunnable> RUNNING = new ConcurrentHashMap<>();

    public static boolean isRunning(@NonNull Player player) {
        return RUNNING.containsKey(player.getUniqueId());
    }

    public static void cancel(@NonNull Player player) {
        BukkitRunnable old = RUNNING.remove(player.getUniqueId());
        if (old != null) {
            try {
                old.cancel();
            } catch (IllegalStateException ignored) {
            }
        }
    }

    /** Сабтайтл по умолчанию: куб, плашка сложности и название уровня. */
    @NonNull
    public static Component subtitle(@NonNull Player player, @Nullable LevelDifficulty difficulty,
                                     @Nullable Component levelName) {
        LevelDifficulty diff = difficulty == null ? LevelDifficulty.N_A : difficulty;
        String locale = PlayerLang.of(player);
        Component result = Glyphs.glyph(Glyphs.cubeBig(diff) + " " + Glyphs.banner(diff, locale));
        if (levelName != null) {
            result = result.append(Component.text("  ")).append(levelName.colorIfAbsent(NamedTextColor.WHITE));
        }
        return result;
    }

    /**
     * @param action то, что делается, пока экран закрыт (создание забега + телепорт).
     *               Вызывается ровно один раз, в основном потоке.
     */
    public static void play(@NonNull Plugin plugin,
                            @NonNull Player player,
                            @Nullable LevelDifficulty difficulty,
                            @NonNull Component subtitle,
                            @NonNull Supplier<CompletableFuture<?>> action
    ) {
        cancel(player);
        player.closeInventory();

        // Игрок выключил переходы в меню «Интерфейс» - сразу на уровень.
        if (!HudSettings.transitions(player)) {
            try {
                action.get();
            } catch (Throwable t) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Level transition action failed", t);
            }
            return;
        }

        BukkitRunnable task = new BukkitRunnable() {
            private int phase = 0; // 0 - затемнение, 1 - темно (телепорт), 2 - проявление
            private int ticks = 0;
            private int hold = 0;
            private int settle = -1;
            private CompletableFuture<?> future;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    this.finish();
                    return;
                }

                if (this.phase == 0) {
                    // Плавно темнеет: прозрачность титла растёт на клиенте сама, без кадров.
                    if (this.ticks == 0) show(player, subtitle, FADE_IN_TICKS, HOLD_MAX_TICKS + FADE_IN_TICKS, 0);
                    this.ticks++;
                    if (this.ticks >= FADE_IN_TICKS) {
                        this.phase = 1;
                        this.startAction();
                    }
                    return;
                }

                if (this.phase == 1) {
                    // Тот же титл без появления: держит экран тёмным, если что-то его сменило.
                    if (this.hold % 10 == 0) show(player, subtitle, 0, 40, 0);
                    this.hold++;
                    if (this.settle < 0 && (this.future == null || this.future.isDone())) this.settle = 0;
                    if (this.settle >= 0) this.settle++;
                    boolean ready = this.settle >= SETTLE_TICKS && this.hold >= HOLD_MIN_TICKS;
                    if (ready || this.hold >= HOLD_MAX_TICKS) {
                        this.phase = 2;
                        this.ticks = 0;
                        // Плавно светлеет: титл гаснет на клиенте сам.
                        show(player, subtitle, 0, 0, FADE_OUT_TICKS);
                    }
                    return;
                }

                if (++this.ticks >= FADE_OUT_TICKS) this.finish();
            }

            private void startAction() {
                try {
                    this.future = action.get();
                } catch (Throwable t) {
                    plugin.getLogger().log(java.util.logging.Level.SEVERE,
                        "Level transition action failed for " + player.getName(), t);
                    this.future = null;
                }
            }

            private void finish() {
                RUNNING.remove(player.getUniqueId(), this);
                try {
                    this.cancel();
                } catch (IllegalStateException ignored) {
                }
            }
        };

        RUNNING.put(player.getUniqueId(), task);
        task.runTaskTimer(plugin, 0L, 1L);
    }

    /** Экран целиком закрыт сплошным тёмным символом из РП; поверх - сабтайтл. */
    private static void show(@NonNull Player player, @NonNull Component subtitle,
                             int fadeInTicks, int stayTicks, int fadeOutTicks) {
        player.showTitle(Title.title(
            Glyphs.glyph(SOLID),
            subtitle,
            Title.Times.of(Duration.ofMillis(fadeInTicks * 50L), Duration.ofMillis(stayTicks * 50L),
                Duration.ofMillis(fadeOutTicks * 50L))
        ));
    }
}
