package ru.sortix.parkourbeat.inventory.type.editor;

import lombok.NonNull;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.fog.FogEditing;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.levels.settings.ScreenFlashCue;
import ru.sortix.parkourbeat.ui.ScreenFlash;
import ru.sortix.parkourbeat.utils.TimeUtils;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Одна вспышка на весь экран.
 * <pre>
 *   [цвет]      [появление]   [исчезновение]
 *   [таймкод]   [держится]    [показать]
 * </pre>
 */
public class ScreenFlashMenu extends LightShowElementMenu<ScreenFlashCue> {
    public ScreenFlashMenu(@NonNull ParkourBeat plugin, String lang, @NonNull EditActivity activity, @NonNull ScreenFlashCue cue) {
        super(plugin, lang, activity, cue, ru.sortix.parkourbeat.ui.Glyphs.menuTitle(
            (char) (0xE9B7 + ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang)),
            ru.sortix.parkourbeat.ui.Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" "))
                .append(PbText.of("&f" + Tr.t(lang, "Вспышка экрана", "Screen flash", "Спалах екрана")))));
        this.updateItems();
    }

    @Override
    protected void addSpecificItems() {
        ItemStack color = ScreenFlashesMenu.colorIcon(this.element.getRgb());
        ItemMeta colorMeta = color.getItemMeta();
        colorMeta.displayName(PbText.item("&f" + Tr.t(this.lang, "Цвет", "Color", "Колір")));
        colorMeta.lore(List.of(
            PbText.item("&7" + Tr.t(this.lang, "сейчас: ", "now: ", "зараз: ") + "&f" + ScreenFlashesMenu.colorName(this.lang, this.element.getRgb())),
            PbText.item(""),
            PbText.item("<i:lmb> &7" + Tr.t(this.lang, "выбрать в палитре", "pick from the palette", "вибрати в палітрі")),
            PbText.item("<i:rmb> &7" + Tr.t(this.lang, "белый или чёрный", "white or black", "білий або чорний"))));
        color.setItemMeta(colorMeta);
        this.setItem(2, 3, color, event -> {
            if (!event.isLeft()) {
                this.element.setRgb(this.element.getRgb() == ScreenFlashCue.WHITE ? ScreenFlashCue.BLACK : ScreenFlashCue.WHITE);
                this.changed();
                ru.sortix.parkourbeat.ui.UiSounds.click(event.getPlayer());
                this.updateItems();
                return;
            }
            FogEditing.askColor(this.plugin, event.getPlayer(), this.element.getRgb(), rgb -> {
                this.element.setRgb(rgb);
                this.changed();
            }, () -> this.reopen(event.getPlayer()));
        });

        this.timeItem(2, 5, Material.SUGAR, Tr.t(this.lang, "Появление", "Fade in", "Поява"),
            Tr.t(this.lang, "за сколько экран заливается", "how fast the screen fills", "за скільки екран заливається"),
            this.element::getInMillis, this.element::setInMillis, 5);
        this.timeItem(2, 7, Material.FEATHER, Tr.t(this.lang, "Исчезновение", "Fade out", "Згасання"),
            Tr.t(this.lang, "за сколько вспышка гаснет", "how fast the flash fades", "за скільки спалах згасає"),
            this.element::getOutMillis, this.element::setOutMillis, 5);
        this.timeItem(3, 5, Material.CLOCK, Tr.t(this.lang, "Держится", "Hold", "Тримається"),
            Tr.t(this.lang, "сколько экран залит целиком", "how long the screen stays filled", "скільки екран залитий повністю"),
            this.element::getHoldMillis, this.element::setHoldMillis, 10);

        this.setItem(3, 7, ItemUtils.create(Material.ENDER_EYE, meta -> {
            meta.displayName(PbText.item("&f" + Tr.t(this.lang, "Показать", "Preview", "Показати")));
            meta.lore(List.of(
                PbText.item("&7" + Tr.t(this.lang, "вспышка прямо сейчас, только тебе", "flash right now, only for you", "спалах просто зараз, лише тобі")),
                PbText.item(""),
                PbText.item("<i:lmb> &7" + Tr.t(this.lang, "показать", "preview", "показати"))));
        }), event -> {
            Player player = event.getPlayer();
            player.closeInventory();
            this.plugin.getServer().getScheduler().runTaskLater(this.plugin, () -> {
                if (!player.isOnline()) return;
                ScreenFlash.show(player, this.element.getRgb(), this.element.getInMillis(),
                    this.element.getHoldMillis(), this.element.getOutMillis());
                this.plugin.getServer().getScheduler().runTaskLater(this.plugin, () -> {
                    if (player.isOnline()) this.reopen(player);
                }, Math.max(10L, this.element.getTotalMillis() / 50L + 10L));
            }, 2L);
        });
    }

    private void timeItem(int row, int column, @NonNull Material material, @NonNull String name, @NonNull String hint,
                          @NonNull IntSupplier getter, @NonNull IntConsumer setter, float sliderMax) {
        this.setItem(row, column, ItemUtils.create(material, meta -> {
            meta.displayName(PbText.item("&f" + name));
            meta.lore(List.of(
                PbText.item("&7" + Tr.t(this.lang, "сейчас: ", "now: ", "зараз: ") + "&f" + TimeUtils.formatSeconds(getter.getAsInt())),
                PbText.item("&7" + hint),
                PbText.item(""),
                PbText.item("<i:lmb> &7" + Tr.t(this.lang, "выбрать, в секундах", "choose, in seconds", "вибрати, у секундах"))));
        }), event -> FogEditing.askNumber(this.plugin, event.getPlayer(),
            name + Tr.t(this.lang, ", секунд", ", seconds", ", секунд"),
            0, ScreenFlashCue.MAX_PART_MILLIS / 1000.0F, 0, sliderMax, 0.05F, getter.getAsInt() / 1000.0F,
            seconds -> {
                setter.accept(Math.round(seconds * 1000.0F));
                this.changed();
            }, () -> this.reopen(event.getPlayer())));
    }

    private void changed() {
        this.getLightShow().bumpRevision();
    }

    @Override
    protected boolean removeElement() {
        return this.getLightShow().removeScreenFlash(this.element);
    }

    @Override
    protected void openListMenu(@NonNull Player player) {
        new ScreenFlashesMenu(this.plugin, this.lang, this.activity).open(player);
    }

    @Override
    protected void reopen(@NonNull Player player) {
        new ScreenFlashMenu(this.plugin, this.lang, this.activity, this.element).open(player);
    }
}
