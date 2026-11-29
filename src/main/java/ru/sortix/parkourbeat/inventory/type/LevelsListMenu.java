package ru.sortix.parkourbeat.inventory.type;

import ru.sortix.parkourbeat.utils.lang.PlayerLang;

import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.ActivityManager;
import ru.sortix.parkourbeat.activity.UserActivity;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.activity.type.PlayActivity;
import ru.sortix.parkourbeat.constant.PermissionConstants;
import ru.sortix.parkourbeat.inventory.Heads;
import ru.sortix.parkourbeat.inventory.PaginatedMenu;
import ru.sortix.parkourbeat.inventory.UIHeads;
import ru.sortix.parkourbeat.inventory.event.ClickEvent;
import ru.sortix.parkourbeat.inventory.type.moderation.ModeratorConfirmationMenu;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.levels.LevelDifficulty;
import ru.sortix.parkourbeat.levels.LevelsManager;
import ru.sortix.parkourbeat.levels.ModerationStatus;
import ru.sortix.parkourbeat.levels.settings.GameSettings;
import ru.sortix.parkourbeat.utils.lang.Lang;
import ru.sortix.parkourbeat.utils.lang.LangOptions;
import ru.sortix.parkourbeat.utils.lang.LangOptions.Placeholders;
import ru.sortix.parkourbeat.world.TeleportUtils;
import ru.sortix.parkourbeat.ui.Icons;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Predicate;

import ru.sortix.parkourbeat.utils.text.PbText;
public class LevelsListMenu extends PaginatedMenu<ParkourBeat, GameSettings> {
    private final @NonNull DisplayMode displayMode;
    private final @NonNull Player viewer;
    private final @NonNull UUID ownerId;
    private final boolean displayTechInfo;

    private SortMode sortMode = SortMode.DIFFICULTY_ASC;

    /** Показывать только 2D-уровни. */
    private boolean onlyTwoD = false;
    /**
     * Какие уровни показывать: вкладки режимов сверху. В общем списке по умолчанию -
     * обычные 3D; в своих уровнях и на модерации - null, то есть все режимы.
     */
    private @Nullable ru.sortix.parkourbeat.twod.LevelMode modeFilter = ru.sortix.parkourbeat.twod.LevelMode.THREE_D;

    /**
     * Показывать только дуэльные карты. Включается из {@code /duel}: там список нужен
     * сразу отфильтрованным, обычные уровни в нём не нужны вовсе.
     */
    private boolean onlyDuel = false;

    public void setOnlyDuel(boolean onlyDuel) {
        this.onlyDuel = onlyDuel;
        if (onlyDuel) this.modeFilter = ru.sortix.parkourbeat.twod.LevelMode.DUEL;
        this.updateAllItems();
    }

    public enum SortMode {
        DIFFICULTY_ASC("difficulty_asc"),
        DIFFICULTY_DESC("difficulty_desc"),
        POPULAR("popular"),
        DATE_NEWEST("date_newest"),
        /** По средней оценке (звёздам), при равенстве - у кого больше оценок. */
        TOP_RATED("top_rated");

        private final @NonNull String langKey;

        SortMode(@NonNull String langKey) {
            this.langKey = langKey;
        }

        @NonNull
        public String getDisplayName(String locale) {
            return Lang.raw(locale, "inventory.levellist.sort." + this.langKey);
        }

        public SortMode next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /**
     * РАСКЛАДКА ПОД ФОН menu_levels2 (РП). Номера - сырые слоты окна:
     * <pre>
     *   0 [X]   1..4 «Создать» (тонкая полоска)   5..8 «Мои уровни» (тонкая полоска)
     *   11..15 [3D][2D][КОП][ДУЭЛЬ][360] - вкладки режимов
     *   19..25, 28..34, 37..43 - витрина 7x3 (ряды 2-4)
     *   47 [<]  48..50 «2/5»  51 [>]                                         (ряд 5)
     *   --- ниже - на месте инвентаря игрока (BottomPanelPackets) ---
     *   54..56 «Лучшие»  57..59 «Все»  60..62 «Новые» - вкладки по три слота
     *   ряд 63..71 пустой - там подпись «СЛОЖНОСТЬ»
     *   74..78 - клавиши сложностей
     *   83..87 - широкая кнопка порядка «От лёгких / От сложных»
     * </pre>
     * Всё нарисовано на фоне (заголовке окна), кнопки здесь - прозрачные предметы с
     * подсказкой и рамкой наведения. Состояния (что нажато, номер страницы, подписи
     * полосок) накладываются в заголовке поверх фона, см. {@link #currentTitle()}.
     */
    private static final int[] CONTENT_SLOTS = {
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34,
        37, 38, 39, 40, 41, 42, 43
    };

    private static final int CLOSE_SLOT = 0;
    private static final int BAR_LEFT_FIRST = 1;
    private static final int BAR_RIGHT_FIRST = 5;
    private static final int BARS_HOVER_Y = 17;
    private static final int BARS_HOVER_H = 18;

    private static final int MODES_COLUMN = 2;
    private static final int MODES_FIRST_SLOT = 9 + MODES_COLUMN;
    private static final int MODES_HOVER_Y = 35;
    private static final int MODES_HOVER_H = 18;
    private static final ru.sortix.parkourbeat.twod.LevelMode[] MODES = {
        ru.sortix.parkourbeat.twod.LevelMode.THREE_D, ru.sortix.parkourbeat.twod.LevelMode.TWO_D,
        ru.sortix.parkourbeat.twod.LevelMode.DIGGER, ru.sortix.parkourbeat.twod.LevelMode.DUEL,
        ru.sortix.parkourbeat.twod.LevelMode.THREE_SIXTY};

    private static final int PAGE_PREV_COLUMN = 2;
    private static final int PAGE_NEXT_COLUMN = 6;
    private static final int PAGE_PREV_SLOT = 5 * 9 + PAGE_PREV_COLUMN;
    private static final int PAGE_FIRST_SLOT = 5 * 9 + 3;
    private static final int PAGE_NEXT_SLOT = 5 * 9 + PAGE_NEXT_COLUMN;
    private static final int PAGER_HOVER_Y = 107;
    private static final int PAGER_HOVER_H = 18;

