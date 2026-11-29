package ru.sortix.parkourbeat.inventory;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import lombok.NonNull;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.lifecycle.PluginManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * КНОПКИ НА МЕСТЕ ИНВЕНТАРЯ ИГРОКА.
 * <p>
 * Фон некоторых меню (список уровней) нарисован ниже сундука, поверх инвентаря
 * игрока, и часть кнопок стоит в его слотах. Настоящие вещи игрока при этом никуда
 * не деваются: сервер о кнопках не знает вовсе, их видит только клиент. Здесь
 * переписываются исходящие пакеты окна - пока меню открыто, в слоты инвентаря
 * уходят кнопки меню, а в пустые места - пустота, чтобы вещи не просвечивали.
 * <p>
 * Клики по этим слотам приходят серверу как обычные клики по инвентарю игрока
 * открытого окна - их ловит и отменяет {@link PluginInventory}. После отмены сервер
 * сам пересылает настоящий предмет слота, и этот пакет тоже переписывается здесь.
 * Когда меню закрывается, игроку пересылается настоящий инвентарь.
 * <p>
 * ЗАГОЛОВОК ОКНА НА ЛЕТУ. На ядре 1.16.5 у Bukkit нет {@code InventoryView#setTitle},
 * поэтому здесь запоминается последний пакет открытия окна каждого игрока, и для
 * смены заголовка клиенту уходит его копия с новым заголовком (тот же номер окна и
 * тот же тип) - клиент перерисовывает окно на месте. Содержимое после этого
 * пересылается заново ({@link Player#updateInventory()}).
 */
public class BottomPanelPackets implements PluginManager {
    /** Чьё меню с нижней панелью сейчас открыто. Читается из сетевого потока. */
    private static final Map<UUID, PluginInventory<?>> OPEN = new ConcurrentHashMap<>();
    /** Последний пакет открытия окна каждого игрока - образец для смены заголовка. */
    private static final Map<UUID, PacketContainer> LAST_OPEN_WINDOW = new ConcurrentHashMap<>();

    private static final ItemStack AIR = new ItemStack(Material.AIR);
    /** Слотов инвентаря игрока в окне: 27 основных + 9 хотбара. */
    private static final int PLAYER_SLOTS = 36;

    private final @NonNull ParkourBeat plugin;
    private PacketAdapter adapter = null;
    private boolean loggedOnce = false;

    public BottomPanelPackets(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.register();
    }

    static void track(@NonNull Player player, @NonNull PluginInventory<?> menu) {
        OPEN.put(player.getUniqueId(), menu);
    }

    static void untrack(@NonNull Player player, @NonNull PluginInventory<?> menu) {
        OPEN.remove(player.getUniqueId(), menu);
    }

    /** Перед открытием нового окна: старый образец больше не годится. */
    static void forgetOpenWindow(@NonNull Player player) {
        LAST_OPEN_WINDOW.remove(player.getUniqueId());
    }

    /**
     * Сменить заголовок открытого окна, не закрывая его.
     *
     * @return false, если пакет открытия этого окна ещё не прошёл (тогда надо повторить
     * чуть позже) или ProtocolLib не смог его отправить
     */
    static boolean sendWindowTitle(@NonNull Player player, @NonNull String titleJson) {
        PacketContainer sample = LAST_OPEN_WINDOW.get(player.getUniqueId());
        if (sample == null) return false;
        try {
            PacketContainer packet = sample.shallowClone();
            packet.getChatComponents().write(0, WrappedChatComponent.fromJson(titleJson));
            ProtocolLibrary.getProtocolManager().sendServerPacket(player, packet);
        } catch (Exception e) {
            return false;
        }
        player.updateInventory();
        return true;
    }

    private void register() {
        List<PacketType> types = new ArrayList<>();
        addTypeIfExists(types, "OPEN_WINDOW");
        addTypeIfExists(types, "WINDOW_ITEMS");
        addTypeIfExists(types, "SET_SLOT");
        // 1.21.2+: слот инвентаря игрока напрямую, мимо окна.
        addTypeIfExists(types, "SET_PLAYER_INVENTORY");
        if (types.isEmpty()) {
            this.plugin.getLogger().warning("Bottom panel: no window packet types available");
            return;
        }
        try {
            this.adapter = new PacketAdapter(this.plugin, types.toArray(new PacketType[0])) {
                @Override
                public void onPacketSending(PacketEvent event) {
                    BottomPanelPackets.this.handle(event);
                }
            };
            ProtocolLibrary.getProtocolManager().addPacketListener(this.adapter);
        } catch (Throwable t) {
            this.plugin.getLogger().log(Level.WARNING, "Unable to hook bottom panel packets", t);
        }
        this.plugin.getServer().getPluginManager().registerEvents(new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler
            public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
                LAST_OPEN_WINDOW.remove(event.getPlayer().getUniqueId());
                OPEN.remove(event.getPlayer().getUniqueId());
            }
        }, this.plugin);
    }

    private static void addTypeIfExists(@NonNull List<PacketType> types, @NonNull String fieldName) {
        try {
            Object value = PacketType.Play.Server.class.getField(fieldName).get(null);
            if (value instanceof PacketType type && type.isSupported()) types.add(type);
        } catch (Throwable ignored) {
        }
    }

    private void handle(@NonNull PacketEvent event) {
        if (event.isPlayerTemporary()) return;
        Player player = event.getPlayer();
        if (player == null) return;
        if (event.getPacketType() == PacketType.Play.Server.OPEN_WINDOW) {
            try {
                LAST_OPEN_WINDOW.put(player.getUniqueId(), event.getPacket().shallowClone());
            } catch (Throwable t) {
                if (!this.loggedOnce) {
                    this.loggedOnce = true;
                    this.plugin.getLogger().log(Level.WARNING, "Unable to remember open window packet", t);
                }
            }
            return;
        }
        PluginInventory<?> menu = OPEN.get(player.getUniqueId());
        if (menu == null) return;
        try {
            PacketContainer packet = event.getPacket();
            PacketType type = event.getPacketType();
            int top = menu.getInventory().getSize();
            if (type == PacketType.Play.Server.WINDOW_ITEMS) {
                this.rewriteWindowItems(packet, menu, top);
            } else if (type == PacketType.Play.Server.SET_SLOT) {
                this.rewriteSetSlot(packet, menu, top);
            } else {
                this.rewritePlayerInventorySlot(packet, menu, top);
            }
        } catch (Throwable t) {
            if (!this.loggedOnce) {
                this.loggedOnce = true;
                this.plugin.getLogger().log(Level.WARNING, "Unable to rewrite bottom panel packet", t);
            }
        }
    }

    private void rewriteWindowItems(@NonNull PacketContainer packet, @NonNull PluginInventory<?> menu, int top) {
        int windowId = packet.getIntegers().read(0);
        List<ItemStack> items = new ArrayList<>(packet.getItemListModifier().read(0));
        if (windowId == 0) {
            // окно самого инвентаря игрока: 9..35 - основной, 36..44 - хотбар
            for (int slot = 9; slot <= 44 && slot < items.size(); slot++) {
                items.set(slot, panelItem(menu, rawFromPlayerMenuSlot(top, slot)));
            }
        } else {
            if (items.size() != top + PLAYER_SLOTS) return; // не наше окно
            for (int i = 0; i < PLAYER_SLOTS; i++) {
                items.set(top + i, panelItem(menu, top + i));
            }
        }
        packet.getItemListModifier().write(0, items);
    }

    private void rewriteSetSlot(@NonNull PacketContainer packet, @NonNull PluginInventory<?> menu, int top) {
        // 1.16.5: (окно, слот); 1.17.1+: (окно, stateId, слот) - слот всегда последний
        com.comphenix.protocol.reflect.StructureModifier<Integer> ints = packet.getIntegers();
        int windowId = ints.read(0);
        int slot = ints.read(ints.size() - 1);
        int raw;
        if (windowId == 0) {
            if (slot < 9 || slot > 44) return;
            raw = rawFromPlayerMenuSlot(top, slot);
        } else {
            if (slot < top || slot >= top + PLAYER_SLOTS) return;
            raw = slot;
        }
        packet.getItemModifier().write(0, panelItem(menu, raw));
    }

    private void rewritePlayerInventorySlot(@NonNull PacketContainer packet, @NonNull PluginInventory<?> menu, int top) {
        int index = packet.getIntegers().read(0);
        int raw;
        if (index >= 0 && index <= 8) raw = top + 27 + index;      // хотбар
        else if (index >= 9 && index <= 35) raw = top + (index - 9); // основной инвентарь
        else return;                                                // броня, вторая рука
        packet.getItemModifier().write(0, panelItem(menu, raw));
    }

    /** Слот окна инвентаря игрока (9..44) -> сырой слот открытого меню. */
    private static int rawFromPlayerMenuSlot(int top, int slot) {
        return slot <= 35 ? top + (slot - 9) : top + 27 + (slot - 36);
    }

    @NonNull
    private static ItemStack panelItem(@NonNull PluginInventory<?> menu, int rawSlot) {
        ItemStack item = menu.getBottomItem(rawSlot);
        return item == null ? AIR : item;
    }

    @Override
    public void disable() {
        if (this.adapter != null) {
            try {
                ProtocolLibrary.getProtocolManager().removePacketListener(this.adapter);
            } catch (Throwable ignored) {
            }
        }
        OPEN.clear();
        LAST_OPEN_WINDOW.clear();
    }
}
