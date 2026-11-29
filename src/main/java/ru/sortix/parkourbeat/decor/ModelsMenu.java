package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.ActivityManager;
import ru.sortix.parkourbeat.activity.UserActivity;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.decor.model.BdeClient;
import ru.sortix.parkourbeat.inventory.ParkourBeatInventory;
import ru.sortix.parkourbeat.player.input.PlayersInputManager;
import ru.sortix.parkourbeat.ui.Glyphs;
import ru.sortix.parkourbeat.ui.Icons;
import ru.sortix.parkourbeat.utils.lang.PlayerLang;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.ArrayList;
import java.util.List;

/**
 * «ГОТОВЫЕ МОДЕЛИ»: код экспорта с block-display.com набирается кнопками-цифрами.
 * <pre>
 *   строка 1: ссылка на сайт и как получить код
 *   строка 2: шесть ячеек кода и «Создать»
 *   ниже: цифры 1..9, внизу «Стереть», 0, «Сбросить»
 * </pre>
 */
public class ModelsMenu extends ParkourBeatInventory {
    private static final int CODE_LENGTH = 6;
    private static final int[] CELLS = {10, 11, 12, 13, 14, 15};
    private static final int CREATE = 16;
    private static final int[] DIGIT_SLOTS = {49, 21, 22, 23, 30, 31, 32, 39, 40, 41}; // 0..9

    private final @NonNull Player viewer;
    private final StringBuilder code;

    public ModelsMenu(@NonNull ParkourBeat plugin, @NonNull Player viewer) {
        this(plugin, viewer, "");
    }

    private ModelsMenu(@NonNull ParkourBeat plugin, @NonNull Player viewer, @NonNull String code) {
        super(plugin, 6, PlayerLang.of(viewer), Glyphs.menuTitle(Glyphs.toolMenu(Glyphs.TOOL_MODELS, PlayerLang.of(viewer)), null));
        this.viewer = viewer;
        this.code = new StringBuilder(code);
        this.render();
    }

    @NonNull
    private String t(@NonNull String ru, @NonNull String en, @NonNull String uk) {
        return Tr.t(this.lang, ru, en, uk);
    }

    @NonNull
    private ItemStack button(@NonNull String icon, boolean selected, @NonNull String name, @NonNull String... lore) {
        ItemStack stack = Icons.editor(icon, selected ? Icons.ButtonState.SELECTED : Icons.ButtonState.NORMAL);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(PbText.item("&f" + name));
        List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(PbText.item(line));
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }

