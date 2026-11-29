package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.inventory.ParkourBeatInventory;
import ru.sortix.parkourbeat.inventory.event.ClickEvent;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.player.input.PlayersInputManager;
import ru.sortix.parkourbeat.ui.Glyphs;
import ru.sortix.parkourbeat.utils.lang.PlayerLang;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Настройки одного объекта декора: свечение, яркость, видимость, стиль текста, блок,
 * моб, положение, копия и удаление. Открывается клавишей Q в редакторе декора
 * или командой {@code /decor edit}.
 */
public class DecorObjectMenu extends ParkourBeatInventory {
    private static final int[] BACKGROUNDS = {0x00000000, DecorObject.DEFAULT_BACKGROUND, 0xB0000000, 0xA0300A50, 0x60FFFFFF};
    private static final int[] GLOW_COLORS = {0xFFFFFF, 0xFFD84A, 0x4AE0FF, 0xB97DF0, 0x6CFF6C, 0xFF5555};
    private static final float[] VIEW_RANGES = {0.5F, 1F, 1.5F, 2F, 3F, 5F};
    private static final int[] OPACITIES = {255, 192, 128, 64};

    private final @NonNull Player viewer;
    private final @NonNull DecorObject object;
    private final @NonNull World world;

    public DecorObjectMenu(@NonNull ParkourBeat plugin, @NonNull Player viewer, @NonNull DecorObject object) {
        super(plugin, 6, PlayerLang.of(viewer), Glyphs.menuTitle(Glyphs.toolMenu(Glyphs.TOOL_DECOR, PlayerLang.of(viewer)), null));
        this.viewer = viewer;
        this.object = object;
        this.world = viewer.getWorld();
        this.render();
    }

    @NonNull
    private String t(@NonNull String ru, @NonNull String en, @NonNull String uk) {
        return Tr.t(this.lang, ru, en, uk);
    }

    @NonNull
    private ItemStack icon(@NonNull Material material, @NonNull String name, @NonNull String... lore) {
        return ItemUtils.create(material, meta -> {
            meta.displayName(PbText.item(name));
            List<Component> lines = new ArrayList<>();
            for (String line : lore) lines.add(PbText.item(line));
            meta.lore(lines);
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
        });
    }

    @NonNull
    private String onOff(boolean value) {
        return value ? "&a" + this.t("включено", "on", "увімкнено") : "&8" + this.t("выключено", "off", "вимкнено");
    }

    private void changed() {
        DecorManager decor = this.plugin.get(DecorManager.class);
        decor.update(this.world, this.object);
        decor.sync(this.viewer);
        this.viewer.playSound(this.viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 1.6F);
        this.clearInventory();
        this.render();
    }

    private void toggle(int slot, @NonNull ItemStack item, @NonNull Runnable change) {
        this.setItem(slot, item, e -> {
            change.run();
            this.changed();
        });
    }

