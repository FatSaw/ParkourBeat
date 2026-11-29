package ru.sortix.parkourbeat.inventory.type.editor;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkEffectMeta;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.fog.FogEditing;
import ru.sortix.parkourbeat.fog.FogManager;
import ru.sortix.parkourbeat.fog.LevelFog;
import ru.sortix.parkourbeat.fog.SkyLook;
import ru.sortix.parkourbeat.inventory.ParkourBeatInventory;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.ui.Glyphs;
import ru.sortix.parkourbeat.ui.Icons;
import ru.sortix.parkourbeat.utils.text.PbText;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * СВОИ ЦВЕТА НЕБА: для неба уровня и для вставки неба в световом шоу.
 * <pre>
 *   [цвет неба]   [цвет заката]   [солнце]
 *                 [яркость заката] [луна]
 *   [сбросить]                    [назад]
 * </pre>
 * ЛКМ - выбрать (окно с палитрой или ползунком), ПКМ - вернуть обычное.
 */
public class SkyLookMenu extends ParkourBeatInventory implements EditLevelMenu {
    private final @NonNull EditActivity activity;
    private final @NonNull Supplier<SkyLook> getter;
    private final @NonNull Consumer<SkyLook> setter;
    private final @NonNull Consumer<Player> back;
    /** true - вставка шоу: «сбросить» значит «как раньше», а не «обычное небо». */
    private final boolean cue;

    public SkyLookMenu(@NonNull ParkourBeat plugin, String lang, @NonNull EditActivity activity,
                       @NonNull Supplier<SkyLook> getter, @NonNull Consumer<SkyLook> setter,
                       @NonNull Consumer<Player> back, boolean cue) {
        super(plugin, 5, lang, Glyphs.menuTitle((char) (0xE9B1 + Glyphs.localeSet(lang)),
            Icons.Icon.PENCIL.component().append(Component.text(" "))
                .append(PbText.of("&f" + Tr.t(lang, "Свои цвета неба", "Custom sky colors", "Свої кольори неба")))));
        this.activity = activity;
        this.getter = getter;
        this.setter = setter;
        this.back = back;
        this.cue = cue;
        this.render();
    }

    @NonNull
    private SkyLook look() {
        SkyLook look = this.getter.get();
        return look == null ? SkyLook.EMPTY : look;
    }

    private void set(@NonNull SkyLook look) {
        this.setter.accept(look);
    }

    private void reopen(@NonNull Player player) {
        new SkyLookMenu(this.plugin, this.lang, this.activity, this.getter, this.setter, this.back, this.cue).open(player);
    }