    /** Вкладки слева направо: по оценкам, все уровни (прежний порядок), новые. */
    private static final int TAB_BEST = 0;
    private static final int TAB_ALL = 1;
    private static final int TAB_NEW = 2;
    private static final int TABS_FIRST_SLOT = 6 * 9;
    private static final int TABS_HOVER_Y = 138;
    private static final int TABS_HOVER_H = 18;

    /** Клавиши сложностей - колонки 2..6 третьего ряда инвентаря. */
    private static final int KEYS_COLUMN = 2;
    private static final int KEYS_FIRST_SLOT = 8 * 9 + KEYS_COLUMN;

    /** Широкая кнопка порядка - колонки 2..6 хотбара. */
    private static final int ORDER_FIRST_SLOT = 9 * 9 + 2;
    private static final int ORDER_HOVER_Y = 196;
    private static final int ORDER_HOVER_H = 18;

    /**
     * Выключенные сложности. Как у фильтров на других серверах: по умолчанию включены
     * все, клик по клавише выключает сложность (и снова включает).
     */
    private final java.util.EnumSet<LevelDifficulty> disabledDifficulties = java.util.EnumSet.noneOf(LevelDifficulty.class);
    /** Порядок во вкладке «Все»: false - от лёгких к сложным (как раньше), true - наоборот. */
    private boolean hardFirst = false;

    private static final LevelDifficulty[] FILTER_DIFFICULTIES = {LevelDifficulty.EASY, LevelDifficulty.NORMAL,
        LevelDifficulty.HARD, LevelDifficulty.EXPERT, LevelDifficulty.EXPERT_PLUS};

    /**
     * Заголовок окна - это и есть фон меню. Надписи «Список карт» больше нет: название
     * меню и так стоит на баннере сверху.
     * <p>
     * Всё, что меняется от состояния, накладывается здесь же поверх фона: подписи
     * полосок, вдавленные вкладки, погашенные стрелки, номер страницы, вдавленные
     * клавиши выключенных сложностей и подпись кнопки порядка.
     *
     * @param mode номер выбранной вкладки режима в {@link #MODES} или -1 (все режимы)
     */
    @NonNull
    private static net.kyori.adventure.text.Component title(String lang, int leftBar, int rightBar, int mode,
                                                            int page, int pages, int tab,
                                                            @NonNull java.util.Set<LevelDifficulty> disabled,
                                                            boolean hardFirst) {
        List<ru.sortix.parkourbeat.ui.Glyphs.TitleLabel> overlays = new ArrayList<>();
        overlays.add(new ru.sortix.parkourbeat.ui.Glyphs.TitleLabel(ru.sortix.parkourbeat.ui.Glyphs.levelsBarLabel(lang, leftBar), ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_X[0], ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_WIDTH));
        overlays.add(new ru.sortix.parkourbeat.ui.Glyphs.TitleLabel(ru.sortix.parkourbeat.ui.Glyphs.levelsBarLabel(lang, rightBar), ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_X[1], ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_WIDTH));
        if (mode >= 0) {
            overlays.add(new ru.sortix.parkourbeat.ui.Glyphs.TitleLabel(ru.sortix.parkourbeat.ui.Glyphs.levelsModePressed(mode), 7 + 18 * (MODES_COLUMN + mode), ru.sortix.parkourbeat.ui.Glyphs.LEVELS_MODE_WIDTH));
        }
        if (page <= 1) {
            overlays.add(new ru.sortix.parkourbeat.ui.Glyphs.TitleLabel(ru.sortix.parkourbeat.ui.Glyphs.LEVELS_PAGER_PREV_OFF, ru.sortix.parkourbeat.ui.Glyphs.LEVELS_PAGER_PREV_X, ru.sortix.parkourbeat.ui.Glyphs.LEVELS_PAGER_WIDTH));
        }
        if (page >= pages) {
            overlays.add(new ru.sortix.parkourbeat.ui.Glyphs.TitleLabel(ru.sortix.parkourbeat.ui.Glyphs.LEVELS_PAGER_NEXT_OFF, ru.sortix.parkourbeat.ui.Glyphs.LEVELS_PAGER_NEXT_X, ru.sortix.parkourbeat.ui.Glyphs.LEVELS_PAGER_WIDTH));
        }
        overlays.add(ru.sortix.parkourbeat.ui.Glyphs.levelsPageText(page, pages));
        overlays.add(new ru.sortix.parkourbeat.ui.Glyphs.TitleLabel(ru.sortix.parkourbeat.ui.Glyphs.levelsTabPressed(lang, tab), ru.sortix.parkourbeat.ui.Glyphs.LEVELS_TAB_X[tab], ru.sortix.parkourbeat.ui.Glyphs.LEVELS_TAB_WIDTH));
        for (int i = 0; i < FILTER_DIFFICULTIES.length; i++) {
            if (!disabled.contains(FILTER_DIFFICULTIES[i])) continue;
            overlays.add(new ru.sortix.parkourbeat.ui.Glyphs.TitleLabel(ru.sortix.parkourbeat.ui.Glyphs.LEVELS_KEY_DOWN, ru.sortix.parkourbeat.ui.Glyphs.levelsKeyX(KEYS_COLUMN + i), ru.sortix.parkourbeat.ui.Glyphs.LEVELS_KEY_WIDTH));
        }
        overlays.add(new ru.sortix.parkourbeat.ui.Glyphs.TitleLabel(ru.sortix.parkourbeat.ui.Glyphs.levelsOrderLabel(lang, hardFirst), ru.sortix.parkourbeat.ui.Glyphs.LEVELS_ORDER_LABEL_X, ru.sortix.parkourbeat.ui.Glyphs.LEVELS_ORDER_LABEL_WIDTH));
        return ru.sortix.parkourbeat.ui.Glyphs.menuTitle(ru.sortix.parkourbeat.ui.Glyphs.menuLevels2(lang), null, overlays);
    }

