package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.lifecycle.PluginManager;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * ДЕКОР: доступ, создание объектов и {@code /summon} в редакторе.
 * <p>
 * Двигают, растягивают и вращают декор в отдельном режиме, см. {@link DecorEditMode}.
 * Работает в мире уровня у его строителя (в редакторе) и у админа
 * ({@code parkourbeat.decor.admin}) в любом другом мире.
 */
public class DecorTools implements PluginManager, Listener {
    public static final String ADMIN_PERMISSION = "parkourbeat.decor.admin";
    private static final double REACH = 24.0D;

    private final @NonNull ParkourBeat plugin;
    /** Метка старых предметов-инструментов (до редактора декора): клик по ним открывает режим. */
    private final NamespacedKey legacyKey;

    public DecorTools(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        this.legacyKey = new NamespacedKey(plugin, "decor_tool");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private DecorManager decor() {
        return this.plugin.get(DecorManager.class);
    }

    /** Открыть редактор декора. */
    public void give(@NonNull Player player) {
        this.plugin.get(DecorEditMode.class).enter(player);
    }

    // ================================================================ доступ

    /** Можно ли игроку править декор в этом мире. */
    public boolean canEdit(@NonNull Player player, @NonNull World world) {
        if (this.decor().levelOf(world) != null) return this.decor().isBuilder(player, world);
        return player.hasPermission(ADMIN_PERMISSION);
    }

    public boolean checkAccess(@NonNull Player player) {
        if (this.canEdit(player, player.getWorld())) return true;
        if (this.decor().levelOf(player.getWorld()) != null) {
            Tr.msg(player, "&cДекор уровня ставят его строители в редакторе.",
                "&cOnly the level's builders can edit its decor (in the editor).",
                "&cДекор рівня ставлять його будівельники в редакторі.");
        } else {
            Tr.msg(player, "&cНет прав на декор здесь.", "&cNo permission to edit decor here.",
                "&cНемає прав на декор тут.");
        }
        return false;
    }

    // ================================================================ создание

    /** Точка перед игроком: блок под прицелом (на его грани) или 3 блока вперёд. */
    @NonNull
    public Location target(@NonNull Player player, boolean blockCenter) {
        Location eye = player.getEyeLocation();
        RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, eye.getDirection(), REACH);
        if (hit != null && hit.getHitBlock() != null) {
            if (blockCenter) {
                BlockFace face = hit.getHitBlockFace() == null ? BlockFace.UP : hit.getHitBlockFace();
                return hit.getHitBlock().getRelative(face).getLocation().add(0.5D, 0.5D, 0.5D);
            }
            Vector pos = hit.getHitPosition();
            return new Location(player.getWorld(), pos.getX(), pos.getY(), pos.getZ());
        }
        Location ahead = eye.clone().add(eye.getDirection().multiply(3.0D));
        if (blockCenter) {
            return new Location(player.getWorld(), ahead.getBlockX() + 0.5D, ahead.getBlockY() + 0.5D, ahead.getBlockZ() + 0.5D);
        }
        return ahead;
    }

