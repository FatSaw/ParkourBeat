package ru.sortix.parkourbeat.inventory.type.editor;

import lombok.NonNull;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.levels.settings.SkyCycleCue;
import ru.sortix.parkourbeat.utils.TimeUtils;
import ru.sortix.parkourbeat.utils.lang.LangOptions;
import ru.sortix.parkourbeat.utils.lang.LangOptions.Placeholders;

public class SkyCycleCueMenu extends LightShowElementMenu<SkyCycleCue> {
    public SkyCycleCueMenu(@NonNull ParkourBeat plugin,
                           String lang,
                           @NonNull EditActivity activity,
                           @NonNull SkyCycleCue cue
    ) {
        super(plugin, lang, activity, cue, ru.sortix.parkourbeat.ui.Glyphs.menuTitle((char) (0xE97B + ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang)), ru.sortix.parkourbeat.ui.Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" ")).append(LangOptions.inventory_editorcycle_title.getComponent(lang))));
        this.updateItems();
    }

    @Override
    protected void addSpecificItems() {
        this.setItem(
            2,
            5,
            ItemUtils.create(Material.REPEATER, meta -> {
                meta.displayName(LangOptions.inventory_editorcycle_speed_name.getComponent(lang));
                meta.lore(LangOptions.inventory_editorcycle_speed_lore.getComponents(
                    lang, new Placeholders("%cycle%", TimeUtils.formatSeconds(this.element.getCycleMillis()))));
            }),
            event -> this.changeCycle(event.getPlayer()));

        boolean sun = this.element.isSunMode();
        String l = this.lang;
        this.setItem(2, 3, ItemUtils.create(sun ? Material.SUNFLOWER : Material.CLOCK, meta -> {
            meta.displayName(ru.sortix.parkourbeat.utils.text.PbText.item("&f"
                + ru.sortix.parkourbeat.decor.Tr.t(l, "Что крутится", "What cycles", "Що крутиться")));
            meta.lore(java.util.List.of(
                ru.sortix.parkourbeat.utils.text.PbText.item("&7" + ru.sortix.parkourbeat.decor.Tr.t(l, "сейчас: ", "now: ", "зараз: ") + "&f" + (sun
                    ? ru.sortix.parkourbeat.decor.Tr.t(l, "только солнце", "only the sun", "лише сонце")
                    : ru.sortix.parkourbeat.decor.Tr.t(l, "время суток (вечер и ночь)", "time of day (evening and night)", "час доби (вечір і ніч)"))),
                ru.sortix.parkourbeat.utils.text.PbText.item("&7" + ru.sortix.parkourbeat.decor.Tr.t(l,
                    "солнце: свет и цвет неба не мигают, ходит только солнце",
                    "sun: light and sky color stay, only the sun moves",
                    "сонце: світло й колір неба не блимають, ходить лише сонце")),
                net.kyori.adventure.text.Component.empty(),
                ru.sortix.parkourbeat.utils.text.PbText.item("<i:lmb> &7" + ru.sortix.parkourbeat.decor.Tr.t(l, "переключить", "switch", "перемкнути"))));
        }), event -> {
            if (this.element.isSunMode()) {
                this.element.setSunFrom(null);
                this.element.setSunTo(null);
            } else {
                this.element.setSunFrom(SkyCycleCue.DEFAULT_SUN_FROM);
                this.element.setSunTo(SkyCycleCue.DEFAULT_SUN_TO);
            }
            this.getLightShow().bumpRevision();
            ru.sortix.parkourbeat.ui.UiSounds.toggle(event.getPlayer());
            this.updateItems();
        });

        if (sun) {
            float from = this.element.getSunFrom();
            float to = this.element.getSunTo();
            this.setItem(2, 7, ItemUtils.create(Material.SUNFLOWER, meta -> {
                meta.displayName(ru.sortix.parkourbeat.utils.text.PbText.item("&f"
                    + ru.sortix.parkourbeat.decor.Tr.t(l, "Где ходит солнце", "Where the sun goes", "Де ходить сонце")));
                meta.lore(java.util.List.of(
                    ru.sortix.parkourbeat.utils.text.PbText.item("&7" + ru.sortix.parkourbeat.decor.Tr.t(l, "от ", "from ", "від ") + "&f"
                        + Math.round(from) + "° &7" + ru.sortix.parkourbeat.decor.Tr.t(l, "до ", "to ", "до ") + "&f" + Math.round(to) + "°"),
                    ru.sortix.parkourbeat.utils.text.PbText.item("&7" + ru.sortix.parkourbeat.decor.Tr.t(l,
                        "0 полдень, 90 закат, 180 полночь, 270 рассвет", "0 noon, 90 sunset, 180 midnight, 270 sunrise", "0 полудень, 90 захід, 180 північ, 270 світанок")),
                    net.kyori.adventure.text.Component.empty(),
                    ru.sortix.parkourbeat.utils.text.PbText.item("<i:lmb> &7" + ru.sortix.parkourbeat.decor.Tr.t(l, "откуда", "from", "звідки")),
                    ru.sortix.parkourbeat.utils.text.PbText.item("<i:rmb> &7" + ru.sortix.parkourbeat.decor.Tr.t(l, "куда", "to", "куди"))));
            }), event -> {
                boolean left = event.isLeft();
                ru.sortix.parkourbeat.fog.FogEditing.askNumber(this.plugin, event.getPlayer(),
                    left ? ru.sortix.parkourbeat.decor.Tr.t(l, "Солнце откуда, градусов", "Sun from, degrees", "Сонце звідки, градусів")
                        : ru.sortix.parkourbeat.decor.Tr.t(l, "Солнце куда, градусов", "Sun to, degrees", "Сонце куди, градусів"),
                    -360, 720, 0, 360, 1, left ? from : to,
                    value -> {
                        if (left) this.element.setSunFrom(value);
                        else this.element.setSunTo(value);
                    },
                    () -> this.reopen(event.getPlayer()));
            });
        }
    }

    private void changeCycle(@NonNull Player player) {
        player.closeInventory();
        player.sendMessage(LangOptions.inventory_editorcycle_speed_request.getComponent(lang));
        this.requestValue(player, message -> {
            int millis = TimeUtils.parseMillis(message);
            if (millis < SkyCycleCue.MIN_CYCLE_MILLIS || millis > SkyCycleCue.MAX_CYCLE_MILLIS) return -1;
            return millis;
        }, cycleMillis -> {
            this.element.setCycleMillis(cycleMillis);
            player.sendMessage(LangOptions.inventory_editorcycle_speed_success.getComponent(
                lang, new Placeholders("%cycle%", TimeUtils.formatSeconds(this.element.getCycleMillis()))));
        });
    }

    @Override
    protected boolean removeElement() {
        return this.getLightShow().removeSkyCycleCue(this.element);
    }

    @Override
    protected void openListMenu(@NonNull Player player) {
        new SkyCycleCuesMenu(this.plugin, this.lang, this.activity).open(player);
    }

    @Override
    protected void reopen(@NonNull Player player) {
        new SkyCycleCueMenu(this.plugin, this.lang, this.activity, this.element).open(player);
    }
}
