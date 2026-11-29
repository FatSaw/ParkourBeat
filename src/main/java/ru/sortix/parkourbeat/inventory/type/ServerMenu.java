package ru.sortix.parkourbeat.inventory.type;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.inventory.ParkourBeatInventory;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.rating.StatisticsManager;
import ru.sortix.parkourbeat.ui.Glyphs;
import ru.sortix.parkourbeat.ui.Icons;
import ru.sortix.parkourbeat.utils.lang.Lang;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * ГЛАВНОЕ МЕНЮ.
 * <p>
 * Фон - картинка из РП (menu_main), в том же стиле, что и список уровней: плоские
 * кнопки без скруглений. ВСЁ нарисовано на фоне - и плитки, и кнопки с иконками, а в
 * их слотах лежат прозрачные предметы: они дают описание, квадратную рамку при
 * наведении и ловят клик. Погашенная «Новый уровень» (ещё нельзя создавать)
 * накладывается в заголовке окна поверх фона.
 * <pre>
 *   [ ИГРАТЬ  4x2 ][ МОИ УРОВНИ   5x1 ]
 *   [            ][ НОВЫЙ УРОВЕНЬ 5x1 ]
 *   - - - - - - - - - - - - - - - - - -
 *   ПРОФИЛЬ  [стат][топ][записи][друзья][модиф][рейтинг]
 *   ПРОЧЕЕ   [настр][язык][музыка][обучение][как играть][команды]
 *   [X]                                              [AFK]
 * </pre>
 * Все тексты - те же ключи lang.yml, что и раньше.
 */
public class ServerMenu extends ParkourBeatInventory {
    public static final int TUTORIAL_LEVEL_ID = 267;

    private static final int[] PLAY_SLOTS = {0, 1, 2, 3, 9, 10, 11, 12};
    private static final int[] MINE_SLOTS = {4, 5, 6, 7, 8};
    private static final int[] NEW_SLOTS = {13, 14, 15, 16, 17};

    /** Верх рамок наведения (пиксели окна) - по кнопкам, нарисованным на фоне. */
    private static final int TILES_HOVER_Y = 15;
    private static final int NEW_HOVER_Y = 33;
    private static final int PROFILE_HOVER_Y = 70;
    private static final int OTHER_HOVER_Y = 88;
    private static final int BOTTOM_HOVER_Y = 106;

    public ServerMenu(@NonNull ParkourBeat plugin, String lang, @NonNull Player viewer) {
        super(plugin, 6, lang, title(lang, canCreate(plugin, viewer)));
        this.render(viewer);
    }

    private static boolean canCreate(@NonNull ParkourBeat plugin, @NonNull Player viewer) {
        return plugin.get(StatisticsManager.class).getDisplayRank(viewer.getUniqueId()) > 0;
    }

    /** Название меню уже на баннере фона - текста в заголовке нет. */
    @NonNull
    private static Component title(String lang, boolean canCreate) {
        List<Glyphs.TitleLabel> overlays = new ArrayList<>();
        if (!canCreate) {
            overlays.add(new Glyphs.TitleLabel(Glyphs.mainNewLocked(lang), Glyphs.MAIN_NEW_X, Glyphs.MAIN_NEW_WIDTH));
        }
        return Glyphs.menuTitle(Glyphs.menuMain(lang), null, overlays);
    }

    public static Component text(@NonNull String legacy) {
        return PbText.of(legacy).decoration(TextDecoration.ITALIC, false);
    }

    @NonNull
    private Component name(@NonNull Icons.Icon icon, @NonNull String key) {
        return icon.component().append(Component.text(" ")).append(Lang.item(this.lang, key));
    }

    /** Кнопка-иконка: сама нарисована на фоне, здесь - прозрачный предмет с описанием. */
    @NonNull
    private ItemStack button(@NonNull Icons.Icon icon, @NonNull String key) {
        return ItemUtils.modifyMeta(Icons.empty(), meta -> {
            meta.displayName(this.name(icon, key + ".name"));
            meta.lore(Lang.lore(this.lang, key + ".lore"));
        });
    }

    /** Поставить кнопку-иконку в слот с квадратной рамкой наведения по её клавише. */
    private void icon(int slot, int hoverY, int hoverH, @NonNull ItemStack item,
                      Consumer<ru.sortix.parkourbeat.inventory.event.ClickEvent> action) {
        int column = slot % 9;
        this.setItem(slot, Glyphs.withHoverAt(item, column, column, hoverY, hoverH), action);
    }