    /** Подписи полосок сверху для режима списка (без счётчиков - для первого заголовка). */
    private static int[] barLabels(@NonNull DisplayMode mode, boolean resetsPending) {
        return switch (mode) {
            case RANKED, UNRANKED -> new int[]{ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_CREATE, ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_MY};
            case SELF -> new int[]{ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_CREATE, ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_ALL};
            case MODERATION -> new int[]{ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_FEEDBACK,
                resetsPending ? ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_RESETS_PENDING : ru.sortix.parkourbeat.ui.Glyphs.LEVELS_BAR_RESETS};
        };
    }

    private static boolean hasModeTabsSelectedByDefault(@NonNull DisplayMode mode) {
        return mode == DisplayMode.RANKED || mode == DisplayMode.UNRANKED;
    }

    @NonNull
    private static net.kyori.adventure.text.Component initialTitle(@NonNull ParkourBeat plugin, String lang,
                                                                   @NonNull DisplayMode displayMode, @NonNull UUID ownerId) {
        // Заголовок первого открытия сразу верный (сколько страниц, есть ли заявки):
        // менять его потом - это лишний пакет открытия окна.
        boolean pending = displayMode == DisplayMode.MODERATION
            && plugin.get(ru.sortix.parkourbeat.stats.StatResetRequestManager.class).getPendingCount() > 0;
        int[] bars = barLabels(displayMode, pending);
        ru.sortix.parkourbeat.twod.LevelMode mode = defaultModeFilter(displayMode);
        int count = filterLevels(plugin, displayMode, ownerId, mode, java.util.Set.of()).size();
        int pages = Math.max(1, (count - 1) / CONTENT_SLOTS.length + 1);
        return title(lang, bars[0], bars[1], modeIndex(mode), 1, pages, TAB_ALL, java.util.Set.of(), false);
    }

    @Nullable
    private static ru.sortix.parkourbeat.twod.LevelMode defaultModeFilter(@NonNull DisplayMode displayMode) {
        return hasModeTabsSelectedByDefault(displayMode) ? ru.sortix.parkourbeat.twod.LevelMode.THREE_D : null;
    }

    /** Уровни для списка без сортировки: режим списка, вкладка режима, выключенные сложности. */
    @NonNull
    private static List<GameSettings> filterLevels(@NonNull ParkourBeat plugin, @NonNull DisplayMode displayMode,
                                                   @NonNull UUID ownerId,
                                                   @Nullable ru.sortix.parkourbeat.twod.LevelMode mode,
                                                   @NonNull java.util.Set<LevelDifficulty> disabled) {
        Predicate<GameSettings> removeIf = switch (displayMode) {
            case MODERATION -> gs -> gs.getModerationStatus() != ModerationStatus.ON_MODERATION;
            case UNRANKED -> gs -> !gs.isPublicVisible();
            case RANKED -> gs -> !gs.isPublicVisible();
            case SELF -> gs -> !gs.canEdit(ownerId);
        };
        List<GameSettings> settings = new ArrayList<>(plugin.get(LevelsManager.class).getAvailableLevelsSettings());
        settings.removeIf(removeIf);
        // Вкладка режима (3D / 2D / Копатель / Дуэль / 360); null - все режимы.
        if (mode != null) settings.removeIf(gs -> gs.getLevelMode() != mode);
        if (!disabled.isEmpty()) settings.removeIf(gs -> disabled.contains(gs.getDifficulty()));
        return settings;
    }

    private static int modeIndex(@Nullable ru.sortix.parkourbeat.twod.LevelMode mode) {
        for (int i = 0; i < MODES.length; i++) {
            if (MODES[i] == mode) return i;
        }
        return -1;
    }

    private static int tabOf(@NonNull SortMode mode) {
        return switch (mode) {
            case TOP_RATED -> TAB_BEST;
            case DATE_NEWEST -> TAB_NEW;
            default -> TAB_ALL;
        };
    }

    private int pendingResets() {
        return this.plugin.get(ru.sortix.parkourbeat.stats.StatResetRequestManager.class).getPendingCount();
    }

    @NonNull
    private net.kyori.adventure.text.Component currentTitle() {
        int[] bars = barLabels(this.displayMode, this.displayMode == DisplayMode.MODERATION && this.pendingResets() > 0);
        int pages = Math.max(1, this.getMaxPageNumber());
        int page = Math.max(1, Math.min(pages, this.getCurrentPageNumber()));
        return title(this.lang, bars[0], bars[1], modeIndex(this.modeFilter), page, pages,
            tabOf(this.sortMode), this.disabledDifficulties, this.hardFirst);
    }

    /** Перерисовать всё, что нарисовано в заголовке. */
    private void refreshTitle() {
        this.updateTitle(this.currentTitle());
    }

    @Override
    protected boolean usesBottomPanel() {
        return true;
    }

    @NonNull
    private String t(@NonNull String ruText, @NonNull String enText, @NonNull String ukText) {
        int set = ru.sortix.parkourbeat.ui.Glyphs.localeSet(this.lang);
        return set == 1 ? enText : set == 2 ? ukText : ruText;
    }

    public LevelsListMenu(@NonNull ParkourBeat plugin, String lang, @NonNull DisplayMode displayMode, @NonNull Player viewer, @NonNull UUID ownerId) {
        super(plugin, 6, lang, initialTitle(plugin, lang, displayMode, ownerId), CONTENT_SLOTS);
        // В своих уровнях и на модерации по умолчанию видны все режимы сразу.
        this.modeFilter = defaultModeFilter(displayMode);
        this.displayMode = displayMode;
        this.viewer = viewer;
        this.ownerId = ownerId;
        this.displayTechInfo = viewer.hasPermission(PermissionConstants.VIEW_TECH_LEVELS_INFO);
        this.updateAllItems();
    }