    /**
     * Куда ЛКМ ставит блок: к грани того, во что смотрим. Блок декора ближе блока мира -
     * пристраиваем к нему, как к обычному блоку.
     */
    @NonNull
    Location placeTarget(@NonNull Player player) {
        Location eye = player.getEyeLocation();
        Vector origin = eye.toVector();
        Vector dir = eye.getDirection();
        RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, dir, REACH);
        double worldDist = hit == null ? Double.MAX_VALUE : hit.getHitPosition().distance(origin);
        DecorObject looked = this.decor().lookedAt(player, REACH);
        if (looked != null && looked.type == DecorObject.Type.BLOCK) {
            double[] box = DecorMath.box(looked);
            Double t = DecorMath.rayBox(origin, dir, box, REACH);
            if (t != null && t < worldDist) {
                Vector p = origin.clone().add(dir.clone().multiply(t));
                double[] pc = {p.getX(), p.getY(), p.getZ()};
                int axis = 0;
                int sign = 1;
                double best = Double.MAX_VALUE;
                for (int a = 0; a < 3; a++) {
                    double dMin = Math.abs(pc[a] - box[a]);
                    double dMax = Math.abs(pc[a] - box[a + 3]);
                    if (dMin < best) {
                        best = dMin;
                        axis = a;
                        sign = -1;
                    }
                    if (dMax < best) {
                        best = dMax;
                        axis = a;
                        sign = 1;
                    }
                }
                double[] c = {looked.x, looked.y, looked.z};
                c[axis] += sign * ((box[axis + 3] - box[axis]) / 2.0D + 0.5D);
                return new Location(player.getWorld(), c[0], c[1], c[2]);
            }
        }
        return this.target(player, true);
    }

    /** Повернуть «лицом к игроку» (как табличку). */
    private static float facing(@NonNull Player player) {
        float yaw = player.getLocation().getYaw() + 180.0F;
        return Math.round(yaw / 15.0F) * 15.0F;
    }

    @NonNull
    public DecorObject createText(@NonNull Player player, @NonNull String text) {
        Location at = this.target(player, false);
        DecorObject o = new DecorObject(DecorObject.Type.TEXT);
        o.x = at.getX();
        o.y = at.getY();
        o.z = at.getZ();
        o.yaw = facing(player);
        o.text = text.replace("\\n", "\n");
        return this.place(player, o);
    }

    @NonNull
    public DecorObject createBlock(@NonNull Player player, @NonNull String block) {
        Location at = this.target(player, true);
        DecorObject o = new DecorObject(DecorObject.Type.BLOCK);
        o.x = at.getX();
        o.y = at.getY();
        o.z = at.getZ();
        o.block = block;
        return this.place(player, o);
    }

    private final java.util.Map<java.util.UUID, Long> modelCooldown = new java.util.concurrent.ConcurrentHashMap<>();

    /** Загрузить модель с block-display.com по коду и поставить перед игроком. */
    public void loadModel(@NonNull Player player, @NonNull String code) {
        if (!this.checkAccess(player)) return;
        long now = System.currentTimeMillis();
        Long last = this.modelCooldown.get(player.getUniqueId());
        if (last != null && now - last < 3000L) {
            Tr.msg(player, "&7Подожди пару секунд.", "&7Wait a couple of seconds.", "&7Зачекай пару секунд.");
            return;
        }
        this.modelCooldown.put(player.getUniqueId(), now);
        Tr.msg(player, "&7Загружаю модель &f" + code + "&7...", "&7Downloading model &f" + code + "&7...", "&7Завантажую модель &f" + code + "&7...");
        long started = System.currentTimeMillis();
        java.io.File dumpDir = new java.io.File(this.plugin.getDataFolder(), "bde");
        ru.sortix.parkourbeat.decor.model.BdeClient.fetch(code)
            .thenApply(json -> {
                // Сырой ответ - в plugins/ParkourBeat/bde/<код>.json: по нему видно, что прислал сайт.
                try {
                    dumpDir.mkdirs();
                    java.nio.file.Files.write(new java.io.File(dumpDir, code + ".json").toPath(),
                        json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (Exception ignored) {
                }
                long downloaded = System.currentTimeMillis();
                ru.sortix.parkourbeat.decor.model.BdeModel parsed = ru.sortix.parkourbeat.decor.model.BdeModel.fromApi(json, b -> true);
                this.plugin.getLogger().info("[BDE] " + code + ": download " + (downloaded - started) + " ms, parse "
                    + (System.currentTimeMillis() - downloaded) + " ms, " + parsed.summary());
                return parsed;
            })
            .whenComplete((model, error) -> this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
                if (!player.isOnline()) return;
                if (error != null) {
                    Throwable cause = error instanceof java.util.concurrent.CompletionException && error.getCause() != null ? error.getCause() : error;
                    if (cause instanceof ru.sortix.parkourbeat.decor.model.BdeClient.Failure) {
                        ru.sortix.parkourbeat.decor.model.BdeClient.Failure f = (ru.sortix.parkourbeat.decor.model.BdeClient.Failure) cause;
                        if (f.status == 404) {
                            Tr.msg(player, "&cКод не найден или устарел. Код живёт 10 минут после «Экспорт на сервер».",
                                "&cCode not found or expired. A code lives 10 minutes after «Export to server».",
                                "&cКод не знайдено або застарів. Код живе 10 хвилин після «Експорт на сервер».");
                        } else if (f.status == 429) {
                            Tr.msg(player, "&cСайт просит подождать " + f.retryAfter + " с.", "&cThe site asks to wait " + f.retryAfter + " s.",
                                "&cСайт просить зачекати " + f.retryAfter + " с.");
                        } else {
                            Tr.msg(player, "&cСайт ответил ошибкой (" + f.status + "). Попробуй ещё раз.",
                                "&cThe site returned an error (" + f.status + "). Try again.", "&cСайт відповів помилкою (" + f.status + "). Спробуй ще раз.");
                        }
                    } else if (cause instanceof IllegalArgumentException) {
                        Tr.msg(player, "&cНе получилось разобрать модель: &f" + cause.getMessage(), "&cCouldn't read the model: &f" + cause.getMessage(),
                            "&cНе вдалося розібрати модель: &f" + cause.getMessage());
                    } else {
                        Tr.msg(player, "&cНе получилось загрузить модель. Проверь код и попробуй ещё раз.",
                            "&cCouldn't download the model. Check the code and try again.", "&cНе вдалося завантажити модель. Перевір код і спробуй ще раз.");
                        this.plugin.getLogger().log(java.util.logging.Level.WARNING, "BDE model " + code + " failed", cause);
                    }
                    return;
                }
                if (!this.canEdit(player, player.getWorld())) return;
                model.fixBlocks(b -> DecorPackets.blockData(b) != null);
                DecorObject o = this.createModel(player, model, "");
                String extra = model.animations.isEmpty() ? "" : Tr.t(player, ", анимаций: ", ", animations: ", ", анімацій: ") + model.animations.size();
                Tr.msg(player, "&fМодель &e#" + o.id + "&f готова: частей " + model.parts.size() + extra + ".",
                    "&fModel &e#" + o.id + "&f is ready: " + model.parts.size() + " parts" + extra + ".",
                    "&fМодель &e#" + o.id + "&f готова: частин " + model.parts.size() + extra + ".");
                if (model.skipped > 0) {
                    Tr.msg(player, "&7Пропущено частей (нет на сервере): " + model.skipped, "&7Skipped parts (not on this server): " + model.skipped,
                        "&7Пропущено частин (немає на сервері): " + model.skipped);
                }
                this.plugin.get(DecorEditMode.class).enter(player);
            }));
    }

    /**
     * Поставить готовую модель: низом по центру - туда, куда смотрит игрок, лицом к нему.
     */
    @NonNull
    public DecorObject createModel(@NonNull Player player, @NonNull ru.sortix.parkourbeat.decor.model.BdeModel model,
                                   @NonNull String name) {
        Location at = this.target(player, false);
        DecorObject o = new DecorObject(DecorObject.Type.MODEL);
        o.yaw = facing(player);
        o.name = name;
        o.setModel(model);
        if (!model.animations.isEmpty()) o.animation = model.animations.get(0).key;
        float[] b = model.bounds;
        float[] q = DecorMath.quaternion(o.yaw, 0, 0);
        float[] bottom = DecorMath.rotate(q, (b[0] + b[3]) / 2F, b[1], (b[2] + b[5]) / 2F);
        o.x = at.getX() - bottom[0];
        o.y = at.getY() - bottom[1];
        o.z = at.getZ() - bottom[2];
        return this.place(player, o);
    }

    @NonNull
    public DecorObject createMob(@NonNull Player player, @NonNull String mob, @Nullable Location at) {
        Location where = at != null ? at : this.target(player, false);
        DecorObject o = new DecorObject(DecorObject.Type.MOB);
        o.x = where.getX();
        o.y = where.getY();
        o.z = where.getZ();
        o.yaw = facing(player);
        o.mob = mob.toLowerCase(Locale.ROOT).replace("minecraft:", "");
        return this.place(player, o);
    }

    @NonNull
    DecorObject place(@NonNull Player player, @NonNull DecorObject o) {
        DecorObject added = this.decor().add(player.getWorld(), o);
        this.decor().select(player, added);
        this.decor().sync(player);
        player.playSound(player.getLocation(), Sound.BLOCK_STONE_PLACE, 0.6F, 1.4F);
        return added;
    }

    // ================================================================ старые инструменты

    private boolean isLegacyTool(@Nullable ItemStack stack) {
        return stack != null && stack.hasItemMeta()
            && stack.getItemMeta().getPersistentDataContainer().has(this.legacyKey, PersistentDataType.STRING);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(@NonNull PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!this.isLegacyTool(event.getItem())) return;
        event.setCancelled(true);
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (this.isLegacyTool(contents[i])) player.getInventory().setItem(i, null);
        }
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> this.give(player));
    }

    // ================================================================ /summon в редакторе

    /**
     * {@code /summon} строителя в редакторе ставит не настоящего моба, а моба-декор без
     * ИИ: настоящий бы ходил, толкался и сохранялся в мире уровня.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void on(@NonNull PlayerCommandPreprocessEvent event) {
        String message = event.getMessage().trim();
        String lower = message.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("/summon ") && !lower.startsWith("/minecraft:summon ")) return;
        Player player = event.getPlayer();
        if (this.decor().levelOf(player.getWorld()) == null) return;
        event.setCancelled(true);
        if (!this.checkAccess(player)) return;

        String[] args = message.substring(message.indexOf(' ') + 1).trim().split(" +");
        String type = args[0];
        if (DecorPackets.mobType(type) == null) {
            Tr.msg(player, "&cТакого нельзя поставить: &f" + type, "&cCan't place this: &f" + type, "&cТакого не можна поставити: &f" + type);
            return;
        }
        Location at = null;
        if (args.length >= 4) {
            Location base = player.getLocation();
            try {
                at = new Location(player.getWorld(),
                    coord(args[1], base.getX()), coord(args[2], base.getY()), coord(args[3], base.getZ()));
            } catch (NumberFormatException e) {
                at = null;
            }
        }
        if (at == null) at = player.getLocation();
        DecorObject mob = this.createMob(player, type, at);
        Tr.msg(player, "&f" + mob.mob + " &e#" + mob.id + "&7. Двигать и настраивать: редактор декора.",
            "&f" + mob.mob + " &e#" + mob.id + "&7. Move and set it up: decor editor.",
            "&f" + mob.mob + " &e#" + mob.id + "&7. Рухати й налаштовувати: редактор декору.");
    }

    private static double coord(@NonNull String arg, double base) {
        if (arg.startsWith("~")) return base + (arg.length() > 1 ? Double.parseDouble(arg.substring(1)) : 0.0D);
        return Double.parseDouble(arg);
    }

    @NonNull
    public static String describe(@NonNull Player player, @NonNull DecorObject o) {
        switch (o.type) {
            case TEXT: {
                String[] lines = DecorPackets.plainLines(o);
                String first = lines.length == 0 ? "" : lines[0];
                if (first.length() > 18) first = first.substring(0, 18) + "…";
                return Tr.t(player, "текст", "text", "текст") + " «" + first + "»";
            }
            case BLOCK:
                return Tr.t(player, "блок ", "block ", "блок ") + o.block.replace("minecraft:", "").replaceAll("\\[.*", "");
            case MODEL: {
                ru.sortix.parkourbeat.decor.model.BdeModel model = o.model();
                return Tr.t(player, "модель", "model", "модель") + (o.name.isEmpty() ? "" : " " + o.name)
                    + (model == null ? "" : " &8(" + model.parts.size() + ")");
            }
            default:
                return Tr.t(player, "моб ", "mob ", "моб ") + o.mob;
        }
    }

    @NonNull
    public static String fmt(double value) {
        if (Math.abs(value - Math.rint(value)) < 1.0E-6) return String.valueOf((long) Math.rint(value));
        return String.format(Locale.ROOT, "%.3f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    @NonNull
    static String shortBlock(@NonNull String block) {
        return block.replace("minecraft:", "").replaceAll("\\[.*", "");
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
    }
}
