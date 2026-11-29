package ru.sortix.parkourbeat.fog;

import lombok.NonNull;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkEffectMeta;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.player.input.PlayersInputManager;
import ru.sortix.parkourbeat.utils.ChatColorPalette;
import ru.sortix.parkourbeat.utils.text.PbText;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Кнопки и ввод в чат, общие для тумана уровня и тумана в световом шоу. */
public final class FogEditing {
    private FogEditing() {
    }

    /** Туман по умолчанию, когда его только включили: серая дымка. */
    public static final LevelFog DEFAULT = new LevelFog(0xA9B4C7, 16.0F, 96.0F);

    /**
     * Готовые варианты дальности: кнопка «Плотность» перебирает их по кругу.
     * У каждого своё имя: раньше имя бралось из ширины перехода, и разные варианты
     * назывались одинаково (два «мягких», две «дымки»), будто кнопка повторяется.
     */
    private static final float[][] PRESETS = {{16, 96}, {6, 48}, {36, 40}, {48, 256}, {24, 128}};
    private static final String[][] PRESET_NAMES = {
        {"обычный", "normal", "звичайний"},
        {"плотный", "dense", "щільний"},
        {"стена", "wall", "стіна"},
        {"дымка", "haze", "серпанок"},
        {"лёгкий", "light", "легкий"}};

