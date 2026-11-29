package ru.sortix.parkourbeat.inventory.type.editor;

import lombok.NonNull;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.fog.FogEditing;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.levels.settings.FogCue;
import ru.sortix.parkourbeat.utils.TimeUtils;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.List;

/**
 * Туман на отрезке трека.
 * <pre>
 *   [цвет]  [начало]  [конец]
 *   [таймкод] [плотность / плавность] [конец отрезка]
 * </pre>
 */
public class FogCueMenu extends LightShowElementMenu<FogCue> {
    public FogCueMenu(@NonNull ParkourBeat plugin, String lang, @NonNull EditActivity activity, @NonNull FogCue cue) {
        super(plugin, lang, activity, cue, ru.sortix.parkourbeat.ui.Glyphs.menuTitle(
            (char) (0xE9AE + ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang)),
            ru.sortix.parkourbeat.ui.Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" "))
                .append(PbText.of("&f" + Tr.t(lang, "Туман", "Fog", "Туман")))));
        this.updateItems();
    }

    @Override
    protected void addSpecificItems() {
        this.setItem(2, 3, FogEditing.colorItem(this.lang, this.element.getFog()), event -> FogEditing.askColor(this.plugin,
            event.getPlayer(), this.element.getFog().getRgb(), rgb -> this.element.setFog(this.element.getFog().withRgb(rgb)), () -> this.reopen(event.getPlayer())));
        this.setItem(2, 5, FogEditing.startItem(this.lang, this.element.getFog()), event -> FogEditing.askDistance(this.plugin,
            event.getPlayer(), Tr.t(this.lang, "Начало тумана, блоков", "Fog start, blocks", "Початок туману, блоків"), this.element.getFog().getStart(),
            value -> this.element.setFog(this.element.getFog().withStart(value)), () -> this.reopen(event.getPlayer())));
        this.setItem(2, 7, FogEditing.endItem(this.lang, this.element.getFog()), event -> FogEditing.askDistance(this.plugin,
            event.getPlayer(), Tr.t(this.lang, "Конец тумана, блоков", "Fog end, blocks", "Кінець туману, блоків"), this.element.getFog().getEnd(),
            value -> this.element.setFog(this.element.getFog().withEnd(value)), () -> this.reopen(event.getPlayer())));

        this.setItem(3, 5, ItemUtils.create(Material.FEATHER, meta -> {
            meta.displayName(PbText.item("&f" + Tr.t(this.lang, "Плавность", "Fade", "Плавність")));
            meta.lore(List.of(
                PbText.item("&7" + Tr.t(this.lang, "сейчас: ", "now: ", "зараз: ") + "&f" + TimeUtils.formatSeconds(this.element.getFadeMillis())),
                PbText.item("&7" + Tr.t(this.lang, "за сколько туман приходит и уходит", "how long the fog takes to come and go", "за скільки туман приходить і йде")),
                PbText.item(""),
                PbText.item("<i:lmb> &7" + Tr.t(this.lang, "ввести секунды в чат", "type seconds in chat", "ввести секунди в чат")),
                PbText.item("<i:rmb> &7" + Tr.t(this.lang, "следующая плотность", "next density", "наступна щільність"))));
        }), event -> {
            Player player = event.getPlayer();
            if (!event.isLeft()) {
                this.element.setFog(FogEditing.nextPreset(this.element.getFog()));
                ru.sortix.parkourbeat.ui.UiSounds.click(player);
                this.updateItems();
                return;
            }
            FogEditing.askNumber(this.plugin, player,
                Tr.t(this.lang, "Плавность, секунд", "Fade, seconds", "Плавність, секунд"),
                0, FogCue.MAX_FADE_MILLIS / 1000.0F, 0, 10, 0.1F, this.element.getFadeMillis() / 1000.0F,
                seconds -> this.element.setFadeMillis(Math.round(seconds * 1000.0F)), () -> this.reopen(player));
        });
    }

    @Override
    protected boolean removeElement() {
        return this.getLightShow().removeFogCue(this.element);
    }

    @Override
    protected void openListMenu(@NonNull Player player) {
        new FogCuesMenu(this.plugin, this.lang, this.activity).open(player);
    }

    @Override
    protected void reopen(@NonNull Player player) {
        new FogCueMenu(this.plugin, this.lang, this.activity, this.element).open(player);
    }
}
