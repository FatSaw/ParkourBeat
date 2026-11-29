package ru.sortix.parkourbeat.ui.dialog;

import com.viaversion.nbt.tag.CompoundTag;
import lombok.NonNull;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.fog.FogEditing;
import ru.sortix.parkourbeat.fog.FogManager;
import ru.sortix.parkourbeat.fog.LevelFog;
import ru.sortix.parkourbeat.fog.LobbyAtmosphere;
import ru.sortix.parkourbeat.fog.SkyLook;
import ru.sortix.parkourbeat.utils.lang.PlayerLang;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * АТМОСФЕРА СПАВНА: окно с разделами для админа (/atmosphere).
 * <pre>
 *   Главная:  [Небо] [Туман] [Сбросить всё]
 *   Небо:     цвет неба, цвет заката, яркость заката, солнце
 *   Туман:    вкл/выкл, цвет, начало, конец, плотность
 * </pre>
 * Каждое изменение сразу видно всем на спавне и сразу пишется в atmosphere.yml.
 */
public final class AtmosphereDialog {
    private AtmosphereDialog() {
    }

    public enum Page {MAIN, SKY, FOG}

    private static final int GRAY = 0xA8A8A8;
    private static final int WHITE = 0xFFFFFF;
    private static final int TITLE = 0xD98CFF;
    private static final int BUTTON = 150;

    /** @return false - окно не показать (клиент не 26.x или нет ViaVersion) */
    public static boolean open(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull Page page) {
        Dialogs dialogs = plugin.get(Dialogs.class);
        if (!dialogs.supports(player)) return false;
        String lang = PlayerLang.of(player);
        int id = dialogs.expect(player, args -> {
            if (args.length >= 1) handle(plugin, player, lang, args[0]);
        });
        return dialogs.show(player, build(plugin, lang, page, id));
    }

    // ------------------------------------------------------------------ окна

    @NonNull
    private static CompoundTag build(@NonNull ParkourBeat plugin, @NonNull String lang, @NonNull Page page, int id) {
        LobbyAtmosphere atmo = plugin.get(FogManager.class).getLobby();
        boolean enabled = plugin.get(FogManager.class).isEnabled();
        return dialog(lang, page, id, atmo.getSkyOrEmpty(), atmo.getFogSettings(), atmo.isFogEnabled(),
            enabled ? null : String.valueOf(ru.sortix.parkourbeat.fog.FogVia.getProblem()));
    }

