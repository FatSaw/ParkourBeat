package ru.sortix.parkourbeat.listeners;

import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.bukkit.World;
import org.bukkit.entity.FallingBlock;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.levels.LevelsManager;

@RequiredArgsConstructor
public class PhysicsListener implements Listener {
    private final @NonNull ParkourBeat plugin;
    private final java.util.Map<java.util.UUID, Long> lastPushAt = new java.util.concurrent.ConcurrentHashMap<>();

    private boolean isLevelWorld(@NonNull World world) {
        return this.plugin.get(LevelsManager.class).getLoadedLevel(world) != null;
    }

    /**
     * Два вида событий физики.
     * <ul>
     *   <li>Блок поменялся (источник - он сам): соседи пересчитывают форму - забор соединяется,
     *   лоза становится стеблем, панель цепляется к стене. Это пропускаем всегда: без этого
     *   не соединялись лозы, корни, капельник и многое другое. Если сосед от этого должен
     *   был бы отвалиться (нет опоры), его разрушение отменяется ниже (BlockDestroyEvent).</li>
     *   <li>Сосед «почувствовал» изменение: редстоун, гравитация и прочие механики. На уровнях
     *   выключено, кроме соединяющихся блоков.</li>
     * </ul>
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    private void on(BlockPhysicsEvent event) {
        if (!this.isLevelWorld(event.getBlock().getWorld())) return;
        if (event.getSourceBlock().equals(event.getBlock())) {
            this.keepNeighbourShapes(event.getBlock());
            return;
        }
        if (connectsToNeighbours(event.getBlock().getType())) return;
        event.setCancelled(true);
    }

    // ------------------------------------------------------------------ форма панелей и заборов

    /** Что вернуть в начале следующего тика (до отправки изменений игрокам, так что мигания нет). */
    private final java.util.Map<org.bukkit.block.Block, org.bukkit.block.data.BlockData> keepShapes = new java.util.LinkedHashMap<>();
    private boolean keepScheduled;

    private static final org.bukkit.block.BlockFace[] SIDES = {
        org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH, org.bukkit.block.BlockFace.EAST,
        org.bukkit.block.BlockFace.WEST, org.bukkit.block.BlockFace.UP, org.bukkit.block.BlockFace.DOWN};

