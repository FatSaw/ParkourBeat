package ru.sortix.parkourbeat.item.editor.type;

import lombok.NonNull;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.item.ItemTint;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.item.editor.EditorItem;
import ru.sortix.parkourbeat.player.NoClipManager;
import ru.sortix.parkourbeat.utils.lang.Lang;

import javax.annotation.Nullable;

/**
 * Призрак в хотбаре строителя: ПКМ включает и выключает ноклип (то же, что /noclip).
 * <p>
 * Включённое состояние - как у светофора теста: предмет тот же (плагин узнаёт его
 * как раньше), меняется только цвет в NBT, а ресурспак по наличию цвета показывает
 * светящегося фиолетового призрака вместо серого.
 */
public class NoClipItem extends EditorItem {
    public static final Material MATERIAL = Material.PHANTOM_MEMBRANE;
    public static final int MODEL = 9005;
    public static final int SLOT = 8;
    private static final int ENABLED_COLOR = 0xB86BFF;

    public NoClipItem(@NonNull ParkourBeat plugin, String lang, int slot) {
        super(plugin, lang, slot, 10, ItemUtils.create(MATERIAL, meta -> {
            meta.setCustomModelData(MODEL);
            // цвет - только признак «включено» для ресурспака, строчку «Окрашено» прячем
            meta.addItemFlags(ItemFlag.HIDE_DYE);
            meta.displayName(Lang.item(lang, "item.editor.noclip.name"));
            meta.lore(Lang.lore(lang, "item.editor.noclip.lore"));
        }));
    }

    @Override
    public void onUse(@NonNull PlayerInteractEvent event, @NonNull EditActivity activity) {
        // Только ПКМ: с призраком в руке ЛКМ по блокам не должен щёлкать ноклипом.
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        this.plugin.get(NoClipManager.class).toggleWithFeedback(event.getPlayer());
    }

    public static boolean isNoClipItem(@Nullable ItemStack stack) {
        if (stack == null || stack.getType() != MATERIAL) return false;
        ItemMeta meta = stack.getItemMeta();
        return meta != null && meta.hasCustomModelData() && meta.getCustomModelData() == MODEL;
    }

    /** Перекрасить призраков в инвентаре под состояние ноклипа (меняет только то, что не совпадает). */
    public static void applyState(@NonNull Player player, boolean enabled) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (!isNoClipItem(stack)) continue;
            Integer color = ItemTint.colorOf(stack);
            if (enabled && (color == null || color != ENABLED_COLOR)) {
                inventory.setItem(slot, ItemTint.withColor(stack, ENABLED_COLOR));
            } else if (!enabled && color != null) {
                ItemStack clean = stack.clone();
                clean.setItemMeta(clean.getItemMeta()); // цвет у этого предмета ItemMeta не хранит
                inventory.setItem(slot, clean);
            }
        }
    }
}
