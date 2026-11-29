package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ui.Glyphs;
import ru.sortix.parkourbeat.utils.lang.PlayerLang;
import ru.sortix.parkourbeat.utils.text.PbText;

import javax.annotation.Nullable;

/** Тексты инструментов декора и зон на трёх языках сервера (ru / en / uk). */
public final class Tr {
    private Tr() {
    }

    @NonNull
    public static String t(@Nullable String lang, @NonNull String ru, @NonNull String en, @NonNull String uk) {
        int set = Glyphs.localeSet(lang);
        return set == 1 ? en : set == 2 ? uk : ru;
    }

    @NonNull
    public static String t(@NonNull Player player, @NonNull String ru, @NonNull String en, @NonNull String uk) {
        return t(PlayerLang.of(player), ru, en, uk);
    }

    /** Сообщение в чат с префиксом инструмента. */
    public static void msg(@NonNull Player player, @NonNull String ru, @NonNull String en, @NonNull String uk) {
        player.sendMessage(PbText.of("<i:cube> &7" + t(player, ru, en, uk)));
    }
}