    @Override
    @NonNull
    protected Collection<GameSettings> getAllItems() {
        List<GameSettings> settings = filterLevels(this.plugin, this.displayMode, this.ownerId,
            this.modeFilter, this.disabledDifficulties);

        settings.sort((a, b) -> {
            switch (this.sortMode) {
                case POPULAR:
                    // Популярность считаем по числу оценок: это единственная величина,
                    // которая растёт только от живых прохождений.
                    int popular = Integer.compare(b.getPlayerRatings().size(), a.getPlayerRatings().size());
                    if (popular != 0) return popular;
                    return Long.compare(b.getCreatedAtMills(), a.getCreatedAtMills());
                case DIFFICULTY_ASC:
                    if (a.getDifficulty() == LevelDifficulty.N_A && b.getDifficulty() != LevelDifficulty.N_A) return 1;
                    if (a.getDifficulty() != LevelDifficulty.N_A && b.getDifficulty() == LevelDifficulty.N_A) return -1;
                    int diffAsc = a.getDifficulty().compareTo(b.getDifficulty());
                    if (diffAsc != 0) return diffAsc;
                    return Long.compare(b.getCreatedAtMills(), a.getCreatedAtMills());
                case DIFFICULTY_DESC:
                    if (a.getDifficulty() == LevelDifficulty.N_A && b.getDifficulty() != LevelDifficulty.N_A) return 1;
                    if (a.getDifficulty() != LevelDifficulty.N_A && b.getDifficulty() == LevelDifficulty.N_A) return -1;
                    int diffDesc = b.getDifficulty().compareTo(a.getDifficulty());
                    if (diffDesc != 0) return diffDesc;
                    return Long.compare(b.getCreatedAtMills(), a.getCreatedAtMills());
                case DATE_NEWEST:
                    return Long.compare(b.getCreatedAtMills(), a.getCreatedAtMills());
                case TOP_RATED:
                    // Без оценок - в конец: 0 звёзд у неоценённого уровня не значит «плохой».
                    boolean ratedA = !a.getStarRatings().isEmpty();
                    boolean ratedB = !b.getStarRatings().isEmpty();
                    if (ratedA != ratedB) return ratedA ? -1 : 1;
                    int stars = Double.compare(b.getAverageStars(), a.getAverageStars());
                    if (stars != 0) return stars;
                    int votes = Integer.compare(b.getStarRatings().size(), a.getStarRatings().size());
                    if (votes != 0) return votes;
                    return Long.compare(b.getCreatedAtMills(), a.getCreatedAtMills());
                default:
                    return 0;
            }
        });
        return settings;
    }

    @Override
    protected @NonNull ItemStack createItemDisplay(@NonNull GameSettings gameSettings) {
        // КАРТОЧКА УРОВНЯ: кубик сложности, а в описании - автор, плашка сложности,
        // тип, звёзды, сколько человек прошло и что делают кнопки мыши.
        return ItemUtils.modifyMeta(gameSettings.getDifficulty().createIcon(), meta -> {
            String levelName = PbText.keepColors(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().serialize(gameSettings.getDisplayName()));
            meta.displayName(LangOptions.inventory_levellist_item_name.getComponent(lang,
                new Placeholders("%level%", levelName)
            ));

            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            lore.add(PbText.item("&7" + ru.sortix.parkourbeat.ui.SmallCaps.convert(this.t("от ", "by ", "від "))
                + "<v>&f" + gameSettings.getOwnerName() + "</v>"));
            // Блок под большим кубом сложности - две строки справа от него:
            //   [плашка сложности]  #номер 🔓
            //   ★★★★☆  ▶ прошли   👍 оценили
            // Тип уровня (3D, Копатель...) не пишем: его и так выбрали вкладкой меню.
            // Пустые строки сверху и снизу блок ставит сам: куб выше двух строк.
            int votes = gameSettings.getStarRatings().size();
            int players = this.plugin.get(ru.sortix.parkourbeat.rating.StatisticsManager.class)
                .getLevelTopSize(gameSettings.getUniqueId());
            List<net.kyori.adventure.text.Component> info = new ArrayList<>(2);
            info.add(this.difficultyLine(gameSettings));
            info.add(ru.sortix.parkourbeat.ui.Glyphs.glyph(ru.sortix.parkourbeat.ui.Glyphs.stars(gameSettings.getAverageStars()))
                .append(PbText.item("  <i:play> &7" + players + "  <i:like> &7" + votes)));
            lore.addAll(ru.sortix.parkourbeat.ui.Glyphs.withDifficultyCube(gameSettings.getDifficulty(), info));

            boolean hasExtraLines = false;
            if (gameSettings.isCustomTextures()) {
                hasExtraLines = true;
                lore.add(PbText.item(ru.sortix.parkourbeat.ui.SmallCaps.convertTemplate(
                    Lang.raw(lang, "level.textures.custom"))));
            }

            // Блок с кубом уже закончился пустой строкой - вторая подряд не нужна.
            if (hasExtraLines) lore.add(net.kyori.adventure.text.Component.empty());
            if (this.displayMode == DisplayMode.SELF) {
                lore.addAll(LangOptions.inventory_levellist_item_actions_self.getComponents(lang));
            } else if (this.displayMode == DisplayMode.MODERATION) {
                lore.add(PbText.item("<i:lmb> &7" + this.t("Модерация", "Moderate", "Модерація")));
            } else {
                lore.add(PbText.item("<i:lmb> &7" + this.t("Играть", "Play", "Грати")));
                // Q работает в любом режиме (колёсико тоже, но только в творческом, поэтому не пишем его).
                lore.add(PbText.item("<i:key_q> &7" + this.t("Наблюдать", "Spectate", "Спостерігати")));
                lore.add(PbText.item("<i:rmb> &7" + this.t("Подробнее", "Details", "Детальніше")));
            }
            meta.lore(lore);
        });
    }

    @NonNull
    private ItemStack button(@NonNull String name, @NonNull List<String> lore, int c0, int c1, int hoverY, int hoverH) {
        return this.button(name, lore, c0, c1, hoverY, hoverH, true);
    }

    /** @param hover рамка наведения; у выбранной (вдавленной) кнопки её нет */
    @NonNull
    private ItemStack button(@NonNull String name, @NonNull List<String> lore, int c0, int c1, int hoverY, int hoverH,
                             boolean hover) {
        ItemStack item = ItemUtils.modifyMeta(Icons.empty(), m -> {
            m.displayName(PbText.item(name));
            List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
            for (String line : lore) lines.add(PbText.item(line));
            m.lore(lines);
        });
        return hover ? this.hoverOn(item, c0, c1, hoverY, hoverH) : item;
    }