    private static int presetIndex(@NonNull LevelFog fog) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (Math.abs(PRESETS[i][0] - fog.getStart()) < 0.01F && Math.abs(PRESETS[i][1] - fog.getEnd()) < 0.01F) return i;
        }
        return -1;
    }

    @NonNull
    public static LevelFog nextPreset(@NonNull LevelFog fog) {
        float[] next = PRESETS[(presetIndex(fog) + 1) % PRESETS.length];
        return new LevelFog(fog.getRgb(), next[0], next[1]);
    }

    @NonNull
    public static String describe(@NonNull String lang, @NonNull LevelFog fog) {
        int preset = presetIndex(fog);
        if (preset >= 0) return Tr.t(lang, PRESET_NAMES[preset][0], PRESET_NAMES[preset][1], PRESET_NAMES[preset][2]);
        return Tr.t(lang, "свой", "custom", "свій");
    }

    @NonNull
    public static ItemStack colorItem(@NonNull String lang, @NonNull LevelFog fog) {
        ItemStack item = new ItemStack(Material.FIREWORK_STAR);
        FireworkEffectMeta meta = (FireworkEffectMeta) item.getItemMeta();
        meta.setEffect(FireworkEffect.builder().withColor(Color.fromRGB(fog.getRgb())).build());
        meta.addItemFlags(ItemFlag.HIDE_POTION_EFFECTS);
        meta.displayName(PbText.item("&f" + Tr.t(lang, "Цвет тумана", "Fog color", "Колір туману")));
        meta.lore(List.of(
            PbText.item("&7" + Tr.t(lang, "сейчас: ", "now: ", "зараз: ")).append(
                net.kyori.adventure.text.Component.text(fog.hex() + " ███")
                    .color(net.kyori.adventure.text.format.TextColor.color(fog.getRgb()))
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)),
            PbText.item(""),
            PbText.item("<i:lmb> &7" + Tr.t(lang, "выбрать в палитре в чате", "pick from the chat palette", "вибрати в палітрі в чаті"))));
        item.setItemMeta(meta);
        return item;
    }

    @NonNull
    public static ItemStack startItem(@NonNull String lang, @NonNull LevelFog fog) {
        return ItemUtils.create(Material.GLASS_PANE, meta -> {
            meta.displayName(PbText.item("&f" + Tr.t(lang, "Начало тумана", "Fog start", "Початок туману")));
            meta.lore(List.of(
                PbText.item("&7" + Tr.t(lang, "сейчас: ", "now: ", "зараз: ") + "&f" + LevelFog.formatDistance(fog.getStart())
                    + " &7" + Tr.t(lang, "бл.", "bl.", "бл.")),
                PbText.item("&7" + Tr.t(lang, "ближе этого всё видно чётко", "everything closer is clear", "ближче за це все видно чітко")),
                PbText.item(""),
                PbText.item("<i:lmb> &7" + Tr.t(lang, "ввести в чат", "type in chat", "ввести в чат"))));
        });
    }

    @NonNull
    public static ItemStack endItem(@NonNull String lang, @NonNull LevelFog fog) {
        return ItemUtils.create(Material.LIGHT_GRAY_STAINED_GLASS, meta -> {
            meta.displayName(PbText.item("&f" + Tr.t(lang, "Конец тумана", "Fog end", "Кінець туману")));
            meta.lore(List.of(
                PbText.item("&7" + Tr.t(lang, "сейчас: ", "now: ", "зараз: ") + "&f" + LevelFog.formatDistance(fog.getEnd())
                    + " &7" + Tr.t(lang, "бл.", "bl.", "бл.")),
                PbText.item("&7" + Tr.t(lang, "дальше этого не видно ничего", "nothing is visible past it", "далі за це нічого не видно")),
                PbText.item("&7" + Tr.t(lang, "ближе к началу: край резче", "closer to the start: harder edge", "ближче до початку: край різкіший")),
                PbText.item(""),
                PbText.item("<i:lmb> &7" + Tr.t(lang, "ввести в чат", "type in chat", "ввести в чат"))));
        });
    }

    @NonNull
    public static ItemStack presetItem(@NonNull String lang, @NonNull LevelFog fog) {
        return ItemUtils.create(Material.GRAY_DYE, meta -> {
            meta.displayName(PbText.item("&f" + Tr.t(lang, "Плотность", "Density", "Щільність")));
            meta.lore(List.of(
                PbText.item("&7" + Tr.t(lang, "сейчас: ", "now: ", "зараз: ") + "&f" + describe(lang, fog)
                    + " &8(" + LevelFog.formatDistance(fog.getStart()) + ".." + LevelFog.formatDistance(fog.getEnd()) + ")"),
                PbText.item(""),
                PbText.item("<i:lmb> &7" + Tr.t(lang, "следующий готовый вариант", "next ready preset", "наступний готовий варіант"))));
        });
    }

    /** Цвет: окно игры с палитрой и ползунками (или палитра в чате). Ответ - в основном потоке. */
    public static void askColor(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull IntConsumer apply,
                                @NonNull Runnable reopen) {
        askColor(plugin, player, null, apply, reopen);
    }

    public static void askColor(@NonNull ParkourBeat plugin, @NonNull Player player, @Nullable Integer current,
                                @NonNull IntConsumer apply, @NonNull Runnable reopen) {
        player.closeInventory();
        PlayersInputManager input = plugin.get(PlayersInputManager.class);
        if (input.isInputRequested(player)) return;
        ChatColorPalette.sendPalette(player, current);
        input.requestChatInput(player, 20 * 30).thenAccept(message -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (message != null) {
                String hex = message.trim();
                if (hex.startsWith("#")) hex = hex.substring(1);
                try {
                    if (hex.length() != 6) throw new NumberFormatException(hex);
                    apply.accept(Integer.parseInt(hex, 16) & 0xFFFFFF);
                } catch (NumberFormatException e) {
                    Tr.msg(player, "&cЭто не цвет: &f" + message, "&cNot a color: &f" + message, "&cЦе не колір: &f" + message);
                }
            }
            reopen.run();
        }));
    }

    /** Число блоков (ползунок 0..512, точно - до 4096). Ответ приходит в основном потоке. */
    public static void askDistance(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull String prompt,
                                   float current, @NonNull Consumer<Float> apply, @NonNull Runnable reopen) {
        askNumber(plugin, player, prompt, 0, LevelFog.MAX_DISTANCE, 0, 512, 1, current, apply, reopen);
    }

    /**
     * Число: окно игры с ползунком и полем точного значения, или ввод в чат.
     *
     * @param min      наименьшее допустимое
     * @param max      наибольшее допустимое
     * @param sliderMin начало ползунка
     * @param sliderMax конец ползунка
     */
    public static void askNumber(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull String prompt,
                                 float min, float max, float sliderMin, float sliderMax, float step, float current,
                                 @NonNull Consumer<Float> apply, @NonNull Runnable reopen) {
        player.closeInventory();
        PlayersInputManager input = plugin.get(PlayersInputManager.class);
        if (input.isInputRequested(player)) return;
        boolean shown = ru.sortix.parkourbeat.ui.dialog.Pickers.number(plugin, player, prompt,
            Tr.t(player, "Подвинь ползунок или введи точное число и нажми «Готово». Можно и в чат.",
                "Move the slider or type an exact number and press \"Done\". Chat works too.",
                "Посунь повзунок або введи точне число й натисни «Готово». Можна й у чат."),
            sliderMin, sliderMax, step, current, min, max,
            value -> input.submit(player, ru.sortix.parkourbeat.fog.LevelFog.formatDistance(value)));
        if (shown) input.extendNextTimeout(player, 20 * 300);
        else player.sendMessage(PbText.of("<i:cube> &f" + prompt));
        input.requestChatInput(player, 20 * 30).thenAccept(message -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (message != null) {
                try {
                    float value = Float.parseFloat(message.trim().replace(',', '.'));
                    if (Float.isNaN(value) || value < min || value > max) throw new NumberFormatException(message);
                    apply.accept(value);
                } catch (NumberFormatException e) {
                    Tr.msg(player, "&cНужно число от " + LevelFog.formatDistance(min) + " до " + LevelFog.formatDistance(max),
                        "&cA number from " + LevelFog.formatDistance(min) + " to " + LevelFog.formatDistance(max) + " is needed",
                        "&cПотрібне число від " + LevelFog.formatDistance(min) + " до " + LevelFog.formatDistance(max));
                }
            }
            reopen.run();
        }));
    }
}
