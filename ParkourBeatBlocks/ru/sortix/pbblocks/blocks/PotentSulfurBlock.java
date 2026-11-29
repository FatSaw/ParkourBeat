package ru.sortix.pbblocks.blocks;

import com.google.common.collect.UnmodifiableIterator;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import net.minecraft.server.v1_16_R3.BlockActionContext;
import net.minecraft.server.v1_16_R3.BlockPosition;
import net.minecraft.server.v1_16_R3.Blocks;
import net.minecraft.server.v1_16_R3.EnumDirection;
import net.minecraft.server.v1_16_R3.Fluid;
import net.minecraft.server.v1_16_R3.FluidTypes;
import net.minecraft.server.v1_16_R3.GeneratorAccess;
import net.minecraft.server.v1_16_R3.IBlockAccess;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.PlayerConnection;
import net.minecraft.server.v1_16_R3.VoxelShape;
import net.minecraft.server.v1_16_R3.World;
import net.minecraft.server.v1_16_R3.WorldServer;
import net.minecraft.server.v1_16_R3.BlockBase.Info;
import net.minecraft.server.v1_16_R3.BlockPosition.MutableBlockPosition;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.craftbukkit.v1_16_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_16_R3.entity.CraftPlayer;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import ru.sortix.pbblocks.NewBlocks;
import ru.sortix.pbblocks.data.BlockDef;

public final class PotentSulfurBlock extends GenericBlock {
   public static final String PROPERTY = "potent_sulfur_state";
   private static final int MAX_WATER = 4;
   public static volatile PotentSulfurBlock.Effects effects = (var0, var1, var3, var5, var7) -> false;
   private final IBlockData dry;
   private final IBlockData wet;
   private final IBlockData dormant;
   private final IBlockData erupting;
   private final IBlockData continuous;
   private final Map<WorldServer, Map<Long, long[]>> phases = new WeakHashMap<>();
   private final Map<UUID, double[]> lastPos = new HashMap<>();
   private static Field floatingTicks;
   private static boolean floatingTicksMissing;
   private static final double VIEW = 9216.0;
   public static volatile Predicate<Player> modernClient = var0 -> false;

   public static PotentSulfurBlock create(Info var0, BlockDef var1, VoxelShape[] var2) {
      return createWith(var1, () -> new PotentSulfurBlock(var0, var1, var2));
   }

   private PotentSulfurBlock(Info var1, BlockDef var2, VoxelShape[] var3) {
      super(var1, var2, var3);
      IBlockData var4 = null;
      IBlockData var5 = null;
      IBlockData var6 = null;
      IBlockData var7 = null;
      IBlockData var8 = null;
      UnmodifiableIterator var9 = this.getStates().a().iterator();

      while (var9.hasNext()) {
         IBlockData var10 = (IBlockData)var9.next();
         String var11 = NewBlocks.props(var10);
         switch (var11) {
            case "potent_sulfur_state=dry":
               var4 = var10;
               break;
            case "potent_sulfur_state=wet":
               var5 = var10;
               break;
            case "potent_sulfur_state=dormant":
               var6 = var10;
               break;
            case "potent_sulfur_state=erupting":
               var7 = var10;
               break;
            case "potent_sulfur_state=continuous":
               var8 = var10;
         }
      }

      if (var4 != null && var5 != null && var6 != null && var7 != null && var8 != null) {
         this.dry = var4;
         this.wet = var5;
         this.dormant = var6;
         this.erupting = var7;
         this.continuous = var8;
         this.j(var4);
      } else {
         throw new IllegalStateException("potent_sulfur: нет состояний potent_sulfur_state");
      }
   }

   public static String clientProps(String var0) {
      return !var0.equals("potent_sulfur_state=erupting") && !var0.equals("potent_sulfur_state=continuous") ? var0 : "potent_sulfur_state=dormant";
   }

   private static boolean waterSource(Fluid var0) {
      return var0.isSource() && var0.getType().a(FluidTypes.WATER);
   }

   private static boolean sourceIfFluid(IBlockData var0) {
      Fluid var1 = var0.getFluid();
      return var1.isEmpty() || var1.isSource();
   }

   private IBlockData valid(IBlockAccess var1, BlockPosition var2, IBlockData var3) {
      if (!waterSource(var1.getFluid(var2.up()))) {
         return this.dry;
      } else {
         IBlockData var4 = var1.getType(var2.down());
         if (var4.getBlock() == Blocks.LAVA && sourceIfFluid(var4)) {
            return this.continuous;
         } else if (var4.getBlock() == Blocks.MAGMA_BLOCK) {
            return var3 == this.erupting ? this.erupting : this.dormant;
         } else {
            return this.wet;
         }
      }
   }

