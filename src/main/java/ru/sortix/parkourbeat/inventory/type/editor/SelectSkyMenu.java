package ru.sortix.parkourbeat.inventory.type.editor;

import lombok.NonNull;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.inventory.ParkourBeatInventory;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.levels.settings.SkyType;

import java.util.List;
import ru.sortix.parkourbeat.utils.lang.LangOptions;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class SelectSkyMenu extends ParkourBeatInventory implements EditLevelMenu {
    private final @NonNull SkyType currentSky;
    private final @NonNull BiConsumer<Player, SkyType> onSelect;
    private final @NonNull Consumer<Player> onBack;

    public SelectSkyMenu(@NonNull ParkourBeat plugin,
                         String lang,
                         @NonNull EditActivity activity,
                         @NonNull SkyType currentSky,
                         @NonNull BiConsumer<Player, SkyType> onSelect,
                         @NonNull Consumer<Player> onBack
    ) {
        super(plugin, 3, lang, ru.sortix.parkourbeat.ui.Glyphs.menuTitle((char) (0xE972 + ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang)), ru.sortix.parkourbeat.ui.Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" ")).append(LangOptions.inventory_editorsky_title.getComponent(lang))));
        this.currentSky = currentSky;
        this.onSelect = onSelect;
        this.onBack = onBack;

        List<SkyType> allSkyTypes = new java.util.ArrayList<>(SkyType.available(
            activity.getLevel().getLevelSettings().getWorldSettings().getDirection()));
        allSkyTypes.sort(java.util.Comparator.comparingInt(Enum::ordinal));
        int shown = Math.min(allSkyTypes.size(), 9);
        int firstColumn = Math.max(1, (9 - shown) / 2 + 1);

        for (int index = 0; index < shown; index++) {
            SkyType skyType = allSkyTypes.get(index);
            boolean selected = skyType == this.currentSky;
            this.setItem(
                2,
                firstColumn + index,
                ItemUtils.create(skyType.getIconMaterial(), meta -> {
                    meta.displayName(skyType.getDisplayName(lang));
                    meta.lore((selected
                        ? LangOptions.inventory_editorsky_lore_selected
                        : LangOptions.inventory_editorsky_lore_notselected).getComponents(lang));
                    meta.addItemFlags(ItemFlag.values());
                }),
                event -> this.onSelect.accept(event.getPlayer(), skyType));
        }

        this.setItem(
            3,
            5,
            ItemUtils.create(Material.REDSTONE_TORCH, meta ->
                meta.displayName(LangOptions.inventory_editorsky_back.getComponent(lang))),
            event -> this.onBack.accept(event.getPlayer()));
    }

    /** То же меню с кнопкой «Свои цвета неба» (цвет неба, заката и солнце поверх времени суток). */
    public SelectSkyMenu(@NonNull ParkourBeat plugin,
                         String lang,
                         @NonNull EditActivity activity,
                         @NonNull SkyType currentSky,
                         @NonNull BiConsumer<Player, SkyType> onSelect,
                         @NonNull Consumer<Player> onBack,
                         @javax.annotation.Nullable ru.sortix.parkourbeat.fog.SkyLook currentLook,
                         @NonNull Consumer<Player> onCustom
    ) {
        this(plugin, lang, activity, currentSky, onSelect, onBack);
        boolean custom = currentLook != null && !currentLook.isEmpty();
        this.setItem(3, 7, ItemUtils.create(custom ? Material.FIREWORK_STAR : Material.LIGHT_BLUE_DYE, meta -> {
            meta.displayName(ru.sortix.parkourbeat.utils.text.PbText.item("<i:eye> &f"
                + ru.sortix.parkourbeat.decor.Tr.t(lang, "Свои цвета неба", "Custom sky colors", "Свої кольори неба")));
            java.util.List<net.kyori.adventure.text.Component> lore = new java.util.ArrayList<>();
            lore.add(ru.sortix.parkourbeat.utils.text.PbText.item("&7" + ru.sortix.parkourbeat.decor.Tr.t(lang,
                "любой цвет неба и заката, положение солнца", "any sky and sunset color, sun position", "будь-який колір неба й заходу, положення сонця")));
            lore.add(ru.sortix.parkourbeat.utils.text.PbText.item("&7" + ru.sortix.parkourbeat.decor.Tr.t(lang,
                "поверх выбранного времени суток", "on top of the chosen time of day", "поверх обраного часу доби")));
            lore.add(ru.sortix.parkourbeat.utils.text.PbText.item(custom
                ? "&a" + ru.sortix.parkourbeat.decor.Tr.t(lang, "настроены", "set", "налаштовані")
                : "&8" + ru.sortix.parkourbeat.decor.Tr.t(lang, "не настроены", "not set", "не налаштовані")));
            lore.add(net.kyori.adventure.text.Component.empty());
            lore.add(ru.sortix.parkourbeat.utils.text.PbText.item("<i:lmb> &7" + ru.sortix.parkourbeat.decor.Tr.t(lang, "открыть", "open", "відкрити")));
            meta.lore(lore);
        }), event -> onCustom.accept(event.getPlayer()));
    }
}
