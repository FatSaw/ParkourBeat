package ru.sortix.parkourbeat.commands;

import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.annotations.context.Context;
import dev.rollczi.litecommands.annotations.execute.Execute;
import dev.rollczi.litecommands.annotations.join.Join;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.decor.DecorManager;
import ru.sortix.parkourbeat.decor.DecorObject;
import ru.sortix.parkourbeat.decor.DecorObjectMenu;
import ru.sortix.parkourbeat.decor.DecorPackets;
import ru.sortix.parkourbeat.decor.DecorTools;
import ru.sortix.parkourbeat.decor.Tr;
import ru.sortix.parkourbeat.utils.text.PbText;

import java.util.List;
import java.util.Locale;

/**
 * {@code /decor} - голограммы, блоки и мобы без ИИ.
 * <p>
 * В мире уровня - для его строителей в редакторе, в лобби и других мирах - для
 * {@code parkourbeat.decor.admin}. Почти всё то же самое делается в редакторе
 * декора ({@code /decor tools}) и в меню объекта (Q в редакторе).
 */
@Command(name = "decor", aliases = {"pbdecor"})
public class CommandDecor {
    private final ParkourBeat plugin;

    public CommandDecor(ParkourBeat plugin) {
        this.plugin = plugin;
    }

    @Execute
    public void onRoot(@Context Player player) {
        this.help(player);
    }