    /**
     * Рамка наведения - кольцо ровно по контуру кнопки. Кнопки стоят в слотах: по высоте
     * это сами клетки предметов (16 px), верхний ряд - по клеткам и по ширине (между ними
     * зазор 2 px), остальные - во всю ширину слотов.
     */
    @NonNull
    private ItemStack hoverOn(@NonNull ItemStack item, int c0, int c1, int hoverY, int hoverH) {
        if (hoverY == BARS_HOVER_Y) {
            int x0 = 7 + 18 * c0;                  // кольцо по клеткам предметов: 8+18c .. 8+18*c1+15
            int w = 18 * (c1 - c0) + 18;
            return ru.sortix.parkourbeat.ui.Glyphs.withHoverAtX(item, x0, w, hoverY, hoverH);
        }
        return ru.sortix.parkourbeat.ui.Glyphs.withHoverAt(item, c0, c1, hoverY, hoverH);
    }

    @NonNull
    private ItemStack named(@NonNull net.kyori.adventure.text.Component name,
                            @NonNull List<net.kyori.adventure.text.Component> lore,
                            int c0, int c1, int hoverY, int hoverH) {
        ItemStack item = ItemUtils.modifyMeta(Icons.empty(), m -> {
            m.displayName(name);
            m.lore(lore);
        });
        return this.hoverOn(item, c0, c1, hoverY, hoverH);
    }

    private void setBar(boolean left, @NonNull ItemStack item, @NonNull java.util.function.Consumer<ClickEvent> action) {
        int first = left ? BAR_LEFT_FIRST : BAR_RIGHT_FIRST;
        for (int s = 0; s < 4; s++) this.setItem(first + s, item, action);
    }

    @Override
    protected void onPageDisplayed() {
        // Раскладка - см. CONTENT_SLOTS. Состояния кнопок нарисованы в заголовке.
        this.refreshTitle();

        this.setItem(CLOSE_SLOT, this.named(LangOptions.inventory_regularitems_close.getComponent(lang), List.of(),
            0, 0, BARS_HOVER_Y, BARS_HOVER_H), e -> e.getPlayer().closeInventory());

        this.updateBars();

        int pages = Math.max(1, this.getMaxPageNumber());
        int page = Math.max(1, Math.min(pages, this.getCurrentPageNumber()));
        if (page > 1) {
            this.setItem(PAGE_PREV_SLOT, this.button("<i:arrow_left> &f" + this.t("Назад", "Previous", "Назад"), List.of(),
                PAGE_PREV_COLUMN, PAGE_PREV_COLUMN, PAGER_HOVER_Y, PAGER_HOVER_H), e -> {
                ru.sortix.parkourbeat.ui.UiSounds.page(e.getPlayer());
                this.showPage(page - 1);
            });
        } else {
            this.setItem(PAGE_PREV_SLOT, ItemUtils.modifyMeta(Icons.empty(), m -> m.displayName(
                PbText.item("&8" + this.t("Это первая страница", "This is the first page", "Це перша сторінка")))), null);
        }
        ItemStack pageItem = ItemUtils.modifyMeta(Icons.empty(), m -> {
            m.displayName(PbText.item("<i:book> &f" + this.t("Страница ", "Page ", "Сторінка ") + page + " / " + pages));
            m.lore(List.of(PbText.item("&7" + this.t("Уровней: ", "Levels: ", "Рівнів: ") + this.getTotalItemsCount())));
        });
        for (int s = 0; s < 3; s++) this.setItem(PAGE_FIRST_SLOT + s, pageItem, null);
        if (page < pages) {
            this.setItem(PAGE_NEXT_SLOT, this.button("<i:arrow_right> &f" + this.t("Дальше", "Next", "Далі"), List.of(),
                PAGE_NEXT_COLUMN, PAGE_NEXT_COLUMN, PAGER_HOVER_Y, PAGER_HOVER_H), e -> {
                ru.sortix.parkourbeat.ui.UiSounds.page(e.getPlayer());
                this.showPage(page + 1);
            });
        } else {
            this.setItem(PAGE_NEXT_SLOT, ItemUtils.modifyMeta(Icons.empty(), m -> m.displayName(
                PbText.item("&8" + this.t("Это последняя страница", "This is the last page", "Це остання сторінка")))), null);
        }

        // Сортировки, фильтры и режимы - во всех режимах списка: их место нарисовано на фоне.
        this.updateSortButton();
        this.updateDifficultyFilter();
        this.updateModeTabs();
    }

    /** Две тонкие полоски сверху: что на них, зависит от режима списка. */
    private void updateBars() {
        if (this.displayMode == DisplayMode.RANKED || this.displayMode == DisplayMode.UNRANKED || this.displayMode == DisplayMode.SELF) {
            this.setBar(true, this.named(LangOptions.inventory_levellist_displaymode_self_createlevel.getComponent(lang),
                    List.of(PbText.item("<i:lmb> &7" + this.t("Построить свой уровень", "Build your own level", "Побудувати свій рівень"))),
                    1, 4, BARS_HOVER_Y, BARS_HOVER_H),
                e -> CreateLevelMenu.startCreating(plugin, viewer, lang));
        }
        if (this.displayMode == DisplayMode.RANKED || this.displayMode == DisplayMode.UNRANKED) {
            this.setBar(false, this.named(LangOptions.inventory_edit_session_levels_name.getComponent(lang),
                    List.of(PbText.item("<i:lmb> &7" + this.t("Открыть свои уровни", "Open your levels", "Відкрити свої рівні"))),
                    5, 8, BARS_HOVER_Y, BARS_HOVER_H),
                e -> {
                    e.getPlayer().closeInventory();
                    e.getPlayer().performCommand("edit");
                });
        } else if (this.displayMode == DisplayMode.SELF) {
            this.setBar(false, this.named(LangOptions.inventory_levellist_displaymode_self_backtoplay.getComponent(lang),
                    List.of(PbText.item("<i:lmb> &7" + this.t("К общему списку", "Back to the list", "До загального списку"))),
                    5, 8, BARS_HOVER_Y, BARS_HOVER_H),
                e -> {
                    e.getPlayer().closeInventory();
                    e.getPlayer().performCommand("play");
                });
        } else if (this.displayMode == DisplayMode.MODERATION) {
            this.setBar(true, this.named(LangOptions.inventory_levellist_feedback_name.getComponent(lang),
                    LangOptions.inventory_levellist_feedback_lore.getComponents(lang),
                    1, 4, BARS_HOVER_Y, BARS_HOVER_H),
                e -> new RatingFeedbackMenu(plugin, lang).open(e.getPlayer()));
            int resetRequests = this.pendingResets();
            this.setBar(false, this.named(
                    Lang.item(lang, resetRequests > 0
                            ? "inventory.levellist.statreset.name_pending"
                            : "inventory.levellist.statreset.name",
                        "%count%", String.valueOf(resetRequests)),
                    Lang.lore(lang, resetRequests > 0
                            ? "inventory.levellist.statreset.lore_pending"
                            : "inventory.levellist.statreset.lore",
                        "%count%", String.valueOf(resetRequests)),
                    5, 8, BARS_HOVER_Y, BARS_HOVER_H),
                e -> new ru.sortix.parkourbeat.inventory.type.moderation.StatResetRequestsMenu(
                    plugin, lang, e.getPlayer()).open(e.getPlayer()));
        }
    }