   @Override
   public IBlockData getPlacedState(BlockActionContext var1) {
      return this.valid(var1.getWorld(), var1.getClickPosition(), this.dry);
   }

   @Override
   public IBlockData updateState(IBlockData var1, EnumDirection var2, IBlockData var3, GeneratorAccess var4, BlockPosition var5, BlockPosition var6) {
      return this.valid(var4, var5, var1);
   }

   public void onPlace(IBlockData var1, World var2, BlockPosition var3, IBlockData var4, boolean var5) {
      super.onPlace(var1, var2, var3, var4, var5);
      if (var2 instanceof WorldServer var6) {
         if (var4 != var1) {
            this.phases(var6).remove(var3.asLong());
         }

         if (var1 != this.dry) {
            var2.getBlockTickList().a(var3, this, 1);
         }

         if (var4 != var1 && (var1 == this.erupting || var1 == this.continuous)) {
            BlockPosition var7 = findSource(var2, var3);
            if (var7 != null) {
               this.startSound(var6, var7, var1 == this.continuous);
            }
         }
      }
   }

   public void remove(IBlockData var1, World var2, BlockPosition var3, IBlockData var4, boolean var5) {
      super.remove(var1, var2, var3, var4, var5);
      if (var2 instanceof WorldServer && var4.getBlock() != this) {
         this.phases((WorldServer)var2).remove(var3.asLong());
      }
   }

   private Map<Long, long[]> phases(WorldServer var1) {
      return this.phases.computeIfAbsent(var1, var0 -> new HashMap<>());
   }

   public void tickAlways(IBlockData var1, WorldServer var2, BlockPosition var3, Random var4) {
      IBlockData var5 = this.valid(var2, var3, var1);
      if (var5 != var1) {
         var2.setTypeAndData(var3, var5, 3);
      } else if (var1 != this.dry) {
         long var6 = var2.getTime();
         BlockPosition var8 = findSource(var2, var3);
         int var9 = var8 == null ? 0 : var8.getY() - var3.getY() - 1;
         if (var1 == this.wet) {
            if (var8 != null) {
               this.nausea(var2, var8);
            }

            var2.getBlockTickList().a(var3, this, 10);
         } else if (var1 == this.dormant) {
            if (var8 != null) {
               this.nausea(var2, var8);
               long[] var14 = this.phases(var2)
                  .computeIfAbsent(
                     var3.asLong(), var3x -> new long[]{var6 + 20L * (10L * (long)(var9 - 1) + (long)ThreadLocalRandom.current().nextInt(15, 31)), var6}
                  );
               if (var6 >= var14[0]) {
                  var2.setTypeAndData(var3, this.erupting, 3);
                  return;
               }
            }

            var2.getBlockTickList().a(var3, this, 10);
         } else {
            boolean var10 = var1 == this.continuous;
            long[] var11 = this.phases(var2)
               .computeIfAbsent(
                  var3.asLong(),
                  var4x -> new long[]{var10 ? Long.MAX_VALUE : var6 + 20L * (long)(Math.max(var9, 1) - 1 + ThreadLocalRandom.current().nextInt(1, 3)), var6}
               );
            if (var8 != null) {
               this.launch(var2, var3, var9);
               long var12 = var6 - var11[1];
               if (var12 % 20L == 0L) {
                  this.particles(var2, var3, var8, var9);
               }

               if (var12 % 40L == 0L) {
                  this.activeSound(var2, var8, var10);
               }

               if (var12 % 2L == 0L) {
                  this.legacyParticles(var2, var3, var9);
               }
            }

            if (!var10 && var6 >= var11[0]) {
               var2.setTypeAndData(var3, this.dormant, 3);
            } else {
               var2.getBlockTickList().a(var3, this, 1);
            }
         }
      }
   }

   private static boolean passable(IBlockAccess var0, BlockPosition var1) {
      IBlockData var2 = var0.getType(var1);
      return !var2.isAir() && var2.getBlock() != Blocks.WATER ? var2.getCollisionShape(var0, var1).isEmpty() : true;
   }