    @Execute
    public void onCommand(@Context Player player, @Join String line) {
        DecorTools tools = this.plugin.get(DecorTools.class);
        DecorManager decor = this.plugin.get(DecorManager.class);
        String[] args = line.trim().split(" +");
        String sub = args[0].toLowerCase(Locale.ROOT);
        String rest = line.trim().length() > args[0].length() ? line.trim().substring(args[0].length()).trim() : "";

        if (sub.equals("help") || sub.equals("?")) {
            this.help(player);
            return;
        }
        if (!tools.checkAccess(player)) return;
        World world = player.getWorld();

        switch (sub) {
            case "tools":
            case "editor":
                tools.give(player);
                return;
            case "model":
            case "models": {
                String digits = rest.replaceAll("[^0-9]", "");
                if (digits.length() == 6) tools.loadModel(player, digits);
                else new ru.sortix.parkourbeat.decor.ModelsMenu(this.plugin, player).open(player);
                return;
            }
            case "text": {
                if (rest.isEmpty()) {
                    this.usage(player, "/decor text <текст, \\n: новая строка>");
                    return;
                }
                DecorObject o = tools.createText(player, rest);
                this.created(player, o);
                return;
            }
            case "block": {
                String block = rest;
                if (block.isEmpty()) {
                    org.bukkit.block.data.BlockData data = DecorPackets.blockDataOf(player.getInventory().getItemInMainHand());
                    if (data == null) {
                        this.usage(player, "/decor block <блок> " + Tr.t(player, "или держи блок в руке", "or hold a block", "або тримай блок у руці"));
                        return;
                    }
                    block = data.getAsString();
                }
                if (DecorPackets.blockData(block) == null) {
                    Tr.msg(player, "&cНет такого блока: &f" + block, "&cUnknown block: &f" + block, "&cНемає такого блоку: &f" + block);
                    return;
                }
                DecorObject o = tools.createBlock(player, DecorPackets.blockData(block).getAsString());
                this.created(player, o);
                return;
            }
            case "mob": {
                if (rest.isEmpty() || DecorPackets.mobType(rest.split(" ")[0]) == null) {
                    this.usage(player, "/decor mob <pig|zombie|sniffer|camel|...>");
                    return;
                }
                DecorObject o = tools.createMob(player, rest.split(" ")[0], player.getLocation());
                this.created(player, o);
                return;
            }
            case "select": {
                DecorObject o = decor.lookedAt(player, 24.0D);
                if (o == null) o = decor.nearest(player, 3.0D);
                if (o == null) {
                    Tr.msg(player, "&7Не на что навестись.", "&7Nothing to select.", "&7Нема на що навестися.");
                    return;
                }
                decor.select(player, o);
                decor.refreshHighlights(player);
                Tr.msg(player, "&fВыбран &e#" + o.id, "&fSelected &e#" + o.id, "&fВибрано &e#" + o.id);
                return;
            }
            case "list":
            case "near": {
                double radius = 16.0D;
                if (args.length > 1) {
                    try {
                        radius = Double.parseDouble(args[1]);
                    } catch (NumberFormatException ignored) {
                    }
                }
                List<DecorObject> all = decor.objects(world);
                int shown = 0;
                for (DecorObject o : all) {
                    double d = Math.sqrt(Math.pow(o.x - player.getLocation().getX(), 2) + Math.pow(o.y - player.getLocation().getY(), 2)
                        + Math.pow(o.z - player.getLocation().getZ(), 2));
                    if (sub.equals("near") && d > radius) continue;
                    if (shown++ >= 30) break;
                    player.sendMessage(PbText.of("&8· &e#" + o.id + " &f" + this.describe(player, o) + " &8(" + (int) d + " м)"));
                }
                Tr.msg(player, "&7Всего в мире: &f" + all.size(), "&7Total in this world: &f" + all.size(), "&7Усього у світі: &f" + all.size());
                return;
            }
            default:
                break;
        }

        DecorObject o = decor.getSelection(player);
        if (sub.equals("id") && args.length > 1) {
            try {
                int id = Integer.parseInt(args[1]);
                for (DecorObject candidate : decor.objects(world)) {
                    if (candidate.id == id) o = candidate;
                }
            } catch (NumberFormatException ignored) {
            }
            if (o == null) {
                Tr.msg(player, "&cНет объекта с таким номером.", "&cNo object with this id.", "&cНемає об'єкта з таким номером.");
                return;
            }
            decor.select(player, o);
            decor.refreshHighlights(player);
            Tr.msg(player, "&fВыбран &e#" + o.id, "&fSelected &e#" + o.id, "&fВибрано &e#" + o.id);
            return;
        }
        if (o == null) {
            Tr.msg(player, "&7Сначала выбери объект: &e/decor select&7 (или в редакторе декора: &e/decor tools&7).",
                "&7Select an object first: &e/decor select&7 (or in the decor editor: &e/decor tools&7).",
                "&7Спочатку вибери об'єкт: &e/decor select&7 (або в редакторі декору: &e/decor tools&7).");
            return;
        }

        try {
            switch (sub) {
                case "edit":
                    new DecorObjectMenu(this.plugin, player, o).open(player);
                    return;
                case "settext":
                    o.text = rest.replace("\\n", "\n");
                    break;
                case "addline":
                    o.text = o.text.isEmpty() ? rest : o.text + "\n" + rest;
                    break;
                case "scale": {
                    float x = Float.parseFloat(args[1]);
                    o.scaleX = x;
                    o.scaleY = args.length > 2 ? Float.parseFloat(args[2]) : x;
                    o.scaleZ = args.length > 3 ? Float.parseFloat(args[3]) : x;
                    break;
                }
                case "rotate": {
                    o.yaw = Float.parseFloat(args[1]);
                    if (args.length > 2) o.pitch = Float.parseFloat(args[2]);
                    if (args.length > 3) o.roll = Float.parseFloat(args[3]);
                    break;
                }
                case "move":
                    o.x += Double.parseDouble(args[1]);
                    o.y += Double.parseDouble(args[2]);
                    o.z += Double.parseDouble(args[3]);
                    break;
                case "tphere":
                    o.x = player.getLocation().getX();
                    o.y = player.getLocation().getY();
                    o.z = player.getLocation().getZ();
                    break;
                case "bg":
                case "background": {
                    String v = args[1].toLowerCase(Locale.ROOT);
                    o.background = v.equals("none") ? 0 : v.equals("default") ? DecorObject.DEFAULT_BACKGROUND
                        : (int) Long.parseLong(v.replace("#", ""), 16);
                    break;
                }
                case "glow": {
                    if (args.length > 1 && args[1].equalsIgnoreCase("off")) {
                        o.glowOnHover = false;
                    } else {
                        o.glowOnHover = true;
                        if (args.length > 1) o.glowColor = (int) Long.parseLong(args[1].replace("#", ""), 16) & 0xFFFFFF;
                    }
                    break;
                }
                case "bright":
                    o.fullBright = !o.fullBright;
                    break;
                case "builderonly":
                    if (decor.levelOf(world) == null) {
                        Tr.msg(player, "&7Только в уровнях.", "&7Levels only.", "&7Лише в рівнях.");
                        return;
                    }
                    o.builderOnly = !o.builderOnly;
                    break;
                case "billboard":
                    o.billboard = DecorObject.Billboard.valueOf(args[1].toUpperCase(Locale.ROOT));
                    break;
                case "align":
                    o.align = DecorObject.Align.valueOf(args[1].toUpperCase(Locale.ROOT));
                    break;
                case "width":
                    o.lineWidth = Math.max(10, Math.min(2000, Integer.parseInt(args[1])));
                    break;
                case "shadow":
                    o.shadow = !o.shadow;
                    break;
                case "seethrough":
                    o.seeThrough = !o.seeThrough;
                    break;
                case "name":
                    o.name = rest.equals("-") || rest.equals("0") ? "" : rest;
                    break;
                case "baby":
                    o.baby = !o.baby;
                    break;
                case "setblock": {
                    if (DecorPackets.blockData(rest) == null) throw new IllegalArgumentException(rest);
                    o.block = DecorPackets.blockData(rest).getAsString();
                    break;
                }
                case "copy": {
                    DecorObject copy = o.copy();
                    decor.add(world, copy);
                    decor.select(player, copy);
                    decor.sync(player);
                    Tr.msg(player, "&fКопия &e#" + copy.id, "&fCopy &e#" + copy.id, "&fКопія &e#" + copy.id);
                    return;
                }
                case "delete":
                case "remove":
                    decor.remove(world, o);
                    decor.sync(player);
                    Tr.msg(player, "&fУдалён &e#" + o.id, "&fDeleted &e#" + o.id, "&fВидалено &e#" + o.id);
                    return;
                default:
                    this.help(player);
                    return;
            }
        } catch (Exception e) {
            Tr.msg(player, "&cНеверные аргументы. &7/decor help", "&cBad arguments. &7/decor help", "&cНевірні аргументи. &7/decor help");
            return;
        }
        decor.update(world, o);
        decor.sync(player);
        Tr.msg(player, "&fГотово: &e#" + o.id, "&fDone: &e#" + o.id, "&fГотово: &e#" + o.id);
    }