    /** Окно целиком (отдельно от показа - чтобы проверить без игрока). */
    @NonNull
    public static CompoundTag dialog(@NonNull String lang, @NonNull Page page, int id, @NonNull SkyLook sky,
                                     @NonNull LevelFog fogSettings, boolean fogEnabled, @Nullable String problem) {
        List<CompoundTag> body = new ArrayList<>();
        List<CompoundTag> actions = new ArrayList<>();
        String title;

        if (problem != null) {
            body.add(Dialogs.message(Dialogs.text(Tr.t(lang,
                "Небо и туман выключены на сервере: ", "Sky and fog are disabled on the server: ",
                "Небо й туман вимкнено на сервері: ") + problem, 0xFF6B6B), 300));
        }

        switch (page) {
            case SKY -> {
                title = Tr.t(lang, "Небо на спавне", "Spawn sky", "Небо на спавні");
                body.add(line(lang, skyLine(lang, sky)));
                body.add(Dialogs.message(Dialogs.text(Tr.t(lang,
                    "Яркость неба задаётся самим цветом: темнее цвет, темнее небо.",
                    "Sky brightness is the color itself: a darker color makes a darker sky.",
                    "Яскравість неба задає сам колір: темніший колір, темніше небо."), GRAY), 300));
                SkyLook look = sky;
                actions.add(action(id, "skycolor", "☁ " + Tr.t(lang, "Цвет неба", "Sky color", "Колір неба"), look.getSky()));
                actions.add(action(id, "skyclear", Tr.t(lang, "Обычный цвет неба", "Normal sky color", "Звичайний колір неба"), null));
                actions.add(action(id, "sunset", Tr.t(lang, "Цвет заката", "Sunset color", "Колір заходу"), look.getSunset()));
                actions.add(action(id, "sunsetclear", Tr.t(lang, "Обычный закат", "Normal sunset", "Звичайний захід"), null));
                actions.add(action(id, "sunsetpower", Tr.t(lang, "Прозрачность заката: ", "Sunset transparency: ", "Прозорість заходу: ")
                    + (100 - percent(look)) + "%", null));
                actions.add(action(id, "sun", "☀ " + Tr.t(lang, "Солнце: ", "Sun: ", "Сонце: ")
                    + (look.getSun() == null ? Tr.t(lang, "как обычно", "as usual", "як зазвичай") : LevelFog.formatDistance(look.getSun()) + "°"), null));
                actions.add(action(id, "sunclear", Tr.t(lang, "Солнце по времени суток", "Sun by time of day", "Сонце за часом доби"), null));
                actions.add(action(id, "moon", "☾ " + Tr.t(lang, "Луна: ", "Moon: ", "Місяць: ")
                    + (look.getMoon() == null ? Tr.t(lang, "как обычно", "as usual", "як зазвичай") : LevelFog.formatDistance(look.getMoon()) + "°"), null));
                actions.add(action(id, "moonclear", Tr.t(lang, "Луна по времени суток", "Moon by time of day", "Місяць за часом доби"), null));
                actions.add(action(id, "main", "◀ " + Tr.t(lang, "Назад", "Back", "Назад"), null));
            }
            case FOG -> {
                title = Tr.t(lang, "Туман на спавне", "Spawn fog", "Туман на спавні");
                body.add(line(lang, fogLine(lang, fogSettings, fogEnabled)));
                body.add(Dialogs.message(Dialogs.text(Tr.t(lang,
                    "Начало: где туман только появляется. Конец: где он уже сплошной.",
                    "Start is where the fog appears, end is where it becomes solid.",
                    "Початок: де туман лише з'являється. Кінець: де він уже суцільний."), GRAY), 300));
                LevelFog fog = fogSettings;
                actions.add(action(id, "fogtoggle", fogEnabled
                    ? "✖ " + Tr.t(lang, "Выключить туман", "Turn fog off", "Вимкнути туман")
                    : "✔ " + Tr.t(lang, "Включить туман", "Turn fog on", "Увімкнути туман"), null));
                actions.add(action(id, "fogcolor", Tr.t(lang, "Цвет тумана", "Fog color", "Колір туману"), fog.getRgb()));
                actions.add(action(id, "fogstart", Tr.t(lang, "Начало: ", "Start: ", "Початок: ") + LevelFog.formatDistance(fog.getStart()), null));
                actions.add(action(id, "fogend", Tr.t(lang, "Конец: ", "End: ", "Кінець: ") + LevelFog.formatDistance(fog.getEnd()), null));
                actions.add(action(id, "fogpreset", Tr.t(lang, "Плотность: ", "Density: ", "Щільність: ") + FogEditing.describe(lang, fog), null));
                actions.add(action(id, "main", "◀ " + Tr.t(lang, "Назад", "Back", "Назад"), null));
            }
            default -> {
                title = Tr.t(lang, "Атмосфера спавна", "Spawn atmosphere", "Атмосфера спавну");
                body.add(Dialogs.message(Dialogs.text(Tr.t(lang,
                    "Небо и туман во всех мирах, где нет уровня. Видно сразу всем.",
                    "Sky and fog in every world without a level. Everyone sees it at once.",
                    "Небо й туман у всіх світах, де немає рівня. Видно одразу всім."), GRAY), 300));
                body.add(line(lang, skyLine(lang, sky)));
                body.add(line(lang, fogLine(lang, fogSettings, fogEnabled)));
                actions.add(action(id, "sky", "☁ " + Tr.t(lang, "Небо", "Sky", "Небо"), null));
                actions.add(action(id, "fog", Tr.t(lang, "Туман", "Fog", "Туман"), null));
                actions.add(action(id, "reset", Tr.t(lang, "Сбросить всё", "Reset all", "Скинути все"), null));
            }
        }

        CompoundTag dialog = Dialogs.base("minecraft:multi_action", Dialogs.text(title, TITLE), body, List.of());
        dialog.put("actions", Dialogs.list(actions));
        dialog.putInt("columns", 2);
        dialog.put("exit_action", Dialogs.button(Dialogs.text(Tr.t(lang, "Закрыть", "Close", "Закрити"), WHITE), null, 200, null));
        return dialog;
    }

    @NonNull
    private static CompoundTag action(int id, @NonNull String key, @NonNull String label, @Nullable Integer swatch) {
        CompoundTag text = swatch == null
            ? Dialogs.text(label, WHITE)
            : Dialogs.join(Dialogs.text("██ ", swatch), Dialogs.text(label, WHITE));
        return Dialogs.button(text, null, BUTTON, Dialogs.runCommand(Dialogs.COMMAND + " " + id + " " + key));
    }