    private void render() {
        this.clearInventory();
        SkyLook look = this.look();

        if (!this.plugin.get(FogManager.class).isEnabled()) {
            this.setItem(1, 5, ItemUtils.create(Material.BARRIER, meta -> {
                meta.displayName(PbText.item("&c" + Tr.t(this.lang, "Небо выключено на сервере", "Sky is disabled on the server", "Небо вимкнено на сервері")));
                String problem = ru.sortix.parkourbeat.fog.FogVia.getProblem();
                meta.lore(List.of(PbText.item("&7" + Tr.t(this.lang, "причина: ", "reason: ", "причина: ") + "&f" + (problem == null ? "?" : problem))));
            }), null);
        }

        this.setItem(2, 3, this.colorItem(look.getSky(),
                Tr.t(this.lang, "Цвет неба", "Sky color", "Колір неба"),
                Tr.t(this.lang, "у горизонта чуть светлее, как в обычных биомах", "a bit lighter at the horizon, like in normal biomes", "біля горизонту трохи світліший, як у звичайних біомах")),
            event -> {
                if (!event.isLeft()) {
                    this.set(this.look().withSky(null));
                    this.render();
                    return;
                }
                FogEditing.askColor(this.plugin, event.getPlayer(), look.getSky(),
                    rgb -> this.set(this.look().withSky(rgb)), () -> this.reopen(event.getPlayer()));
            });

        this.setItem(2, 5, this.colorItem(look.getSunset(),
                Tr.t(this.lang, "Цвет заката", "Sunset color", "Колір заходу"),
                Tr.t(this.lang, "полоса у горизонта со стороны солнца", "the glow at the horizon on the sun side", "смуга біля горизонту з боку сонця")),
            event -> {
                if (!event.isLeft()) {
                    this.set(this.look().withSunset(null));
                    this.render();
                    return;
                }
                FogEditing.askColor(this.plugin, event.getPlayer(), look.getSunset(),
                    rgb -> this.set(this.look().withSunset(rgb)), () -> this.reopen(event.getPlayer()));
            });

        this.setItem(2, 7, this.bodyItem(false, look.getSun()), event -> this.bodyClick(event, false));
        this.setItem(3, 7, this.bodyItem(true, look.getMoon()), event -> this.bodyClick(event, true));

        if (look.getSunset() != null) {
            // Сила заката - это и есть альфа его цвета (ARGB): показываем её как прозрачность.
            int transparency = 100 - Math.round(look.getSunsetStrength() * 100.0F / 255.0F);
            this.setItem(3, 5, ItemUtils.create(Material.GLOWSTONE_DUST, meta -> {
                meta.displayName(PbText.item("&f" + Tr.t(this.lang, "Прозрачность заката", "Sunset transparency", "Прозорість заходу")));
                meta.lore(List.of(
                    PbText.item("&7" + Tr.t(this.lang, "сейчас: ", "now: ", "зараз: ") + "&f" + transparency + "%"),
                    PbText.item("&7" + Tr.t(this.lang, "0% - сплошной цвет, 100% - не видно", "0% - solid color, 100% - invisible", "0% - суцільний колір, 100% - не видно")),
                    Component.empty(),
                    PbText.item("<i:lmb> &7" + Tr.t(this.lang, "выбрать", "choose", "вибрати"))));
            }), event -> FogEditing.askNumber(this.plugin, event.getPlayer(),
                Tr.t(this.lang, "Прозрачность заката, %", "Sunset transparency, %", "Прозорість заходу, %"),
                0, 100, 0, 100, 1, transparency,
                value -> this.set(this.look().withSunsetStrength(Math.round((100.0F - value) * 255.0F / 100.0F))),
                () -> this.reopen(event.getPlayer())));
        }

        this.setItem(4, 3, ItemUtils.create(Material.BARRIER, meta -> {
            meta.displayName(PbText.item("&f" + (this.cue
                ? Tr.t(this.lang, "Как раньше", "As before", "Як раніше")
                : Tr.t(this.lang, "Обычное небо", "Normal sky", "Звичайне небо"))));
            meta.lore(List.of(PbText.item("&7" + (this.cue
                ? Tr.t(this.lang, "вставка не меняет цвета: остаются прошлые", "the cue keeps the previous colors", "вставка не змінює кольори: лишаються попередні")
                : Tr.t(this.lang, "убрать свои цвета у неба уровня", "remove custom colors from the level sky", "прибрати свої кольори в неба рівня")))));
        }), event -> {
            this.setter.accept(null);
            ru.sortix.parkourbeat.ui.UiSounds.toggle(event.getPlayer());
            this.back.accept(event.getPlayer());
        });

        this.setItem(4, 7, ItemUtils.create(Material.REDSTONE_TORCH, meta ->
                meta.displayName(PbText.item("&f" + Tr.t(this.lang, "Назад", "Back", "Назад")))),
            event -> this.back.accept(event.getPlayer()));
    }