    /**
     * Вкладки режимов: 3D, 2D, Копатель, Дуэль, 360. Выбранная вдавлена (в заголовке).
     * В общем списке одна вкладка выбрана всегда; в своих уровнях и на модерации
     * повторный клик по выбранной снимает фильтр - снова видны все режимы.
     */
    private void updateModeTabs() {
        boolean canClear = !hasModeTabsSelectedByDefault(this.displayMode);
        for (int i = 0; i < MODES.length; i++) {
            ru.sortix.parkourbeat.twod.LevelMode mode = MODES[i];
            boolean on = mode == this.modeFilter;
            String name = (on ? "<i:check> " : "") + "&f" + mode.getDisplayName().replaceAll("(?i)[&\u00A7][0-9a-fk-or]", "");
            String hint = on
                ? (canClear ? "<i:lmb> &7" + this.t("Показать все режимы", "Show all modes", "Показати всі режими")
                            : "&a" + this.t("Показываются", "Shown", "Показуються"))
                : "<i:lmb> &7" + this.t("Показать эти уровни", "Show these levels", "Показати ці рівні");
            int column = MODES_COLUMN + i;
            this.setItem(MODES_FIRST_SLOT + i, this.button(name, List.of(hint), column, column, MODES_HOVER_Y, MODES_HOVER_H, !on),
                on && !canClear ? null : e -> {
                    this.modeFilter = on ? null : mode;
                    this.click(e.getPlayer());
                    this.updateAllItems();
                });
        }
    }

    /**
     * Клавиши сложностей (нижняя панель). По умолчанию включены все. Клик по клавише
     * выключает сложность: клавиша вдавливается (рисуется в заголовке окна), а кубик на
     * ней становится маленьким и тусклым. Повторный клик включает обратно.
     */
    private void updateDifficultyFilter() {
        for (int i = 0; i < FILTER_DIFFICULTIES.length; i++) {
            LevelDifficulty diff = FILTER_DIFFICULTIES[i];
            boolean on = !this.disabledDifficulties.contains(diff);
            ItemStack icon = on ? Icons.difficultyKey(diff) : Icons.difficultyOff(diff);
            this.setItem(KEYS_FIRST_SLOT + i, ItemUtils.modifyMeta(icon, m -> {
                m.displayName(ru.sortix.parkourbeat.ui.Glyphs.glyph(ru.sortix.parkourbeat.ui.Glyphs.banner(diff, lang)));
                m.lore(List.of(
                    PbText.item(on
                        ? "<i:check> &a" + this.t("Показываются", "Shown", "Показуються")
                        : "<i:cross> &c" + this.t("Скрыты", "Hidden", "Приховані")),
                    PbText.item("<i:lmb> &7" + (on
                        ? this.t("Скрыть", "Hide", "Приховати")
                        : this.t("Показать", "Show", "Показати")))));
            }), e -> {
                if (!this.disabledDifficulties.remove(diff)) this.disabledDifficulties.add(diff);
                this.click(e.getPlayer());
                this.updateAllItems();
            });
        }

        // Широкая кнопка порядка под клавишами: от лёгких / от сложных. Действует на
        // вкладку «Все»; если открыта другая вкладка - переключает на «Все».
        String hint = this.t("Порядок во вкладке «Все»", "Order in the «All» tab", "Порядок у вкладці «Усі»");
        String current = this.hardFirst
            ? this.t("Сначала сложные", "Hardest first", "Спочатку складні")
            : this.t("Сначала лёгкие", "Easiest first", "Спочатку легкі");
        for (int s = 0; s < 5; s++) {
            ItemStack part = ru.sortix.parkourbeat.ui.Glyphs.withHoverAt(ItemUtils.modifyMeta(Icons.empty(), m -> {
                m.displayName(PbText.item("&f" + current));
                m.lore(List.of(
                    PbText.item("&7" + hint),
                    PbText.item("<i:lmb> &7" + this.t("Поменять", "Switch", "Змінити"))));
            }), 2, 6, ORDER_HOVER_Y, ORDER_HOVER_H);
            this.setItem(ORDER_FIRST_SLOT + s, part, e -> {
                this.hardFirst = !this.hardFirst;
                this.sortMode = this.allMode();
                this.click(e.getPlayer());
                this.updateAllItems();
            });
        }
    }

    /** Сортировка вкладки «Все»: по сложности, направление - кнопкой порядка. */
    @NonNull
    private SortMode allMode() {
        return this.hardFirst ? SortMode.DIFFICULTY_DESC : SortMode.DIFFICULTY_ASC;
    }

    private void click(@NonNull Player player) {
        ru.sortix.parkourbeat.ui.UiSounds.click(player);
    }