    private void render() {
        DecorObject o = this.object;
        String lmb = "<i:lmb> &7";

        // ---- общее
        this.setItem(0, this.icon(o.type == DecorObject.Type.TEXT ? Material.OAK_SIGN
                : o.type == DecorObject.Type.BLOCK ? Material.GRASS_BLOCK
                : o.type == DecorObject.Type.MODEL ? Material.ARMOR_STAND : Material.ZOMBIE_HEAD,
            "&e#" + o.id + " &f" + DecorTools.describe(this.viewer, o),
            "&7x " + DecorTools.fmt(o.x) + "  y " + DecorTools.fmt(o.y) + "  z " + DecorTools.fmt(o.z),
            "&7" + this.t("поворот ", "rotation ", "поворот ") + DecorTools.fmt(o.yaw) + " / " + DecorTools.fmt(o.pitch) + " / " + DecorTools.fmt(o.roll),
            "&7" + this.t("размер ", "size ", "розмір ") + DecorTools.fmt(o.scaleX) + " x " + DecorTools.fmt(o.scaleY) + " x " + DecorTools.fmt(o.scaleZ)), null);

        this.toggle(2, this.icon(Material.GLOWSTONE_DUST, "&f" + this.t("Подсветка при наведении", "Glow on hover", "Підсвітка при наведенні"),
            this.onOff(o.glowOnHover), lmb + this.t("переключить", "toggle", "перемкнути")), () -> o.glowOnHover = !o.glowOnHover);
        this.setItem(3, this.icon(Material.YELLOW_DYE, "&f" + this.t("Цвет подсветки", "Glow color", "Колір підсвітки"),
            "&#" + String.format("%06X", o.glowColor & 0xFFFFFF) + "■■■ &7#" + String.format("%06X", o.glowColor & 0xFFFFFF),
            lmb + this.t("следующий", "next", "наступний"), "<i:rmb> &7" + this.t("свой (#RRGGBB в чат)", "custom (#RRGGBB in chat)", "свій (#RRGGBB у чат)")), e -> {
            if (!e.isLeft()) {
                this.ask(this.t("Цвет подсветки #RRGGBB:", "Glow color #RRGGBB:", "Колір підсвітки #RRGGBB:"), input -> {
                    o.glowColor = (int) Long.parseLong(input.replace("#", "").trim(), 16) & 0xFFFFFF;
                });
                return;
            }
            o.glowColor = next(GLOW_COLORS, o.glowColor);
            this.changed();
        });
        this.toggle(4, this.icon(Material.SEA_LANTERN, "&f" + this.t("Полная яркость", "Full bright", "Повна яскравість"),
            this.onOff(o.fullBright), "&7" + this.t("не темнеет ночью и в тени", "does not darken at night or in shade", "не темніє вночі і в тіні"),
            lmb + this.t("переключить", "toggle", "перемкнути")), () -> o.fullBright = !o.fullBright);
        if (this.plugin.get(DecorManager.class).levelOf(this.world) != null) {
            this.toggle(5, this.icon(Material.ENDER_EYE, "&f" + this.t("Только для строителей", "Builders only", "Лише для будівельників"),
                this.onOff(o.builderOnly), "&7" + this.t("игроки не видят, служебная пометка", "players don't see it, a builder note", "гравці не бачать, службова позначка"),
                lmb + this.t("переключить", "toggle", "перемкнути")), () -> o.builderOnly = !o.builderOnly);
        }
        if (o.type != DecorObject.Type.MOB) {
            this.setItem(6, this.icon(Material.BEACON, "&f" + this.t("Дальность видимости", "View range", "Дальність видимості"),
                "&7x" + DecorTools.fmt(o.viewRange) + " &8(" + (int) (o.viewRange * 64) + " " + this.t("блоков", "blocks", "блоків") + ")",
                lmb + this.t("следующая", "next", "наступна")), e -> {
                o.viewRange = next(VIEW_RANGES, o.viewRange);
                this.changed();
            });
        }
        this.setItem(8, this.icon(Material.BARRIER, "&c" + this.t("Закрыть", "Close", "Закрити")), e -> e.getPlayer().closeInventory());

        // ---- по типу
        switch (o.type) {
            case TEXT:
                this.renderText(o, lmb);
                break;
            case BLOCK:
                this.setItem(9, this.icon(Material.GRASS_BLOCK, "&f" + this.t("Блок из второй руки", "Block from off hand", "Блок з другої руки"),
                    "&7" + o.block.replace("minecraft:", ""), lmb + this.t("взять", "take", "взяти")), e -> {
                    org.bukkit.block.data.BlockData data = DecorPackets.blockDataOf(e.getPlayer().getInventory().getItemInOffHand());
                    if (data == null) {
                        Tr.msg(e.getPlayer(), "&cВо второй руке нет блока.", "&cNo block in your off hand.", "&cУ другій руці немає блоку.");
                        return;
                    }
                    o.block = data.getAsString();
                    this.changed();
                });
                this.setItem(10, this.icon(Material.NAME_TAG, "&f" + this.t("Блок по названию", "Block by id", "Блок за назвою"),
                    "&7" + this.t("как в /setblock, можно с [свойствами]", "as in /setblock, [states] allowed", "як у /setblock, можна з [властивостями]"),
                    lmb + this.t("ввести в чат", "type in chat", "ввести в чат")), e -> this.ask(
                    this.t("Блок (например, oak_stairs[facing=east]):", "Block (e.g. oak_stairs[facing=east]):", "Блок (наприклад, oak_stairs[facing=east]):"), input -> {
                        String value = input.trim().toLowerCase(Locale.ROOT);
                        if (DecorPackets.blockData(value) == null) throw new IllegalArgumentException("bad block");
                        o.block = DecorPackets.blockData(value).getAsString();
                    }));
                break;
            case MOB:
                this.setItem(9, this.icon(Material.ZOMBIE_SPAWN_EGG, "&f" + this.t("Тип моба", "Mob type", "Тип моба"),
                    "&7" + o.mob, lmb + this.t("ввести в чат", "type in chat", "ввести в чат")), e -> this.ask(
                    this.t("Моб (pig, zombie, sniffer, camel...):", "Mob (pig, zombie, sniffer, camel...):", "Моб (pig, zombie, sniffer, camel...):"), input -> {
                        String value = input.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "");
                        if (DecorPackets.mobType(value) == null) throw new IllegalArgumentException("bad mob");
                        o.mob = value;
                    }));
                this.setItem(10, this.icon(Material.NAME_TAG, "&f" + this.t("Подпись", "Name", "Підпис"),
                    o.name.isEmpty() ? "&8" + this.t("нет", "none", "немає") : "&7" + o.name,
                    lmb + this.t("ввести в чат (0 убрать)", "type in chat (0 to clear)", "ввести в чат (0 прибрати)")), e -> this.ask(
                    this.t("Подпись над мобом (0 убрать):", "Name above the mob (0 to clear):", "Підпис над мобом (0 прибрати):"), input ->
                        o.name = input.trim().equals("-") || input.trim().equals("0") ? "" : input.trim()));
                this.toggle(11, this.icon(Material.EGG, "&f" + this.t("Детёныш", "Baby", "Дитинча"), this.onOff(o.baby),
                    "&8" + this.t("только у животных и жителей", "animals and villagers only", "лише у тварин і жителів"),
                    lmb + this.t("переключить", "toggle", "перемкнути")), () -> o.baby = !o.baby);
                break;
        }