    @NonNull
    private ItemStack bodyItem(boolean moon, @Nullable Float angle) {
        Material type = angle == null ? Material.GRAY_DYE : moon ? Material.CLOCK : Material.SUNFLOWER;
        return ItemUtils.create(type, meta -> {
            meta.displayName(PbText.item("&f" + (moon ? Tr.t(this.lang, "Луна", "Moon", "Місяць") : Tr.t(this.lang, "Солнце", "Sun", "Сонце"))));
            List<Component> lore = new ArrayList<>();
            lore.add(PbText.item("&7" + Tr.t(this.lang, "сейчас: ", "now: ", "зараз: ") + "&f" + (angle == null
                ? Tr.t(this.lang, "по времени суток", "by the time of day", "за часом доби")
                : LevelFog.formatDistance(angle) + "° " + (moon ? "" : sunName(this.lang, angle)))));
            lore.add(Component.empty());
            lore.add(PbText.item("<i:lmb> &7" + Tr.t(this.lang, "поставить на небе", "place in the sky", "поставити на небі")));
            lore.add(PbText.item("&7Shift + <i:lmb> &7" + Tr.t(this.lang, "ввести градусы", "enter degrees", "ввести градуси")));
            lore.add(PbText.item("<i:rmb> &7" + Tr.t(this.lang, "по времени суток", "by the time of day", "за часом доби")));
            meta.lore(lore);
        });
    }

    private void bodyClick(@NonNull ru.sortix.parkourbeat.inventory.event.ClickEvent event, boolean moon) {
        Player player = event.getPlayer();
        if (!event.isLeft()) {
            this.set(moon ? this.look().withMoon(null) : this.look().withSun(null));
            this.render();
            return;
        }
        java.util.function.Consumer<Float> apply = value -> this.set(moon ? this.look().withMoon(value) : this.look().withSun(value));
        if (event.isShift()) {
            Float current = moon ? this.look().getMoon() : this.look().getSun();
            FogEditing.askNumber(this.plugin, player,
                moon ? Tr.t(this.lang, "Луна, градусов", "Moon, degrees", "Місяць, градусів")
                    : Tr.t(this.lang, "Солнце, градусов", "Sun, degrees", "Сонце, градусів"),
                0, 360, 0, 360, 1, current == null ? (moon ? 270 : 90) : current,
                apply, () -> this.reopen(player));
            return;
        }
        ru.sortix.parkourbeat.fog.SkyAim.start(this.plugin, player, moon, this::look, apply, () -> this.reopen(player));
    }

    @NonNull
    static String sunName(@NonNull String lang, float angle) {
        float a = SkyLook.normalizeAngle(angle);
        if (a < 30 || a >= 330) return Tr.t(lang, "(полдень)", "(noon)", "(полудень)");
        if (a < 75) return Tr.t(lang, "(после полудня)", "(afternoon)", "(після полудня)");
        if (a < 110) return Tr.t(lang, "(закат)", "(sunset)", "(захід)");
        if (a < 250) return Tr.t(lang, "(под горизонтом)", "(below the horizon)", "(під горизонтом)");
        if (a < 290) return Tr.t(lang, "(рассвет)", "(sunrise)", "(світанок)");
        return Tr.t(lang, "(утро)", "(morning)", "(ранок)");
    }

    @NonNull
    private ItemStack colorItem(@Nullable Integer rgb, @NonNull String name, @NonNull String hint) {
        ItemStack item = new ItemStack(rgb == null ? Material.GRAY_DYE : Material.FIREWORK_STAR);
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (rgb != null && meta instanceof FireworkEffectMeta firework) {
            firework.setEffect(FireworkEffect.builder().withColor(Color.fromRGB(rgb)).build());
            firework.addItemFlags(ItemFlag.HIDE_POTION_EFFECTS);
        }
        meta.displayName(PbText.item("&f" + name));
        List<Component> lore = new ArrayList<>();
        lore.add(rgb == null
            ? PbText.item("&7" + Tr.t(this.lang, "сейчас: ", "now: ", "зараз: ") + "&f" + Tr.t(this.lang, "обычный", "normal", "звичайний"))
            : PbText.item("&7" + Tr.t(this.lang, "сейчас: ", "now: ", "зараз: ")).append(Component.text(SkyLook.hex(rgb) + " ███")
                .color(TextColor.color(rgb)).decoration(TextDecoration.ITALIC, false)));
        lore.add(PbText.item("&7" + hint));
        lore.add(Component.empty());
        lore.add(PbText.item("<i:lmb> &7" + Tr.t(this.lang, "выбрать в палитре", "pick from the palette", "вибрати в палітрі")));
        lore.add(PbText.item("<i:rmb> &7" + Tr.t(this.lang, "обычный", "normal", "звичайний")));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