    /**
     * Вкладки сортировки: «Лучшие», «Все», «Новые», каждая шириной в три слота.
     * <p>
     * Сами вкладки нарисованы на фоне, а выбранная - вдавленной поверх него в заголовке
     * окна (см. {@link #title}). Предметы здесь прозрачные: это только «кликабельная»
     * часть и подсказка, а рамка наведения обводит всю вкладку целиком.
     */
    private void updateSortButton() {
        String[] names = {
            this.t("Лучшие", "Best", "Найкращі"),
            this.t("Все", "All", "Усі"),
            this.t("Новые", "New", "Нові")};
        String[] hints = {
            this.t("С самой высокой оценкой игроков", "Highest rated by players", "З найвищою оцінкою гравців"),
            this.t("Все уровни по сложности", "All levels by difficulty", "Усі рівні за складністю"),
            this.t("Самые свежие уровни", "The most recent levels", "Найсвіжіші рівні")};
        int selected = tabOf(this.sortMode);
        for (int i = 0; i < 3; i++) {
            int tab = i;
            boolean on = tab == selected;
            String name = names[i];
            String hint = hints[i];
            for (int s = 0; s < 3; s++) {
                // У выбранной вкладки рамки наведения нет: она вдавлена и не нажимается.
                ItemStack part = this.button((on ? "<i:check> " : "") + "&f" + name, List.of(
                        "&7" + hint,
                        on ? "&a" + this.t("Выбрано", "Selected", "Обрано")
                            : "<i:lmb> &7" + this.t("Открыть", "Open", "Відкрити")),
                    tab * 3, tab * 3 + 2, TABS_HOVER_Y, TABS_HOVER_H, !on);
                this.setItem(TABS_FIRST_SLOT + tab * 3 + s, part, on ? null : e -> {
                    this.sortMode = switch (tab) {
                        case TAB_BEST -> SortMode.TOP_RATED;
                        case TAB_NEW -> SortMode.DATE_NEWEST;
                        default -> this.allMode();
                    };
                    this.click(e.getPlayer());
                        this.updateAllItems();
                });
            }
        }
    }

    /**
     * Переключатель "только 2D".
     * <p>
     * Кубик из Geometry Dash включает фильтр, столб пурпура возвращает весь список:
     * по предмету сразу видно, в каком состоянии список сейчас.
     */
    private void updateTwoDFilterButton() {
        // заменён вкладками режимов (updateModeTabs)
    }