   private static BlockPosition findSource(IBlockAccess var0, BlockPosition var1) {
      MutableBlockPosition var2 = var1.up().i();
      int var3 = var1.getY() + 4 + 1;

      while (var2.getY() <= var3) {
         boolean var4 = waterSource(var0.getFluid(var2));
         boolean var5 = passable(var0, var2);
         if (!var4 || var0.getType(var2).getBlock() != Blocks.WATER && !var5) {
            return !var0.getType(var2).isAir() && !var5 ? null : var2.immutableCopy();
         }

         var2.c(EnumDirection.UP);
      }

      return null;
   }

   private static int freeHeight(IBlockAccess var0, BlockPosition var1, int var2) {
      int var3 = 6 * var2;

      for (int var4 = 0; var4 < var3; var4++) {
         if (!passable(var0, var1.up(var4))) {
            return var4;
         }
      }

      return var3;
   }

   private void launch(WorldServer var1, BlockPosition var2, int var3) {
      int var4 = freeHeight(var1, var2.up(), var3);
      if (var4 > 0) {
         CraftWorld var5 = var1.getWorld();
         BoundingBox var6 = new BoundingBox(
            (double)var2.getX(),
            (double)(var2.getY() + 1),
            (double)var2.getZ(),
            (double)(var2.getX() + 1),
            (double)(var2.getY() + 1 + var4),
            (double)(var2.getZ() + 1)
         );
         double var7 = 0.3F + (double)var3 * 0.1;
         long var9 = var1.getTime();

         for (Entity var12 : var5.getNearbyEntities(var6)) {
            if (!var12.isDead() && !var12.isInsideVehicle() && !(var12 instanceof EnderDragon)) {
               if (var12 instanceof Player) {
                  Player var13 = (Player)var12;
                  if (var13.getGameMode() != GameMode.SPECTATOR && !var13.isFlying()) {
                     Location var14 = var13.getLocation();
                     double[] var15 = this.lastPos.get(var13.getUniqueId());
                     double var16 = 0.0;
                     double var18 = 0.0;
                     double var20 = 0.0;
                     if (var15 != null && (long)var15[3] == var9 - 1L) {
                        var16 = var14.getX() - var15[0];
                        var18 = var14.getY() - var15[1];
                        var20 = var14.getZ() - var15[2];
                     }

                     this.lastPos.put(var13.getUniqueId(), new double[]{var14.getX(), var14.getY(), var14.getZ(), (double)var9});
                     if (var18 < var7) {
                        var13.setVelocity(new Vector(var16, var18 + 0.2F, var20));
                        var13.setFallDistance(0.0F);
                     }

                     resetFloating(var13);
                  }
               } else {
                  Vector var22 = var12.getVelocity();
                  if (var22.getY() < var7) {
                     var12.setVelocity(var22.setY(var22.getY() + 0.2F));
                     var12.setFallDistance(0.0F);
                  }
               }
            }
         }

         if (this.lastPos.size() > 256) {
            this.lastPos.values().removeIf(var2x -> (long)var2x[3] < var9 - 20L);
         }
      }
   }

   private static void resetFloating(Player var0) {
      if (!floatingTicksMissing) {
         try {
            if (floatingTicks == null) {
               floatingTicks = PlayerConnection.class.getDeclaredField("C");
               floatingTicks.setAccessible(true);
            }

            PlayerConnection var1 = ((CraftPlayer)var0).getHandle().playerConnection;
            if (var1 != null) {
               floatingTicks.setInt(var1, 0);
            }
         } catch (RuntimeException | ReflectiveOperationException var2) {
            floatingTicksMissing = true;
         }
      }
   }