    /** Плитка из нескольких слотов: везде один предмет и рамка вокруг всей плитки при наведении. */
    private void fill(int[] slots, int c0, int c1, int hoverY, int hoverH, @NonNull ItemStack item,
                      Consumer<ru.sortix.parkourbeat.inventory.event.ClickEvent> action) {
        ItemStack framed = Glyphs.withHoverAt(item, c0, c1, hoverY, hoverH);
        for (int slot : slots) this.setItem(slot, framed, action);
    }

    private void render(@NonNull Player viewer) {
        // ---- большие плитки
        this.fill(PLAY_SLOTS, 0, 3, TILES_HOVER_Y, 38, ItemUtils.modifyMeta(Icons.empty(), meta -> {
            meta.displayName(this.name(Icons.Icon.PLAY, "inventory.servermenu.play.name"));
            meta.lore(Lang.lore(this.lang, "inventory.servermenu.play.lore"));
        }), event -> new LevelsListMenu(this.plugin, this.lang,
            LevelsListMenu.DisplayMode.RANKED, event.getPlayer(), event.getPlayer().getUniqueId()).open(event.getPlayer()));

        this.fill(MINE_SLOTS, 4, 8, TILES_HOVER_Y, 20, ItemUtils.modifyMeta(Icons.empty(), meta -> {
            meta.displayName(this.name(Icons.Icon.PENCIL, "inventory.servermenu.mylevels.name"));
            meta.lore(Lang.lore(this.lang, "inventory.servermenu.mylevels.lore"));
        }), event -> new LevelsListMenu(this.plugin, this.lang,
            LevelsListMenu.DisplayMode.SELF, event.getPlayer(), event.getPlayer().getUniqueId()).open(event.getPlayer()));

        boolean canCreate = canCreate(this.plugin, viewer);
        this.fill(NEW_SLOTS, 4, 8, NEW_HOVER_Y, 20, ItemUtils.modifyMeta(Icons.empty(), meta -> {
            meta.displayName(this.name(canCreate ? Icons.Icon.PLUS : Icons.Icon.LOCK, "inventory.servermenu.createlevel.name"));
            meta.lore(Lang.lore(this.lang, canCreate
                ? "inventory.servermenu.createlevel.lore"
                : "inventory.servermenu.createlevel.lore_locked"));
        }), event -> CreateLevelMenu.startCreating(this.plugin, event.getPlayer(), this.lang));

        // ---- ПРОФИЛЬ
        int r3 = 3 * 9 + 3;
        int h = 20;
        this.icon(r3, PROFILE_HOVER_Y, h, this.button(Icons.Icon.TROPHY, "inventory.servermenu.mystats"),
            event -> new PlayerStatisticsMenu(this.plugin, this.lang,
                event.getPlayer(), event.getPlayer().getUniqueId(), event.getPlayer().getName()).open(event.getPlayer()));
        this.icon(r3 + 1, PROFILE_HOVER_Y, h, this.button(Icons.Icon.GLOBE, "inventory.servermenu.globalstats"),
            event -> new GlobalStatisticsMenu(this.plugin, this.lang, event.getPlayer()).open(event.getPlayer()));
        this.icon(r3 + 2, PROFILE_HOVER_Y, h, this.button(Icons.Icon.REC, "inventory.servermenu.records"),
            event -> new RecordsMenu(this.plugin, this.lang, event.getPlayer()).open(event.getPlayer()));
        this.icon(r3 + 3, PROFILE_HOVER_Y, h, this.friendsItem(viewer),
            event -> new FriendsMenu(this.plugin, this.lang, event.getPlayer()).open(event.getPlayer()));
        this.icon(r3 + 4, PROFILE_HOVER_Y, h, this.button(Icons.Icon.GEAR, "inventory.servermenu.modifiers"),
            event -> new ModifiersMenu(this.plugin, this.lang, event.getPlayer()).open(event.getPlayer()));
        this.icon(r3 + 5, PROFILE_HOVER_Y, h, this.button(Icons.Icon.STAR, "inventory.servermenu.rating"), null);

        // ---- ПРОЧЕЕ
        int r4 = 4 * 9 + 3;
        this.icon(r4, OTHER_HOVER_Y, h, this.button(Icons.Icon.GEAR, "inventory.servermenu.settings"),
            event -> new SettingsMenu(this.plugin, this.lang, event.getPlayer()).open(event.getPlayer()));
        this.icon(r4 + 1, OTHER_HOVER_Y, h, ItemUtils.modifyMeta(Icons.empty(), meta -> {
            meta.displayName(this.name(Icons.Icon.GLOBE, "inventory.servermenu.language.name"));
            meta.lore(Lang.lore(this.lang, "inventory.servermenu.language.lore",
                "%language%", ru.sortix.parkourbeat.utils.lang.PlayerLang.displayName(this.lang)));
        }), event -> new LanguageMenu(this.plugin, this.lang, event.getPlayer()).open(event.getPlayer()));
        this.icon(r4 + 2, OTHER_HOVER_Y, h, this.button(Icons.Icon.MUSIC, "inventory.servermenu.music"), null);
        this.icon(r4 + 3, OTHER_HOVER_Y, h, this.button(Icons.Icon.BOOK, "inventory.servermenu.tutorial"),
            event -> this.startTutorial(event.getPlayer()));
        this.icon(r4 + 4, OTHER_HOVER_Y, h, this.button(Icons.Icon.INFO, "inventory.servermenu.howtoplay"), null);
        this.icon(r4 + 5, OTHER_HOVER_Y, h, this.button(Icons.Icon.CHAT, "inventory.servermenu.commands"), null);

        // ---- низ (клавиши на пиксель короче - до подвала зазор)
        this.icon(5 * 9, BOTTOM_HOVER_Y, 19, ItemUtils.modifyMeta(Icons.empty(), meta ->
                meta.displayName(ru.sortix.parkourbeat.utils.lang.LangOptions.inventory_regularitems_close.getComponent(this.lang))),
            event -> event.getPlayer().closeInventory());
        this.icon(5 * 9 + 8, BOTTOM_HOVER_Y, 19, this.button(Icons.Icon.CLOCK, "inventory.servermenu.afk"),
            event -> new AfkMenu(this.plugin, this.lang, event.getPlayer()).open(event.getPlayer()));
    }

