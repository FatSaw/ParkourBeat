package ru.sortix.parkourbeat.ui;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * Пиксельные иконки из ресурспака.
 * <p>
 * {@link Icon} - символы 8px для чата, лора, экшнбара и табло. В lang.yml их
 * можно писать тегом {@code <i:rmb>}, {@code <i:checkpoint>} и т.д. - тег
 * понимает PbText, иконка всегда выходит в своих цветах.
 * <p>
 * {@link Button} - кнопки меню (предметы: бумага с CustomModelData), у каждой
 * три состояния: обычная, выбранная и недоступная.
 */
public final class Icons {
    private Icons() {
    }

    /** Порядок = порядок в РП (font/pb/icons.png), менять нельзя - только дописывать в конец. */
    public enum Icon {
        LMB, RMB, MMB, MOUSE, CHECK, CROSS, CHECKPOINT, FRIEND, USER, STAR, CROWN, CLOCK, HEART, SKULL,
        LOCK, UNLOCK, MUSIC, PLAY, PAUSE, ARROW_RIGHT, ARROW_LEFT, GEAR, SEARCH, INFO, WARN, TROPHY, BOOK,
        PENCIL, TRASH, EYE, GLOBE, PLUS, COIN, GEM, BOLT, FLAME, CHAT, LEAVE, MAP, CUBE,
        STAR_HALF, STAR_EMPTY, PING, SEND, TARGET,
        REC, LIKE, TEXTURES,
        /** Клавиша Q (font/pb/icons4.png). */
        KEY_Q;

        public char ch() {
            return (char) (0xE400 + this.ordinal());
        }

        /** Иконка как строка для склейки с текстом (в lang-строках лучше тег {@code <i:name>}). */
        @NonNull
        public String str() {
            return String.valueOf(this.ch());
        }

        @NonNull
        public Component component() {
            return Glyphs.glyph(this.ch());
        }

