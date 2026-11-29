package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.lifecycle.PluginManager;
import ru.sortix.parkourbeat.player.input.PlayersInputManager;
import ru.sortix.parkourbeat.ui.Icons;
import ru.sortix.parkourbeat.ui.SmallCaps;
import ru.sortix.parkourbeat.utils.text.PbText;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * РЕДАКТОР ДЕКОРА: отдельный режим с кнопками вместо инвентаря.
 * <p>
 * Вход: кнопка «Редактор декора» в меню редактора или {@code /decor tools}. Инвентарь
 * убирается (и возвращается на выходе), вместо него кнопки:
 * <pre>
 *   хотбар: 0 выбор | 1 режим | 2..7 стрелки | 8 выход
 *   инвентарь (E): шаг, отмена, копия, удалить, снять выбор, выбрать рядом,
 *                  настройки, сброс, к прицелу, блок по названию, текст, моб
 * </pre>
 * Режимы стрелок: перемещение (6 стрелок), растягивание (4 стрелки: тянуть и сжимать
 * в сторону стрелки), размер (больше и меньше во все стороны), поворот.
 * Всё действует на ВСЕ выбранные объекты сразу. Стороны считаются от взгляда игрока.
 * <p>
 * На время режима игрок в приключении с полётом: так блоки мира не ломаются ни ЛКМ,
 * ни на мгновение, а кнопки нельзя растащить из инвентаря, как в креативе.
 */
public class DecorEditMode implements PluginManager, Listener {
    private static final double REACH = 24.0D;
    private static final double[] MOVE_STEPS = {1.0D / 16, 1.0D / 8, 1.0D / 4, 1.0D / 2, 1.0D};
    private static final String[] STEP_NAMES = {"1/16", "1/8", "1/4", "1/2", "1"};
    private static final float[] ROTATE_STEPS = {1F, 5F, 15F, 45F, 90F};
    private static final float MIN_SCALE = 1F / 32F;
    private static final float MAX_SCALE = 64F;
    /** Пределы атрибута scale у сущностей. */
    private static final float MOB_MIN = 0.0625F, MOB_MAX = 16F;
    private static final int UNDO_LIMIT = 100;

    public enum Mode { MOVE, STRETCH, SIZE, ROTATE }

    private static final class State {
        ItemStack[] contents;
        int heldSlot;
        GameMode gameMode;
        boolean allowFlight;
        boolean flying;
        boolean invulnerable;
        World world;
        Mode mode = Mode.MOVE;
        int step = 2;
        @Nullable String brush;
        long lastLeft;
        long lastRight;
        long lastDrop;
        final Deque<Runnable> undo = new ArrayDeque<>();
        @Nullable BossBar hint;
        @Nullable Boolean hintSelected;
    }

    private final @NonNull ParkourBeat plugin;
    private final NamespacedKey key;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    /** Кому уже объяснили ЛКМ и ПКМ в растягивании (один раз за заход на сервер). */
    private final java.util.Set<UUID> stretchHinted = ConcurrentHashMap.newKeySet();
    private final BukkitTask task;
    /** Режим игры меняем мы сами (вход и выход) - это не повод выходить. */
    private boolean switching;

    public DecorEditMode(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "decor_button");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    private DecorManager decor() {
        return this.plugin.get(DecorManager.class);
    }

    private DecorTools tools() {
        return this.plugin.get(DecorTools.class);
    }

    public boolean isActive(@NonNull Player player) {
        return this.states.containsKey(player.getUniqueId());
    }

    /** Настоящий инвентарь игрока, пока он в режиме (для сохранения сессии редактора). */
    @Nullable
    public ItemStack[] savedContents(@NonNull Player player) {
        State state = this.states.get(player.getUniqueId());
        return state == null ? null : state.contents;
    }

    // ================================================================ вход и выход

