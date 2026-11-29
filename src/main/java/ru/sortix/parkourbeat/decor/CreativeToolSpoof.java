package ru.sortix.parkourbeat.decor;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import lombok.NonNull;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.lifecycle.PluginManager;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * ИНСТРУМЕНТЫ НЕ ЛОМАЮТ БЛОКИ В КРЕАТИВЕ - ДАЖЕ НА МГНОВЕНИЕ.
 * <p>
 * В креативе клиент ломает блок под ЛКМ сам, не дожидаясь сервера, а сервер потом
 * возвращает его отменой - отсюда «моргание» блока у топора WorldEdit и наших палочек.
 * Мечом же в креативе блоки не ломаются вообще (так решает сам клиент).
 * <p>
 * Поэтому в креативе клиенту показываются не сами инструменты, а мечи с той же
 * картинкой (модель из РП по CustomModelData 9600+). На сервере предмет остаётся
 * прежним: все проверки по материалу и все обработчики кликов работают как раньше.
 * В креативе клиент сам присылает предметы в инвентарь - такой «меч» узнаётся по
 * спрятанному в нём оригиналу и превращается обратно.
 */
public class CreativeToolSpoof implements PluginManager, Listener {
    /** Модель меча = 9600 + номер в таблице. Порядок менять нельзя (он же в РП). */
    public static final int BASE_MODEL = 9600;

    /** Что подменяется: материал, его CustomModelData (0 - без), всегда ли (без отметок плагина). */
    private static final Object[][] TABLE = {
        {Material.WOODEN_AXE, 0, true},          // топор WorldEdit
        {Material.COMPASS, 0, true},             // компас WorldEdit (ЛКМ - прыжок)
        {Material.BLAZE_ROD, 9003, false},       // палочка точек пути
        {Material.BLAZE_ROD, 0, false},
        {Material.COMPARATOR, 9002, false},      // меню редактора
        {Material.DIAMOND, 9001, false},         // тест уровня
        {Material.DIAMOND, 9004, false},         // стоп теста
        {Material.CARROT_ON_A_STICK, 0, false},  // зоны падения
        {Material.TRIPWIRE_HOOK, 0, false},      // автодвери
        {Material.STICK, 0, false},              // световое шоу, лампы
        {Material.FISHING_ROD, 0, false},        // порталы
        {Material.BLAZE_POWDER, 0, false},       // декор: выбор
        {Material.ARROW, 0, false},              // декор: двигать
        {Material.CLOCK, 0, false},              // декор: вращать
        {Material.SLIME_BALL, 0, false},         // декор: размер
        {Material.PRISMARINE_SHARD, 0, false},   // палочка action-зон
        {Material.BONE, 0, false},               // направление свечения
        {Material.PHANTOM_MEMBRANE, 9005, false}, // ноклип строителя (9617)
        {Material.DIAMOND, 9005, false},         // маркер в тесте (9618)
    };

    private final @NonNull ParkourBeat plugin;
    private final NamespacedKey originalKey;
    private PacketAdapter outgoing;
    private PacketAdapter incoming;
    private boolean warned;

