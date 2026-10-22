package ru.sortix.parkourbeat.inventory.type.editor;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.activity.type.EditActivity;
import ru.sortix.parkourbeat.inventory.ParkourBeatInventory;
import ru.sortix.parkourbeat.item.ItemUtils;
import ru.sortix.parkourbeat.levels.Level;
import ru.sortix.parkourbeat.player.music.MusicTrack;
import ru.sortix.parkourbeat.player.music.TrackSlicerBridge;
import ru.sortix.parkourbeat.utils.text.PbText;
import ru.sortix.parkourbeat.digger.*;

import java.util.List;

public class AutoLightShowMenu extends ParkourBeatInventory implements EditLevelMenu {
    private final @NonNull EditActivity activity;
    private final @NonNull Level level;
    private DiggerShowIntensity intensity = DiggerShowIntensity.MEDIUM;
    private boolean applyBiomes = true;

    public AutoLightShowMenu(@NonNull ParkourBeat plugin, String lang, @NonNull EditActivity activity) {
        super(plugin, 6, lang, ru.sortix.parkourbeat.ui.Glyphs.menuTitle((char) (0xE94E + ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang)), ru.sortix.parkourbeat.ui.Icons.Icon.PENCIL.component().append(net.kyori.adventure.text.Component.text(" ")).append(PbText.of("&8Автоматическое шоу"))));
        this.activity = activity;
        this.level = activity.getLevel();
        this.updateItems();
    }

    private void updateItems() {
        this.clearInventory();

        DiggerShowIntensity[] intensities = DiggerShowIntensity.values();
        for (int i = 0; i < intensities.length; i++) {
            DiggerShowIntensity intn = intensities[i];
            boolean chosen = intn == this.intensity;
            this.setItem(2, 3 + i, ItemUtils.create(intn.getIcon(), meta -> {
                meta.displayName(PbText.item((chosen ? "&a&l" : "&8") + intn.getDisplay()));
                meta.lore(List.of(PbText.item("&7" + intn.getHint())));
                if (chosen) meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }), event -> {
                this.intensity = intn;
                ru.sortix.parkourbeat.ui.UiSounds.click(event.getPlayer());
                this.updateItems();
            });
        }

        this.setItem(3, 5, ItemUtils.create(this.applyBiomes ? Material.LIME_DYE : Material.GRAY_DYE, meta -> {
            meta.displayName(PbText.item("&fГенерировать биомы"));
            meta.lore(List.of(
                PbText.item("&7Биомы красивее, но могут вызвать"),
                PbText.item("&7просадку фпс когда сгенерится"),
                Component.empty(),
                PbText.item(this.applyBiomes ? "&aВключено" : "&cВыключено")
            ));
        }), event -> {
            this.applyBiomes = !this.applyBiomes;
            ru.sortix.parkourbeat.ui.UiSounds.click(event.getPlayer());
            this.updateItems();
        });

        this.setItem(5, 5, ItemUtils.create(Material.NETHER_STAR, meta -> {
            meta.displayName(PbText.item("&d&lСгенерировать шоу"));
            meta.lore(List.of(
                PbText.item("&cВНИМАНИЕ: Старое цветовое шоу,"),
                PbText.item("&cпогода, небо и биомы будут удалены!"),
                PbText.item("&8(Прыжковые зоны, порталы и двери останутся)")
            ));
        }), event -> this.run(event.getPlayer()));

        this.setItem(6, 5, ru.sortix.parkourbeat.inventory.RegularItems.closeInventory(this.lang),
            event -> event.getPlayer().closeInventory());

        this.setItem(6, 9, ItemUtils.create(Material.REDSTONE_TORCH, meta ->
            meta.displayName(PbText.item("&eНазад").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false))
        ), event -> new LightShowMenu(this.plugin, this.lang, this.activity).open(event.getPlayer()));

        this.fillBorder();
    }

    private void run(Player player) {
        MusicTrack track = this.level.getLevelSettings().getGameSettings().getMusicTrack();
        if (track == null) {
            player.sendMessage(PbText.of("&cСначала выбери трек уровня."));
            return;
        }

        ParkourBeat plugin = (ParkourBeat) this.plugin;
        player.closeInventory();

        DiggerAnalysis local = DiggerAnalysisStore.load(plugin, track.getId());
        if (local != null) {
            this.apply(player, local, "разбор скрипта");
            return;
        }

        java.io.File file = DiggerTrackAnalyzer.findTrackFile(plugin, track.getId());
        if (file != null) {
            player.sendMessage(PbText.of("&7Разбираю трек..."));
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                DiggerTrackAnalyzer.Result result = DiggerTrackAnalyzer.analyze(file);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (result == null) {
                        this.askProxy(player, track);
                        return;
                    }
                    DiggerAnalysis analysis = result.toAnalysis(track.getId());
                    analysis.setDurationMillis(result.durationMillis);
                    this.apply(player, analysis, "локальный файл");
                });
            });
            return;
        }

        this.askProxy(player, track);
    }

    private void askProxy(Player player, MusicTrack track) {
        ParkourBeat plugin = (ParkourBeat) this.plugin;
        TrackSlicerBridge bridge = plugin.get(TrackSlicerBridge.class);

        if (bridge == null || !bridge.requestAnalysis(player, track.getId(), analysis -> {
            if (!player.isOnline()) return;
            if (analysis == null) {
                player.sendMessage(PbText.of("&cПрокси не смогла разобрать трек."));
                return;
            }
            this.apply(player, analysis, "разбор на прокси");
        })) {
            player.sendMessage(PbText.of("&cМост с прокси недоступен."));
            return;
        }

        player.sendMessage(PbText.of("&7Прокси разбирает трек, это несколько секунд..."));
    }

    private void apply(Player player, DiggerAnalysis analysis, String source) {
        DiggerAutoShow.Report showReport = DiggerAutoShow.generate(this.level, analysis, this.intensity, this.applyBiomes);

        if (showReport != null && showReport.total() > 0) {
            player.sendMessage(PbText.of("&bСветовое шоу сгенерировано&7: разделов &f" + showReport.sections
                + " &8| &7небо &f" + showReport.skyCues
                + " &7вспышки &f" + showReport.flashCues
                + " &7чудеса &f" + showReport.wonders
                + " &7биомы &f" + showReport.biomeZones));
        }
        player.sendMessage(PbText.of("&7Источник ритма: &f" + source));
        ru.sortix.parkourbeat.ui.UiSounds.play(player, ru.sortix.parkourbeat.ui.UiSounds.Kind.OPEN, 1f);

        this.activity.applyBaseSkyToAllEditors();
        this.activity.updateInventoriesOfAllEditors(LightShowMenu.class, LightShowMenu::updateItems);
    }
}