    /**
     * Панели, решётки, заборы, стены и ступеньки на уровнях держат форму, как раньше: сломали
     * или поставили блок рядом, а они не меняются. Форму строитель меняет сам: шифт + ПКМ
     * пустой рукой. Исключение: ставят такой же соединяющийся блок, к нему соседи цепляются.
     */
    private void keepNeighbourShapes(@NonNull org.bukkit.block.Block changed) {
        if (keepsShape(changed.getType())) return;
        for (org.bukkit.block.BlockFace face : SIDES) {
            org.bukkit.block.Block near = changed.getRelative(face);
            if (!keepsShape(near.getType())) continue;
            this.keepShapes.putIfAbsent(near, near.getBlockData());
        }
        if (this.keepShapes.isEmpty() || this.keepScheduled) return;
        this.keepScheduled = true;
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            this.keepScheduled = false;
            java.util.Map<org.bukkit.block.Block, org.bukkit.block.data.BlockData> copy = new java.util.LinkedHashMap<>(this.keepShapes);
            this.keepShapes.clear();
            copy.forEach((block, data) -> {
                if (block.getType() == data.getMaterial() && !block.getBlockData().equals(data)) {
                    block.setBlockData(data, false);
                }
            });
        });
    }

    private static boolean keepsShape(@NonNull org.bukkit.Material type) {
        return connectsToNeighbours(type);
    }

    /**
     * Шифт + ПКМ пустой рукой по панели, решётке, забору или стене: переключить сторону,
     * куда смотришь. Смотришь вперёд - панель тянется вперёд (или убирается оттуда).
     */
    @EventHandler(priority = EventPriority.HIGH)
    private void on(org.bukkit.event.player.PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) return;
        org.bukkit.entity.Player player = event.getPlayer();
        if (!player.isSneaking() || player.getGameMode() != org.bukkit.GameMode.CREATIVE) return;
        if (player.getInventory().getItemInMainHand().getType() != org.bukkit.Material.AIR) return;
        org.bukkit.block.Block block = event.getClickedBlock();
        if (block == null || !this.isLevelWorld(block.getWorld())) return;
        org.bukkit.block.BlockFace face = player.getFacing();
        org.bukkit.block.data.BlockData data = block.getBlockData();
        if (data instanceof org.bukkit.block.data.type.Wall wall) {
            org.bukkit.block.data.type.Wall.Height h = wall.getHeight(face);
            wall.setHeight(face, h == org.bukkit.block.data.type.Wall.Height.NONE
                ? org.bukkit.block.data.type.Wall.Height.LOW
                : h == org.bukkit.block.data.type.Wall.Height.LOW
                ? org.bukkit.block.data.type.Wall.Height.TALL
                : org.bukkit.block.data.type.Wall.Height.NONE);
        } else if (data instanceof org.bukkit.block.data.MultipleFacing facing
            && !(data instanceof org.bukkit.block.data.type.Fire)
            && facing.getAllowedFaces().contains(face)) {
            facing.setFace(face, !facing.hasFace(face));
        } else {
            return;
        }
        event.setCancelled(true);
        this.keepShapes.remove(block);
        block.setBlockData(data, false);
        player.swingMainHand();
        block.getWorld().playSound(block.getLocation().add(0.5, 0.5, 0.5),
            data.getSoundGroup().getPlaceSound(), org.bukkit.SoundCategory.BLOCKS, 0.6F, 1.4F);
    }

    /**
     * На уровнях блоки не отваливаются без опоры: корни на незераке, цветок на стекле, лоза
     * без блока сверху остаются стоять. Отпадает только половина двойного блока, у которой
     * больше нет второй половины (дверь, высокий цветок, кровать) - иначе осталась бы
     * висеть половинка.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    private void on(com.destroystokyo.paper.event.block.BlockDestroyEvent event) {
        org.bukkit.block.Block block = event.getBlock();
        if (!this.isLevelWorld(block.getWorld())) return;
        if (lostOtherHalf(block)) return;
        event.setCancelled(true);
    }

    private static boolean lostOtherHalf(@NonNull org.bukkit.block.Block block) {
        org.bukkit.block.data.BlockData data = block.getBlockData();
        if (data instanceof org.bukkit.block.data.type.Bed bed) {
            org.bukkit.block.BlockFace toOther = bed.getPart() == org.bukkit.block.data.type.Bed.Part.HEAD
                ? bed.getFacing().getOppositeFace() : bed.getFacing();
            org.bukkit.block.Block other = block.getRelative(toOther);
            return !(other.getBlockData() instanceof org.bukkit.block.data.type.Bed otherBed)
                || otherBed.getPart() == bed.getPart();
        }
        // Двойные блоки по строке состояния: так видно и новые блоки 26.2 (питчер, лиана...).
        String state = data.getAsString();
        boolean lower = state.contains("half=lower");
        boolean upper = state.contains("half=upper");
        if (!lower && !upper) return false;
        org.bukkit.block.Block other = block.getRelative(lower ? org.bukkit.block.BlockFace.UP : org.bukkit.block.BlockFace.DOWN);
        String otherState = other.getBlockData().getAsString();
        return other.getType() != block.getType()
            || !otherState.contains(lower ? "half=upper" : "half=lower");
    }

    /**
     * Ставить можно что угодно куда угодно: цветы на стекло, корни на незерак, факел на
     * забор. Мешает только тот, кто стоит на этом месте (твёрдый блок в игрока не ставится).
     */
    @EventHandler(priority = EventPriority.HIGH)
    private void on(org.bukkit.event.block.BlockCanBuildEvent event) {
        if (event.isBuildable()) return;
        org.bukkit.block.Block block = event.getBlock();
        if (!this.isLevelWorld(block.getWorld())) return;
        if (event.getMaterial().isSolid() && occupied(block)) return;
        event.setBuildable(true);
    }

    private static boolean occupied(@NonNull org.bukkit.block.Block block) {
        org.bukkit.util.BoundingBox box = org.bukkit.util.BoundingBox.of(block);
        for (org.bukkit.entity.Entity entity : block.getWorld().getNearbyEntities(box)) {
            if (entity instanceof org.bukkit.entity.LivingEntity && entity.getBoundingBox().overlaps(box)) return true;
        }
        return false;
    }

    private static boolean connectsToNeighbours(@NonNull org.bukkit.Material type) {
        if (org.bukkit.Tag.STAIRS.isTagged(type)) return true;
        if (org.bukkit.Tag.FENCES.isTagged(type)) return true;
        if (org.bukkit.Tag.WALLS.isTagged(type)) return true;
        if (org.bukkit.Tag.FENCE_GATES.isTagged(type)) return true;
        if (type == org.bukkit.Material.GLASS_PANE) return true;
        if (type == org.bukkit.Material.IRON_BARS) return true;
        return type.name().endsWith("_STAINED_GLASS_PANE");
    }

    /**
     * Динамит на сервере не поджигается никак: ни редстоуном (поставили рядом с блоком
     * редстоуна или рычагом), ни огнём, ни зажигалкой, ни взрывом. Блок остаётся стоять.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    private void on(com.destroystokyo.paper.event.block.TNTPrimeEvent event) {
        event.setCancelled(true);
    }

    /** Взрывы (крипер, кристалл, кровать в аду...) ничего не ломают и не толкают. */
    @EventHandler(priority = EventPriority.HIGHEST)
    private void on(org.bukkit.event.entity.ExplosionPrimeEvent event) {
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void on(org.bukkit.event.entity.EntityExplodeEvent event) {
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void on(org.bukkit.event.block.BlockExplodeEvent event) {
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    private void on(BlockFromToEvent event) {
        if (this.isLevelWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    private void on(BlockFadeEvent event) {
        if (this.isLevelWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    private void on(BlockSpreadEvent event) {
        if (this.isLevelWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    private void on(LeavesDecayEvent event) {
        if (this.isLevelWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    private void on(EntityChangeBlockEvent event) {
        if (!this.isLevelWorld(event.getEntity().getWorld())) return;
        if (event.getEntity() instanceof FallingBlock) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        this.lastPushAt.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    private void on(org.bukkit.event.player.PlayerMoveEvent event) {
        org.bukkit.Location from = event.getFrom();
        org.bukkit.Location to = event.getTo();
        if (to == null) return;
        if (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ()) return;

        org.bukkit.entity.Player player = event.getPlayer();
        org.bukkit.World world = to.getWorld();
        if (world == null) return;

        ru.sortix.parkourbeat.levels.Level level = this.plugin.get(LevelsManager.class).getLoadedLevel(world);
        if (level == null) return;

        double strength = level.getLevelSettings().getGameSettings().getBorderPushStrength();
        if (strength <= 0.0D) return;

        if (level.isLocationInside(to)) return;

        long now = System.currentTimeMillis();
        Long last = this.lastPushAt.get(player.getUniqueId());
        if (last != null && now - last < 400L) return;
        this.lastPushAt.put(player.getUniqueId(), now);

        ru.sortix.parkourbeat.levels.DirectionChecker checker =
            level.getLevelSettings().getDirectionChecker();
        boolean trackAlongX =
            checker.direction() == ru.sortix.parkourbeat.levels.DirectionChecker.Direction.POSITIVE_X
                || checker.direction() == ru.sortix.parkourbeat.levels.DirectionChecker.Direction.NEGATIVE_X;

        org.bukkit.util.Vector min = level.getCuboid().getMin();
        org.bukkit.util.Vector max = level.getCuboid().getMax();

        org.bukkit.util.Vector velocity = player.getVelocity();
        org.bukkit.util.Vector push = new org.bukkit.util.Vector(0, 0, 0);

        if (trackAlongX) {
            double centerZ = (min.getZ() + max.getZ()) / 2.0D;
            double dirZ = Math.signum(centerZ - to.getZ());
            if (dirZ == 0) dirZ = 1;
            push.setZ(dirZ * strength);
            push.setX(velocity.getX());
        } else {
            double centerX = (min.getX() + max.getX()) / 2.0D;
            double dirX = Math.signum(centerX - to.getX());
            if (dirX == 0) dirX = 1;
            push.setX(dirX * strength);
            push.setZ(velocity.getZ());
        }
        push.setY(0.25D);

        player.setVelocity(push);
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_SLIME_SQUISH, 1f, 1.4f);
    }
}
