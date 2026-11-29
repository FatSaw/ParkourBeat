package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.lifecycle.PluginManager;
import ru.sortix.parkourbeat.utils.text.PbText;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /holo} - голограммы (TextDisplay) командами, как в плагинах голограмм.
 * <p>
 * Команды работают с выбранной голограммой. Выбор общий с редактором декора;
 * если ничего не выбрано, берётся голограмма под взглядом или ближайшая (8 блоков).
 * Права - как у декора: строитель уровня в редакторе или {@code parkourbeat.decor.admin}.
 */
public class HoloCommand implements PluginManager {
    private static final Map<String, Integer> BACKGROUNDS = new LinkedHashMap<>();
    private static final Map<String, String> COLORS = new LinkedHashMap<>();

    static {
        BACKGROUNDS.put("none", 0x00000000);
        BACKGROUNDS.put("default", DecorObject.DEFAULT_BACKGROUND);
        BACKGROUNDS.put("dark", 0xB0000000);
        BACKGROUNDS.put("black", 0xFF000000);
        BACKGROUNDS.put("light", 0x60FFFFFF);
        BACKGROUNDS.put("white", 0xC0FFFFFF);
        BACKGROUNDS.put("gray", 0xA0404040);
        BACKGROUNDS.put("red", 0xA0A01010);
        BACKGROUNDS.put("orange", 0xA0C05010);
        BACKGROUNDS.put("gold", 0xA0A07800);
        BACKGROUNDS.put("yellow", 0xA0B0A000);
        BACKGROUNDS.put("green", 0xA0108020);
        BACKGROUNDS.put("lime", 0xA050B010);
        BACKGROUNDS.put("aqua", 0xA0108090);
        BACKGROUNDS.put("blue", 0xA0102890);
        BACKGROUNDS.put("purple", 0xA0300A50);
        BACKGROUNDS.put("pink", 0xA0B03070);

        COLORS.put("white", "&f");
        COLORS.put("gray", "&7");
        COLORS.put("dark_gray", "&8");
        COLORS.put("black", "&0");
        COLORS.put("red", "&c");
        COLORS.put("dark_red", "&4");
        COLORS.put("gold", "&6");
        COLORS.put("yellow", "&e");
        COLORS.put("green", "&a");
        COLORS.put("dark_green", "&2");
        COLORS.put("aqua", "&b");
        COLORS.put("dark_aqua", "&3");
        COLORS.put("blue", "&9");
        COLORS.put("dark_blue", "&1");
        COLORS.put("purple", "&5");
        COLORS.put("pink", "&d");
    }

    private static final List<String> SUBS = Arrays.asList(
        "create", "delete", "select", "list", "near", "info", "lines",
        "settext", "setline", "addline", "insertline", "delline", "color",
        "background", "opacity", "shadow", "seethrough", "align", "billboard", "width",
        "scale", "move", "movehere", "tphere", "tp", "rotate", "face",
        "glow", "bright", "range", "reach", "click", "copy", "edit", "editor", "removeold", "scanold", "help");

    private final @NonNull ParkourBeat plugin;
    private final Command command;
    /** {@code /bde spawn <код>} - быстрая команда, которую сайт BDEngine копирует сам. */
    private final Command bde;