    private String describe(Player player, DecorObject o) {
        return DecorTools.describe(player, o);
    }

    private void created(Player player, DecorObject o) {
        Tr.msg(player, "&fСоздан &e#" + o.id + "&f и выбран. &7Двигать/крутить: &e/decor tools&7, настройки: &e/decor edit",
            "&fCreated &e#" + o.id + "&f and selected. &7Move/rotate: &e/decor tools&7, settings: &e/decor edit",
            "&fСтворено &e#" + o.id + "&f і вибрано. &7Рухати/крутити: &e/decor tools&7, налаштування: &e/decor edit");
    }

    private void usage(Player player, String usage) {
        player.sendMessage(PbText.of("<i:cube> &7" + usage));
    }

    private void help(Player player) {
        String[] lines = {
            "&d&lДекор &8- " + Tr.t(player, "голограммы, блоки, мобы", "holograms, blocks, mobs", "голограми, блоки, моби"),
            "&e/decor tools &7" + Tr.t(player, "редактор декора (двигать, крутить, растягивать)", "decor editor (move, rotate, stretch)", "редактор декору (рухати, крутити, розтягувати)"),
            "&e/decor text <текст> &7" + Tr.t(player, "голограмма (\\n: новая строка)", "hologram (\\n: new line)", "голограма (\\n: новий рядок)"),
            "&e/decor block [блок] &7" + Tr.t(player, "блок (из руки или по названию)", "block (from hand or by id)", "блок (з руки або за назвою)"),
            "&e/decor mob <моб> &7" + Tr.t(player, "моб, лодка, вагонетка (в редакторе работает и /summon)", "mob, boat, minecart (/summon works in the editor too)", "моб, човен, вагонетка (у редакторі працює і /summon)"),
            "&e/decor select &8| &eid <n> &8| &enear [r] &8| &elist",
            "&e/decor edit &7" + Tr.t(player, "меню выбранного объекта", "settings of the selected object", "меню вибраного об'єкта"),
            "&e/decor settext|addline <текст> &8| &escale <x> [y z] &8| &erotate <yaw> [pitch roll]",
            "&e/decor move <dx dy dz> &8| &etphere &8| &ebg <none|default|#AARRGGBB> &8| &eglow [#RRGGBB|off]",
            "&e/decor billboard <fixed|vertical|horizontal|center> &8| &ealign <center|left|right> &8| &ewidth <px>",
            "&e/decor shadow &8| &eseethrough &8| &ebright &8| &ebuilderonly &8| &ename <текст> &8| &ebaby &8| &esetblock <блок>",
            "&e/decor copy &8| &edelete",
        };
        for (String line : lines) player.sendMessage(PbText.of(line));
    }
}
