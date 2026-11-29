package ru.sortix.parkourbeat.inventory.type.editor;

import lombok.NonNull;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkEffectMeta;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.levels.settings.ScreenFlashCue;
import ru.sortix.parkourbeat.utils.TimeUtils;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.Collection;
import java.util.List;

/** Вспышки на весь экран: список по таймкодам. */
public class ScreenFlashesMenu extends LightShowElementsMenu<ScreenFlashCue> {
    public ScreenFlashesMenu(@NonNull ParkourBeat plugin, String lang, @NonNull EditActivity activity) {
        super(plugin, lang, activity, ru.sortix.parkourbeat.ui.Glyphs.menuTitle(
            (char) (0xE9B4 + ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang)),
            ru.sortix.parkourbeat.ui.Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" "))
                .append(PbText.of("&f" + Tr.t(lang, "Вспышки экрана", "Screen flashes", "Спалахи екрана")))));
        this.updateAllItems();
    }

    @Override
    protected @NonNull Collection<ScreenFlashCue> getElements() {
        return this.getLightShow().getScreenFlashes();
    }

    @NonNull
    static ItemStack colorIcon(int rgb) {
        ItemStack item = new ItemStack(Material.FIREWORK_STAR);
        FireworkEffectMeta meta = (FireworkEffectMeta) item.getItemMeta();
        meta.setEffect(FireworkEffect.builder().withColor(Color.fromRGB(rgb & 0xFFFFFF)).build());
        meta.addItemFlags(ItemFlag.HIDE_POTION_EFFECTS);
        item.setItemMeta(meta);
        return item;
    }

    @NonNull
    static String colorName(@NonNull String lang, int rgb) {
        if ((rgb & 0xFFFFFF) == ScreenFlashCue.WHITE) return Tr.t(lang, "белый", "white", "білий");
        if ((rgb & 0xFFFFFF) == ScreenFlashCue.BLACK) return Tr.t(lang, "чёрный", "black", "чорний");
        return String.format("#%06X", rgb & 0xFFFFFF);
    }

    @Override
    protected @NonNull ItemStack createEntry(@NonNull ScreenFlashCue cue) {
        ItemStack item = colorIcon(cue.getRgb());
        FireworkEffectMeta meta = (FireworkEffectMeta) item.getItemMeta();
        meta.displayName(PbText.item("&f" + TimeUtils.formatTimecode(cue.getStartMillis())));
        meta.lore(List.of(
            PbText.item("&7" + Tr.t(this.lang, "цвет: ", "color: ", "колір: ") + "&f" + colorName(this.lang, cue.getRgb())),
            PbText.item("&7" + Tr.t(this.lang, "появление ", "in ", "поява ") + "&f" + TimeUtils.formatSeconds(cue.getInMillis())
                + "&7, " + Tr.t(this.lang, "держится ", "hold ", "тримається ") + "&f" + TimeUtils.formatSeconds(cue.getHoldMillis())
                + "&7, " + Tr.t(this.lang, "гаснет ", "out ", "згасає ") + "&f" + TimeUtils.formatSeconds(cue.getOutMillis())),
            PbText.item(""),
            PbText.item("<i:lmb> &7" + Tr.t(this.lang, "настроить", "edit", "налаштувати")),
            PbText.item("&8Shift + <i:rmb> &8" + Tr.t(this.lang, "удалить", "delete", "видалити"))));
        item.setItemMeta(meta);
        return item;
    }

    @Override
    protected @NonNull ScreenFlashCue createNew(int timeMillis) {
        return new ScreenFlashCue(timeMillis, ScreenFlashCue.DEFAULT_IN_MILLIS, ScreenFlashCue.DEFAULT_HOLD_MILLIS,
            ScreenFlashCue.DEFAULT_OUT_MILLIS, ScreenFlashCue.WHITE);
    }

    @Override
    protected boolean addElement(@NonNull ScreenFlashCue element) {
        return this.getLightShow().addScreenFlash(element);
    }

    @Override
    protected boolean removeElement(@NonNull ScreenFlashCue element) {
        return this.getLightShow().removeScreenFlash(element);
    }

    @Override
    protected void openElementMenu(@NonNull Player player, @NonNull ScreenFlashCue element) {
        new ScreenFlashMenu(this.plugin, this.lang, this.activity, element).open(player);
    }

    @Override
    protected @NonNull Material addIconMaterial() {
        return Material.FIREWORK_STAR;
    }
}