        // ---- положение
        this.setItem(27, this.icon(Material.ENDER_PEARL, "&f" + this.t("Ко мне", "To me", "До мене"),
            "&7" + this.t("поставить туда, где ты стоишь", "move to where you stand", "поставити туди, де ти стоїш"),
            lmb + this.t("перенести", "move", "перенести")), e -> {
            Location at = e.getPlayer().getLocation();
            o.x = o.type == DecorObject.Type.BLOCK ? at.getBlockX() + 0.5D : at.getX();
            o.y = o.type == DecorObject.Type.BLOCK ? at.getBlockY() + 0.5D : at.getY();
            o.z = o.type == DecorObject.Type.BLOCK ? at.getBlockZ() + 0.5D : at.getZ();
            this.changed();
        });
        this.setItem(28, this.icon(Material.COMPASS, "&f" + this.t("Телепорт к объекту", "Teleport to it", "Телепорт до об'єкта"),
            lmb + this.t("телепорт", "teleport", "телепорт")), e -> {
            e.getPlayer().closeInventory();
            Location to = new Location(this.world, o.x, o.y, o.z, e.getPlayer().getLocation().getYaw(), e.getPlayer().getLocation().getPitch());
            ru.sortix.parkourbeat.world.TeleportUtils.teleportAsync(this.plugin, e.getPlayer(), to);
        });
        this.toggle(29, this.icon(Material.IRON_BARS, "&f" + this.t("Выровнять по сетке", "Snap to grid", "Вирівняти по сітці"),
            "&7" + this.t("координаты кратны 1/16", "coordinates snap to 1/16", "координати кратні 1/16"),
            lmb + this.t("выровнять", "snap", "вирівняти")), () -> {
            o.x = Math.round(o.x * 16) / 16.0D;
            o.y = Math.round(o.y * 16) / 16.0D;
            o.z = Math.round(o.z * 16) / 16.0D;
        });
        this.toggle(30, this.icon(Material.CLOCK, "&f" + this.t("Сбросить поворот", "Reset rotation", "Скинути поворот"),
            lmb + this.t("сбросить", "reset", "скинути")), () -> {
            o.yaw = 0F;
            o.pitch = 0F;
            o.roll = 0F;
        });
        if (o.type != DecorObject.Type.MOB) {
            this.toggle(31, this.icon(Material.SLIME_BALL, "&f" + this.t("Сбросить размер", "Reset size", "Скинути розмір"),
                lmb + this.t("сбросить", "reset", "скинути")), () -> o.scaleX = o.scaleY = o.scaleZ = 1F);
        }