        @Nullable
        public static Icon byName(@Nullable String name) {
            if (name == null) return null;
            try {
                return valueOf(name.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    public enum ButtonState {
        NORMAL, SELECTED, DISABLED
    }

    /** Порядок = порядок в РП (gui_build.py, BUTTON_ICONS). */
    public enum Button {
        MODE_3D, MODE_2D, MODE_DUEL, MODE_360, MODE_DIGGER,
        SIZE_1, SIZE_2, SIZE_3, SIZE_4,
        WORLD_NORMAL, WORLD_NETHER, WORLD_END,
        SKY_FULL, SKY_HALF,
        STAR,
        DIFF_NA, DIFF_EASY, DIFF_NORMAL, DIFF_HARD, DIFF_EXPERT, DIFF_EXPERT_PLUS,
        SORT_ASC, SORT_DESC, SORT_POPULAR, SORT_NEW,
        ARROW_LEFT, ARROW_RIGHT, PAGE, PENCIL, PLUS, BOOK, WARN,
        MM_MYSTATS, MM_GLOBALSTATS, MM_REPLAYS, MM_FRIENDS, MM_MODIFIERS, MM_RATING,
        MM_SETTINGS, MM_LANGUAGE, MM_MUSIC, MM_TUTORIAL, MM_HOWTO, MM_COMMANDS, MM_AFK,
        MOD_PRACTICE, MOD_PERFECT, MOD_HIDDEN, MOD_SUDDEN_DEATH, MOD_HARD_ROCK, TRASH, USER,
        SWITCH_ON, SWITCH_OFF, ACCESS_ALL, ACCESS_FRIENDS, ACCESS_NOBODY, OFF, MOON,
        SIZE_8;

        /** Кнопка модификатора (порядок совпадает с Modifier). */
        @NonNull
        public static Button modifier(@NonNull ru.sortix.parkourbeat.rating.Modifier modifier) {
            return values()[MOD_PRACTICE.ordinal() + Math.min(4, modifier.ordinal())];
        }

        /** Кнопка-кубик сложности (порядок совпадает с LevelDifficulty). */
        @NonNull
        public static Button difficulty(@NonNull ru.sortix.parkourbeat.levels.LevelDifficulty difficulty) {
            return values()[DIFF_NA.ordinal() + difficulty.ordinal()];
        }

        public int modelData(@NonNull ButtonState state) {
            return 7200 + this.ordinal() * 3 + state.ordinal();
        }

        @NonNull
        public ItemStack item(@NonNull ButtonState state) {
            return paper(this.modelData(state));
        }

        /**
         * Вдавленная кнопка: «выбрано». Тень сверху, свет снизу, иконка опущена на пиксель.
         * <p>
         * Отдельные номера моделей (9000 + номер*2), а не ещё одно значение ButtonState:
         * по порядку ButtonState считаются номера и в меню редактора, их сдвигать нельзя.
         */
        @NonNull
        public ItemStack pressed() {
            return paper(9000 + this.ordinal() * 2);
        }

        /** Уменьшенная кнопка: «выключено» (та же иконка, 3/4 размера). */
        @NonNull
        public ItemStack small() {
            return paper(9001 + this.ordinal() * 2);
        }
    }

    /** Красная кнопка с крестиком. */
    public static final int CANCEL_MODEL = 7390;
    /** Полностью прозрачный предмет: кнопка нарисована на фоне меню, а это - её «кликабельная» часть. */
    public static final int EMPTY_MODEL = 7391;

    /** Предметы хотбара лобби: плоские иконки в стиле сервера (видны в руке целиком). */
    public enum Hotbar {
        STATS, MENU, PLAY, RECORDS, MODIFIERS, MUSIC_ON, MUSIC_OFF;

        public int modelData() {
            return 7400 + this.ordinal();
        }

        @NonNull
        public ItemStack item() {
            return paper(this.modelData());
        }
    }

    /** Кнопки меню редактора (CustomModelData 8000 + i*3 + состояние), порядок - как в РП. */
    private static final String[] EDITOR_ICONS = {
        "particles", "jumpcolor", "song", "lightshow", "textures", "glow",
        "start", "spawn", "markers", "checkpoints", "fallzones", "resetpoints",
        "borderpush", "difficulty", "sprint", "infinite", "particledist", "bossbar",
        "privacy", "coeditors", "worldtype", "copy", "preview", "exit", "delete", "digger", "twod", "lyrics",
        "decor", "decortext", "mobs", "zones", "ghost", "zoneframes",
        // редактор декора (DecorEditMode)
        "dm_select", "dm_move", "dm_size", "dm_rotate",
        "dm_up", "dm_down", "dm_left", "dm_right", "dm_fwd", "dm_back",
        "dm_yawl", "dm_yawr", "dm_pitchf", "dm_pitchb", "dm_rolll", "dm_rollr",
        "dm_exit", "dm_step", "dm_undo", "dm_help", "dm_trash", "dm_deselect",
        "dm_near", "dm_here", "dm_reset", "dm_settings", "dm_brush",
        "dm_stretch", "dm_bigger", "dm_smaller",
        // готовые модели (ModelsMenu)
        "models", "dm_n0", "dm_n1", "dm_n2", "dm_n3", "dm_n4", "dm_n5", "dm_n6", "dm_n7", "dm_n8", "dm_n9",
        "dm_cell", "dm_erase", "dm_clear", "dm_create", "dm_link",
        // туман уровня (секция «Декор»)
        "fog"};

    /**
     * Голые иконки кнопок нового меню редактора (без рамки кнопки): CustomModelData
     * 8300 + 2i, выключенная - +1. Порядок совпадает с BARE в build_editor2.py.
     */
    private static final String[] EDITOR_BARE = {
        "particles", "jumpcolor", "song", "lightshow", "fog", "textures", "glow", "lyrics",
        "start", "spawn", "markers", "checkpoints", "fallzones", "resetpoints",
        "borderpush", "difficulty", "sprint", "infinite", "particledist", "bossbar", "digger", "twod",
        "models", "decor", "decortext", "mobs", "ghost", "heads",
        "privacy", "coeditors", "worldtype", "copy", "preview", "delete", "exit"};

    @NonNull
    public static ItemStack editorBare(@NonNull String icon, boolean disabled) {
        for (int i = 0; i < EDITOR_BARE.length; i++) {
            if (EDITOR_BARE[i].equals(icon)) return paper(8300 + i * 2 + (disabled ? 1 : 0));
        }
        return paper(EMPTY_MODEL);
    }

    /** Состояние кнопки по CustomModelData из {@link #editor}: null - это не такая кнопка. */
    @javax.annotation.Nullable
    public static ButtonState editorState(@javax.annotation.Nullable ItemStack stack) {
        if (stack == null || stack.getType() != Material.PAPER) return null;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || !meta.hasCustomModelData()) return null;
        int data = meta.getCustomModelData() - 8000;
        if (data < 0 || data >= EDITOR_ICONS.length * 3) return null;
        return ButtonState.values()[data % 3];
    }

    @NonNull
    public static ItemStack editor(@NonNull String icon, @NonNull ButtonState state) {
        for (int i = 0; i < EDITOR_ICONS.length; i++) {
            if (EDITOR_ICONS[i].equals(icon)) return paper(8000 + i * 3 + state.ordinal());
        }
        return paper(8000);
    }

    /**
     * Кубик выключенной сложности для клавиш фильтра: тот же кубик, только на 1 px ниже -
     * лежит на нажатой клавише (CustomModelData 9200 + порядок сложности).
     * Включённая сложность - обычный кубик {@code LevelDifficulty#createIcon()}.
     */
    /**
     * Кубик включённой сложности для клавиш фильтра: на 1 px выше обычного, чтобы не
     * налезал на нижнюю тень клавиши (CustomModelData 9210 + порядок сложности).
     * В списке уровней остаётся обычный {@code LevelDifficulty#createIcon()} - там он по центру слота.
     */
    @NonNull
    public static ItemStack difficultyKey(@NonNull ru.sortix.parkourbeat.levels.LevelDifficulty difficulty) {
        return paper(9210 + difficulty.ordinal());
    }

    @NonNull
    public static ItemStack difficultyOff(@NonNull ru.sortix.parkourbeat.levels.LevelDifficulty difficulty) {
        return paper(9200 + difficulty.ordinal());
    }

    /** Шлем-кубик сложности для NPC уровней (CustomModelData 7600 + порядок сложности). */
    @NonNull
    public static ItemStack helmet(@NonNull ru.sortix.parkourbeat.levels.LevelDifficulty difficulty) {
        return paper(7600 + difficulty.ordinal());
    }

    @NonNull
    public static ItemStack cancel() {
        return paper(CANCEL_MODEL);
    }

    @NonNull
    public static ItemStack empty() {
        return paper(EMPTY_MODEL);
    }

    @NonNull
    private static ItemStack paper(int modelData) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setCustomModelData(modelData);
        item.setItemMeta(meta);
        return item;
    }
}
