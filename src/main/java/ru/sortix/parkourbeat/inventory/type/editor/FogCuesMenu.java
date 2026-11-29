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
import ru.sortix.parkourbeat.fog.FogEditing;
import ru.sortix.parkourbeat.fog.LevelFog;
import ru.sortix.parkourbeat.levels.settings.FogCue;
import ru.sortix.parkourbeat.utils.TimeUtils;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.Collection;
import java.util.List;

/** Туманы светового шоу: список по таймкодам. */
public class FogCuesMenu extends LightShowElementsMenu<FogCue> {
    public FogCuesMenu(@NonNull ParkourBeat plugin, String lang, @NonNull EditActivity activity) {
        super(plugin, lang, activity, ru.sortix.parkourbeat.ui.Glyphs.menuTitle(
            (char) (0xE9AB + ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang)),
            ru.sortix.parkourbeat.ui.Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" "))
                .append(PbText.of("&f" + Tr.t(lang, "Туманы по таймкоду", "Fog by timecode", "Тумани за таймкодом")))));
        this.updateAllItems();
    }

    @Override
    protected @NonNull Collection<FogCue> getElements() {
        return this.getLightShow().getFogCues();
    }

    @Override
    protected @NonNull ItemStack createEntry(@NonNull FogCue cue) {
        LevelFog fog = cue.getFog();
        ItemStack item = new ItemStack(Material.FIREWORK_STAR);
        FireworkEffectMeta meta = (FireworkEffectMeta) item.getItemMeta();
        meta.setEffect(FireworkEffect.builder().withColor(Color.fromRGB(fog.getRgb())).build());
        meta.addItemFlags(ItemFlag.HIDE_POTION_EFFECTS);
        meta.displayName(PbText.item("&f" + TimeUtils.formatTimecode(cue.getStartMillis())
            + " &7- &f" + TimeUtils.formatTimecode(cue.getEndMillis())));
        meta.lore(List.of(
            PbText.item("&7" + Tr.t(this.lang, "цвет: ", "color: ", "колір: ") + "&f" + fog.hex()),
            PbText.item("&7" + Tr.t(this.lang, "дальность: ", "distance: ", "відстань: ") + "&f"
                + LevelFog.formatDistance(fog.getStart()) + ".." + LevelFog.formatDistance(fog.getEnd())
                + " &8(" + FogEditing.describe(this.lang, fog) + ")"),
            PbText.item("&7" + Tr.t(this.lang, "плавность: ", "fade: ", "плавність: ") + "&f"
                + TimeUtils.formatSeconds(cue.getFadeMillis())),
            PbText.item(""),
            PbText.item("<i:lmb> &7" + Tr.t(this.lang, "настроить", "edit", "налаштувати")),
            PbText.item("&8Shift + <i:rmb> &8" + Tr.t(this.lang, "удалить", "delete", "видалити"))));
        item.setItemMeta(meta);
        return item;
    }

    @Override
    protected @NonNull FogCue createNew(int timeMillis) {
        LevelFog base = this.getLightShow().getBaseFog();
        LevelFog fog = base == null ? FogEditing.DEFAULT : new LevelFog(base.getRgb(), base.getStart() * 0.5F, base.getEnd() * 0.5F);
        return new FogCue(timeMillis, timeMillis + FogCue.DEFAULT_LENGTH_MILLIS, fog, FogCue.DEFAULT_FADE_MILLIS);
    }

    @Override
    protected boolean addElement(@NonNull FogCue element) {
        return this.getLightShow().addFogCue(element);
    }

    @Override
    protected boolean removeElement(@NonNull FogCue element) {
        return this.getLightShow().removeFogCue(element);
    }

    @Override
    protected void openElementMenu(@NonNull Player player, @NonNull FogCue element) {
        new FogCueMenu(this.plugin, this.lang, this.activity, element).open(player);
    }

    @Override
    protected @NonNull Material addIconMaterial() {
        return Material.FIREWORK_STAR;
    }
}