    /**
     * Первая строка карточки: плашка сложности, номер уровня (только тем, кому
     * положена тех-инфа) нашими цифрами из РП и открытый замок у приватного уровня.
     * Приватный уровень в списке видит только тот, у кого к нему есть доступ, отсюда
     * и замок открытый, а не закрытый.
     */
    @NonNull
    private net.kyori.adventure.text.Component difficultyLine(@NonNull GameSettings settings) {
        net.kyori.adventure.text.Component line = ru.sortix.parkourbeat.ui.Glyphs.glyph(
            ru.sortix.parkourbeat.ui.Glyphs.banner(settings.getDifficulty(), lang));
        if (this.displayTechInfo) {
            line = line.append(PbText.item("  &8#"))
                .append(net.kyori.adventure.text.Component.text(
                        ru.sortix.parkourbeat.ui.SmallCaps.convert(String.valueOf(settings.getUniqueNumber())),
                        net.kyori.adventure.text.format.NamedTextColor.DARK_GRAY)
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)
                    .decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false));
        }
        if (!settings.isPublicVisible()) {
            line = line.append(PbText.item(" ")).append(Icons.Icon.UNLOCK.component());
        }
        return line;
    }

    /**
     * Значение строки «Тип» для описания уровня.
     * <p>
     * Раньше эта строка вставлялась в готовый лор поиском слова «Сложность» по тексту -
     * на любом языке, кроме русского, вставка бы промахнулась. Теперь порядок строк
     * задан в lang.yml через плейсхолдер {@code %type%}, а здесь остаётся только значение.
     * <p>
     * Выделено только ЗНАЧЕНИЕ, и только у 2D: подчёркивать стоит то, что необычно.
     */
    @NonNull
    public static String typeValue(@NonNull GameSettings settings) {
        // Подчёркивается всё, что не обычный 3D: именно это игроку и нужно заметить
        // в списке, потому что играется такой уровень иначе.
        return switch (settings.getLevelMode()) {
            case TWO_D -> ru.sortix.parkourbeat.utils.text.Theme.V_YELLOW + "&n2D";
            case DUEL -> ru.sortix.parkourbeat.utils.text.Theme.V_GOLD + "&nДуэль";
            case THREE_SIXTY -> ru.sortix.parkourbeat.utils.text.Theme.V_GREEN + "&n360";
            case DIGGER -> ru.sortix.parkourbeat.utils.text.Theme.V_DARK_PURPLE + "&nКопатель";
            default -> ru.sortix.parkourbeat.utils.text.Theme.V_AQUA + "3D";
        };
    }

    @Override
    protected boolean dropKeyActsAsMiddleClick() {
        return true;
    }

    @Override
    protected void onClick(@NonNull ClickEvent event, @NonNull GameSettings settings) {
        Player player = event.getPlayer();
        if (this.displayMode == DisplayMode.RANKED || this.displayMode == DisplayMode.UNRANKED) {

            if (event.isMiddle()) {
                // Колесико мыши - Наблюдать
                player.closeInventory();
                startSpectating(plugin, player, settings);
            } else if (event.isLeft() && !event.isShift()) {
                // ЛКМ (без шифта) - Играть
                player.closeInventory();
                startPlaying(plugin, player, settings);
            } else {
                // ПКМ или Shift+Клик - Подробнее
                new LevelDetailsMenu(plugin, lang, settings, player, this.displayMode).open(player);
            }

        } else if (this.displayMode == DisplayMode.MODERATION) {
            new ModeratorConfirmationMenu(plugin, lang, settings, player).open(player);
        } else {
            // Свои уровни: обычный ЛКМ открывает меню уровня, а не бросает сразу в игру.
            // Быстрые действия остались на модификаторах клика.
            if (event.isLeft() && !event.isShift()) {
                new LevelDetailsMenu(plugin, lang, settings, player, this.displayMode).open(player);
                return;
            }
            player.closeInventory();
            if (event.isLeft()) {
                startEditing(plugin, player, settings);
            } else {
                startSpectating(plugin, player, settings);
            }
        }
    }

    public static void startPlaying(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull GameSettings settings) {
        String lang = PlayerLang.of(player);

        // НА ДУЭЛЬНУЮ КАРТУ ОДНОМУ НЕ ЗАЙТИ.
        //
        // Дуэль - это забег против соперника; в одиночку половина карты (чужая трасса)
        // просто не имеет смысла. Вход только через очередь, которая и раздаёт стороны.
        if (settings.getLevelMode().isDuel()
            && !plugin.get(ru.sortix.parkourbeat.duel.DuelManager.class).isInDuel(player)) {
            plugin.get(ru.sortix.parkourbeat.duel.DuelManager.class).joinQueue(player, settings);
            return;
        }
        if (!settings.isAccessibleForPlaying(player, true)) {
            player.sendMessage(LangOptions.level_play_noaccess.getComponent(lang));
            return;
        }
        if (!ru.sortix.parkourbeat.listeners.GamesListener.canJoinLevel(player, settings)) {
            player.sendMessage(Lang.text(player, "level.textures.wrongversion",
                "%versions%", settings.getTextureVersionRange().getLabel()));
            return;
        }
        Level level = plugin.get(LevelsManager.class).getLoadedLevel(settings.getUniqueId());
        if (level != null && level.isEditing()) {
            player.sendMessage(LangOptions.level_play_unavilable.getComponent(lang));
            return;
        }
        UserActivity previousActivity = plugin.get(ActivityManager.class).getActivity(player);
        if (previousActivity instanceof PlayActivity && previousActivity.getLevel() == level) {
            player.sendMessage(LangOptions.level_play_alreadyinworld.getComponent(lang));
            return;
        }
        // Полноэкранный переход: экран закрывается кубиками (у каждой сложности свой
        // рисунок), пока он закрыт - создаётся забег и идёт телепорт, потом открывается.
        ru.sortix.parkourbeat.levels.LevelDifficulty difficulty = settings.getDifficulty();
        ru.sortix.parkourbeat.ui.LevelTransition.play(plugin, player, difficulty,
            ru.sortix.parkourbeat.ui.LevelTransition.subtitle(player, difficulty, settings.getDisplayName()),
            () -> {
                java.util.concurrent.CompletableFuture<Object> done = new java.util.concurrent.CompletableFuture<>();
                PlayActivity.createAsync(plugin, player, settings.getUniqueId(), false).thenAccept(playActivity -> {
                    if (playActivity == null) {
                        player.sendMessage(LangOptions.level_play_failload.getComponent(lang));
                        done.complete(null);
                        return;
                    }
                    plugin.get(ActivityManager.class).switchActivity(player, playActivity, playActivity.getLevel().getSpawn())
                        .thenAccept(success -> {
                            if (!success) player.sendMessage(LangOptions.level_play_failteleport.getComponent(lang));
                            done.complete(null);
                        });
                }).exceptionally(t -> {
                    done.complete(null);
                    return null;
                });
                return done;
            });
    }

    public static void startSpectating(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull GameSettings settings) {
        String lang = PlayerLang.of(player);
        if (!settings.isAccessibleForPlaying(player, true)) {
            player.sendMessage(LangOptions.level_spectate_noaccess.getComponent(lang));
            return;
        }
        plugin.get(LevelsManager.class).loadLevel(settings.getUniqueId(), settings).thenAccept(level -> {
            if (level == null) {
                player.sendMessage(LangOptions.level_spectate_failload.getComponent(lang));
                return;
            }
            if (level.getWorld() == player.getWorld()) {
                player.sendMessage(LangOptions.level_spectate_alreadyinworld.getComponent(lang));
                return;
            }
            TeleportUtils.teleportAsync(plugin, player, level.getSpawn());
        });
    }

    public static void startEditing(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull GameSettings settings) {
        startEditing(plugin, player, settings, true);
    }

    public static void startEditing(@NonNull ParkourBeat plugin, @NonNull Player player, @NonNull GameSettings settings, boolean allowModerationMenu) {
        String lang = PlayerLang.of(player);

        if (allowModerationMenu && player.hasPermission(PermissionConstants.MODERATE_LEVELS)
            && (settings.getModerationStatus() == ModerationStatus.MODERATED || settings.getModerationStatus() == ModerationStatus.ON_MODERATION)) {
            new ModeratorConfirmationMenu(plugin, lang, settings, player).open(player);
            return;
        }

        if (!settings.canEdit(player, true, true)) {
            player.sendMessage(LangOptions.level_editor_cantedit_notowner.getComponent(lang));
            return;
        }

        if (settings.getModerationStatus() == ModerationStatus.MODERATED) {
            player.sendMessage(LangOptions.level_editor_cantedit_moderated.getComponent(lang));
            return;
        }

        if (settings.getModerationStatus() == ModerationStatus.ON_MODERATION) {
            settings.setModerationStatus(ModerationStatus.NOT_MODERATED);
            settings.setDifficulty(LevelDifficulty.N_A);
            plugin.get(LevelsManager.class).saveGameSettings(settings);
            LangOptions.level_editor_unmoderated_by_edit.sendMsg(player);
        }

        plugin.get(LevelsManager.class).loadLevel(settings.getUniqueId(), settings).thenAccept(level -> {
            if (level == null) {
                player.sendMessage(LangOptions.level_editor_cantedit_failload.getComponent(lang));
                return;
            }
            ActivityManager activityManager = plugin.get(ActivityManager.class);
            Collection<Player> playersOnLevel = activityManager.getPlayersOnTheLevel(level);
            playersOnLevel.removeIf(p -> settings.canEdit(p, true, false));
            if (!playersOnLevel.isEmpty()) {
                player.sendMessage(LangOptions.level_editor_cantedit_playersonlevel.getComponent(lang));
                return;
            }
            EditActivity.createAsync(plugin, player, level).thenAccept(editActivity -> {
                if (editActivity == null) {
                    player.sendMessage(LangOptions.level_editor_cantedit_failstart.getComponent(lang));
                    return;
                }
                activityManager.switchActivity(player, editActivity, level.getSpawn()).thenAccept(success -> {
                    if (!success) player.sendMessage(LangOptions.level_editor_cantedit_failteleport.getComponent(lang));
                });
            });
        });
    }

    @RequiredArgsConstructor
    public enum DisplayMode { MODERATION, UNRANKED, RANKED, SELF }
}
