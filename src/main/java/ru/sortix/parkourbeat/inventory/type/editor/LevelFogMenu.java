package ru.sortix.parkourbeat.inventory.type.editor;

import lombok.NonNull;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.fog.FogEditing;
import ru.sortix.parkourbeat.fog.FogManager;
import ru.sortix.parkourbeat.fog.LevelFog;
import ru.sortix.parkourbeat.inventory.ParkourBeatInventory;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.levels.settings.LightShowSettings;
import ru.sortix.parkourbeat.ui.Glyphs;
import ru.sortix.parkourbeat.ui.Icons;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.List;

/**
 * ТУМАН НА ВЕСЬ УРОВЕНЬ (секция «Декор»).
 * <pre>
 *   [цвет]   [начало]   [конец]
 *   [плотность] [вкл/выкл] [назад]
 * </pre>
 * Изменения видны сразу всем на уровне: туман уровня показывается каждый тик.
 */
public class LevelFogMenu extends ParkourBeatInventory implements EditLevelMenu {
    private final @NonNull EditActivity activity;
    private final @NonNull Level level;

    public LevelFogMenu(@NonNull ParkourBeat plugin, String lang, @NonNull EditActivity activity) {
        super(plugin, 5, lang, Glyphs.menuTitle((char) (0xE9AE + Glyphs.localeSet(lang)),
            Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" "))
                .append(PbText.of("&f" + Tr.t(lang, "Туман уровня", "Level fog", "Туман рівня")))));
        this.activity = activity;
        this.level = activity.getLevel();
        this.render();
    }

    @NonNull
    private LightShowSettings show() {
        return this.level.getLightShow();
    }

    private void render() {
        this.clearInventory();
        LevelFog fog = this.show().getBaseFog();
        boolean on = fog != null;
        LevelFog shown = on ? fog : FogEditing.DEFAULT;

        if (!this.plugin.get(FogManager.class).isEnabled()) {
            this.setItem(1, 5, ItemUtils.create(Material.BARRIER, meta -> {
                meta.displayName(PbText.item("&c" + Tr.t(this.lang, "Туман выключен на сервере", "Fog is disabled on the server", "Туман вимкнено на сервері")));
                String problem = ru.sortix.parkourbeat.fog.FogVia.getProblem();
                meta.lore(List.of(
                    PbText.item("&7" + Tr.t(this.lang, "причина: ", "reason: ", "причина: ") + "&f" + (problem == null ? "?" : problem)),
                    PbText.item("&7" + Tr.t(this.lang, "подробности в консоли: строка «Туман:»", "details in the console: line \"Туман:\"", "подробиці в консолі: рядок «Туман:»"))));
            }), null);
        }

        if (on) {
            this.setItem(2, 3, FogEditing.colorItem(this.lang, shown), event -> FogEditing.askColor(this.plugin, event.getPlayer(), shown.getRgb(),
                rgb -> this.set(this.current().withRgb(rgb)), () -> this.reopen(event.getPlayer())));
            this.setItem(2, 5, FogEditing.startItem(this.lang, shown), event -> FogEditing.askDistance(this.plugin, event.getPlayer(),
                Tr.t(this.lang, "Начало тумана, блоков", "Fog start, blocks", "Початок туману, блоків"), shown.getStart(),
                value -> this.set(this.current().withStart(value)), () -> this.reopen(event.getPlayer())));
            this.setItem(2, 7, FogEditing.endItem(this.lang, shown), event -> FogEditing.askDistance(this.plugin, event.getPlayer(),
                Tr.t(this.lang, "Конец тумана, блоков", "Fog end, blocks", "Кінець туману, блоків"), shown.getEnd(),
                value -> this.set(this.current().withEnd(value)), () -> this.reopen(event.getPlayer())));
            this.setItem(4, 3, FogEditing.presetItem(this.lang, shown), event -> {
                this.set(FogEditing.nextPreset(this.current()));
                ru.sortix.parkourbeat.ui.UiSounds.click(event.getPlayer());
                this.render();
            });
        }

        this.setItem(4, 5, ItemUtils.create(on ? Material.LIME_DYE : Material.GRAY_DYE, meta -> {
            meta.displayName(PbText.item(on
                ? "<i:check> &a" + Tr.t(this.lang, "Туман включён", "Fog is on", "Туман увімкнено")
                : "&7" + Tr.t(this.lang, "Туман выключен", "Fog is off", "Туман вимкнено")));
            meta.lore(List.of(
                PbText.item("&7" + Tr.t(this.lang, "на весь уровень: в игре, в тесте и тут", "for the whole level: play, test and here", "на весь рівень: у грі, у тесті й тут")),
                PbText.item("&7" + Tr.t(this.lang, "менять по ходу трека: световое шоу", "change it along the track: light show", "змінювати по ходу треку: світлове шоу")),
                PbText.item(""),
                PbText.item("<i:lmb> &7" + Tr.t(this.lang, on ? "выключить" : "включить", on ? "turn off" : "turn on", on ? "вимкнути" : "увімкнути"))));
        }), event -> {
            // Выключение не стирает туман: он откладывается и при включении возвращается как был.
            if (on) {
                this.show().setDisabledBaseFog(this.show().getBaseFog());
                this.set(null);
            } else {
                LevelFog saved = this.show().getDisabledBaseFog();
                this.set(saved != null ? saved : FogEditing.DEFAULT);
            }
            ru.sortix.parkourbeat.ui.UiSounds.toggle(event.getPlayer());
            this.render();
        });

        this.setItem(4, 7, ItemUtils.create(Material.REDSTONE_TORCH, meta ->
                meta.displayName(PbText.item("&f" + Tr.t(this.lang, "Назад", "Back", "Назад")))),
            event -> new EditorMainMenu(this.plugin, this.lang, this.activity).open(event.getPlayer()));
    }

    @NonNull
    private LevelFog current() {
        LevelFog fog = this.show().getBaseFog();
        return fog == null ? FogEditing.DEFAULT : fog;
    }

    private void set(LevelFog fog) {
        this.show().setBaseFog(fog);
        // сразу на диск: не ждать автосохранения или выхода из редактора
        this.plugin.get(ru.sortix.parkourbeat.levels.LevelsManager.class).saveLevelSettings(this.level.getUniqueId());
    }

    private void reopen(@NonNull Player player) {
        new LevelFogMenu(this.plugin, this.lang, this.activity).open(player);
    }
}
