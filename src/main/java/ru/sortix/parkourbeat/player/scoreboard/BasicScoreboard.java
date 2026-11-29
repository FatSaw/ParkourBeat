package ru.sortix.parkourbeat.player.scoreboard;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.*;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class BasicScoreboard {
    private static final Scoreboard EMPTY_BOARD = Bukkit.getServer().getScoreboardManager().getNewScoreboard();
    public static final byte MAX_LINES = 15;

    protected final Plugin plugin;
    protected final Server server;
    protected final UUID viewerId;
    protected final Scoreboard scoreboard;
    protected final Objective objective;

    final List<BoardLine> lines = new ArrayList<>();
    private int lastEntryNumber = 0;

    /** Табло, у которых заголовок - логотип: ему раз в 2 тика меняется кадр блика. */
    private static final java.util.Set<BasicScoreboard> ANIMATED =
        java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final boolean animatedLogo;
    private volatile char lastLogo = 0;

    public BasicScoreboard(@NonNull Plugin plugin,
                           @NonNull Player viewer,
                           @NonNull Scoreboard scoreboard,
                           @NonNull Component title
    ) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.viewerId = viewer.getUniqueId();
        this.scoreboard = scoreboard;
        DisplaySlot slot = DisplaySlot.SIDEBAR;
        Objective objective = this.scoreboard.getObjective(viewer.getName() + "_" + slot.name());
        if (objective != null) objective.unregister();
        this.objective = this.scoreboard.registerNewObjective(
            UUID.randomUUID().toString().replace("-", "").substring(0, 16),
            "dummy",
            title,
            RenderType.INTEGER
        );
        this.objective.setDisplaySlot(slot);
        this.animatedLogo = title instanceof net.kyori.adventure.text.TextComponent
            && String.valueOf(ru.sortix.parkourbeat.ui.Glyphs.LOGO_SCORE)
            .equals(((net.kyori.adventure.text.TextComponent) title).content());
        org.bukkit.scoreboard.Scoreboard mainBoard = Bukkit.getScoreboardManager().getMainScoreboard();
        for (org.bukkit.scoreboard.Team mainTeam : mainBoard.getTeams()) {
            if (mainTeam.getName().startsWith("pb_")) {
                org.bukkit.scoreboard.Team newTeam = this.scoreboard.registerNewTeam(mainTeam.getName());
                newTeam.setAllowFriendlyFire(mainTeam.allowFriendlyFire());
                newTeam.setCanSeeFriendlyInvisibles(mainTeam.canSeeFriendlyInvisibles());
                newTeam.setColor(mainTeam.getColor());
                newTeam.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE, mainTeam.getOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE));
                for (String entry : mainTeam.getEntries()) {
                    newTeam.addEntry(entry);
                }
            }
        }
    }

    @NonNull
    public Component getTitle() {
        return this.objective.displayName();
    }

    @NonNull
    public BasicScoreboard setTitle(@Nullable Component title) {
        this.objective.displayName(title);
        this.hideNumbers(title);
        return this;
    }

    @NonNull
    private BasicScoreboard addLine(Component text) {
        if (this.lines.size() >= MAX_LINES) {
            throw new UnsupportedOperationException("Unable to add more than " + MAX_LINES + " lines");
        }

        StringBuilder entry = new StringBuilder();
        for (char ch : String.format("%04X", this.lastEntryNumber++).toLowerCase().toCharArray()) {
            entry.append('§').append(ch);
        }

        String teamName = "team" + (this.lines.size() + 1);
        Team team = this.scoreboard.getTeam(teamName);
        if (team == null) team = this.scoreboard.registerNewTeam(teamName);
        team.addEntry(entry.toString());

        BoardLine boardLine = new BoardLine(this, team);
        this.lines.add(boardLine);
        this.objective.getScore(boardLine.scoreEntry).setScore(0);

        if (text != null) boardLine.setText(text);

        return this;
    }
    @NonNull
    public BasicScoreboard setLines(@NonNull Component... lines) {
        return this.setLines(Arrays.asList(lines));
    }

    @NonNull
    public BasicScoreboard setLines(@NonNull List<Component> lines) {
        lines = panels(lines);
        int amountDelta = this.lines.size() - lines.size();
        if (amountDelta > 0) {
            for (int i = 0; i < amountDelta; i++) {
                this.lines.get(this.lines.size() - 1).removeLine();
            }
        } else if (amountDelta < 0) {
            for (int i = 0; i < -amountDelta; i++) {
                this.addLine(null);
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            this.lines.get(i).setText(lines.get(i));
        }
        return this;
    }

    // ---------------------------------------------------------------- плашки табло
    // Ванильный фон табло шейдер в РП прячет (core/gui.vsh). Вместо него у каждой строки
    // свой фон: невидимый символ-метка в начале строки, шейдер текста растягивает его
    // до правого края экрана. Пустые строки (разделители) метки не получают - на их месте
    // прозрачный зазор, и строки между разделителями выглядят отдельными плашками.
    // Метка: верх плашки / середина / низ / одна строка - у верха и низа срезаны углы.
    private static final char PANEL_TOP = '\uE0F0', PANEL_MID = '\uE0F1', PANEL_BOTTOM = '\uE0F2', PANEL_SINGLE = '\uE0F3';
    /** Плашка адреса: тоньше обычной и на 3 px выше (ближе к плашке над ней). */
    private static final char PANEL_SITE = '\uE0F5';
    /** Метка шириной 1 px занимает 2 px - откатываемся, чтобы текст стоял где стоял. */
    private static final String PANEL_BACK = ru.sortix.parkourbeat.ui.Glyphs.space(-2);
    /**
     * Отступы внутри плашки (как на референсе): заголовок - 6 px от края, строки под
     * заголовком - 9 px (иконки чуть правее заголовка), без заголовка - 6 px.
     * В конце строки +6 px: табло шире ровно настолько, и справа у самой длинной строки
     * те же 6 px, что слева у заголовка. Фон начинается с метки, до края экрана 3 px.
     */
    private static final int PAD_HEADER = 6, PAD_BODY = 9, PAD_PLAIN = 6, PAD_RIGHT = 6;
    private static final String HEADER_PREFIX = "\u2014 ";

    /** Заголовок плашки: «— ПРОФИЛЬ» капителью, фирменным цветом. */
    @NonNull
    public static Component header(@Nullable String lang, @NonNull String inRu, @NonNull String inEn, @NonNull String inUk) {
        int set = ru.sortix.parkourbeat.ui.Glyphs.localeSet(lang);
        String text = set == 1 ? inEn : set == 2 ? inUk : inRu;
        return ru.sortix.parkourbeat.utils.text.PbText.of("&#C77DFF&l" + HEADER_PREFIX
            + ru.sortix.parkourbeat.ui.SmallCaps.convert(text.toLowerCase(java.util.Locale.ROOT)));
    }

    // ---------------------------------------------------------------- цвета чисел
    /** Числа в табло - фирменным цветом, чуть светлее заголовка плашки (#C77DFF). */
    public static final String VALUE = "&#DDA8FF";
    private static final String[] RAMP = {"&#E6BCFF", "&#D29AF7", "&#B77BE3", "&#9A60C6", "&#7A4A9E"};

    /** Пинг: чем хуже, тем темнее (тот же фиолетовый). Без «мс». */
    @NonNull
    public static String pingValue(int ping) {
        int i = ping < 50 ? 0 : ping < 100 ? 1 : ping < 150 ? 2 : ping < 250 ? 3 : 4;
        return RAMP[i] + ping;
    }

    /** TPS: 20 - светлый, чем ниже, тем темнее. */
    @NonNull
    public static String tpsValue(double tps) {
        int i = tps >= 19.5 ? 0 : tps >= 18 ? 1 : tps >= 15 ? 2 : tps >= 10 ? 3 : 4;
        return RAMP[i] + tps;
    }

    /** Картинка «PARKOURBEAT.COM» (font/pb/sb_ip.png, 85 px): шейдер ставит её по центру плашки. */
    private static final char SITE_GLYPH = '\uE0F4';
    private static final int SITE_WIDTH = 85;

    /** Строка-плашка с адресом сервера по центру. Ставить между разделителями. */
    @NonNull
    public static Component site() {
        // цвет 5C B9 + ширина картинки - по нему шейдер узнаёт надпись и центрирует
        return Component.text(String.valueOf(SITE_GLYPH))
            .color(net.kyori.adventure.text.format.TextColor.color(0x5C, 0xB9, SITE_WIDTH))
            .decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false)
            .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false);
    }

    private static String plain(@Nullable Component line) {
        return line == null ? "" : net.kyori.adventure.text.serializer.plain.PlainComponentSerializer.plain().serialize(line);
    }

    private static boolean isSeparator(@Nullable Component line) {
        return plain(line).isBlank();
    }

    @NonNull
    private static List<Component> panels(@NonNull List<Component> lines) {
        List<Component> out = new ArrayList<>(lines.size());
        boolean groupHasHeader = false;
        for (int i = 0; i < lines.size(); i++) {
            Component line = lines.get(i);
            if (isSeparator(line)) {
                out.add(line);
                continue;
            }
            boolean first = i == 0 || isSeparator(lines.get(i - 1));
            boolean last = i == lines.size() - 1 || isSeparator(lines.get(i + 1));
            String text = plain(line);
            boolean header = text.startsWith(HEADER_PREFIX);
            if (first) groupHasHeader = header;
            boolean site = text.indexOf(SITE_GLYPH) >= 0;
            int pad = site ? 0 : header ? PAD_HEADER : groupHasHeader ? PAD_BODY : PAD_PLAIN;
            char mark = site ? PANEL_SITE : first && last ? PANEL_SINGLE : first ? PANEL_TOP : last ? PANEL_BOTTOM : PANEL_MID;
            out.add(Component.empty()
                .append(ru.sortix.parkourbeat.ui.Glyphs.glyph(mark + PANEL_BACK + ru.sortix.parkourbeat.ui.Glyphs.space(pad)))
                .append(line)
                .append(ru.sortix.parkourbeat.ui.Glyphs.glyph(ru.sortix.parkourbeat.ui.Glyphs.space(PAD_RIGHT))));
        }
        return out;
    }

    @NonNull
    public BasicScoreboard show() {
        this.setViewerScoreboard(this.scoreboard);
        if (this.animatedLogo) ANIMATED.add(this);
        return this;
    }

    @NonNull
    public BasicScoreboard hide() {
        ANIMATED.remove(this);
        this.setViewerScoreboard(null);
        return this;
    }

    /** Ставит кадр логотипа всем живым табло. Пакет уходит, только если кадр сменился. */
    public static void animateLogos(char frame) {
        for (BasicScoreboard board : ANIMATED) {
            Player owner = board.server.getPlayer(board.viewerId);
            char shown = owner != null && !ru.sortix.parkourbeat.ui.HudSettings.logo(owner)
                ? ru.sortix.parkourbeat.ui.Glyphs.LOGO_SCORE : frame;
            if (board.lastLogo == shown) continue;
            try {
                Component logo = Component.text(String.valueOf(shown));
                board.objective.displayName(logo);
                board.lastLogo = shown;
                board.hideNumbers(logo);
            } catch (IllegalStateException e) {
                ANIMATED.remove(board);
            }
        }
    }

    /** Красные цифры справа - прочь (клиенты 1.20.3+, см. ui/ScoreNumbers). */
    private void hideNumbers(@NonNull Component title) {
        Player player = this.server.getPlayer(this.viewerId);
        if (player != null) ru.sortix.parkourbeat.ui.ScoreNumbers.hide(player, this.objective.getName(), title);
    }

    private void setViewerScoreboard(@Nullable Scoreboard scoreboard) {
        Player player = this.server.getPlayer(this.viewerId);
        if (player != null) {
            player.setScoreboard(scoreboard == null ? EMPTY_BOARD : scoreboard);
        }
            if (scoreboard != null) this.hideNumbers(this.objective.displayName());
    }
}