    @NonNull
    private static CompoundTag line(@NonNull String lang, @NonNull List<CompoundTag> parts) {
        return Dialogs.message(Dialogs.join(parts.toArray(new CompoundTag[0])), 300);
    }

    @NonNull
    private static List<CompoundTag> skyLine(@NonNull String lang, @NonNull SkyLook look) {
        List<CompoundTag> parts = new ArrayList<>();
        parts.add(Dialogs.text(Tr.t(lang, "Небо: ", "Sky: ", "Небо: "), GRAY));
        if (look.isEmpty()) {
            parts.add(Dialogs.text(Tr.t(lang, "обычное", "normal", "звичайне"), WHITE));
            return parts;
        }
        if (look.getSky() != null) {
            parts.add(Dialogs.text("██ ", look.getSky()));
            parts.add(Dialogs.text(SkyLook.hex(look.getSky()) + "  ", WHITE));
        }
        if (look.getSunset() != null) {
            parts.add(Dialogs.text(Tr.t(lang, "закат ", "sunset ", "захід "), GRAY));
            parts.add(Dialogs.text("██ ", look.getSunset()));
            parts.add(Dialogs.text(percent(look) + "%  ", WHITE));
        }
        if (look.getSun() != null) {
            parts.add(Dialogs.text(Tr.t(lang, "солнце ", "sun ", "сонце "), GRAY));
            parts.add(Dialogs.text(LevelFog.formatDistance(look.getSun()) + "°  ", WHITE));
        }
        if (look.getMoon() != null) {
            parts.add(Dialogs.text(Tr.t(lang, "луна ", "moon ", "місяць "), GRAY));
            parts.add(Dialogs.text(LevelFog.formatDistance(look.getMoon()) + "°", WHITE));
        }
        return parts;
    }

    @NonNull
    private static List<CompoundTag> fogLine(@NonNull String lang, @NonNull LevelFog fog, boolean enabled) {
        List<CompoundTag> parts = new ArrayList<>();
        parts.add(Dialogs.text(Tr.t(lang, "Туман: ", "Fog: ", "Туман: "), GRAY));
        if (!enabled) {
            parts.add(Dialogs.text(Tr.t(lang, "выключен", "off", "вимкнено"), WHITE));
            return parts;
        }
        parts.add(Dialogs.text("██ ", fog.getRgb()));
        parts.add(Dialogs.text(Tr.t(lang, "от ", "from ", "від ") + LevelFog.formatDistance(fog.getStart())
            + Tr.t(lang, " до ", " to ", " до ") + LevelFog.formatDistance(fog.getEnd())
            + Tr.t(lang, " блоков", " blocks", " блоків"), WHITE));
        return parts;
    }

    private static int percent(@NonNull SkyLook look) {
        return Math.round(look.getSunsetStrength() * 100.0F / 255.0F);
    }

    // ------------------------------------------------------------------ кнопки

