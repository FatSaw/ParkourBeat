package ru.sortix.parkourbeat.ui.dialog;

import com.viaversion.nbt.tag.CompoundTag;
import lombok.NonNull;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.decor.Tr;

import javax.annotation.Nullable;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Готовые окна: выбор цвета (палитра кнопками + ползунки R, G, B + HEX) и выбор числа
 * (ползунок + точное значение).
 */
public final class Pickers {
    private Pickers() {
    }

    private static final int GRAY = 0xA8A8A8;
    private static final int HUES = 12;
    /** Строки палитры: насыщенность и яркость. Последняя строка - серые. */
    private static final float[][] ROWS = {{1.0F, 1.0F}, {0.55F, 1.0F}, {0.25F, 1.0F}, {1.0F, 0.7F}, {1.0F, 0.4F}, {0.6F, 0.25F}};

    /**
     * Окно выбора цвета.
     *
     * @param current цвет сейчас: с него стартуют ползунки (null - серый)
     * @return false - окно не показать (старый клиент, нет ViaVersion): нужна палитра в чате
     */
    public static boolean color(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull String title,
                                @Nullable Integer current, @NonNull Consumer<Integer> pick) {
        Dialogs dialogs = plugin.get(Dialogs.class);
        if (!dialogs.supports(player)) return false;
        String lang = ru.sortix.parkourbeat.utils.lang.PlayerLang.of(player);
        return showColor(dialogs, player, lang, title, current, current, pick);
    }

    /**
     * Показать окно с ползунками на цвете {@code shown}. Кнопка ↻ присылает ползунки
     * сюда же, и окно показывается заново с новым предпросмотром - не закрываясь
     * (after_action "wait_for_response"). Ползунки остаются там, где их оставили.
     */
    private static boolean showColor(@NonNull Dialogs dialogs, @NonNull Player player, @NonNull String lang,
                                     @NonNull String title, @Nullable Integer current, @Nullable Integer shown,
                                     @NonNull Consumer<Integer> pick) {
        int id = dialogs.expect(player, args -> {
            if (args.length >= 1 && args[0].equals("prev")) {
                String[] asRgb = args.clone();
                asRgb[0] = "rgb";
                Integer rgb = parse(asRgb);
                showColor(dialogs, player, lang, title, current, rgb != null ? rgb : shown, pick);
                return;
            }
            Integer rgb = parse(args);
            // окно ждёт ответа: закрываем сами (pick может тут же открыть меню или другое окно)
            dialogs.close(player);
            if (rgb != null) pick.accept(rgb);
        });
        return dialogs.show(player, colorDialog(lang, title, current, shown, id));
    }

    /** Окно выбора цвета (отдельно от показа - чтобы его можно было проверить без игрока). */
    @NonNull
    public static CompoundTag colorDialog(@NonNull String lang, @NonNull String title, @Nullable Integer current, int id) {
        return colorDialog(lang, title, current, current, id);
    }

