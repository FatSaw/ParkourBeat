package ru.sortix.parkourbeat.utils;

import ru.sortix.parkourbeat.utils.lang.PlayerLang;

import ru.sortix.parkourbeat.utils.lang.Lang;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;

import java.awt.Color;
import java.util.Locale;

public class ChatColorPalette {

    public static void sendPalette(Player player) {
        sendPalette(player, null);
    }

    /**
     * Палитра для выбора цвета. У клиентов 26.x открывается окно игры (палитра кнопками,
     * ползунки R, G, B и поле HEX), ответ из него приходит туда же, куда пришёл бы ввод в
     * чат. Если окно не показать - палитра в чате, как раньше.
     *
     * @param current цвет сейчас (с него стартуют ползунки), null - не известен
     */
    public static void sendPalette(Player player, @javax.annotation.Nullable Integer current) {
        ru.sortix.parkourbeat.ParkourBeat plugin = org.bukkit.plugin.java.JavaPlugin.getPlugin(ru.sortix.parkourbeat.ParkourBeat.class);
        ru.sortix.parkourbeat.player.input.PlayersInputManager input = plugin.get(ru.sortix.parkourbeat.player.input.PlayersInputManager.class);
        String title = ru.sortix.parkourbeat.decor.Tr.t(player, "Выбор цвета", "Pick a color", "Вибір кольору");
        boolean shown = ru.sortix.parkourbeat.ui.dialog.Pickers.color(plugin, player, title, current, rgb -> {
            String hex = String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
            if (!input.submit(player, hex)) {
                ru.sortix.parkourbeat.decor.Tr.msg(player, "&cВремя ввода вышло, открой выбор цвета ещё раз",
                    "&cInput timed out, open the color picker again", "&cЧас введення минув, відкрий вибір кольору ще раз");
            }
        });
        if (shown) {
            input.extendNextTimeout(player, 20 * 300);
            int chatId = plugin.get(ru.sortix.parkourbeat.ui.dialog.Dialogs.class).expect(player, args -> sendChatPalette(player));
            player.sendMessage(Component.text(ru.sortix.parkourbeat.decor.Tr.t(player,
                    "Открыто окно с палитрой. Можно и в чат: введи HEX или ",
                    "A palette window is open. Chat works too: type a HEX or ",
                    "Відкрито вікно з палітрою. Можна й у чат: введи HEX або "))
                .color(NamedTextColor.GRAY)
                .append(Component.text(ru.sortix.parkourbeat.decor.Tr.t(player, "[палитра в чате]", "[chat palette]", "[палітра в чаті]"))
                    .color(TextColor.color(0xD98CFF))
                    .clickEvent(ClickEvent.runCommand("/" + ru.sortix.parkourbeat.ui.dialog.Dialogs.COMMAND + " " + chatId + " chat"))));
            return;
        }
        sendChatPalette(player);
    }

    public static void sendChatPalette(Player player) {
        Component title = Component.text(Lang.raw(PlayerLang.of(player), "auto.chat_color_palette.send_palette.1"))
            .color(NamedTextColor.YELLOW)
            .append(Component.text(Lang.raw(PlayerLang.of(player), "auto.chat_color_palette.send_palette.2"))
                .color(NamedTextColor.RED)
                .decoration(TextDecoration.BOLD, true)
                .clickEvent(ClickEvent.suggestCommand(Lang.raw(PlayerLang.of(player), "auto.chat_color_palette.send_palette.3")))
                .hoverEvent(HoverEvent.showText(Component.text(Lang.raw(PlayerLang.of(player), "auto.chat_color_palette.send_palette.4")).color(NamedTextColor.GRAY))));

        player.sendMessage(title);

        int cols = 36;
        int rows = 8;

        for (int r = 0; r < rows; r++) {
            Component line = Component.empty();
            float saturation = 1.0f - (r * 0.10f);
            float brightness = r < 4 ? 1.0f : 1.0f - ((r - 3) * 0.15f);

            for (int c = 0; c < cols; c++) {
                float hue = c / (float) cols;
                Color color = Color.getHSBColor(hue, saturation, brightness);
                String hex = String.format(Locale.ROOT, "#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());

                Component square = Component.text("█")
                    .color(TextColor.color(color.getRed(), color.getGreen(), color.getBlue()))
                    .clickEvent(ClickEvent.suggestCommand(hex))
                    .hoverEvent(HoverEvent.showText(
                        Component.text(Lang.raw(PlayerLang.of(player), "auto.chat_color_palette.send_palette.5") + hex + " ")
                            .color(NamedTextColor.WHITE)
                            .append(Component.text("█").color(TextColor.color(color.getRed(), color.getGreen(), color.getBlue())))
                            .append(Component.text(Lang.raw(PlayerLang.of(player), "auto.chat_color_palette.send_palette.6")).color(NamedTextColor.RED))
                    ));

                line = line.append(square);
            }
            player.sendMessage(line);
        }

        Component grayLine = Component.empty();
        float mid = (cols - 1) / 2.0f;
        for (int c = 0; c < cols; c++) {
            float distFromCenter = Math.abs(c - mid) / mid;
            float brightness = Math.max(0.0f, Math.min(1.0f, 1.0f - distFromCenter));
            Color color = Color.getHSBColor(0.0f, 0.0f, brightness);
            String hex = String.format(Locale.ROOT, "#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());

            Component square = Component.text("█")
                .color(TextColor.color(color.getRed(), color.getGreen(), color.getBlue()))
                .clickEvent(ClickEvent.suggestCommand(hex))
                .hoverEvent(HoverEvent.showText(
                    Component.text(Lang.raw(PlayerLang.of(player), "auto.chat_color_palette.send_palette.7") + hex + " ")
                        .color(NamedTextColor.WHITE)
                        .append(Component.text("█").color(TextColor.color(color.getRed(), color.getGreen(), color.getBlue())))
                        .append(Component.text(Lang.raw(PlayerLang.of(player), "auto.chat_color_palette.send_palette.8")).color(NamedTextColor.RED))
                ));

            grayLine = grayLine.append(square);
        }
        player.sendMessage(grayLine);
    }
}