    public HoloCommand(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.command = new Command("holo", "Голограммы ParkourBeat", "/holo help", Arrays.asList("hologram", "pbholo")) {
            @Override
            public boolean execute(@NonNull CommandSender sender, @NonNull String label, @NonNull String[] args) {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("Only for players");
                    return true;
                }
                try {
                    HoloCommand.this.run((Player) sender, args);
                } catch (NumberFormatException e) {
                    Tr.msg((Player) sender, "&cНужно число.", "&cA number is needed.", "&cПотрібне число.");
                }
                return true;
            }

            @Override
            public @NonNull List<String> tabComplete(@NonNull CommandSender sender, @NonNull String alias, @NonNull String[] args) {
                return HoloCommand.this.complete(args);
            }
        };
        plugin.getServer().getCommandMap().register("parkourbeat", this.command);
        this.bde = new Command("bde", "Модели BDEngine", "/bde spawn <код>", Collections.emptyList()) {
            @Override
            public boolean execute(@NonNull CommandSender sender, @NonNull String label, @NonNull String[] args) {
                if (!(sender instanceof Player)) return true;
                Player player = (Player) sender;
                String digits = String.join(" ", args).replaceAll("[^0-9]", "");
                if (digits.length() == 6) HoloCommand.this.tools().loadModel(player, digits);
                else if (HoloCommand.this.tools().checkAccess(player)) new ModelsMenu(HoloCommand.this.plugin, player).open(player);
                return true;
            }

            @Override
            public @NonNull List<String> tabComplete(@NonNull CommandSender sender, @NonNull String alias, @NonNull String[] args) {
                return args.length <= 1 ? filter(Collections.singletonList("spawn"), args.length == 0 ? "" : args[0]) : Collections.emptyList();
            }
        };
        plugin.getServer().getCommandMap().register("parkourbeat", this.bde);
    }

    private DecorManager decor() {
        return this.plugin.get(DecorManager.class);
    }

    private DecorTools tools() {
        return this.plugin.get(DecorTools.class);
    }

    // ================================================================ подсказки

    @NonNull
    private List<String> complete(@NonNull String[] args) {
        if (args.length <= 1) return filter(SUBS, args.length == 0 ? "" : args[0]);
        String sub = args[0].toLowerCase(Locale.ROOT);
        String last = args[args.length - 1];
        if (args.length == 2) {
            switch (sub) {
                case "background":
                case "bg":
                    return filter(new ArrayList<>(BACKGROUNDS.keySet()), last);
                case "color":
                    return filter(new ArrayList<>(COLORS.keySet()), last);
                case "shadow":
                case "seethrough":
                case "bright":
                    return filter(Arrays.asList("on", "off"), last);
                case "glow":
                    return filter(Arrays.asList("on", "off", "white", "gold", "red", "green", "blue", "purple"), last);
                case "align":
                    return filter(Arrays.asList("center", "left", "right"), last);
                case "billboard":
                    return filter(Arrays.asList("fixed", "vertical", "horizontal", "center"), last);
                case "move":
                    return filter(Arrays.asList("up", "down", "north", "south", "east", "west", "here"), last);
                case "removeold":
                    return filter(Arrays.asList("look", "5", "10", "20"), last);
                case "click":
                    return filter(Arrays.asList("left", "right", "both", "clear"), last);
                case "setline":
                case "insertline":
                case "delline":
                    return Collections.singletonList("1");
                default:
                    return Collections.emptyList();
            }
        }
        return Collections.emptyList();
    }

    @NonNull
    private static List<String> filter(@NonNull List<String> options, @NonNull String start) {
        List<String> out = new ArrayList<>();
        for (String o : options) if (o.startsWith(start.toLowerCase(Locale.ROOT))) out.add(o);
        return out;
    }

    // ================================================================ команды

    private void run(@NonNull Player player, @NonNull String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            this.help(player);
            return;
        }
        if (!this.tools().checkAccess(player)) return;
        String sub = args[0].toLowerCase(Locale.ROOT);
        String rest = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        World world = player.getWorld();
        DecorManager decor = this.decor();

        switch (sub) {
            case "create":
            case "new": {
                if (rest.isEmpty()) {
                    this.usage(player, "/holo create <текст, \\n: новая строка>");
                    return;
                }
                DecorObject o = this.tools().createText(player, rest);
                Tr.msg(player, "&fГолограмма &e#" + o.id + "&f создана и выбрана.", "&fHologram &e#" + o.id + "&f created and selected.",
                    "&fГолограму &e#" + o.id + "&f створено й вибрано.");
                return;
            }
            case "select": {
                DecorObject o;
                if (!rest.isEmpty()) {
                    o = this.byId(world, rest);
                } else {
                    o = this.lookedOrNear(player);
                }
                if (o == null) {
                    this.none(player);
                    return;
                }
                decor.select(player, o);
                decor.refreshHighlights(player);
                Tr.msg(player, "&fВыбрана &e#" + o.id, "&fSelected &e#" + o.id, "&fВибрано &e#" + o.id);
                return;
            }
            case "list":
            case "near": {
                List<DecorObject> texts = new ArrayList<>();
                Location at = player.getLocation();
                for (DecorObject o : decor.objects(world)) {
                    if (o.type != DecorObject.Type.TEXT) continue;
                    if (sub.equals("near") && distSq(o, at) > 32 * 32) continue;
                    texts.add(o);
                }
                texts.sort((a, b) -> Double.compare(distSq(a, at), distSq(b, at)));
                Tr.msg(player, "&fГолограммы: " + texts.size(), "&fHolograms: " + texts.size(), "&fГолограми: " + texts.size());
                for (int i = 0; i < Math.min(15, texts.size()); i++) {
                    DecorObject o = texts.get(i);
                    String first = DecorPackets.plainLines(o)[0];
                    if (first.length() > 30) first = first.substring(0, 30) + "…";
                    player.sendMessage(PbText.of("&8 #" + o.id + " &7" + (int) Math.sqrt(distSq(o, at)) + "м &f" + first)
                        .clickEvent(ClickEvent.runCommand("/holo select " + o.id))
                        .hoverEvent(HoverEvent.showText(Component.text("/holo select " + o.id))));
                }
                return;
            }
            case "removeold": {
                int removed;
                if (rest.isEmpty() || rest.equalsIgnoreCase("look")) {
                    removed = OldHolograms.removeLooked(player);
                } else {
                    removed = OldHolograms.removeNear(player, Math.max(1, Math.min(64, Double.parseDouble(rest))));
                }
                Tr.msg(player, removed == 0 ? "&7Старых голограмм не найдено. Проверь &e/holo scanold" : "&fУдалено старых: " + removed,
                    removed == 0 ? "&7No old holograms found. Check &e/holo scanold" : "&fOld ones deleted: " + removed,
                    removed == 0 ? "&7Старих голограм не знайдено. Перевір &e/holo scanold" : "&fВидалено старих: " + removed);
                return;
            }
            case "scanold": {
                List<OldHolograms.Found> found = OldHolograms.scan(player, rest.isEmpty() ? 16 : Double.parseDouble(rest));
                Tr.msg(player, "&fПохоже на голограммы рядом: " + found.size(), "&fHologram-like things nearby: " + found.size(),
                    "&fСхоже на голограми поруч: " + found.size());
                for (int i = 0; i < Math.min(20, found.size()); i++) {
                    OldHolograms.Found f = found.get(i);
                    player.sendMessage(PbText.of("&8 " + (int) f.at.distance(player.getLocation()) + "м &7" + f.what));
                }
                if (found.isEmpty()) {
                    Tr.msg(player, "&7Если голограмму видно, а тут её нет, это пакеты другого плагина: удалять её надо в нём.",
                        "&7If you see a hologram that is not listed, it is packets of another plugin: delete it there.",
                        "&7Якщо голограму видно, а тут її немає, це пакети іншого плагіна: видаляти її треба в ньому.");
                }
                return;
            }
            case "help":
                this.help(player);
                return;
            default:
                break;
        }

        DecorObject o = this.target(player);
        if (o == null) {
            this.none(player);
            return;
        }
        List<String> lines = new ArrayList<>(Arrays.asList(o.text.split("\n", -1)));
        switch (sub) {
            case "delete":
            case "remove":
                decor.remove(world, o);
                decor.sync(player);
                Tr.msg(player, "&fГолограмма &e#" + o.id + "&f удалена.", "&fHologram &e#" + o.id + "&f deleted.", "&fГолограму &e#" + o.id + "&f видалено.");
                return;
            case "info":
                player.sendMessage(PbText.of("<i:cube> &e#" + o.id + " &7" + DecorTools.fmt(o.x) + " " + DecorTools.fmt(o.y) + " " + DecorTools.fmt(o.z)
                    + " &8| &7" + Tr.t(player, "строк ", "lines ", "рядків ") + lines.size() + " &8| &7" + Tr.t(player, "размер ", "scale ", "розмір ")
                    + DecorTools.fmt(o.scaleX) + " &8| &7" + Tr.t(player, "фон ", "bg ", "фон ") + String.format("#%08X", o.background)));
                return;
            case "lines":
                for (int i = 0; i < lines.size(); i++) {
                    player.sendMessage(PbText.of("&8 " + (i + 1) + ". &r" + lines.get(i))
                        .clickEvent(ClickEvent.suggestCommand("/holo setline " + (i + 1) + " " + lines.get(i)))
                        .hoverEvent(HoverEvent.showText(Component.text("/holo setline " + (i + 1) + " ..."))));
                }
                return;
            case "settext":
                if (rest.isEmpty()) {
                    this.usage(player, "/holo settext <текст, \\n: новая строка>");
                    return;
                }
                o.text = rest.replace("\\n", "\n");
                break;
            case "setline": {
                int n = this.lineIndex(player, args, lines.size() + 1);
                if (n < 0) return;
                String text = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "";
                while (lines.size() <= n) lines.add("");
                lines.set(n, text);
                o.text = String.join("\n", lines);
                break;
            }
            case "addline":
                if (o.text.isEmpty()) o.text = rest;
                else o.text = o.text + "\n" + rest;
                break;
            case "insertline": {
                int n = this.lineIndex(player, args, lines.size() + 1);
                if (n < 0) return;
                lines.add(Math.min(n, lines.size()), args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "");
                o.text = String.join("\n", lines);
                break;
            }
            case "delline":
            case "removeline": {
                int n = this.lineIndex(player, args, lines.size());
                if (n < 0) return;
                lines.remove(n);
                o.text = String.join("\n", lines);
                break;
            }
            case "color": {
                String code = rest.startsWith("#") ? "&" + rest : COLORS.get(rest.toLowerCase(Locale.ROOT));
                if (code == null || rest.isEmpty()) {
                    this.usage(player, "/holo color <" + String.join("|", COLORS.keySet()) + "|#RRGGBB>");
                    return;
                }
                for (int i = 0; i < lines.size(); i++) {
                    lines.set(i, code + lines.get(i).replaceFirst("^((&#[0-9a-fA-F]{6})|(&[0-9a-fA-F]))+", ""));
                }
                o.text = String.join("\n", lines);
                break;
            }
            case "background":
            case "bg": {
                if (args.length < 2) {
                    this.usage(player, "/holo background <" + String.join("|", BACKGROUNDS.keySet()) + "|#RRGGBB|#AARRGGBB> [прозрачность 0..100]");
                    return;
                }
                Integer color = BACKGROUNDS.get(args[1].toLowerCase(Locale.ROOT));
                if (color == null && args[1].startsWith("#")) {
                    String hex = args[1].substring(1);
                    long value = Long.parseLong(hex, 16);
                    color = hex.length() <= 6 ? (int) (0xA0000000L | value) : (int) value;
                }
                if (color == null) {
                    this.usage(player, "/holo background <" + String.join("|", BACKGROUNDS.keySet()) + "|#RRGGBB>");
                    return;
                }
                if (args.length > 2) {
                    int alpha = (int) Math.round(Math.max(0, Math.min(100, Double.parseDouble(args[2]))) * 2.55);
                    color = (alpha << 24) | (color & 0xFFFFFF);
                }
                o.background = color;
                break;
            }
            case "opacity":
                o.textOpacity = (int) Math.round(Math.max(10, Math.min(100, Double.parseDouble(rest))) * 2.55);
                break;
            case "shadow":
                o.shadow = this.onOff(rest, !o.shadow);
                break;
            case "seethrough":
                o.seeThrough = this.onOff(rest, !o.seeThrough);
                break;
            case "align":
                o.align = this.parse(DecorObject.Align.class, rest, o.align);
                break;
            case "billboard":
                o.billboard = this.parse(DecorObject.Billboard.class, rest, o.billboard);
                break;
            case "width":
                o.lineWidth = Math.max(10, Math.min(2000, Integer.parseInt(rest)));
                break;
            case "scale": {
                String[] s = rest.split(" +");
                float x = Float.parseFloat(s[0]);
                o.scaleX = x;
                o.scaleY = s.length > 1 ? Float.parseFloat(s[1]) : x;
                o.scaleZ = s.length > 2 ? Float.parseFloat(s[2]) : x;
                break;
            }
            case "move": {
                String[] s = rest.split(" +");
                if (s[0].equalsIgnoreCase("here")) {
                    Location to = this.tools().target(player, false);
                    o.x = to.getX();
                    o.y = to.getY();
                    o.z = to.getZ();
                } else if (s.length == 3) {
                    Location base = player.getLocation();
                    o.x = coord(s[0], base.getX());
                    o.y = coord(s[1], base.getY());
                    o.z = coord(s[2], base.getZ());
                } else {
                    double step = s.length > 1 ? Double.parseDouble(s[1]) : 0.25D;
                    switch (s[0].toLowerCase(Locale.ROOT)) {
                        case "up": o.y += step; break;
                        case "down": o.y -= step; break;
                        case "north": o.z -= step; break;
                        case "south": o.z += step; break;
                        case "east": o.x += step; break;
                        case "west": o.x -= step; break;
                        default:
                            this.usage(player, "/holo move <up|down|north|south|east|west> [шаг] | here | <x y z>");
                            return;
                    }
                }
                break;
            }
            case "movehere":
            case "tphere": {
                Location at = player.getLocation();
                o.x = at.getX();
                o.y = at.getY() + 1.0D;
                o.z = at.getZ();
                break;
            }
            case "tp":
                player.teleport(new Location(world, o.x, o.y, o.z - 2, 0F, 0F));
                return;
            case "rotate": {
                String[] s = rest.split(" +");
                o.yaw = Float.parseFloat(s[0]);
                if (s.length > 1) o.pitch = Float.parseFloat(s[1]);
                if (s.length > 2) o.roll = Float.parseFloat(s[2]);
                break;
            }
            case "face":
                o.yaw = Math.round((player.getLocation().getYaw() + 180F) / 15F) * 15F;
                o.pitch = 0;
                o.roll = 0;
                break;
            case "glow": {
                String v = rest.toLowerCase(Locale.ROOT);
                Map<String, Integer> glows = new LinkedHashMap<>();
                glows.put("white", 0xFFFFFF);
                glows.put("gold", 0xFFD84A);
                glows.put("red", 0xFF5555);
                glows.put("green", 0x55FF55);
                glows.put("blue", 0x55AAFF);
                glows.put("purple", 0xC070FF);
                if (glows.containsKey(v)) {
                    o.glowOnHover = true;
                    o.glowColor = glows.get(v);
                } else if (v.startsWith("#")) {
                    o.glowOnHover = true;
                    o.glowColor = Integer.parseInt(v.substring(1), 16);
                } else {
                    o.glowOnHover = this.onOff(v, !o.glowOnHover);
                }
                break;
            }
            case "bright":
                o.fullBright = this.onOff(rest, !o.fullBright);
                break;
            case "click": {
                if (!player.hasPermission(DecorTools.ADMIN_PERMISSION)) {
                    Tr.msg(player, "&cКоманды по клику ставят только админы.", "&cOnly admins can set click commands.", "&cКоманди по кліку ставлять лише адміни.");
                    return;
                }
                String mode = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
                String cmd = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)).trim().replaceFirst("^/", "") : "";
                if (mode.equals("clear")) {
                    o.clickLeft = "";
                    o.clickRight = "";
                } else if ((mode.equals("left") || mode.equals("right") || mode.equals("both")) && !cmd.isEmpty()) {
                    if (!mode.equals("right")) o.clickLeft = cmd;
                    if (!mode.equals("left")) o.clickRight = cmd;
                } else {
                    this.usage(player, "/holo click <left|right|both> <команда без /> &8| &e/holo click clear &8(console: в начале - от консоли, %player% - ник)");
                    return;
                }
                break;
            }
            case "reach":
                o.reach = (float) Math.max(1, Math.min(128, Double.parseDouble(rest)));
                break;
            case "range":
                o.viewRange = (float) Math.max(0.1, Math.min(10, Double.parseDouble(rest)));
                break;
            case "copy": {
                DecorObject copy = decor.add(world, o.copy());
                copy.y += 0.5;
                decor.select(player, copy);
                decor.sync(player);
                Tr.msg(player, "&fКопия &e#" + copy.id + "&f выбрана.", "&fCopy &e#" + copy.id + "&f selected.", "&fКопію &e#" + copy.id + "&f вибрано.");
                return;
            }
            case "edit":
                new DecorObjectMenu(this.plugin, player, o).open(player);
                return;
            case "editor":
                decor.select(player, o);
                this.plugin.get(DecorEditMode.class).enter(player);
                return;
            default:
                this.help(player);
                return;
        }
        decor.update(world, o);
        decor.sync(player);
        player.playSound(player.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 0.3F, 1.6F);
        player.sendActionBar(PbText.of("&e#" + o.id + " &f" + DecorTools.describe(player, o)));
    }

    // ================================================================ помощники

    @Nullable
    private DecorObject target(@NonNull Player player) {
        DecorObject selected = this.decor().getSelection(player);
        if (selected != null && selected.type == DecorObject.Type.TEXT) return selected;
        DecorObject found = this.lookedOrNear(player);
        if (found != null) {
            this.decor().select(player, found);
            this.decor().refreshHighlights(player);
        }
        return found;
    }

    @Nullable
    private DecorObject lookedOrNear(@NonNull Player player) {
        DecorObject looked = this.decor().lookedAt(player, 24.0D);
        if (looked != null && looked.type == DecorObject.Type.TEXT) return looked;
        DecorObject best = null;
        double bestDist = 8 * 8;
        for (DecorObject o : this.decor().objects(player.getWorld())) {
            if (o.type != DecorObject.Type.TEXT) continue;
            double d = distSq(o, player.getLocation());
            if (d < bestDist) {
                bestDist = d;
                best = o;
            }
        }
        return best;
    }

    @Nullable
    private DecorObject byId(@NonNull World world, @NonNull String raw) {
        try {
            int id = Integer.parseInt(raw.replace("#", "").trim());
            for (DecorObject o : this.decor().objects(world)) if (o.id == id && o.type == DecorObject.Type.TEXT) return o;
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    private static double distSq(@NonNull DecorObject o, @NonNull Location at) {
        double dx = o.x - at.getX(), dy = o.y - at.getY(), dz = o.z - at.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    private int lineIndex(@NonNull Player player, @NonNull String[] args, int max) {
        if (args.length < 2) {
            this.usage(player, "/holo " + args[0] + " <номер строки> [текст]");
            return -1;
        }
        int n = Integer.parseInt(args[1]);
        if (n < 1 || n > max) {
            Tr.msg(player, "&cНет строки " + n + " (всего " + (max) + ").", "&cNo line " + n + ".", "&cНемає рядка " + n + ".");
            return -1;
        }
        return n - 1;
    }

    private boolean onOff(@NonNull String raw, boolean toggled) {
        String v = raw.trim().toLowerCase(Locale.ROOT);
        if (v.equals("on") || v.equals("true") || v.equals("вкл") || v.equals("1")) return true;
        if (v.equals("off") || v.equals("false") || v.equals("выкл") || v.equals("0")) return false;
        return toggled;
    }

    private <E extends Enum<E>> E parse(@NonNull Class<E> type, @NonNull String raw, @NonNull E def) {
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    private static double coord(@NonNull String arg, double base) {
        if (arg.startsWith("~")) return base + (arg.length() > 1 ? Double.parseDouble(arg.substring(1)) : 0.0D);
        return Double.parseDouble(arg);
    }

    private void none(@NonNull Player player) {
        Tr.msg(player, "&7Голограмма не найдена: наведись на неё, выбери &e/holo select <номер>&7 или создай &e/holo create <текст>",
            "&7No hologram: look at one, pick it with &e/holo select <id>&7 or create &e/holo create <text>",
            "&7Голограму не знайдено: наведися на неї, вибери &e/holo select <номер>&7 або створи &e/holo create <текст>");
    }

    private void usage(@NonNull Player player, @NonNull String usage) {
        player.sendMessage(PbText.of("<i:cube> &e" + usage));
    }

    private void help(@NonNull Player p) {
        String[] lines = {
            "&6&lГолограммы &7(работают с выбранной или той, на что смотришь)",
            "&e/holo create <текст> &8| &eselect [номер] &8| &elist &8| &enear &8| &einfo &8| &edelete",
            "&e/holo lines &8(клик по строке: править) &8| &esettext <текст>",
            "&e/holo setline <n> <текст> &8| &eaddline <текст> &8| &einsertline <n> <текст> &8| &edelline <n>",
            "&e/holo color <цвет|#RRGGBB> &8| &ebackground <цвет|#RRGGBB|#AARRGGBB> [прозрачность]",
            "&e/holo opacity <10..100> &8| &eshadow &8| &eseethrough &8| &ealign <center|left|right>",
            "&e/holo billboard <fixed|vertical|horizontal|center> &8| &ewidth <n> &8| &escale <s> [y z]",
            "&e/holo move <up|down|north|...> [шаг] &8| &emove <x y z> &8| &emovehere &8| &etp &8| &erotate <yaw> [pitch roll] &8| &eface",
            "&e/holo glow <on|off|цвет> &8| &ebright &8| &erange <n> &8| &ecopy &8| &eedit &8(меню) &8| &eeditor",
            "&e/holo click <left|right|both> <команда> &8| &eclick clear &8(клик игрока: команда от него, console: от консоли)",
            "&e/holo reach <блоков> &8(с какого расстояния светится и жмётся, по умолчанию 60)",
            "&e/holo removeold [look|радиус] &8| &escanold [радиус] &8(старые голограммы других плагинов и команд)",
            "&7Текст: &-цвета, &#RRGGBB, <i:иконки>, \\n новая строка"};
        for (String line : lines) p.sendMessage(PbText.of(line));
    }

    @Override
    public void disable() {
        try {
            this.command.unregister(this.plugin.getServer().getCommandMap());
            this.bde.unregister(this.plugin.getServer().getCommandMap());
            this.plugin.getServer().getCommandMap().getKnownCommands().values().removeIf(c -> c == this.command || c == this.bde);
        } catch (Throwable ignored) {
        }
    }
}