    /**
     * @param current цвет до открытия окна (null - не известен)
     * @param shown   цвет предпросмотра: на нём стоят ползунки
     */
    @NonNull
    public static CompoundTag colorDialog(@NonNull String lang, @NonNull String title, @Nullable Integer current,
                                          @Nullable Integer shown, int id) {
        int start = shown != null ? shown & 0xFFFFFF : current == null ? 0x808080 : current & 0xFFFFFF;
        List<CompoundTag> body = new ArrayList<>();
        body.add(Dialogs.message(Dialogs.text(Tr.t(lang,
            "Двигай ползунки и жми ↻, чтобы увидеть цвет",
            "Move the sliders and press ↻ to see the color",
            "Рухай повзунки й тисни ↻, щоб побачити колір"), GRAY), 300));
        CompoundTag preview = Dialogs.join(
            Dialogs.text("████████ ", start),
            Dialogs.text(String.format("#%06X", start), 0xFFFFFF));
        if (current != null && (current & 0xFFFFFF) != start) {
            preview = Dialogs.join(preview,
                Dialogs.text(Tr.t(lang, "   было ", "   was ", "   було "), GRAY),
                Dialogs.text("████", current & 0xFFFFFF));
        }
        body.add(Dialogs.message(preview, 300));

        List<CompoundTag> inputs = new ArrayList<>();
        inputs.add(Dialogs.slider("r", Dialogs.text(Tr.t(lang, "Красный", "Red", "Червоний"), 0xFF6B6B), 0, 255, 1, (start >> 16) & 0xFF, 260));
        inputs.add(Dialogs.slider("g", Dialogs.text(Tr.t(lang, "Зелёный", "Green", "Зелений"), 0x6BFF8A), 0, 255, 1, (start >> 8) & 0xFF, 260));
        inputs.add(Dialogs.slider("b", Dialogs.text(Tr.t(lang, "Синий", "Blue", "Синій"), 0x6BA8FF), 0, 255, 1, start & 0xFF, 260));
        inputs.add(Dialogs.textInput("hex", Dialogs.text(Tr.t(lang,
            "Или точный HEX (например #A9B4C7), он важнее ползунков",
            "Or an exact HEX (e.g. #A9B4C7), it beats the sliders",
            "Або точний HEX (наприклад #A9B4C7), він важливіший за повзунки"), GRAY), "", 7, 260));

        List<CompoundTag> actions = new ArrayList<>();
        for (float[] row : ROWS) {
            for (int h = 0; h < HUES; h++) {
                actions.add(swatch(id, Color.HSBtoRGB(h / (float) HUES, row[0], row[1]) & 0xFFFFFF));
            }
        }
        for (int i = 0; i < HUES; i++) {
            int v = Math.round(255.0F * i / (HUES - 1));
            actions.add(swatch(id, (v << 16) | (v << 8) | v));
        }

        // ↻ - предпросмотр: окно не закрывается, сервер присылает его заново с новым цветом
        actions.add(Dialogs.button(Dialogs.text("↻", 0xFFFFFF),
            Dialogs.text(Tr.t(lang, "Показать цвет с ползунков", "Show the slider color", "Показати колір з повзунків"), GRAY),
            24, Dialogs.template(Dialogs.COMMAND + " " + id + " prev $(r) $(g) $(b) $(hex)")));

        CompoundTag dialog = Dialogs.base("minecraft:multi_action", Dialogs.text(title, 0xD98CFF), body, inputs);
        // Любая кнопка ждёт ответа сервера, а не закрывает окно: так предпросмотр
        // обновляется без мигания. Выбор цвета закрывает окно сам (Dialogs.close).
        dialog.putString("after_action", "wait_for_response");
        dialog.put("actions", Dialogs.list(actions));
        dialog.putInt("columns", HUES);
        CompoundTag done = Dialogs.template(Dialogs.COMMAND + " " + id + " rgb $(r) $(g) $(b) $(hex)");
        CompoundTag doneTip = Dialogs.text(Tr.t(lang, "взять цвет с ползунков или из HEX", "use the sliders or the HEX", "взяти колір з повзунків або з HEX"), GRAY);
        if (current != null) {
            // Escape тоже нажимает эту кнопку: берётся цвет с ползунков (сразу после открытия это текущий).
            dialog.put("exit_action", Dialogs.button(
                Dialogs.text("✔ " + Tr.t(lang, "Готово", "Done", "Готово"), 0x8CFF9E), doneTip, 200, done));
        } else {
            // Текущий цвет не известен: Escape не должен ставить серый, поэтому «Готово» - клетка палитры.
            dialog.getListTag("actions", CompoundTag.class).add(Dialogs.button(Dialogs.text("✔", 0x8CFF9E), doneTip, 24, done));
        }
        return dialog;
    }

    @NonNull
    private static CompoundTag swatch(int id, int rgb) {
        String hex = String.format("#%06X", rgb);
        return Dialogs.button(Dialogs.text("████", rgb), Dialogs.join(Dialogs.text("████ ", rgb), Dialogs.text(hex, 0xFFFFFF)),
            24, Dialogs.runCommand(Dialogs.COMMAND + " " + id + " hex " + hex));
    }