    public CreativeToolSpoof(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.originalKey = new NamespacedKey(plugin, "spoof_original");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        try {
            this.outgoing = new PacketAdapter(plugin, ListenerPriority.HIGH,
                PacketType.Play.Server.WINDOW_ITEMS, PacketType.Play.Server.SET_SLOT) {
                @Override
                public void onPacketSending(PacketEvent event) {
                    CreativeToolSpoof.this.onSend(event);
                }
            };
            this.incoming = new PacketAdapter(plugin, ListenerPriority.LOWEST, PacketType.Play.Client.SET_CREATIVE_SLOT) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    CreativeToolSpoof.this.onReceive(event);
                }
            };
            ProtocolLibrary.getProtocolManager().addPacketListener(this.outgoing);
            ProtocolLibrary.getProtocolManager().addPacketListener(this.incoming);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Creative tool spoof is unavailable", t);
        }
    }

    private void onSend(@NonNull PacketEvent event) {
        if (event.isPlayerTemporary()) return;
        Player player = event.getPlayer();
        if (player == null || player.getGameMode() != GameMode.CREATIVE) return;
        try {
            PacketContainer packet = event.getPacket();
            if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
                List<ItemStack> items = packet.getItemListModifier().read(0);
                List<ItemStack> out = null;
                for (int i = 0; i < items.size(); i++) {
                    ItemStack spoof = this.spoof(items.get(i));
                    if (spoof == null) continue;
                    if (out == null) out = new ArrayList<>(items);
                    out.set(i, spoof);
                }
                if (out != null) {
                    event.setPacket(packet = packet.shallowClone());
                    packet.getItemListModifier().write(0, out);
                }
            } else {
                ItemStack spoof = this.spoof(packet.getItemModifier().read(0));
                if (spoof != null) {
                    event.setPacket(packet = packet.shallowClone());
                    packet.getItemModifier().write(0, spoof);
                }
            }
        } catch (Throwable t) {
            this.warn(t);
        }
    }

    private void onReceive(@NonNull PacketEvent event) {
        if (event.isPlayerTemporary()) return;
        try {
            PacketContainer packet = event.getPacket();
            ItemStack restored = this.restore(packet.getItemModifier().read(0));
            if (restored != null) packet.getItemModifier().write(0, restored);
        } catch (Throwable t) {
            this.warn(t);
        }
    }

    /** Подмена для клиента, null - предмет не инструмент. */
    @Nullable
    private ItemStack spoof(@Nullable ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) return null;
        int index = this.indexOf(item);
        if (index < 0) return null;
        ItemStack sword = new ItemStack(Material.WOODEN_SWORD, item.getAmount());
        ItemMeta to = sword.getItemMeta();
        ItemMeta from = item.getItemMeta();
        if (from != null) {
            if (from.hasDisplayName()) to.displayName(from.displayName());
            if (from.hasLore()) to.lore(from.lore());
            for (Map.Entry<Enchantment, Integer> e : from.getEnchants().entrySet()) to.addEnchant(e.getKey(), e.getValue(), true);
            to.addItemFlags(from.getItemFlags().toArray(new ItemFlag[0]));
        }
        to.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        to.setUnbreakable(true);
        to.setCustomModelData(BASE_MODEL + index);
        to.getPersistentDataContainer().set(this.originalKey, PersistentDataType.STRING,
            Base64.getEncoder().encodeToString(item.serializeAsBytes()));
        sword.setItemMeta(to);
        // цвет (наконечник маркера, красный светофор в тесте) едет вместе с картинкой
        Integer color = ru.sortix.parkourbeat.item.ItemTint.colorOf(item);
        if (color != null) sword = ru.sortix.parkourbeat.item.ItemTint.withColor(sword, color);
        return sword;
    }

    /** Оригинал из «меча», который прислал клиент; null - это не наша подмена. */
    @Nullable
    private ItemStack restore(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.WOODEN_SWORD || !item.hasItemMeta()) return null;
        String data = item.getItemMeta().getPersistentDataContainer().get(this.originalKey, PersistentDataType.STRING);
        if (data == null) return null;
        try {
            ItemStack original = ItemStack.deserializeBytes(Base64.getDecoder().decode(data));
            original.setAmount(Math.max(1, item.getAmount()));
            return original;
        } catch (Exception e) {
            return null;
        }
    }

    private int indexOf(@NonNull ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        int cmd = meta != null && meta.hasCustomModelData() ? meta.getCustomModelData() : 0;
        boolean marked = meta != null && (meta.hasDisplayName() || this.hasPluginData(meta));
        for (int i = 0; i < TABLE.length; i++) {
            if (TABLE[i][0] != item.getType()) continue;
            int tableCmd = (Integer) TABLE[i][1];
            if (tableCmd != cmd) continue;
            if (tableCmd != 0 || (Boolean) TABLE[i][2] || marked) return i;
        }
        return -1;
    }

    private boolean hasPluginData(@NonNull ItemMeta meta) {
        for (NamespacedKey key : meta.getPersistentDataContainer().getKeys()) {
            if (key.getNamespace().equals(this.originalKey.getNamespace())) return true;
        }
        return false;
    }

    /** Вышел из креатива / вошёл в него - переслать инвентарь в нужном виде. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void on(@NonNull PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            if (player.isOnline()) player.updateInventory();
        });
    }

    private void warn(@NonNull Throwable t) {
        if (this.warned) return;
        this.warned = true;
        this.plugin.getLogger().log(Level.WARNING, "Creative tool spoof failed", t);
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        try {
            if (this.outgoing != null) ProtocolLibrary.getProtocolManager().removePacketListener(this.outgoing);
            if (this.incoming != null) ProtocolLibrary.getProtocolManager().removePacketListener(this.incoming);
        } catch (Throwable ignored) {
        }
    }
}