    private static void handle(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull String lang, @NonNull String key) {
        LobbyAtmosphere atmo = plugin.get(FogManager.class).getLobby();
        SkyLook look = atmo.getSkyOrEmpty();
        LevelFog fog = atmo.getFogSettings();
        switch (key) {
            case "main" -> open(plugin, player, Page.MAIN);
            case "sky" -> open(plugin, player, Page.SKY);
            case "fog" -> open(plugin, player, Page.FOG);
            case "reset" -> {
                atmo.reset();
                open(plugin, player, Page.MAIN);
            }

            case "skycolor" -> color(plugin, player, Tr.t(lang, "Цвет неба", "Sky color", "Колір неба"), look.getSky(),
                rgb -> atmo.setSky(atmo.getSkyOrEmpty().withSky(rgb)), Page.SKY);
            case "skyclear" -> {
                atmo.setSky(look.withSky(null));
                open(plugin, player, Page.SKY);
            }
            case "sunset" -> color(plugin, player, Tr.t(lang, "Цвет заката", "Sunset color", "Колір заходу"), look.getSunset(),
                rgb -> atmo.setSky(atmo.getSkyOrEmpty().withSunset(rgb)), Page.SKY);
            case "sunsetclear" -> {
                atmo.setSky(look.withSunset(null));
                open(plugin, player, Page.SKY);
            }
            case "sunsetpower" -> number(plugin, player, Tr.t(lang, "Прозрачность заката, %", "Sunset transparency, %", "Прозорість заходу, %"),
                Tr.t(lang, "0% - сплошной цвет, 100% - не видно", "0% - solid color, 100% - invisible", "0% - суцільний колір, 100% - не видно"),
                0, 100, 1, 100 - percent(look), 0, 100,
                value -> atmo.setSky(atmo.getSkyOrEmpty().withSunsetStrength(Math.round((100.0F - value) * 255.0F / 100.0F))), Page.SKY);
            case "sun" -> number(plugin, player, Tr.t(lang, "Солнце, градусов", "Sun, degrees", "Сонце, градусів"),
                Tr.t(lang, "0 полдень, 90 закат, 180 полночь, 270 рассвет", "0 noon, 90 sunset, 180 midnight, 270 sunrise",
                    "0 полудень, 90 захід, 180 північ, 270 світанок"),
                0, 360, 1, look.getSun() == null ? 90 : look.getSun(), 0, 360,
                value -> atmo.setSky(atmo.getSkyOrEmpty().withSun(value)), Page.SKY);
            case "sunclear" -> {
                atmo.setSky(look.withSun(null));
                open(plugin, player, Page.SKY);
            }
            case "moon" -> number(plugin, player, Tr.t(lang, "Луна, градусов", "Moon, degrees", "Місяць, градусів"),
                Tr.t(lang, "0 над головой, 90 запад, 180 под землёй, 270 восток", "0 overhead, 90 west, 180 below, 270 east",
                    "0 над головою, 90 захід, 180 під землею, 270 схід"),
                0, 360, 1, look.getMoon() == null ? 270 : look.getMoon(), 0, 360,
                value -> atmo.setSky(atmo.getSkyOrEmpty().withMoon(value)), Page.SKY);
            case "moonclear" -> {
                atmo.setSky(look.withMoon(null));
                open(plugin, player, Page.SKY);
            }

            case "fogtoggle" -> {
                atmo.setFogEnabled(!atmo.isFogEnabled());
                open(plugin, player, Page.FOG);
            }
            case "fogcolor" -> color(plugin, player, Tr.t(lang, "Цвет тумана", "Fog color", "Колір туману"), fog.getRgb(),
                rgb -> {
                    atmo.setFog(atmo.getFogSettings().withRgb(rgb));
                    atmo.setFogEnabled(true);
                }, Page.FOG);
            case "fogstart" -> number(plugin, player, Tr.t(lang, "Начало тумана, блоков", "Fog start, blocks", "Початок туману, блоків"),
                Tr.t(lang, "Ближе этого тумана нет совсем.", "No fog closer than this.", "Ближче цього туману немає зовсім."),
                0, 256, 1, fog.getStart(), 0, LevelFog.MAX_DISTANCE,
                value -> {
                    atmo.setFog(atmo.getFogSettings().withStart(value));
                    atmo.setFogEnabled(true);
                }, Page.FOG);
            case "fogend" -> number(plugin, player, Tr.t(lang, "Конец тумана, блоков", "Fog end, blocks", "Кінець туману, блоків"),
                Tr.t(lang, "Дальше этого всё скрыто туманом.", "Everything past this is hidden.", "Далі цього все сховано туманом."),
                0, 256, 1, fog.getEnd(), 0, LevelFog.MAX_DISTANCE,
                value -> {
                    atmo.setFog(atmo.getFogSettings().withEnd(value));
                    atmo.setFogEnabled(true);
                }, Page.FOG);
            case "fogpreset" -> {
                atmo.setFog(FogEditing.nextPreset(fog));
                atmo.setFogEnabled(true);
                open(plugin, player, Page.FOG);
            }
            default -> {
            }
        }
    }

    private static void color(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull String title,
                              @Nullable Integer current, @NonNull java.util.function.IntConsumer apply, @NonNull Page back) {
        boolean shown = Pickers.color(plugin, player, title, current, rgb -> {
            apply.accept(rgb);
            open(plugin, player, back);
        });
        if (!shown) open(plugin, player, back);
    }

    private static void number(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull String title,
                               @NonNull String label, float min, float max, float step, float initial,
                               float hardMin, float hardMax, @NonNull java.util.function.Consumer<Float> apply,
                               @NonNull Page back) {
        boolean shown = Pickers.number(plugin, player, title, label, min, max, step, initial, hardMin, hardMax, value -> {
            apply.accept(value);
            open(plugin, player, back);
        });
        if (!shown) open(plugin, player, back);
    }
}