    private void render() {
        String lmb = "<i:lmb> &7";
        String rmb = "<i:rmb> &7";
        this.setItem(4, this.button("dm_link", false, this.t("Где взять модель", "Where to get a model", "Де взяти модель"),
            "&7" + this.t("1. Открой сайт с моделями (ссылка в чат)", "1. Open the models site (link in chat)", "1. Відкрий сайт із моделями (посилання в чат)"),
            "&7" + this.t("2. Выбери понравившуюся модель", "2. Pick a model you like", "2. Вибери модель, що сподобалась"),
            "&7" + this.t("3. Оранжевая кнопка «Get the command»", "3. The orange «Get the command» button", "3. Помаранчева кнопка «Get the command»"),
            "&7" + this.t("4. «Экспорт на сервер», там будет код", "4. «Export to server» shows a code", "4. «Експорт на сервер», там буде код"),
            "&7" + this.t("5. Набери код цифрами ниже", "5. Type the code with the digits below", "5. Набери код цифрами нижче"),
            "&8" + this.t("код работает 10 минут", "a code lasts 10 minutes", "код працює 10 хвилин"),
            "", lmb + this.t("ссылка на сайт в чат", "site link in chat", "посилання на сайт у чат")), e -> this.sendLink(e.getPlayer()));

        for (int i = 0; i < CODE_LENGTH; i++) {
            boolean filled = i < this.code.length();
            String digit = filled ? String.valueOf(this.code.charAt(i)) : "";
            ItemStack cell = filled
                ? this.button("dm_n" + digit, true, this.t("Код: ", "Code: ", "Код: ") + "&e" + this.code,
                    rmb + this.t("ввести код в чат", "type the code in chat", "ввести код у чат"))
                : this.button("dm_cell", false, this.t("Код: ", "Code: ", "Код: ") + "&8" + (this.code.length() == 0 ? "-" : this.code.toString()),
                    "&7" + this.t("набери цифрами ниже", "type it with the digits below", "набери цифрами нижче"),
                    rmb + this.t("или ввести код в чат", "or type the code in chat", "або ввести код у чат"));
            this.setItem(CELLS[i], cell, e -> {
                if (!e.isLeft()) this.askCode(e.getPlayer());
            });
        }
        boolean ready = this.code.length() == CODE_LENGTH;
        this.setItem(CREATE, this.button("dm_create", ready, ready ? "&a" + this.t("Создать модель", "Create the model", "Створити модель")
                : "&8" + this.t("Создать модель", "Create the model", "Створити модель"),
            ready ? lmb + this.t("загрузить и поставить перед собой", "download and place it in front of you", "завантажити й поставити перед собою")
                : "&7" + this.t("сначала набери все 6 цифр", "type all 6 digits first", "спочатку набери всі 6 цифр"),
            "&8" + this.t("потом сразу откроется редактор декора", "the decor editor opens right after", "потім одразу відкриється редактор декору")), e -> {
            if (this.code.length() == CODE_LENGTH) this.create(e.getPlayer());
            else this.deny(e.getPlayer());
        });

        for (int d = 0; d <= 9; d++) {
            final int digit = d;
            this.setItem(DIGIT_SLOTS[d], this.button("dm_n" + d, false, "&f" + d), e -> {
                if (this.code.length() >= CODE_LENGTH) {
                    this.deny(e.getPlayer());
                    return;
                }
                this.code.append(digit);
                e.getPlayer().playSound(e.getPlayer().getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 1.2F + digit * 0.05F);
                this.reopen(e.getPlayer());
            });
        }
        this.setItem(48, this.button("dm_erase", false, this.t("Стереть цифру", "Erase a digit", "Стерти цифру")), e -> {
            if (this.code.length() == 0) return;
            this.code.setLength(this.code.length() - 1);
            e.getPlayer().playSound(e.getPlayer().getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 0.9F);
            this.reopen(e.getPlayer());
        });
        this.setItem(50, this.button("dm_clear", false, this.t("Сбросить код", "Reset the code", "Скинути код")), e -> {
            this.code.setLength(0);
            e.getPlayer().playSound(e.getPlayer().getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 0.7F);
            this.reopen(e.getPlayer());
        });
        // Неприметная кнопка в углу: код можно просто вставить в чат.
        ItemStack paste = Icons.editor("dm_cell", Icons.ButtonState.DISABLED);
        ItemMeta pasteMeta = paste.getItemMeta();
        pasteMeta.displayName(PbText.item("&7" + this.t("Вставить код в чат", "Paste the code in chat", "Вставити код у чат")));
        pasteMeta.lore(List.of(PbText.item(lmb + this.t("нажми и вставь код в чат", "click and paste the code in chat", "натисни й встав код у чат"))));
        pasteMeta.addItemFlags(ItemFlag.values());
        paste.setItemMeta(pasteMeta);
        this.setItem(53, paste, e -> this.askCode(e.getPlayer()));

        this.setItem(45, this.button("dm_exit", false, this.t("Назад", "Back", "Назад")), e -> {
            UserActivity activity = this.plugin.get(ActivityManager.class).getActivity(e.getPlayer());
            if (activity instanceof EditActivity edit) {
                new ru.sortix.parkourbeat.inventory.type.editor.EditorMainMenu(this.plugin, this.lang, edit).open(e.getPlayer());
            } else {
                e.getPlayer().closeInventory();
            }
        });
    }

    private void reopen(@NonNull Player player) {
        new ModelsMenu(this.plugin, player, this.code.toString()).open(player);
    }

    private void deny(@NonNull Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4F, 0.8F);
    }

    private void sendLink(@NonNull Player player) {
        player.closeInventory();
        Component link = Component.text("block-display.com", NamedTextColor.GOLD)
            .clickEvent(ClickEvent.openUrl(BdeClient.MODELS_URL))
            .hoverEvent(HoverEvent.showText(Component.text(BdeClient.MODELS_URL)));
        player.sendMessage(PbText.of("<i:cube> &f" + this.t("Модели: ", "Models: ", "Моделі: ")).append(link)
            .append(PbText.of(" &8" + this.t("(нажми)", "(click)", "(натисни)"))));
        Tr.msg(player, "&7Выбери модель, оранжевая кнопка «Get the command», потом «Экспорт на сервер» и набери код в меню «Готовые модели».",
            "&7Pick a model, the orange «Get the command» button, then «Export to server», and type the code in «Ready models».",
            "&7Вибери модель, помаранчева кнопка «Get the command», потім «Експорт на сервер» і набери код у меню «Готові моделі».");
    }

    private void askCode(@NonNull Player player) {
        player.closeInventory();
        PlayersInputManager input = this.plugin.get(PlayersInputManager.class);
        if (input.isInputRequested(player)) return;
        Tr.msg(player, "&fКод модели (6 цифр):", "&fModel code (6 digits):", "&fКод моделі (6 цифр):");
        input.requestChatInput(player, 20 * 30).thenAccept(message -> {
            if (message == null) return;
            String digits = message.replaceAll("[^0-9]", "");
            this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
                if (digits.length() != CODE_LENGTH) {
                    Tr.msg(player, "&cНужно ровно 6 цифр.", "&cExactly 6 digits are needed.", "&cПотрібно рівно 6 цифр.");
                    new ModelsMenu(this.plugin, player, "").open(player);
                    return;
                }
                this.plugin.get(DecorTools.class).loadModel(player, digits);
            });
        });
    }

    private void create(@NonNull Player player) {
        player.closeInventory();
        this.plugin.get(DecorTools.class).loadModel(player, this.code.toString());
    }
}