    @Nullable
    private static Integer parse(@NonNull String[] args) {
        if (args.length < 1) return null;
        try {
            if (args[0].equals("hex") && args.length >= 2) return hex(args[1]);
            if (args[0].equals("rgb") && args.length >= 4) {
                if (args.length >= 5 && !args[4].isBlank()) {
                    Integer exact = hex(args[4]);
                    if (exact != null) return exact;
                }
                int r = channel(args[1]), g = channel(args[2]), b = channel(args[3]);
                return (r << 16) | (g << 8) | b;
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    private static int channel(@NonNull String value) {
        return Math.max(0, Math.min(255, Math.round(Float.parseFloat(value.trim().replace(',', '.')))));
    }

    @Nullable
    private static Integer hex(@NonNull String value) {
        String hex = value.trim();
        if (hex.startsWith("#")) hex = hex.substring(1);
        if (hex.length() == 3) {
            hex = "" + hex.charAt(0) + hex.charAt(0) + hex.charAt(1) + hex.charAt(1) + hex.charAt(2) + hex.charAt(2);
        }
        if (hex.length() != 6) return null;
        try {
            return Integer.parseInt(hex, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Окно выбора числа: ползунок и поле для точного значения.
     *
     * @return false - окно не показать, нужен ввод в чат
     */
    public static boolean number(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull String title,
                                 @NonNull String label, float min, float max, float step, float initial,
                                 float hardMin, float hardMax, @NonNull Consumer<Float> pick) {
        Dialogs dialogs = plugin.get(Dialogs.class);
        if (!dialogs.supports(player)) return false;
        String lang = ru.sortix.parkourbeat.utils.lang.PlayerLang.of(player);
        int id = dialogs.expect(player, args -> {
            if (args.length < 2 || !args[0].equals("num")) return;
            try {
                String exact = args.length >= 3 ? String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length)).trim() : "";
                float value = Float.parseFloat((exact.isEmpty() ? args[1] : exact).replace(',', '.'));
                if (Float.isNaN(value)) return;
                pick.accept(Math.max(hardMin, Math.min(hardMax, value)));
            } catch (NumberFormatException ignored) {
            }
        });
        return dialogs.show(player, numberDialog(lang, title, label, min, max, step, initial, hardMin, hardMax, id));
    }

    /** Окно выбора числа (отдельно от показа - для проверки без игрока). */
    @NonNull
    public static CompoundTag numberDialog(@NonNull String lang, @NonNull String title, @NonNull String label, float min,
                                           float max, float step, float initial, float hardMin, float hardMax, int id) {
        List<CompoundTag> body = List.of(Dialogs.message(Dialogs.text(label, GRAY), 300));
        List<CompoundTag> inputs = new ArrayList<>();
        inputs.add(Dialogs.slider("v", Dialogs.text(title, 0xFFFFFF), min, max, step, initial, 260));
        inputs.add(Dialogs.textInput("t", Dialogs.text(Tr.t(lang,
            "Или точное число (" + fmt(hardMin) + ".." + fmt(hardMax) + ")",
            "Or an exact number (" + fmt(hardMin) + ".." + fmt(hardMax) + ")",
            "Або точне число (" + fmt(hardMin) + ".." + fmt(hardMax) + ")"), GRAY), "", 12, 260));
        CompoundTag dialog = Dialogs.base("minecraft:notice", Dialogs.text(title, 0xD98CFF), body, inputs);
        dialog.put("action", Dialogs.button(Dialogs.text("✔ " + Tr.t(lang, "Готово", "Done", "Готово"), 0x8CFF9E), null, 200,
            Dialogs.template(Dialogs.COMMAND + " " + id + " num $(v) $(t)")));
        return dialog;
    }

    @NonNull
    private static String fmt(float value) {
        if (Math.abs(value - Math.round(value)) < 0.001F) return String.valueOf(Math.round(value));
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