   private void nausea(WorldServer var1, BlockPosition var2) {
      if (var1.getTime() % 10L == 0L) {
         CraftWorld var3 = var1.getWorld();
         BoundingBox var4 = new BoundingBox(
            (double)var2.getX() - 2.5,
            (double)var2.getY(),
            (double)var2.getZ() - 2.5,
            (double)var2.getX() + 3.5,
            (double)(var2.getY() + 1),
            (double)var2.getZ() + 3.5
         );
         Vector var5 = new Vector((double)var2.getX() + 0.5, (double)var2.getY() + 0.5, (double)var2.getZ() + 0.5);
         Vector var6 = var5.clone().subtract(new Vector(0, 1, 0));

         for (Entity var8 : var3.getNearbyEntities(var4)) {
            if (var8 instanceof LivingEntity && !var8.isDead() && (!(var8 instanceof Player) || ((Player)var8).getGameMode() != GameMode.SPECTATOR)) {
               LivingEntity var9 = (LivingEntity)var8;
               Location var10 = var9.getEyeLocation();
               BlockPosition var11 = new BlockPosition(var10.getBlockX(), var10.getBlockY(), var10.getBlockZ());
               if (passable(var1, var11) && !(var10.toVector().distanceSquared(var5) > 9.0)) {
                  BlockPosition var12 = new BlockPosition(var10.getBlockX(), (int)Math.floor(var10.getY() - 1.0), var10.getBlockZ());
                  if (waterSource(var1.getFluid(var12))) {
                     Vector var13 = var10.toVector().subtract(new Vector(0, 1, 0)).subtract(var6);
                     double var14 = var13.length();
                     if (var14 > 1.0E-4) {
                        RayTraceResult var16 = var3.rayTraceBlocks(var6.toLocation(var3), var13.normalize(), var14, FluidCollisionMode.NEVER, true);
                        if (var16 != null && var16.getHitBlock() != null) {
                           continue;
                        }
                     }

                     var9.addPotionEffect(new PotionEffect(PotionEffectType.CONFUSION, 80, 0, true, true));
                  }
               }
            }
         }
      }
   }

   private void particles(WorldServer var1, BlockPosition var2, BlockPosition var3, int var4) {
      double var5 = (double)var3.getX() + 0.5;
      double var7 = (double)var3.getY();
      double var9 = (double)var3.getZ() + 0.5;
      Location var11 = new Location(var1.getWorld(), var5, var7, var9);

      for (Player var13 : var1.getWorld().getPlayers()) {
         if (!(var13.getLocation().distanceSquared(var11) > 9216.0)) {
            effects.sendGeyser(var13, var5, var7, var9, var4);
         }
      }
   }

   private void legacyParticles(WorldServer var1, BlockPosition var2, int var3) {
      int var4 = Math.max(freeHeight(var1, var2.up(), var3), 1);
      CraftWorld var5 = var1.getWorld();
      Location var6 = new Location(var5, (double)var2.getX() + 0.5, (double)(var2.getY() + 1), (double)var2.getZ() + 0.5);

      for (Player var8 : var5.getPlayers()) {
         if (!(var8.getLocation().distanceSquared(var6) > 9216.0) && !isModern(var8)) {
            var8.spawnParticle(Particle.BUBBLE_COLUMN_UP, var6, 6, 0.2, 0.3, 0.2, 0.05);
            var8.spawnParticle(Particle.CLOUD, var6.clone().add(0.0, (double)var3, 0.0), 2, 0.25, 0.1, 0.25, 0.02);

            for (byte var9 = 0; var9 < var4; var9 += 2) {
               var8.spawnParticle(Particle.WATER_SPLASH, var6.clone().add(0.0, (double)(var3 + var9), 0.0), 6, 0.2, 0.4, 0.2, 0.0);
            }

            var8.spawnParticle(Particle.CLOUD, var6.clone().add(0.0, (double)(var3 + var4), 0.0), 1, 0.3, 0.2, 0.3, 0.01);
         }
      }
   }

   private static boolean isModern(Player var0) {
      return modernClient.test(var0);
   }

   private void startSound(WorldServer var1, BlockPosition var2, boolean var3) {
      this.sound(
         var1,
         var2,
         var3 ? "minecraft:block.potent_sulfur.geyser_continuous_eruption" : "minecraft:block.potent_sulfur.geyser_eruption",
         Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED
      );
   }

   private void activeSound(WorldServer var1, BlockPosition var2, boolean var3) {
      this.sound(
         var1,
         var2,
         var3 ? "minecraft:block.potent_sulfur.geyser_continuous_eruption_active" : "minecraft:block.potent_sulfur.geyser_eruption_active",
         Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_AMBIENT
      );
   }

   private void sound(WorldServer var1, BlockPosition var2, String var3, Sound var4) {
      Location var5 = new Location(var1.getWorld(), (double)var2.getX() + 0.5, (double)var2.getY() + 0.5, (double)var2.getZ() + 0.5);

      for (Player var7 : var1.getWorld().getPlayers()) {
         if (!(var7.getLocation().distanceSquared(var5) > 1024.0)) {
            if (isModern(var7)) {
               var7.playSound(var5, var3, SoundCategory.BLOCKS, 1.0F, 1.0F);
            } else {
               var7.playSound(var5, var4, SoundCategory.BLOCKS, 1.0F, 1.0F);
            }
         }
      }
   }

   public interface Effects {
      boolean sendGeyser(Player var1, double var2, double var4, double var6, int var8);
   }
}
