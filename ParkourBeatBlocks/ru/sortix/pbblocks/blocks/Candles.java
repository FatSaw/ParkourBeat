package ru.sortix.pbblocks.blocks;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.BlockActionContext;
import net.minecraft.server.v1_16_R3.BlockCake;
import net.minecraft.server.v1_16_R3.BlockPosition;
import net.minecraft.server.v1_16_R3.Blocks;
import net.minecraft.server.v1_16_R3.EntityHuman;
import net.minecraft.server.v1_16_R3.EnumDirection;
import net.minecraft.server.v1_16_R3.EnumHand;
import net.minecraft.server.v1_16_R3.EnumInteractionResult;
import net.minecraft.server.v1_16_R3.GeneratorAccess;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.IBlockState;
import net.minecraft.server.v1_16_R3.IWorldReader;
import net.minecraft.server.v1_16_R3.Item;
import net.minecraft.server.v1_16_R3.ItemStack;
import net.minecraft.server.v1_16_R3.Items;
import net.minecraft.server.v1_16_R3.MovingObjectPositionBlock;
import net.minecraft.server.v1_16_R3.VoxelShape;
import net.minecraft.server.v1_16_R3.World;
import net.minecraft.server.v1_16_R3.BlockBase.Info;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import ru.sortix.pbblocks.data.BlockDef;

public final class Candles {
   private static final Map<Item, Block> CAKES = new IdentityHashMap<>();

   private Candles() {
   }

   public static void linkCake(Item var0, Block var1) {
      CAKES.put(var0, var1);
      if (var1 instanceof Candles.CandleCake) {
         ((Candles.CandleCake)var1).candle = var0;
      }
   }

   public static Block cakeFor(Item var0) {
      return CAKES.get(var0);
   }

   static void sound(World var0, BlockPosition var1, String var2) {
      try {
         var0.getWorld()
            .playSound(
               new Location(var0.getWorld(), (double)var1.getX() + 0.5, (double)var1.getY() + 0.5, (double)var1.getZ() + 0.5),
               var2,
               SoundCategory.BLOCKS,
               1.0F,
               1.0F
            );
      } catch (Throwable var4) {
      }
   }

   static EnumInteractionResult lightOrPutOut(
      IBlockData var0, World var1, BlockPosition var2, EntityHuman var3, EnumHand var4, IBlockState<Boolean> var5, boolean var6
   ) {
      if (var5 == null) {
         return EnumInteractionResult.PASS;
      } else {
         ItemStack var7 = var3.b(var4);
         boolean var8 = (Boolean)var0.get(var5);
         if (var8 && var7.isEmpty()) {
            if (!var1.isClientSide) {
               var1.setTypeAndData(var2, (IBlockData)var0.set(var5, false), 11);
               sound(var1, var2, "block.candle.extinguish");
            }

            return EnumInteractionResult.a(var1.isClientSide);
         } else {
            boolean var9 = var7.getItem() == Items.FLINT_AND_STEEL;
            boolean var10 = var7.getItem() == Items.FIRE_CHARGE;
            if (!var8 && !var6 && (var9 || var10)) {
               if (!var1.isClientSide) {
                  var1.setTypeAndData(var2, (IBlockData)var0.set(var5, true), 11);
                  sound(var1, var2, var9 ? "item.flintandsteel.use" : "item.firecharge.use");
                  if (!var3.abilities.canInstantlyBuild) {
                     if (var9) {
                        var7.damage(1, var3, var1x -> var1x.broadcastItemBreak(var4));
                     } else {
                        var7.subtract(1);
                     }
                  }
               }

               return EnumInteractionResult.a(var1.isClientSide);
            } else {
               return EnumInteractionResult.PASS;
            }
         }
      }
   }

   public static final class Candle extends Waterloggable {
      public Candle(Info var1, BlockDef var2, VoxelShape[] var3) {
         super(var1, var2, var3);
      }

      private IBlockState<Integer> count() {
         return this.prop("candles");
      }

      public boolean a(IBlockData var1, BlockActionContext var2) {
         IBlockState var3 = this.count();
         return var3 != null && !var2.isSneaking() && var2.getItemStack().getItem() == this.getItem() && var1.get(var3) < 4 ? true : super.a(var1, var2);
      }

      @Override
      public IBlockData getPlacedState(BlockActionContext var1) {
         IBlockData var2 = var1.getWorld().getType(var1.getClickPosition());
         IBlockState var3 = this.count();
         return var3 != null && var2.getBlock() == this ? (IBlockData)var2.set(var3, Math.min(4, (Integer)var2.get(var3) + 1)) : super.getPlacedState(var1);
      }

      public boolean canPlace(IBlockData var1, IWorldReader var2, BlockPosition var3) {
         return Block.a(var2, var3.down(), EnumDirection.UP);
      }

      @Override
      public IBlockData updateState(IBlockData var1, EnumDirection var2, IBlockData var3, GeneratorAccess var4, BlockPosition var5, BlockPosition var6) {
         return var2 == EnumDirection.DOWN && !this.canPlace(var1, var4, var5)
            ? Blocks.AIR.getBlockData()
            : super.updateState(var1, var2, var3, var4, var5, var6);
      }

      public EnumInteractionResult interact(IBlockData var1, World var2, BlockPosition var3, EntityHuman var4, EnumHand var5, MovingObjectPositionBlock var6) {
         return Candles.lightOrPutOut(var1, var2, var3, var4, var5, this.prop("lit"), this.waterlogged(var1));
      }

      @Override
      protected IBlockData onWaterlogged(IBlockData var1) {
         IBlockState var2 = this.prop("lit");
         return var2 != null ? (IBlockData)var1.set(var2, false) : var1;
      }
   }

   public static final class CandleCake extends GenericBlock {
      Item candle;

      public CandleCake(Info var1, BlockDef var2, VoxelShape[] var3) {
         super(var1, var2, var3);
      }

      public boolean canPlace(IBlockData var1, IWorldReader var2, BlockPosition var3) {
         return var2.getType(var3.down()).getMaterial().isBuildable();
      }

      @Override
      public IBlockData updateState(IBlockData var1, EnumDirection var2, IBlockData var3, GeneratorAccess var4, BlockPosition var5, BlockPosition var6) {
         return var2 == EnumDirection.DOWN && !this.canPlace(var1, var4, var5)
            ? Blocks.AIR.getBlockData()
            : super.updateState(var1, var2, var3, var4, var5, var6);
      }

      public EnumInteractionResult interact(IBlockData var1, World var2, BlockPosition var3, EntityHuman var4, EnumHand var5, MovingObjectPositionBlock var6) {
         EnumInteractionResult var7 = Candles.lightOrPutOut(var1, var2, var3, var4, var5, this.prop("lit"), false);
         if (var7 != EnumInteractionResult.PASS) {
            return var7;
         } else if (var4.b(var5).getItem() != Items.FLINT_AND_STEEL && var4.b(var5).getItem() != Items.FIRE_CHARGE) {
            if (!var2.isClientSide) {
               var2.setTypeAndData(var3, (IBlockData)Blocks.CAKE.getBlockData().set(BlockCake.BITES, 1), 3);
               var4.getFoodData().eat(2, 0.1F);
               if (this.candle != null) {
                  Block.a(var2, var3, new ItemStack(this.candle));
               }

               Candles.sound(var2, var3, "entity.generic.eat");
            }

            return EnumInteractionResult.a(var2.isClientSide);
         } else {
            return EnumInteractionResult.PASS;
         }
      }
   }
}