    @NonNull
    private ItemStack friendsItem(@NonNull Player viewer) {
        return ItemUtils.modifyMeta(Icons.empty(), meta -> {
            int online = 0;
            int total = 0;
            int requests = 0;
            try {
                ru.sortix.parkourbeat.player.friends.FriendsManager friends =
                    this.plugin.get(ru.sortix.parkourbeat.player.friends.FriendsManager.class);
                online = friends.getOnlineFriendsCount(viewer.getUniqueId());
                total = friends.getProfile(viewer).getFriendsCount();
                requests = friends.getIncomingRequestsCount(viewer.getUniqueId());
            } catch (Exception ignored) {
            }

            meta.displayName(this.name(Icons.Icon.FRIEND, "inventory.servermenu.friends.name"));
            List<Component> lore = new ArrayList<>();
            lore.add(Component.empty());
            lore.add(Lang.item(this.lang, "inventory.servermenu.friends.online",
                "%online%", String.valueOf(online),
                "%total%", String.valueOf(total)));
            if (requests > 0) {
                lore.add(Lang.item(this.lang, "inventory.servermenu.friends.requests",
                    "%requests%", String.valueOf(requests)));
            }
            lore.addAll(Lang.lore(this.lang, "inventory.servermenu.friends.lore"));
            meta.lore(lore);
        });
    }

    private void startTutorial(@NonNull Player player) {
        player.closeInventory();

        ru.sortix.parkourbeat.levels.settings.GameSettings tutorial = null;
        for (ru.sortix.parkourbeat.levels.settings.GameSettings settings
            : this.plugin.get(ru.sortix.parkourbeat.levels.LevelsManager.class).getAvailableLevelsSettings()) {
            if (settings.getUniqueNumber() != TUTORIAL_LEVEL_ID) continue;
            tutorial = settings;
            break;
        }

        if (tutorial == null) {
            player.sendMessage(Lang.text(this.lang, "inventory.servermenu.tutorial.unavailable"));
            return;
        }

        // Туториал включится сам при входе на этот уровень - отдельного запуска не нужно.
        LevelsListMenu.startPlaying(this.plugin, player, tutorial);
    }
}