    public void enter(@NonNull Player player) {
        if (this.isActive(player)) {
            this.render(player);
            return;
        }
        if (!this.tools().checkAccess(player)) return;
        PlayerInventory inv = player.getInventory();
        State state = new State();
        state.contents = inv.getContents();
        state.heldSlot = inv.getHeldItemSlot();
        state.gameMode = player.getGameMode();
        state.allowFlight = player.getAllowFlight();
        state.flying = player.isFlying();
        state.invulnerable = player.isInvulnerable();
        state.world = player.getWorld();
        BlockData brush = DecorPackets.blockDataOf(inv.getItemInMainHand());
        if (brush == null) brush = DecorPackets.blockDataOf(inv.getItemInOffHand());
        if (brush != null) state.brush = brush.getAsString();
        this.states.put(player.getUniqueId(), state);

        player.closeInventory();
        inv.clear();
        this.switching = true;
        try {
            player.setGameMode(GameMode.ADVENTURE);
        } finally {
            this.switching = false;
        }
        player.setAllowFlight(true);
        player.setFlying(state.flying);
        player.setInvulnerable(true);
        inv.setHeldItemSlot(0);
        this.render(player);
        this.decor().sync(player);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5F, 1.6F);
        Tr.msg(player, "&fРедактор декора. &7Кнопки в хотбаре, ещё больше в инвентаре (E). Выход: последний слот.",
            "&fDecor editor. &7Buttons are in the hotbar, more in the inventory (E). Exit: the last slot.",
            "&fРедактор декору. &7Кнопки в хотбарі, ще більше в інвентарі (E). Вихід: останній слот.");
    }

    /** Выйти из режима и вернуть всё как было. */
    public void leave(@NonNull Player player) {
        State state = this.states.remove(player.getUniqueId());
        if (state == null) return;
        // Выбор живёт только в редакторе декора: после выхода ничего не светится.
        this.decor().select(player, null);
        this.decor().refreshHighlights(player);
        PlayerInventory inv = player.getInventory();
        player.closeInventory();
        inv.clear();
        inv.setContents(state.contents);
        inv.setHeldItemSlot(state.heldSlot);
        boolean flyingNow = player.isFlying();
        this.switching = true;
        try {
            player.setGameMode(state.gameMode);
        } finally {
            this.switching = false;
        }
        player.setAllowFlight(state.allowFlight || state.gameMode == GameMode.CREATIVE || state.gameMode == GameMode.SPECTATOR);
        if (player.getAllowFlight()) player.setFlying(flyingNow);
        player.setInvulnerable(state.invulnerable);
        player.updateInventory();
        player.sendActionBar(Component.empty());
        if (state.hint != null) player.hideBossBar(state.hint);
        this.decor().sync(player);
    }

    private void tick() {
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            State state = this.states.get(player.getUniqueId());
            if (state == null) continue;
            if (player.getWorld() != state.world || !this.tools().canEdit(player, player.getWorld())) {
                this.leave(player);
                continue;
            }
            if (!player.getAllowFlight()) player.setAllowFlight(true);
            this.hud(player, state);
        }
    }

    // ================================================================ кнопки

    private static final String[] DIRS = {"up", "down", "left", "right", "fwd", "back"};
    private static final String[] ROT = {"yawl", "yawr", "pitchf", "pitchb", "rolll", "rollr"};

    private void render(@NonNull Player player) {
        State st = this.states.get(player.getUniqueId());
        if (st == null) return;
        PlayerInventory inv = player.getInventory();
        inv.setItem(0, this.button(player, "select", "dm_select", false, 1,
            this.t(player, "Выбор", "Select", "Вибір"),
            "<i:lmb> &7" + this.t(player, "поставить новый блок", "place a new block", "поставити новий блок"),
            "<i:rmb> &7" + this.t(player, "выбрать блок декора", "select a decor block", "вибрати блок декору"),
            "&8Shift+<i:rmb> &7" + this.t(player, "добавить к выбору или убрать", "add to selection or remove", "додати до вибору або прибрати"),
            "<i:rmb> &7" + this.t(player, "по блоку мира: ставить такой же", "on a world block: place that one", "по блоку світу: ставити такий самий"),
            "<i:rmb> &7" + this.t(player, "в пустоту: снять выбор", "into the air: deselect", "у порожнечу: зняти вибір"),
            "&8Shift+<i:lmb> &7" + this.t(player, "копия выбранного", "copy the selection", "копія вибраного")));
        String modeIcon = st.mode == Mode.MOVE ? "dm_move" : st.mode == Mode.STRETCH ? "dm_stretch"
            : st.mode == Mode.SIZE ? "dm_size" : "dm_rotate";
        inv.setItem(1, this.button(player, "mode", modeIcon, true, 1,
            this.t(player, "Режим: ", "Mode: ", "Режим: ") + this.modeName(player, st.mode),
            (st.mode == Mode.MOVE ? "&e▸ " : "&8  ") + this.modeName(player, Mode.MOVE),
            (st.mode == Mode.STRETCH ? "&e▸ " : "&8  ") + this.modeName(player, Mode.STRETCH),
            (st.mode == Mode.SIZE ? "&e▸ " : "&8  ") + this.modeName(player, Mode.SIZE),
            (st.mode == Mode.ROTATE ? "&e▸ " : "&8  ") + this.modeName(player, Mode.ROTATE),
            "",
            "<i:rmb> &7" + this.t(player, "следующий", "next", "наступний") + "   <i:lmb> &7" + this.t(player, "предыдущий", "previous", "попередній")));
        for (int i = 0; i < 6; i++) {
            if (st.mode == Mode.STRETCH && i >= 4 || st.mode == Mode.SIZE && i >= 2) {
                inv.setItem(2 + i, null);
                continue;
            }
            if (st.mode == Mode.SIZE) {
                boolean bigger = i == 0;
                inv.setItem(2 + i, this.button(player, "d" + i, bigger ? "dm_bigger" : "dm_smaller", false, 1,
                    bigger ? this.t(player, "Больше", "Bigger", "Більше") : this.t(player, "Меньше", "Smaller", "Менше"),
                    "<i:rmb> &7" + this.t(player, "на шаг ", "by a step ", "на крок ") + "&f" + STEP_NAMES[st.step],
                    "<i:lmb> &7" + this.t(player, "на 1/16", "by 1/16", "на 1/16"),
                    "&8" + this.t(player, "во все стороны сразу, от центра", "all sides at once, from the center", "в усі боки одразу, від центру")));
                continue;
            }
            if (st.mode == Mode.ROTATE) {
                String[] names = {
                    this.t(player, "Повернуть влево", "Turn left", "Повернути вліво"),
                    this.t(player, "Повернуть вправо", "Turn right", "Повернути вправо"),
                    this.t(player, "Наклон вперёд", "Tilt forward", "Нахил вперед"),
                    this.t(player, "Наклон назад", "Tilt back", "Нахил назад"),
                    this.t(player, "Крен влево", "Roll left", "Крен вліво"),
                    this.t(player, "Крен вправо", "Roll right", "Крен вправо")};
                inv.setItem(2 + i, this.button(player, "d" + i, "dm_" + ROT[i], false, 1, names[i],
                    "<i:rmb> &7" + this.t(player, "на шаг ", "by a step ", "на крок ") + "&f" + fmtAngle(ROTATE_STEPS[st.step]),
                    "<i:lmb> &7" + this.t(player, "на 1°", "by 1°", "на 1°"),
                    i < 2 ? "&8" + this.t(player, "несколько объектов крутятся вокруг общего центра",
                        "several objects turn around their common center", "кілька об'єктів крутяться навколо спільного центру") : ""));
            } else {
                String[] names = {
                    this.t(player, "Вверх", "Up", "Вгору"),
                    this.t(player, "Вниз", "Down", "Вниз"),
                    this.t(player, "Влево", "Left", "Вліво"),
                    this.t(player, "Вправо", "Right", "Вправо"),
                    this.t(player, "От себя", "Away from you", "Від себе"),
                    this.t(player, "К себе", "Towards you", "До себе")};
                if (st.mode == Mode.MOVE) {
                    inv.setItem(2 + i, this.button(player, "d" + i, "dm_" + DIRS[i], false, 1, names[i],
                        "<i:rmb> &7" + this.t(player, "сдвинуть на шаг ", "move by a step ", "посунути на крок ") + "&f" + STEP_NAMES[st.step],
                        "<i:lmb> &7" + this.t(player, "сдвинуть на 1/16", "move by 1/16", "посунути на 1/16"),
                        "&8" + this.t(player, "держи ПКМ, чтобы двигать дальше", "hold RMB to keep moving", "тримай ПКМ, щоб рухати далі")));
                } else {
                    inv.setItem(2 + i, this.button(player, "d" + i, "dm_" + DIRS[i], false, 1, names[i],
                        "<i:rmb> &7" + this.t(player, "растянуть в эту сторону на ", "stretch this way by ", "розтягнути в цей бік на ") + "&f" + STEP_NAMES[st.step],
                        "<i:lmb> &7" + this.t(player, "сжать с этой стороны", "shrink from this side", "стиснути з цього боку"),
                        "&8" + this.t(player, "несколько объектов тянутся как одно целое", "several objects stretch as one", "кілька об'єктів тягнуться як одне ціле")));
                }
            }
        }
        inv.setItem(8, this.button(player, "exit", "dm_exit", false, 1,
            "&c" + this.t(player, "Выйти из редактора декора", "Leave the decor editor", "Вийти з редактора декору"),
            "&7" + this.t(player, "инвентарь вернётся", "your inventory comes back", "інвентар повернеться")));

        // Инвентарь (E)
        for (int i = 0; i < STEP_NAMES.length; i++) {
            int amount = new int[]{16, 8, 4, 2, 1}[i];
            inv.setItem(9 + i, this.button(player, "step" + i, "dm_step", st.step == i, amount,
                this.t(player, "Шаг ", "Step ", "Крок ") + STEP_NAMES[i] + this.t(player, " блока", " block", " блоку"),
                "&7" + this.t(player, "поворот: ", "rotation: ", "поворот: ") + "&f" + fmtAngle(ROTATE_STEPS[i]),
                st.step == i ? "&a" + this.t(player, "выбран", "selected", "вибрано") : "<i:lmb> &7" + this.t(player, "выбрать", "select", "вибрати"),
                "&8F " + this.t(player, "в хотбаре тоже меняет шаг", "in the hotbar also changes the step", "у хотбарі теж змінює крок")));
        }
        inv.setItem(14, this.button(player, "undo", "dm_undo", false, 1,
            this.t(player, "Отменить", "Undo", "Скасувати"),
            "&7" + this.t(player, "последнее действие", "the last action", "остання дія") + " &8(" + st.undo.size() + ")"));
        inv.setItem(26, this.button(player, "help", "dm_help", false, 1,
            this.t(player, "Как пользоваться", "How to use", "Як користуватися"),
            "&7" + this.t(player, "1. Выбор: ПКМ по блоку декора.", "1. Select: RMB on a decor block.", "1. Вибір: ПКМ по блоку декору."),
            "&7" + this.t(player, "   Shift+ПКМ добавляет ещё.", "   Shift+RMB adds more.", "   Shift+ПКМ додає ще."),
            "&7" + this.t(player, "2. Слот 2: режим (двигать, растягивать,", "2. Slot 2: mode (move, stretch,", "2. Слот 2: режим (рухати, розтягувати,"),
            "&7" + this.t(player, "   размер, поворот).", "   size, rotate).", "   розмір, поворот)."),
            "&7" + this.t(player, "3. Стрелки: ПКМ по ним, стороны от взгляда.", "3. Arrows: RMB, sides follow your view.", "3. Стрілки: ПКМ, сторони від погляду."),
            "&7" + this.t(player, "Новый блок: ПКМ по блоку мира, потом ЛКМ.", "New block: RMB a world block, then LMB.", "Новий блок: ПКМ по блоку світу, потім ЛКМ."),
            "&8F " + this.t(player, "шаг", "step", "крок") + "   &8Q " + this.t(player, "настройки выбранного", "selection settings", "налаштування вибраного")));

        inv.setItem(18, this.button(player, "copy", "copy", false, 1,
            this.t(player, "Копия выбранного", "Copy the selection", "Копія вибраного"),
            "&7" + this.t(player, "копия встаёт на то же место", "the copy appears in the same spot", "копія стає на те саме місце"),
            "&7" + this.t(player, "и сразу выбрана: двигай стрелками", "and is selected: move it with the arrows", "і одразу вибрана: рухай стрілками")));
        inv.setItem(19, this.button(player, "delete", "dm_trash", false, 1,
            "&c" + this.t(player, "Удалить выбранное", "Delete the selection", "Видалити вибране"),
            "&7" + this.t(player, "можно отменить", "can be undone", "можна скасувати")));
        inv.setItem(20, this.button(player, "deselect", "dm_deselect", false, 1,
            this.t(player, "Снять выбор", "Deselect", "Зняти вибір")));
        inv.setItem(21, this.button(player, "near", "dm_near", false, 1,
            this.t(player, "Выбрать всё рядом", "Select everything nearby", "Вибрати все поруч"),
            "&7" + this.t(player, "декор в 6 блоках от тебя", "decor within 6 blocks of you", "декор у 6 блоках від тебе")));
        inv.setItem(22, this.button(player, "here", "dm_here", false, 1,
            this.t(player, "Перенести к прицелу", "Move to where you look", "Перенести до прицілу"),
            "&7" + this.t(player, "выбранное встаёт туда, куда смотришь", "the selection goes where you look", "вибране стає туди, куди дивишся")));
        inv.setItem(23, this.button(player, "reset", "dm_reset", false, 1,
            this.t(player, "Сбросить поворот и размер", "Reset rotation and size", "Скинути поворот і розмір"),
            "&7" + this.t(player, "у выбранного", "of the selection", "у вибраного")));
        inv.setItem(24, this.button(player, "settings", "dm_settings", false, 1,
            this.t(player, "Настройки объекта", "Object settings", "Налаштування об'єкта"),
            "&7" + this.t(player, "свечение, яркость, текст, моб...", "glow, brightness, text, mob...", "світіння, яскравість, текст, моб..."),
            "&8Q " + this.t(player, "в хотбаре открывает их же", "in the hotbar opens them too", "у хотбарі відкриває їх же")));

        inv.setItem(15, this.button(player, "brush", "dm_brush", false, 1,
            this.t(player, "Блок для ЛКМ по названию", "Block for LMB by id", "Блок для ЛКМ за назвою"),
            "&7" + this.t(player, "сейчас: ", "now: ", "зараз: ") + "&f" + (st.brush == null ? "-" : DecorTools.shortBlock(st.brush)),
            "&7" + this.t(player, "или ПКМ выбором по блоку мира", "or RMB a world block with Select", "або ПКМ вибором по блоку світу")));
        inv.setItem(16, this.button(player, "text", "decortext", false, 1,
            this.t(player, "Новая голограмма", "New hologram", "Нова голограма"),
            "<i:lmb> &7" + this.t(player, "ввести текст в чат", "type the text in chat", "ввести текст у чат")));
        inv.setItem(17, this.button(player, "mob", "mobs", false, 1,
            this.t(player, "Новый моб", "New mob", "Новий моб"),
            "&7" + this.t(player, "моб, лодка, вагонетка", "mob, boat, minecart", "моб, човен, вагонетка"),
            "<i:lmb> &7" + this.t(player, "ввести в чат", "type in chat", "ввести в чат")));
        inv.setItem(25, this.button(player, "oldholo", "decortext", false, 1,
            "&c" + this.t(player, "Удалить старые голограммы", "Delete old holograms", "Видалити старі голограми"),
            "&7" + this.t(player, "не наш декор: стойки с подписью,", "not our decor: name tag armor stands,", "не наш декор: стійки з підписом,"),
            "&7" + this.t(player, "голограммы DecentHolograms", "DecentHolograms holograms", "голограми DecentHolograms"),
            "",
            "<i:lmb> &7" + this.t(player, "ту, на которую смотришь", "the one you look at", "ту, на яку дивишся"),
            "<i:rmb> &7" + this.t(player, "все в 5 блоках от тебя", "all within 5 blocks of you", "усі в 5 блоках від тебе"),
            "&8" + this.t(player, "сначала наведись на неё, потом открой инвентарь", "aim at it first, then open the inventory", "спочатку наведися на неї, потім відкрий інвентар")));
        this.renderElement(player, inv);
        player.updateInventory();
    }

    // ================================================================ настройки выбранного (ряд 3 инвентаря)

    private static final int[] BACKGROUNDS = {0x00000000, DecorObject.DEFAULT_BACKGROUND, 0xB0000000, 0xA0300A50,
        0x60FFFFFF, 0xA0600000, 0xA0005000, 0xA0002A70, 0xA0705000};
    private static final int[] GLOW_COLORS = {0xFFFFFF, 0xFFD84A, 0xFF5555, 0x55FF55, 0x55AAFF, 0xC070FF, 0xFF9030};

    private String[] backgroundNames(@NonNull Player p) {
        return new String[]{this.t(p, "нет", "none", "немає"), this.t(p, "обычная", "default", "звичайна"),
            this.t(p, "тёмная", "dark", "темна"), this.t(p, "фиолетовая", "purple", "фіолетова"),
            this.t(p, "светлая", "light", "світла"), this.t(p, "красная", "red", "червона"),
            this.t(p, "зелёная", "green", "зелена"), this.t(p, "синяя", "blue", "синя"),
            this.t(p, "золотая", "gold", "золота")};
    }

    @NonNull
    private ItemStack setting(@NonNull String id, @NonNull org.bukkit.Material material, @NonNull String name, @NonNull String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(PbText.item("&f" + name));
        List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(PbText.item(line));
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        meta.getPersistentDataContainer().set(this.key, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    @NonNull
    private String onOff(@NonNull Player p, boolean on) {
        return on ? "&a" + this.t(p, "вкл", "on", "увімк") : "&8" + this.t(p, "выкл", "off", "вимк");
    }

    /** Нижний ряд инвентаря: быстрые настройки выбранного объекта (всем выбранным того же типа). */
    private void renderElement(@NonNull Player p, @NonNull PlayerInventory inv) {
        for (int slot = 27; slot <= 35; slot++) inv.setItem(slot, null);
        List<DecorObject> selected = this.decor().getSelected(p);
        if (selected.isEmpty()) {
            inv.setItem(31, this.setting("none", org.bukkit.Material.GRAY_STAINED_GLASS_PANE,
                "&7" + this.t(p, "Здесь будут настройки выбранного", "Settings of the selection go here", "Тут будуть налаштування вибраного"),
                "&8" + this.t(p, "выбери объект: ПКМ по нему инструментом выбора", "select an object: RMB it with Select", "вибери об'єкт: ПКМ по ньому інструментом вибору")));
            return;
        }
        DecorObject o = selected.get(selected.size() - 1);
        String lmb = "<i:lmb> &7";
        String rmb = "<i:rmb> &7";
        String many = selected.size() > 1 ? "&8" + this.t(p, "меняется у всех выбранных: ", "applies to all selected: ", "змінюється у всіх вибраних: ") + selected.size() : "";
        String title = "&e#" + o.id + " &f" + DecorTools.describe(p, o);
        switch (o.type) {
            case TEXT: {
                int bg = indexOf(BACKGROUNDS, o.background);
                String bgName = bg >= 0 ? this.backgroundNames(p)[bg] : "#" + String.format("%08X", o.background);
                String[] aligns = {this.t(p, "по центру", "center", "по центру"), this.t(p, "влево", "left", "ліворуч"), this.t(p, "вправо", "right", "праворуч")};
                String[] bills = {this.t(p, "нет (как табличка)", "no (like a sign)", "ні (як табличка)"),
                    this.t(p, "только по кругу", "around only", "лише по колу"), this.t(p, "только вверх и вниз", "up and down only", "лише вгору й вниз"),
                    this.t(p, "всегда к игроку", "always at the player", "завжди до гравця")};
                inv.setItem(27, this.setting("e_text", org.bukkit.Material.WRITABLE_BOOK, this.t(p, "Текст", "Text", "Текст"),
                    title, "&7" + this.t(p, "\\n: новая строка, &-цвета, &#RRGGBB", "\\n: new line, &-colors, &#RRGGBB", "\\n: новий рядок, &-кольори, &#RRGGBB"),
                    lmb + this.t(p, "ввести заново", "retype", "ввести заново"), rmb + this.t(p, "добавить строку", "add a line", "додати рядок")));
                inv.setItem(28, this.setting("e_bg", org.bukkit.Material.BLACK_STAINED_GLASS, this.t(p, "Фон", "Background", "Фон"),
                    "&7" + this.t(p, "сейчас: ", "now: ", "зараз: ") + "&f" + bgName,
                    lmb + this.t(p, "следующий", "next", "наступний"), rmb + this.t(p, "свой цвет (#AARRGGBB в чат)", "custom color (#AARRGGBB in chat)", "свій колір (#AARRGGBB у чат)"),
                    "&8" + this.t(p, "AA прозрачность: 00 нет фона, FF сплошной", "AA is opacity: 00 none, FF solid", "AA прозорість: 00 немає фону, FF суцільний"), many));
                inv.setItem(29, this.setting("e_shadow", org.bukkit.Material.COAL, this.t(p, "Тень текста", "Text shadow", "Тінь тексту"),
                    this.onOff(p, o.shadow), lmb + this.t(p, "переключить", "toggle", "перемкнути"), many));
                inv.setItem(30, this.setting("e_see", org.bukkit.Material.GLASS, this.t(p, "Видно сквозь блоки", "See through blocks", "Видно крізь блоки"),
                    this.onOff(p, o.seeThrough), lmb + this.t(p, "переключить", "toggle", "перемкнути"), many));
                inv.setItem(31, this.setting("e_align", org.bukkit.Material.ITEM_FRAME, this.t(p, "Выравнивание", "Alignment", "Вирівнювання"),
                    "&7" + aligns[o.align.ordinal()], lmb + this.t(p, "следующее", "next", "наступне"), many));
                inv.setItem(32, this.setting("e_bill", org.bukkit.Material.COMPASS, this.t(p, "Поворот к игроку", "Face the player", "Поворот до гравця"),
                    "&7" + bills[o.billboard.ordinal()], lmb + this.t(p, "следующий", "next", "наступний"), many));
                inv.setItem(33, this.setting("e_width", org.bukkit.Material.PAPER, this.t(p, "Ширина строки", "Line width", "Ширина рядка"),
                    "&7" + this.t(p, "сейчас: ", "now: ", "зараз: ") + "&f" + o.lineWidth,
                    lmb + "+50   " + rmb + "-50", many));
                inv.setItem(34, this.setting("e_opacity", org.bukkit.Material.GHAST_TEAR, this.t(p, "Прозрачность текста", "Text opacity", "Прозорість тексту"),
                    "&7" + this.t(p, "сейчас: ", "now: ", "зараз: ") + "&f" + Math.round(o.textOpacity / 2.55F) + "%",
                    lmb + this.t(p, "плотнее", "more solid", "щільніше") + "   " + rmb + this.t(p, "прозрачнее", "more see-through", "прозоріше"), many));
                break;
            }
            case BLOCK:
                inv.setItem(27, this.setting("e_block", org.bukkit.Material.NAME_TAG, this.t(p, "Блок по названию", "Block by id", "Блок за назвою"),
                    title, lmb + this.t(p, "ввести в чат", "type in chat", "ввести в чат"), many));
                inv.setItem(28, this.setting("e_brushapply", org.bukkit.Material.GRASS_BLOCK, this.t(p, "Сделать блоком для ЛКМ", "Use the LMB block", "Зробити блоком для ЛКМ"),
                    "&7" + this.t(p, "блок для ЛКМ: ", "LMB block: ", "блок для ЛКМ: ") + "&f" + (this.brushOf(p) == null ? "-" : DecorTools.shortBlock(this.brushOf(p))),
                    lmb + this.t(p, "заменить выбранные на него", "replace the selection with it", "замінити вибрані на нього"),
                    rmb + this.t(p, "наоборот: взять блок выбранного", "the other way: take the selected block", "навпаки: взяти блок вибраного"), many));
                break;
            case MODEL: {
                ru.sortix.parkourbeat.decor.model.BdeModel model = o.model();
                int parts = model == null ? 0 : model.parts.size();
                inv.setItem(27, this.setting("e_info", org.bukkit.Material.ARMOR_STAND, this.t(p, "Готовая модель", "Ready model", "Готова модель"),
                    title, "&7" + this.t(p, "частей: ", "parts: ", "частин: ") + "&f" + parts,
                    "&8" + this.t(p, "двигай, тяни и крути как один блок", "move, stretch and rotate it like one block", "рухай, тягни й крути як один блок")));
                if (model != null && !model.animations.isEmpty()) {
                    ru.sortix.parkourbeat.decor.model.BdeModel.Animation anim = model.animation(o.animation);
                    List<String> lore = new ArrayList<>();
                    lore.add("&7" + this.t(p, "сейчас: ", "now: ", "зараз: ") + "&f" + (anim == null ? this.t(p, "выключена", "off", "вимкнена") : anim.name));
                    for (ru.sortix.parkourbeat.decor.model.BdeModel.Animation a : model.animations) {
                        lore.add((anim == a ? "&e▸ " : "&8  ") + a.name + " &8" + DecorTools.fmt(a.duration / 20.0) + this.t(p, " с", " s", " с"));
                    }
                    lore.add(lmb + this.t(p, "следующая", "next", "наступна") + "   " + rmb + this.t(p, "выключить", "turn off", "вимкнути"));
                    inv.setItem(28, this.setting("e_anim", org.bukkit.Material.CLOCK, this.t(p, "Анимация", "Animation", "Анімація"), lore.toArray(new String[0])));
                    inv.setItem(29, this.setting("e_loop", org.bukkit.Material.REPEATER, this.t(p, "По кругу", "Loop", "По колу"),
                        this.onOff(p, o.animLoop), lmb + this.t(p, "переключить", "toggle", "перемкнути")));
                    inv.setItem(30, this.setting("e_restart", org.bukkit.Material.LEVER, this.t(p, "С начала", "Restart", "З початку"),
                        lmb + this.t(p, "запустить анимацию заново", "play the animation again", "запустити анімацію знову")));
                } else {
                    inv.setItem(28, this.setting("e_none", org.bukkit.Material.GRAY_DYE, "&7" + this.t(p, "Анимаций нет", "No animations", "Анімацій немає")));
                }
                break;
            }
            default:
                inv.setItem(27, this.setting("e_mob", org.bukkit.Material.ZOMBIE_HEAD, this.t(p, "Какой моб", "Which mob", "Який моб"),
                    title, lmb + this.t(p, "ввести в чат", "type in chat", "ввести в чат"), many));
                inv.setItem(28, this.setting("e_name", org.bukkit.Material.NAME_TAG, this.t(p, "Имя над головой", "Name above the head", "Ім'я над головою"),
                    "&7" + (o.name.isEmpty() ? this.t(p, "нет", "none", "немає") : o.name),
                    lmb + this.t(p, "ввести в чат (0: убрать)", "type in chat (0: remove)", "ввести в чат (0: прибрати)"), many));
                inv.setItem(29, this.setting("e_baby", org.bukkit.Material.EGG, this.t(p, "Детёныш", "Baby", "Дитинча"),
                    this.onOff(p, o.baby), lmb + this.t(p, "переключить", "toggle", "перемкнути"), many));
                break;
        }
        inv.setItem(35, this.setting("e_glow", org.bukkit.Material.GLOWSTONE_DUST, this.t(p, "Свечение при наведении", "Glow on hover", "Світіння при наведенні"),
            this.onOff(p, o.glowOnHover) + "  &7" + this.t(p, "цвет ", "color ", "колір ") + String.format("&#%06X■", o.glowColor & 0xFFFFFF),
            lmb + this.t(p, "переключить", "toggle", "перемкнути"), rmb + this.t(p, "следующий цвет", "next color", "наступний колір"), many));
        if (o.type == DecorObject.Type.TEXT) return;
        // Команды по клику - только админам: иначе строитель уровня мог бы заставить
        // игроков (или консоль) выполнить что угодно.
        inv.setItem(32, this.setting("e_reach", org.bukkit.Material.ENDER_EYE, this.t(p, "Дальность наведения", "Hover reach", "Дальність наведення"),
            "&7" + this.t(p, "сейчас: ", "now: ", "зараз: ") + "&f" + DecorTools.fmt(o.reach) + this.t(p, " блоков", " blocks", " блоків"),
            "&8" + this.t(p, "с какого расстояния светится и жмётся", "how far it glows and can be clicked", "з якої відстані світиться й натискається"),
            lmb + "+10   " + rmb + "-10", many));
        if (p.hasPermission(DecorTools.ADMIN_PERMISSION)) inv.setItem(33, this.setting("e_click", org.bukkit.Material.COMMAND_BLOCK, this.t(p, "Команда по клику", "Command on click", "Команда по кліку"),
            "&7" + this.t(p, "ЛКМ игрока: ", "player LMB: ", "ЛКМ гравця: ") + "&f" + (o.clickLeft.isEmpty() ? "-" : "/" + o.clickLeft),
            "&7" + this.t(p, "ПКМ игрока: ", "player RMB: ", "ПКМ гравця: ") + "&f" + (o.clickRight.isEmpty() ? "-" : "/" + o.clickRight),
            "&8" + this.t(p, "от лица игрока; console: в начале - от консоли", "as the player; console: prefix runs it as console", "від імені гравця; console: на початку - від консолі"),
            "&8" + this.t(p, "%player% - ник; одна команда работает на оба клика", "%player% is the name; one command works for both clicks", "%player% - нік; одна команда працює на обидва кліки"),
            lmb + this.t(p, "задать для ЛКМ", "set for LMB", "задати для ЛКМ") + "   " + rmb + this.t(p, "для ПКМ", "for RMB", "для ПКМ"), many));
        inv.setItem(34, this.setting("e_bright", org.bukkit.Material.SEA_LANTERN, this.t(p, "Всегда ярко", "Always bright", "Завжди яскраво"),
            this.onOff(p, o.fullBright), "&8" + this.t(p, "не темнеет в тени и ночью", "does not darken in shadow or at night", "не темнішає в тіні й уночі"),
            lmb + this.t(p, "переключить", "toggle", "перемкнути"), many));
    }

    @Nullable
    private String brushOf(@NonNull Player player) {
        State st = this.states.get(player.getUniqueId());
        return st == null ? null : st.brush;
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
        return -1;
    }

    /** Кнопка из нижнего ряда: меняет всех выбранных того же типа, что главный. */
    private void element(@NonNull Player player, @NonNull State st, @NonNull String id, boolean right) {
        List<DecorObject> all = this.selectedOrWarn(player);
        if (all == null) return;
        DecorObject o = all.get(all.size() - 1);
        List<DecorObject> same = new ArrayList<>();
        for (DecorObject x : all) if (x.type == o.type) same.add(x);
        World world = player.getWorld();
        Consumer<Consumer<DecorObject>> each = change -> {
            this.snapshot(st, world, same);
            for (DecorObject x : same) {
                change.accept(x);
                this.decor().update(world, x);
            }
            this.decor().sync(player);
            this.click(player, 1.5F);
            this.render(player);
        };
        switch (id) {
            case "e_text":
                this.ask(player, right ? this.t(player, "Новая строка:", "New line:", "Новий рядок:")
                    : this.t(player, "Текст (\\n: новая строка):", "Text (\\n: new line):", "Текст (\\n: новий рядок):"), input -> {
                    String value = input.replace("\\n", "\n");
                    this.snapshot(st, world, same);
                    for (DecorObject x : same) {
                        x.text = right && !x.text.isEmpty() ? x.text + "\n" + value : value;
                        this.decor().update(world, x);
                    }
                });
                break;
            case "e_bg":
                if (right) {
                    this.ask(player, "#AARRGGBB:", input -> {
                        int color = (int) Long.parseLong(input.replace("#", "").trim(), 16);
                        this.snapshot(st, world, same);
                        for (DecorObject x : same) {
                            x.background = color;
                            this.decor().update(world, x);
                        }
                    });
                } else {
                    int next = BACKGROUNDS[(Math.max(indexOf(BACKGROUNDS, o.background), -1) + 1) % BACKGROUNDS.length];
                    each.accept(x -> x.background = next);
                }
                break;
            case "e_shadow": {
                boolean v = !o.shadow;
                each.accept(x -> x.shadow = v);
                break;
            }
            case "e_see": {
                boolean v = !o.seeThrough;
                each.accept(x -> x.seeThrough = v);
                break;
            }
            case "e_align": {
                DecorObject.Align v = DecorObject.Align.values()[(o.align.ordinal() + 1) % DecorObject.Align.values().length];
                each.accept(x -> x.align = v);
                break;
            }
            case "e_bill": {
                DecorObject.Billboard v = DecorObject.Billboard.values()[(o.billboard.ordinal() + 1) % DecorObject.Billboard.values().length];
                each.accept(x -> x.billboard = v);
                break;
            }
            case "e_width": {
                int v = Math.max(50, Math.min(1000, o.lineWidth + (right ? -50 : 50)));
                each.accept(x -> x.lineWidth = v);
                break;
            }
            case "e_opacity": {
                int v = Math.max(26, Math.min(255, o.textOpacity + (right ? -51 : 51)));
                each.accept(x -> x.textOpacity = v);
                break;
            }
            case "e_block":
                this.ask(player, this.t(player, "Блок (например, oak_stairs[facing=east]):", "Block (e.g. oak_stairs[facing=east]):",
                    "Блок (наприклад, oak_stairs[facing=east]):"), input -> {
                    BlockData data = DecorPackets.blockData(input.trim().toLowerCase(Locale.ROOT));
                    if (data == null) throw new IllegalArgumentException(input);
                    this.snapshot(st, world, same);
                    for (DecorObject x : same) {
                        x.block = data.getAsString();
                        this.decor().update(world, x);
                    }
                });
                break;
            case "e_brushapply":
                if (right) {
                    st.brush = o.block;
                    this.click(player, 1.2F);
                    this.render(player);
                } else if (st.brush == null) {
                    Tr.msg(player, "&7Блока для ЛКМ ещё нет: ПКМ выбором по блоку мира.", "&7No LMB block yet: RMB a world block with Select.",
                        "&7Блоку для ЛКМ ще немає: ПКМ вибором по блоку світу.");
                } else {
                    String v = st.brush;
                    each.accept(x -> x.block = v);
                }
                break;
            case "e_mob":
                this.ask(player, this.t(player, "Моб (pig, zombie, acacia_boat...):", "Mob (pig, zombie, acacia_boat...):", "Моб (pig, zombie, acacia_boat...):"), input -> {
                    String mob = input.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "");
                    if (DecorPackets.mobType(mob) == null) throw new IllegalArgumentException(input);
                    this.snapshot(st, world, same);
                    for (DecorObject x : same) {
                        x.mob = mob;
                        this.decor().update(world, x);
                    }
                });
                break;
            case "e_name":
                this.ask(player, this.t(player, "Имя (0: убрать):", "Name (0: remove):", "Ім'я (0: прибрати):"), input -> {
                    String name = input.trim().equals("0") ? "" : input.trim();
                    this.snapshot(st, world, same);
                    for (DecorObject x : same) {
                        x.name = name;
                        this.decor().update(world, x);
                    }
                });
                break;
            case "e_baby": {
                boolean v = !o.baby;
                each.accept(x -> x.baby = v);
                break;
            }
            case "e_glow":
                if (right) {
                    int v = GLOW_COLORS[(Math.max(indexOf(GLOW_COLORS, o.glowColor & 0xFFFFFF), -1) + 1) % GLOW_COLORS.length];
                    each.accept(x -> {
                        x.glowColor = v;
                        x.glowOnHover = true;
                    });
                } else {
                    boolean v = !o.glowOnHover;
                    each.accept(x -> x.glowOnHover = v);
                }
                break;
            case "e_anim": {
                ru.sortix.parkourbeat.decor.model.BdeModel model = o.model();
                if (model == null || model.animations.isEmpty()) break;
                String next;
                if (right) {
                    next = "";
                } else {
                    int at = -1;
                    for (int i = 0; i < model.animations.size(); i++) if (model.animations.get(i).key.equals(o.animation)) at = i;
                    next = model.animations.get((at + 1) % model.animations.size()).key;
                }
                each.accept(x -> x.animation = next);
                break;
            }
            case "e_loop": {
                boolean v = !o.animLoop;
                each.accept(x -> x.animLoop = v);
                break;
            }
            case "e_restart":
                for (DecorObject x : same) this.decor().restartAnimation(x);
                this.decor().sync(player);
                this.click(player, 1.3F);
                break;
            case "e_reach": {
                float v = Math.max(5F, Math.min(128F, o.reach + (right ? -10F : 10F)));
                each.accept(x -> x.reach = v);
                break;
            }
            case "e_click":
                if (!player.hasPermission(DecorTools.ADMIN_PERMISSION)) break;
                this.ask(player, (right ? this.t(player, "Команда на ПКМ", "Command for RMB", "Команда на ПКМ") : this.t(player, "Команда на ЛКМ", "Command for LMB", "Команда на ЛКМ"))
                    + this.t(player, " (без /, 0: убрать, например: menu или console:give %player% diamond):",
                    " (no /, 0: remove, e.g. menu or console:give %player% diamond):",
                    " (без /, 0: прибрати, наприклад: menu або console:give %player% diamond):"), input -> {
                    String cmd = input.trim().equals("0") ? "" : input.trim().replaceFirst("^/", "");
                    this.snapshot(st, world, same);
                    for (DecorObject x : same) {
                        if (right) x.clickRight = cmd;
                        else x.clickLeft = cmd;
                        this.decor().update(world, x);
                    }
                });
                break;
            case "e_bright": {
                boolean v = !o.fullBright;
                each.accept(x -> x.fullBright = v);
                break;
            }
            default:
                break;
        }
    }

    @NonNull
    private ItemStack button(@NonNull Player player, @NonNull String id, @NonNull String icon, boolean selected,
                             int amount, @NonNull String name, @NonNull String... lore) {
        ItemStack stack = Icons.editor(icon, selected ? Icons.ButtonState.SELECTED : Icons.ButtonState.NORMAL);
        stack.setAmount(Math.max(1, amount));
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(PbText.item("&f" + name));
        List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(PbText.item(line));
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        meta.getPersistentDataContainer().set(this.key, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    @Nullable
    private String idOf(@Nullable ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(this.key, PersistentDataType.STRING);
    }

    @NonNull
    private String t(@NonNull Player player, @NonNull String ru, @NonNull String en, @NonNull String uk) {
        return Tr.t(player, ru, en, uk);
    }

    @NonNull
    private String modeName(@NonNull Player player, @NonNull Mode mode) {
        switch (mode) {
            case STRETCH:
                return this.t(player, "растягивание", "stretch", "розтягування");
            case SIZE:
                return this.t(player, "размер", "size", "розмір");
            case ROTATE:
                return this.t(player, "поворот", "rotate", "поворот");
            default:
                return this.t(player, "перемещение", "move", "переміщення");
        }
    }

    @NonNull
    private static String fmtAngle(float angle) {
        return DecorTools.fmt(angle) + "°";
    }

    // ================================================================ события

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerInteractEvent event) {
        Player player = event.getPlayer();
        State st = this.states.get(player.getUniqueId());
        if (st == null) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        boolean right = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
        boolean left = action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK;
        long now = System.currentTimeMillis();
        if (right) {
            // На блок клиент шлёт два пакета подряд (по блоку и «в воздух») - это один клик.
            if (now - st.lastRight < 100L) return;
            st.lastRight = now;
            this.press(player, st, this.idOf(player.getInventory().getItemInMainHand()), true);
        } else if (left) {
            this.left(player, st);
        }
    }

    /** ЛКМ в приключении по блоку не даёт события клика, только взмах рукой - ловим его. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        State st = this.states.get(event.getPlayer().getUniqueId());
        if (st == null) return;
        this.left(event.getPlayer(), st);
    }

    private void left(@NonNull Player player, @NonNull State st) {
        long now = System.currentTimeMillis();
        // Взмах бывает и после Q, и после ПКМ по двери и т.п. - это не ЛКМ.
        if (now - st.lastDrop < 200L || now - st.lastRight < 150L || now - st.lastLeft < 120L) return;
        st.lastLeft = now;
        this.press(player, st, this.idOf(player.getInventory().getItemInMainHand()), false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        State st = this.states.get(player.getUniqueId());
        if (st == null) return;
        event.setCancelled(true);
        st.lastDrop = System.currentTimeMillis();
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            if (!this.isActive(player)) return;
            this.render(player);
            this.openSettings(player);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        State st = this.states.get(player.getUniqueId());
        if (st == null) return;
        event.setCancelled(true);
        int n = MOVE_STEPS.length;
        st.step = player.isSneaking() ? (st.step + n - 1) % n : (st.step + 1) % n;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.3F, 1.2F);
        this.render(player);
        this.hud(player, st);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void on(@NonNull PlayerItemHeldEvent event) {
        State st = this.states.get(event.getPlayer().getUniqueId());
        if (st != null) this.plugin.getServer().getScheduler().runTask(this.plugin, () -> this.hud(event.getPlayer(), st));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        State st = this.states.get(player.getUniqueId());
        if (st == null) return;
        if (player.getGameMode() == GameMode.CREATIVE) {
            // Режим как-то остался, а игрок уже в креативе: не мешаем, выходим.
            this.plugin.getServer().getScheduler().runTask(this.plugin, () -> this.leave(player));
            return;
        }
        boolean own = event.getClickedInventory() instanceof PlayerInventory;
        if (!own && event.getClick() != ClickType.NUMBER_KEY && !event.isShiftClick()) return; // клики по меню - меню
        event.setCancelled(true);
        if (!own) return;
        String id = this.idOf(event.getCurrentItem());
        // Выбор ставит блоки и выбирает по прицелу - из открытого инвентаря это бессмысленно.
        if (id == null || id.equals("select") || event.getClick() == ClickType.DROP
            || event.getClick() == ClickType.CONTROL_DROP || event.getClick() == ClickType.NUMBER_KEY) return;
        boolean right = event.isRightClick();
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            if (this.isActive(player)) this.press(player, st, id, right);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player && this.isActive((Player) event.getWhoClicked())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player && this.isActive((Player) event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull EntityDamageEvent event) {
        if (event.getEntity() instanceof Player && this.isActive((Player) event.getEntity())) event.setCancelled(true);
    }

    /**
     * Кто-то сменил режим игры (команда /gamemode, другой плагин): дальше в режиме
     * редактора декора оставаться нельзя, иначе он глушит клики по инвентарю и
     * предметы из креатива «пропадают». Выходим, инвентарь возвращается.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void on(@NonNull org.bukkit.event.player.PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        State st = this.states.get(player.getUniqueId());
        if (st == null || this.switching || event.getNewGameMode() == GameMode.ADVENTURE) return;
        GameMode wanted = event.getNewGameMode();
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            if (!this.isActive(player)) return;
            State state = this.states.get(player.getUniqueId());
            if (state != null) state.gameMode = wanted;
            this.leave(player);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerQuitEvent event) {
        this.leave(event.getPlayer());
    }

    // ================================================================ действия

    private void press(@NonNull Player player, @NonNull State st, @Nullable String id, boolean right) {
        if (id == null) return;
        try {
            this.doPress(player, st, id, right);
        } catch (Exception e) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Decor editor button failed", e);
        }
    }

    private void doPress(@NonNull Player player, @NonNull State st, @NonNull String id, boolean right) {
        DecorManager decor = this.decor();
        World world = player.getWorld();
        boolean shift = player.isSneaking();
        if (id.startsWith("step")) {
            st.step = Integer.parseInt(id.substring(4));
            this.click(player, 1.4F);
            this.render(player);
            this.hud(player, st);
            return;
        }
        if (id.startsWith("e_")) {
            this.element(player, st, id, right);
            return;
        }
        if (id.length() == 2 && id.charAt(0) == 'd') {
            this.arrow(player, st, id.charAt(1) - '0', right);
            return;
        }
        switch (id) {
            case "select":
                this.select(player, st, right, shift);
                break;
            case "mode": {
                int n = Mode.values().length;
                st.mode = Mode.values()[(st.mode.ordinal() + (right ? 1 : n - 1)) % n];
                if (st.mode == Mode.STRETCH && this.stretchHinted.add(player.getUniqueId())) {
                    Tr.msg(player, "&fРастягивание: &eПКМ&f растягивает, &eЛКМ&f сжимает.",
                        "&fStretch: &eRMB&f stretches, &eLMB&f shrinks.",
                        "&fРозтягування: &eПКМ&f розтягує, &eЛКМ&f стискає.");
                }
                this.click(player, 1.6F);
                this.render(player);
                break;
            }
            case "exit":
                this.leave(player);
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5F, 1.0F);
                Tr.msg(player, "&fРедактор декора закрыт.", "&fDecor editor closed.", "&fРедактор декору закрито.");
                return;
            case "undo": {
                Runnable undo = st.undo.pollFirst();
                if (undo == null) {
                    Tr.msg(player, "&7Нечего отменять.", "&7Nothing to undo.", "&7Нічого скасовувати.");
                    return;
                }
                undo.run();
                decor.sync(player);
                decor.refreshHighlights(player);
                this.click(player, 0.9F);
                this.render(player);
                break;
            }
            case "copy":
                this.copySelection(player, st);
                break;
            case "delete": {
                List<DecorObject> selected = this.selectedOrWarn(player);
                if (selected == null) return;
                for (DecorObject o : selected) decor.remove(world, o);
                this.pushUndo(st, () -> {
                    for (DecorObject o : selected) {
                        decor.objects(world).add(o);
                        decor.update(world, o);
                    }
                });
                decor.sync(player);
                player.playSound(player.getLocation(), Sound.BLOCK_STONE_BREAK, 0.6F, 1.2F);
                Tr.msg(player, "&fУдалено: " + selected.size(), "&fDeleted: " + selected.size(), "&fВидалено: " + selected.size());
                this.render(player);
                break;
            }
            case "deselect":
                decor.select(player, null);
                decor.refreshHighlights(player);
                this.click(player, 1.0F);
                this.render(player);
                break;
            case "near": {
                Location at = player.getLocation();
                List<DecorObject> near = new ArrayList<>();
                for (DecorObject o : decor.objects(world)) {
                    if (o.builderOnly && !decor.isBuilder(player, world) && decor.levelOf(world) != null) continue;
                    double dx = o.x - at.getX(), dy = o.y - at.getY(), dz = o.z - at.getZ();
                    if (dx * dx + dy * dy + dz * dz <= 36.0D) near.add(o);
                }
                decor.selectAll(player, near);
                decor.refreshHighlights(player);
                this.render(player);
                this.click(player, 1.5F);
                Tr.msg(player, "&fВыбрано: " + near.size(), "&fSelected: " + near.size(), "&fВибрано: " + near.size());
                break;
            }
            case "here": {
                List<DecorObject> selected = this.selectedOrWarn(player);
                if (selected == null) return;
                DecorObject main = selected.get(selected.size() - 1);
                Location to = this.tools().target(player, main.type == DecorObject.Type.BLOCK);
                this.snapshot(st, world, selected);
                double dx = to.getX() - main.x, dy = to.getY() - main.y, dz = to.getZ() - main.z;
                for (DecorObject o : selected) {
                    o.x = round(o.x + dx);
                    o.y = round(o.y + dy);
                    o.z = round(o.z + dz);
                    decor.update(world, o);
                }
                decor.sync(player);
                this.click(player, 1.3F);
                break;
            }
            case "reset": {
                List<DecorObject> selected = this.selectedOrWarn(player);
                if (selected == null) return;
                this.snapshot(st, world, selected);
                for (DecorObject o : selected) {
                    o.yaw = o.pitch = o.roll = 0F;
                    o.scaleX = o.scaleY = o.scaleZ = 1F;
                    decor.update(world, o);
                }
                decor.sync(player);
                this.click(player, 1.0F);
                break;
            }
            case "settings":
                this.openSettings(player);
                break;
            case "oldholo": {
                int removed = right ? OldHolograms.removeNear(player, 5.0D) : OldHolograms.removeLooked(player);
                if (removed == 0) {
                    Tr.msg(player, right ? "&7Рядом старых голограмм нет." : "&7Не вижу её: наведись на подпись, потом открой инвентарь и нажми снова.",
                        right ? "&7No old holograms nearby." : "&7Can't see it: aim at the text, then open the inventory and click again.",
                        right ? "&7Поруч старих голограм немає." : "&7Не бачу її: наведися на підпис, потім відкрий інвентар і натисни знову.");
                } else {
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6F, 0.8F);
                    Tr.msg(player, "&fУдалено старых голограмм: " + removed, "&fOld holograms deleted: " + removed,
                        "&fВидалено старих голограм: " + removed);
                }
                break;
            }
            case "help":
                break;
            case "brush":
                this.ask(player, this.t(player, "Блок для ЛКМ (например, stone или oak_stairs[facing=east]):",
                    "Block for LMB (e.g. stone or oak_stairs[facing=east]):", "Блок для ЛКМ (наприклад, stone або oak_stairs[facing=east]):"), input -> {
                    BlockData data = DecorPackets.blockData(input.trim().toLowerCase(Locale.ROOT));
                    if (data == null) throw new IllegalArgumentException(input);
                    st.brush = data.getAsString();
                    Tr.msg(player, "&fЛКМ теперь ставит: &e" + DecorTools.shortBlock(st.brush),
                        "&fLMB now places: &e" + DecorTools.shortBlock(st.brush), "&fЛКМ тепер ставить: &e" + DecorTools.shortBlock(st.brush));
                });
                break;
            case "text":
                this.ask(player, this.t(player, "Текст голограммы (\\n: новая строка):", "Hologram text (\\n: new line):", "Текст голограми (\\n: новий рядок):"),
                    input -> this.created(st, world, this.tools().createText(player, input)));
                break;
            case "mob":
                this.ask(player, this.t(player, "Моб (pig, zombie, acacia_boat, minecart...):", "Mob (pig, zombie, acacia_boat, minecart...):",
                    "Моб (pig, zombie, acacia_boat, minecart...):"), input -> {
                    if (DecorPackets.mobType(input.trim()) == null) throw new IllegalArgumentException(input);
                    this.created(st, world, this.tools().createMob(player, input.trim(), null));
                });
                break;
            default:
                break;
        }
        this.hud(player, st);
    }

    private void select(@NonNull Player player, @NonNull State st, boolean right, boolean shift) {
        DecorManager decor = this.decor();
        World world = player.getWorld();
        if (!right) {
            if (shift) {
                this.copySelection(player, st);
                return;
            }
            if (st.brush == null) {
                Tr.msg(player, "&7Сначала выбери блок: ПКМ инструментом выбора по блоку в мире.",
                    "&7Pick a block first: RMB a world block with Select.",
                    "&7Спочатку вибери блок: ПКМ інструментом вибору по блоку у світі.");
                return;
            }
            Location at = this.tools().placeTarget(player);
            DecorObject o = new DecorObject(DecorObject.Type.BLOCK);
            o.x = at.getX();
            o.y = at.getY();
            o.z = at.getZ();
            o.block = st.brush;
            this.created(st, world, this.tools().place(player, o));
            this.render(player);
            return;
        }
        DecorObject looked = decor.lookedAt(player, REACH);
        if (looked != null) {
            if (shift) {
                boolean now = decor.toggleSelect(player, looked);
                this.click(player, now ? 1.7F : 1.1F);
            } else {
                decor.select(player, looked);
                this.click(player, 1.6F);
            }
            decor.refreshHighlights(player);
            this.render(player);
            return;
        }
        RayTraceResult hit = player.rayTraceBlocks(REACH);
        if (hit == null || hit.getHitBlock() == null) {
            if (!shift) {
                decor.select(player, null);
                decor.refreshHighlights(player);
                this.click(player, 1.0F);
                this.render(player);
            }
            return;
        }
        st.brush = hit.getHitBlock().getBlockData().getAsString();
        this.click(player, 1.2F);
        Tr.msg(player, "&fЛКМ теперь ставит: &e" + DecorTools.shortBlock(st.brush),
            "&fLMB now places: &e" + DecorTools.shortBlock(st.brush), "&fЛКМ тепер ставить: &e" + DecorTools.shortBlock(st.brush));
        this.render(player);
    }

    private void copySelection(@NonNull Player player, @NonNull State st) {
        List<DecorObject> selected = this.selectedOrWarn(player);
        if (selected == null) return;
        DecorManager decor = this.decor();
        World world = player.getWorld();
        List<DecorObject> copies = new ArrayList<>();
        for (DecorObject o : selected) copies.add(decor.add(world, o.copy()));
        decor.selectAll(player, copies);
        this.pushUndo(st, () -> {
            for (DecorObject c : copies) decor.remove(world, c);
        });
        decor.sync(player);
        decor.refreshHighlights(player);
        player.playSound(player.getLocation(), Sound.BLOCK_STONE_PLACE, 0.6F, 1.4F);
        Tr.msg(player, "&fКопия выбрана (" + copies.size() + "), она на том же месте: двигай стрелками.",
            "&fThe copy is selected (" + copies.size() + "), in the same spot: move it with the arrows.",
            "&fКопію вибрано (" + copies.size() + "), вона на тому ж місці: рухай стрілками.");
        this.render(player);
    }

    private void created(@NonNull State st, @NonNull World world, @NonNull DecorObject o) {
        this.pushUndo(st, () -> this.decor().remove(world, o));
    }

    // ================================================================ стрелки

    private void arrow(@NonNull Player player, @NonNull State st, int index, boolean right) {
        List<DecorObject> selected = this.selectedOrWarn(player);
        if (selected == null) return;
        DecorManager decor = this.decor();
        World world = player.getWorld();
        this.snapshot(st, world, selected);
        boolean ok;
        switch (st.mode) {
            case STRETCH:
                ok = this.size(player, selected, direction(player, index), right ? (float) MOVE_STEPS[st.step] : -(float) MOVE_STEPS[st.step]);
                break;
            case SIZE: {
                float step = right ? (float) MOVE_STEPS[st.step] : 1F / 16F;
                ok = this.scaleAll(player, selected, index == 0 ? step : -step);
                break;
            }
            case ROTATE:
                ok = this.rotate(selected, index, right ? ROTATE_STEPS[st.step] : 1F);
                break;
            default: {
                Vector dir = direction(player, index).multiply(right ? MOVE_STEPS[st.step] : 1.0D / 16);
                for (DecorObject o : selected) {
                    o.x = round(o.x + dir.getX());
                    o.y = round(o.y + dir.getY());
                    o.z = round(o.z + dir.getZ());
                }
                ok = true;
                break;
            }
        }
        if (!ok) {
            st.undo.pollFirst();
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4F, 0.8F);
            return;
        }
        for (DecorObject o : selected) decor.update(world, o);
        decor.sync(player);
        this.click(player, right ? 1.8F : 1.4F);
        this.hud(player, st);
    }

    /** Сторона кнопки от взгляда игрока: вверх, вниз, влево, вправо, от себя, к себе. */
    @NonNull
    private static Vector direction(@NonNull Player player, int index) {
        Vector dir = player.getLocation().getDirection();
        Vector fwd = Math.abs(dir.getX()) > Math.abs(dir.getZ())
            ? new Vector(Math.signum(dir.getX()), 0, 0)
            : new Vector(0, 0, dir.getZ() < 0 ? -1 : 1);
        Vector rightSide = new Vector(-fwd.getZ(), 0, fwd.getX());
        switch (index) {
            case 0: return new Vector(0, 1, 0);
            case 1: return new Vector(0, -1, 0);
            case 2: return rightSide.multiply(-1);
            case 3: return rightSide;
            case 4: return fwd;
            default: return fwd.multiply(-1);
        }
    }

    /**
     * Растянуть (delta &gt; 0) или сжать выбранное как одно целое: сторона в направлении
     * {@code dir} едет на delta, противоположная стоит на месте.
     */
    private boolean size(@NonNull Player player, @NonNull List<DecorObject> selected, @NonNull Vector dir, float delta) {
        int axis = Math.abs(dir.getX()) > 0.5 ? 0 : Math.abs(dir.getY()) > 0.5 ? 1 : 2;
        int sign = (axis == 0 ? dir.getX() : axis == 1 ? dir.getY() : dir.getZ()) > 0 ? 1 : -1;
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (DecorObject o : selected) {
            double[] box = DecorMath.box(o);
            min = Math.min(min, box[axis]);
            max = Math.max(max, box[axis + 3]);
        }
        double length = max - min;
        if (length < 1.0E-4) return false;
        double factor = (length + delta) / length;
        if (factor <= 0) return false;
        // проверить, что никто не станет слишком маленьким или большим
        for (DecorObject o : selected) {
            float s = (o.type == DecorObject.Type.MOB ? o.scaleY : scaleOn(o, axis)) * (float) factor;
            float lo = o.type == DecorObject.Type.MOB ? MOB_MIN : MIN_SCALE;
            float hi = o.type == DecorObject.Type.MOB ? MOB_MAX : MAX_SCALE;
            if (s < lo - 1.0E-6 || s > hi + 1.0E-6) {
                Tr.msg(player, delta < 0 ? "&7Меньше уже нельзя." : "&7Больше уже нельзя.",
                    delta < 0 ? "&7Can't get any smaller." : "&7Can't get any bigger.",
                    delta < 0 ? "&7Менше вже не можна." : "&7Більше вже не можна.");
                return false;
            }
        }
        double anchor = sign > 0 ? min : max;
        for (DecorObject o : selected) {
            double c = axis == 0 ? o.x : axis == 1 ? o.y : o.z;
            double moved = round(anchor + (c - anchor) * factor);
            if (axis == 0) o.x = moved;
            else if (axis == 1) o.y = moved;
            else o.z = moved;
            if (o.type == DecorObject.Type.MOB) {
                // мобы растут только целиком (атрибут scale)
                o.scaleX = o.scaleY = o.scaleZ = roundScale(o.scaleY * (float) factor);
                continue;
            }
            int local = localAxis(o, axis);
            if (local == 0) o.scaleX = roundScale(o.scaleX * (float) factor);
            else if (local == 1) o.scaleY = roundScale(o.scaleY * (float) factor);
            else o.scaleZ = roundScale(o.scaleZ * (float) factor);
        }
        return true;
    }

    /** Больше или меньше во все стороны: самая длинная сторона выбранного меняется на delta. */
    private boolean scaleAll(@NonNull Player player, @NonNull List<DecorObject> selected, float delta) {
        double[] min = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] max = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (DecorObject o : selected) {
            double[] box = DecorMath.box(o);
            for (int a = 0; a < 3; a++) {
                min[a] = Math.min(min[a], box[a]);
                max[a] = Math.max(max[a], box[a + 3]);
            }
        }
        double longest = Math.max(max[0] - min[0], Math.max(max[1] - min[1], max[2] - min[2]));
        if (longest < 1.0E-4) return false;
        double factor = (longest + delta) / longest;
        if (factor <= 0) return false;
        for (DecorObject o : selected) {
            float smallest = Math.min(o.scaleX, Math.min(o.scaleY, o.scaleZ)) * (float) factor;
            float largest = Math.max(o.scaleX, Math.max(o.scaleY, o.scaleZ)) * (float) factor;
            float lo = o.type == DecorObject.Type.MOB ? MOB_MIN : MIN_SCALE;
            float hi = o.type == DecorObject.Type.MOB ? MOB_MAX : MAX_SCALE;
            if (smallest < lo - 1.0E-6 || largest > hi + 1.0E-6) {
                Tr.msg(player, delta < 0 ? "&7Меньше уже нельзя." : "&7Больше уже нельзя.",
                    delta < 0 ? "&7Can't get any smaller." : "&7Can't get any bigger.",
                    delta < 0 ? "&7Менше вже не можна." : "&7Більше вже не можна.");
                return false;
            }
        }
        double cx = (min[0] + max[0]) / 2, cy = (min[1] + max[1]) / 2, cz = (min[2] + max[2]) / 2;
        for (DecorObject o : selected) {
            o.x = round(cx + (o.x - cx) * factor);
            o.y = round(cy + (o.y - cy) * factor);
            o.z = round(cz + (o.z - cz) * factor);
            o.scaleX = roundScale(o.scaleX * (float) factor);
            o.scaleY = roundScale(o.scaleY * (float) factor);
            o.scaleZ = roundScale(o.scaleZ * (float) factor);
        }
        return true;
    }

    /** Своя ось объекта, которая после поворота ближе всего к мировой оси. */
    private static int localAxis(@NonNull DecorObject o, int worldAxis) {
        float[] q = DecorMath.quaternion(o.yaw, o.pitch, o.roll);
        int best = worldAxis;
        double bestDot = -1;
        for (int i = 0; i < 3; i++) {
            float[] v = DecorMath.rotate(q, i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0);
            double dot = Math.abs(v[worldAxis]);
            if (dot > bestDot + 1.0E-6) {
                bestDot = dot;
                best = i;
            }
        }
        return best;
    }

    private static float scaleOn(@NonNull DecorObject o, int worldAxis) {
        int local = localAxis(o, worldAxis);
        return local == 0 ? o.scaleX : local == 1 ? o.scaleY : o.scaleZ;
    }

    /** Повернуть: 0/1 вокруг вертикали (группа вокруг общего центра), 2/3 наклон, 4/5 крен. */
    private boolean rotate(@NonNull List<DecorObject> selected, int index, float step) {
        float angle = index % 2 == 0 ? -step : step;
        if (index < 2) {
            if (selected.size() > 1) {
                double cx = 0, cz = 0;
                for (DecorObject o : selected) {
                    cx += o.x;
                    cz += o.z;
                }
                cx /= selected.size();
                cz /= selected.size();
                double rad = Math.toRadians(angle);
                double cos = Math.cos(rad), sin = Math.sin(rad);
                for (DecorObject o : selected) {
                    double dx = o.x - cx, dz = o.z - cz;
                    o.x = round(cx + dx * cos - dz * sin);
                    o.z = round(cz + dx * sin + dz * cos);
                }
            }
            for (DecorObject o : selected) o.yaw = wrap(o.yaw + angle);
        } else if (index < 4) {
            // 2: вперёд = +наклон
            for (DecorObject o : selected) o.pitch = wrap(o.pitch - angle);
        } else {
            for (DecorObject o : selected) o.roll = wrap(o.roll + angle);
        }
        return true;
    }

    // ================================================================ помощники

    @Nullable
    private List<DecorObject> selectedOrWarn(@NonNull Player player) {
        List<DecorObject> selected = this.decor().getSelected(player);
        if (selected.isEmpty()) {
            Tr.msg(player, "&7Сначала выбери объект: инструмент выбора (слот 1), ПКМ по блоку декора.",
                "&7Select something first: Select (slot 1), RMB on a decor block.",
                "&7Спочатку вибери об'єкт: інструмент вибору (слот 1), ПКМ по блоку декору.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4F, 0.8F);
            return null;
        }
        return selected;
    }

    private void snapshot(@NonNull State st, @NonNull World world, @NonNull List<DecorObject> objects) {
        List<DecorObject> refs = new ArrayList<>(objects);
        Map<DecorObject, DecorObject> before = new HashMap<>();
        for (DecorObject o : refs) before.put(o, o.copy());
        this.pushUndo(st, () -> {
            for (DecorObject o : refs) {
                o.assign(before.get(o));
                this.decor().update(world, o);
            }
        });
    }

    private void pushUndo(@NonNull State st, @NonNull Runnable undo) {
        st.undo.addFirst(undo);
        while (st.undo.size() > UNDO_LIMIT) st.undo.pollLast();
    }

    private void openSettings(@NonNull Player player) {
        DecorObject selected = this.decor().getSelection(player);
        if (selected == null) {
            this.selectedOrWarn(player);
            return;
        }
        new DecorObjectMenu(this.plugin, player, selected).open(player);
    }

    private void ask(@NonNull Player player, @NonNull String prompt, @NonNull Consumer<String> apply) {
        player.closeInventory();
        PlayersInputManager input = this.plugin.get(PlayersInputManager.class);
        if (input.isInputRequested(player)) return;
        player.sendMessage(PbText.of("<i:cube> &f" + prompt + " &8("
            + this.t(player, "отмена: подожди 30 с", "wait 30 s to cancel", "скасувати: зачекай 30 с") + ")"));
        input.requestChatInput(player, 20 * 30).thenAccept(message -> {
            if (message == null) return;
            this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
                if (!this.isActive(player)) return;
                try {
                    apply.accept(message);
                    this.decor().sync(player);
                } catch (Exception e) {
                    Tr.msg(player, "&cНе получилось разобрать: &f" + message, "&cCouldn't parse: &f" + message,
                        "&cНе вдалося розібрати: &f" + message);
                }
                this.render(player);
            });
        });
    }

    private void click(@NonNull Player player, float pitch) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.3F, pitch);
    }

    private void hud(@NonNull Player player, @NonNull State st) {
        List<DecorObject> selected = this.decor().getSelected(player);
        this.hint(player, st, !selected.isEmpty());
        StringBuilder line = new StringBuilder("&e").append(this.modeName(player, st.mode))
            .append("  &7").append(this.t(player, "шаг ", "step ", "крок ")).append("&f")
            .append(st.mode == Mode.ROTATE ? fmtAngle(ROTATE_STEPS[st.step]) : STEP_NAMES[st.step]).append("  &8| ");
        if (selected.isEmpty()) {
            line.append("&7").append(this.t(player, "ничего не выбрано", "nothing selected", "нічого не вибрано"));
        } else if (selected.size() == 1) {
            DecorObject o = selected.get(0);
            line.append("&f").append(DecorTools.describe(player, o));
            if (st.mode == Mode.SIZE || st.mode == Mode.STRETCH) {
                line.append("  &8").append(DecorTools.fmt(o.scaleX)).append(" x ").append(DecorTools.fmt(o.scaleY))
                    .append(" x ").append(DecorTools.fmt(o.scaleZ));
            } else if (st.mode == Mode.ROTATE) {
                line.append("  &8").append(DecorTools.fmt(o.yaw)).append(" / ").append(DecorTools.fmt(o.pitch))
                    .append(" / ").append(DecorTools.fmt(o.roll));
            }
        } else {
            line.append("&f").append(this.t(player, "выбрано: ", "selected: ", "вибрано: ")).append(selected.size());
        }
        if (st.brush != null) {
            line.append("  &8| &7").append(this.t(player, "ЛКМ: ", "LMB: ", "ЛКМ: ")).append("&f").append(DecorTools.shortBlock(st.brush));
        }
        player.sendActionBar(PbText.of(line.toString()));
    }

    /** Подсказка в боссбаре: что можно сделать сейчас. */
    private void hint(@NonNull Player player, @NonNull State st, boolean selected) {
        if (st.hint != null && Boolean.valueOf(selected).equals(st.hintSelected)) return;
        String text = selected
            ? this.t(player, "Открыв инвентарь ты можешь редактировать выбранный элемент",
                "Open your inventory to edit the selected element",
                "Відкривши інвентар ти можеш редагувати вибраний елемент")
            : this.t(player, "Выбери элемент: ПКМ по блоку декора",
                "Select an element: RMB on a decor block",
                "Вибери елемент: ПКМ по блоку декору");
        Component name = Component.text(SmallCaps.convert(text.toUpperCase(Locale.ROOT)), NamedTextColor.WHITE);
        st.hintSelected = selected;
        if (st.hint == null) {
            st.hint = BossBar.bossBar(name, 1.0F, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
            player.showBossBar(st.hint);
        } else {
            st.hint.name(name);
        }
    }

    private static double round(double value) {
        return Math.round(value * 10000.0D) / 10000.0D;
    }

    private static float roundScale(float value) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, Math.round(value * 10000F) / 10000F));
    }

    private static float wrap(float angle) {
        float a = angle % 360F;
        if (a > 180F) a -= 360F;
        if (a <= -180F) a += 360F;
        return a;
    }

    @Override
    public void disable() {
        this.task.cancel();
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            try {
                this.leave(player);
            } catch (Exception ignored) {
            }
        }
        HandlerList.unregisterAll(this);
    }
}
