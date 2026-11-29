package ru.sortix.parkourbeat.ui;

import lombok.NonNull;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.time.Duration;

/**
 * Стереть с экрана заголовок, подзаголовок и актионбар.
 * <p>
 * Клиент держит их, пока не выйдет время: после проигрыша и мгновенного рестарта
 * на экране ещё висело «вы проиграли» уже во время нового забега. Поэтому на старте
 * поверх отправляются пустые («&f»), они сразу заменяют старые.
 */
public final class HudClear {
    private static final Title.Times INSTANT = Title.Times.of(Duration.ZERO, Duration.ofMillis(50), Duration.ZERO);

    private HudClear() {
    }

    public static void clear(@NonNull Player player) {
        ActionBarFade.cancel(player);
        ScreenFlash.forget(player);
        player.sendActionBar(PbText.of("&f"));
        player.showTitle(Title.title(PbText.of("&f"), PbText.of("&f"), INSTANT));
    }
}