        // ---- низ
        this.setItem(49, this.icon(Material.BOOK, "&f" + this.t("Копия", "Copy", "Копія"),
            "&7" + this.t("на том же месте, выбирается копия", "in the same place, the copy gets selected", "на тому ж місці, вибирається копія"),
            lmb + this.t("копировать", "copy", "копіювати")), e -> {
            DecorObject copy = o.copy();
            DecorManager decor = this.plugin.get(DecorManager.class);
            decor.add(this.world, copy);
            decor.select(e.getPlayer(), copy);
            decor.sync(e.getPlayer());
            new DecorObjectMenu(this.plugin, e.getPlayer(), copy).open(e.getPlayer());
        });
        this.setItem(53, this.icon(Material.LAVA_BUCKET, "&c" + this.t("Удалить", "Delete", "Видалити"),
            "&7Shift + <i:lmb> &c" + this.t("удалить насовсем", "delete for good", "видалити назовсім")), e -> {
            if (!e.isShift()) {
                Tr.msg(e.getPlayer(), "&7Удаление: Shift + клик.", "&7Delete with Shift + click.", "&7Видалення: Shift + клік.");
                return;
            }
            this.plugin.get(DecorManager.class).remove(this.world, o);
            this.plugin.get(DecorManager.class).sync(e.getPlayer());
            e.getPlayer().closeInventory();
            Tr.msg(e.getPlayer(), "&fОбъект #" + o.id + " удалён.", "&fObject #" + o.id + " deleted.", "&fОб'єкт #" + o.id + " видалено.");
        });
    }

    private void renderText(@NonNull DecorObject o, @NonNull String lmb) {
        this.setItem(9, this.icon(Material.WRITABLE_BOOK, "&f" + this.t("Текст", "Text", "Текст"),
            "&7" + this.t("\\n: новая строка, &-цвета, &#RRGGBB, <i:иконки>", "\\n: new line, &-colors, &#RRGGBB, <i:icons>", "\\n: новий рядок, &-кольори, &#RRGGBB, <i:іконки>"),
            lmb + this.t("ввести заново", "retype", "ввести заново"), "<i:rmb> &7" + this.t("добавить строку", "add a line", "додати рядок")), e -> {
            boolean add = !e.isLeft();
            this.ask(add ? this.t("Новая строка:", "New line:", "Новий рядок:") : this.t("Текст (\\n: перенос):", "Text (\\n: line break):", "Текст (\\n: перенос):"), input -> {
                String value = input.replace("\\n", "\n");
                o.text = add && !o.text.isEmpty() ? o.text + "\n" + value : value;
            });
        });
        int bg = indexOf(BACKGROUNDS, o.background);
        String[] bgNames = {this.t("нет", "none", "немає"), this.t("обычная", "default", "звичайна"), this.t("тёмная", "dark", "темна"),
            this.t("фиолетовая", "purple", "фіолетова"), this.t("светлая", "light", "світла")};
        this.setItem(10, this.icon(Material.BLACK_STAINED_GLASS, "&f" + this.t("Плашка", "Background", "Плашка"),
            "&7" + (bg >= 0 ? bgNames[bg] : "#" + String.format("%08X", o.background)),
            lmb + this.t("следующая", "next", "наступна"), "<i:rmb> &7" + this.t("своя (#AARRGGBB в чат)", "custom (#AARRGGBB in chat)", "своя (#AARRGGBB у чат)")), e -> {
            if (!e.isLeft()) {
                this.ask("#AARRGGBB:", input -> o.background = (int) Long.parseLong(input.replace("#", "").trim(), 16));
                return;
            }
            o.background = BACKGROUNDS[(Math.max(bg, -1) + 1) % BACKGROUNDS.length];
            this.changed();
        });
        this.toggle(11, this.icon(Material.COAL, "&f" + this.t("Тень текста", "Text shadow", "Тінь тексту"), this.onOff(o.shadow),
            lmb + this.t("переключить", "toggle", "перемкнути")), () -> o.shadow = !o.shadow);
        this.toggle(12, this.icon(Material.GLASS, "&f" + this.t("Видно сквозь блоки", "See through blocks", "Видно крізь блоки"), this.onOff(o.seeThrough),
            lmb + this.t("переключить", "toggle", "перемкнути")), () -> o.seeThrough = !o.seeThrough);
        String[] aligns = {this.t("по центру", "center", "по центру"), this.t("влево", "left", "ліворуч"), this.t("вправо", "right", "праворуч")};
        this.toggle(13, this.icon(Material.ITEM_FRAME, "&f" + this.t("Выравнивание", "Alignment", "Вирівнювання"), "&7" + aligns[o.align.ordinal()],
            lmb + this.t("следующее", "next", "наступне")), () -> o.align = DecorObject.Align.values()[(o.align.ordinal() + 1) % 3]);
        String[] boards = {this.t("стоит как табличка", "fixed like a sign", "стоїть як табличка"),
            this.t("крутится за игроком (по вертикали)", "turns to the player (vertical)", "крутиться за гравцем (по вертикалі)"),
            this.t("наклоняется за игроком", "tilts to the player", "нахиляється за гравцем"),
            this.t("всегда лицом к игроку", "always faces the player", "завжди обличчям до гравця")};
        this.toggle(14, this.icon(Material.PLAYER_HEAD, "&f" + this.t("Поворот к игроку", "Facing", "Поворот до гравця"), "&7" + boards[o.billboard.ordinal()],
            lmb + this.t("следующий", "next", "наступний")), () -> o.billboard = DecorObject.Billboard.values()[(o.billboard.ordinal() + 1) % 4]);
        this.setItem(15, this.icon(Material.STRING, "&f" + this.t("Ширина строки", "Line width", "Ширина рядка"), "&7" + o.lineWidth + " px",
            lmb + this.t("ввести в чат", "type in chat", "ввести в чат")), e -> this.ask(
            this.t("Ширина строки в пикселях (10-2000):", "Line width in pixels (10-2000):", "Ширина рядка в пікселях (10-2000):"),
            input -> o.lineWidth = Math.max(10, Math.min(2000, Integer.parseInt(input.trim())))));
        this.toggle(16, this.icon(Material.GRAY_DYE, "&f" + this.t("Прозрачность текста", "Text opacity", "Прозорість тексту"),
            "&7" + (o.textOpacity * 100 / 255) + "%", lmb + this.t("следующая", "next", "наступна")), () -> o.textOpacity = next(OPACITIES, o.textOpacity));

        // стили-заготовки
        this.toggle(18, this.icon(Material.GOLD_BLOCK, "&6&l" + this.t("Заголовок", "Title", "Заголовок"),
            "&7" + this.t("крупно, без плашки", "big, no background", "великий, без плашки"), lmb + this.t("применить", "apply", "застосувати")), () -> preset(o, 3F, 0, true));
        this.toggle(19, this.icon(Material.GOLD_INGOT, "&e" + this.t("Подзаголовок", "Subtitle", "Підзаголовок"),
            "&7" + this.t("средний, без плашки", "medium, no background", "середній, без плашки"), lmb + this.t("применить", "apply", "застосувати")), () -> preset(o, 1.5F, 0, true));
        this.toggle(20, this.icon(Material.OAK_SIGN, "&f" + this.t("Табличка", "Sign", "Табличка"),
            "&7" + this.t("обычный размер, плашка", "normal size, background", "звичайний розмір, плашка"), lmb + this.t("применить", "apply", "застосувати")), () -> preset(o, 1F, DecorObject.DEFAULT_BACKGROUND, false));
        this.toggle(21, this.icon(Material.PURPLE_STAINED_GLASS, "&d" + this.t("Панель", "Panel", "Панель"),
            "&7" + this.t("фиолетовая плашка в стиле сервера", "purple server-style panel", "фіолетова плашка в стилі сервера"), lmb + this.t("применить", "apply", "застосувати")), () -> preset(o, 1.2F, 0xA0300A50, true));
        this.toggle(22, this.icon(Material.PAPER, "&7" + this.t("Простой", "Plain", "Простий"),
            "&7" + this.t("без плашки и тени", "no background, no shadow", "без плашки і тіні"), lmb + this.t("применить", "apply", "застосувати")), () -> preset(o, 1F, 0, false));
    }

    private static void preset(@NonNull DecorObject o, float scale, int background, boolean shadow) {
        o.scaleX = o.scaleY = o.scaleZ = scale;
        o.background = background;
        o.shadow = shadow;
    }

    /** Ввод значения в чат; ошибка разбора - сообщение и снова меню. */
    private void ask(@NonNull String prompt, @NonNull Consumer<String> apply) {
        Player player = this.viewer;
        player.closeInventory();
        PlayersInputManager input = this.plugin.get(PlayersInputManager.class);
        if (input.isInputRequested(player)) return;
        player.sendMessage(PbText.of("<i:cube> &f" + prompt + " &8("
            + this.t("отмена: подожди 30 с", "wait 30 s to cancel", "скасувати: зачекай 30 с") + ")"));
        input.requestChatInput(player, 20 * 30).thenAccept(message -> {
            if (message == null) return;
            this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
                try {
                    apply.accept(message);
                    DecorManager decor = this.plugin.get(DecorManager.class);
                    decor.update(this.world, this.object);
                    decor.sync(player);
                } catch (Exception e) {
                    Tr.msg(player, "&cНе получилось разобрать: &f" + message, "&cCouldn't parse: &f" + message,
                        "&cНе вдалося розібрати: &f" + message);
                }
                if (player.getWorld() == this.world) new DecorObjectMenu(this.plugin, player, this.object).open(player);
            });
        });
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
        return -1;
    }

    private static int next(int[] values, int value) {
        int i = indexOf(values, value);
        return values[(i + 1) % values.length];
    }

    private static float next(float[] values, float value) {
        for (int i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - value) < 1.0E-4F) return values[(i + 1) % values.length];
        }
        return values[0];
    }
}
