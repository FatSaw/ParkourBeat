package ru.sortix.parkourbeat.inventory.type.editor;

import ru.sortix.parkourbeat.utils.lang.PlayerLang;
import ru.sortix.parkourbeat.utils.lang.Lang;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.inventory.ParkourBeatInventory;
import ru.sortix.parkourbeat.inventory.RegularItems;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.levels.TextureVersionRange;
import ru.sortix.parkourbeat.levels.settings.GameSettings;
import ru.sortix.parkourbeat.player.CustomTexturesManager;

import java.util.ArrayList;
import java.util.List;

public class CustomTexturesMenu extends ParkourBeatInventory implements EditLevelMenu {
    private final @NonNull EditActivity activity;
    private final @NonNull Level level;

    public CustomTexturesMenu(@NonNull ParkourBeat plugin, String lang, @NonNull EditActivity activity) {
        super(plugin, 5, lang, ru.sortix.parkourbeat.ui.Glyphs.menuTitle((char) (0xE91B + ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang)), ru.sortix.parkourbeat.ui.Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" ")).append(FallZonesMenu.text(Lang.raw(lang, "auto.custom_textures_menu.custom_textures_menu.1")))));
        this.activity = activity;
        this.level = activity.getLevel();
        this.updateItems();
    }

    @javax.annotation.Nullable
    private CustomTexturesManager textures() {
        try {
            return this.plugin.get(CustomTexturesManager.class);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean requireManager(@NonNull Player player) {
        if (this.textures() != null) return true;
        player.sendMessage(FallZonesMenu.text(
            Lang.raw(this.lang, "auto.custom_textures_menu.require_manager.1")));
        return false;
    }

    @NonNull
    private GameSettings settings() {
        return this.level.getLevelSettings().getGameSettings();
    }

    public void updateItems() {
        this.clearInventory();

        GameSettings settings = this.settings();

        // Всё, что нужно: загрузить пак, посмотреть, загружен ли он, и удалить его.
        this.setItem(3, 3, ItemUtils.create(Material.PAPER, meta -> {
            meta.displayName(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.15")));
            List<Component> lore = new ArrayList<>();
            lore.add(Component.empty());
            lore.add(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.16")));
            lore.add(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.17")));
            lore.add(Component.empty());
            lore.add(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.18")));
            meta.lore(lore);
        }), event -> {
            Player player = event.getPlayer();
            if (!this.requireManager(player)) return;
            player.closeInventory();
            CustomTexturesManager manager = this.textures();
            // Прокси хранит пак вместе с версией клиента: выставляем её сами, без вопросов.
            if (this.settings().getTextureVersionRange() == null) {
                this.settings().setTextureVersionRange(TextureVersionRange.V26);
                manager.setVersionRange(player, this.level.getUniqueId(), TextureVersionRange.V26);
            }
            manager.requestUploadLink(player, this.level.getUniqueId(), this.settings().getDisplayNameLegacy(false));
        });

        this.setItem(3, 5, ItemUtils.create(
            settings.isCustomTextures() ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE, meta -> {
                meta.displayName(FallZonesMenu.text(settings.isCustomTextures()
                    ? Lang.raw(this.lang, "auto.custom_textures_menu.update_items.1") : Lang.raw(this.lang, "auto.custom_textures_menu.update_items.2")));
                List<Component> lore = new ArrayList<>();
                if (settings.isCustomTextures()) {
                    lore.add(Component.empty());
                    lore.add(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.5")));
                    lore.add(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.6")));
                }
                meta.lore(lore);
            }), null);

        if (settings.isCustomTextures()) {
            this.setItem(3, 7, ItemUtils.create(Material.LAVA_BUCKET, meta -> {
                meta.displayName(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.20")));
                List<Component> lore = new ArrayList<>();
                lore.add(Component.empty());
                lore.add(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.21")));
                lore.add(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.22")));
                meta.lore(lore);
            }), event -> {
                Player player = event.getPlayer();
                if (!this.requireManager(player)) return;
                this.textures().deleteTextures(player, this.level.getUniqueId());
                player.closeInventory();
            });
        }

        this.setItem(5, 5, RegularItems.closeInventory(this.lang),
            event -> event.getPlayer().closeInventory());

        this.setItem(5, 9, ItemUtils.create(Material.REDSTONE_TORCH, meta ->
            meta.displayName(FallZonesMenu.text(Lang.raw(this.lang, "auto.custom_textures_menu.update_items.23")))
        ), event -> new EditorMainMenu(this.plugin, this.lang, this.activity).open(event.getPlayer()));
    }
}
