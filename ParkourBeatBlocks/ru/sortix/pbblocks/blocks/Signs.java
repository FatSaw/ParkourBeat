package ru.sortix.pbblocks.blocks;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.BlockActionContext;
import net.minecraft.server.v1_16_R3.BlockPosition;
import net.minecraft.server.v1_16_R3.Blocks;
import net.minecraft.server.v1_16_R3.EntityHuman;
import net.minecraft.server.v1_16_R3.EnumDirection;
import net.minecraft.server.v1_16_R3.EnumHand;
import net.minecraft.server.v1_16_R3.EnumInteractionResult;
import net.minecraft.server.v1_16_R3.GeneratorAccess;
import net.minecraft.server.v1_16_R3.IBlockAccess;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.IBlockState;
import net.minecraft.server.v1_16_R3.ITileEntity;
import net.minecraft.server.v1_16_R3.IWorldReader;
import net.minecraft.server.v1_16_R3.ItemDye;
import net.minecraft.server.v1_16_R3.ItemSign;
import net.minecraft.server.v1_16_R3.ItemStack;
import net.minecraft.server.v1_16_R3.MathHelper;
import net.minecraft.server.v1_16_R3.MovingObjectPositionBlock;
import net.minecraft.server.v1_16_R3.NBTTagCompound;
import net.minecraft.server.v1_16_R3.TileEntity;
import net.minecraft.server.v1_16_R3.TileEntitySign;
import net.minecraft.server.v1_16_R3.TileEntityTypes;
import net.minecraft.server.v1_16_R3.VoxelShape;
import net.minecraft.server.v1_16_R3.World;
import net.minecraft.server.v1_16_R3.BlockBase.Info;
import ru.sortix.pbblocks.data.BlockDef;

public final class Signs {
   public static final String HANGING_MARKER = "pb_hanging";

   private Signs() {
   }

   public static void install(Collection<Block> var0, Logger var1) {
      try {
         Field var2 = TileEntityTypes.class.getDeclaredField("I");
         var2.setAccessible(true);
         var2.set(TileEntityTypes.SIGN, Signs.Tile::new);
         Field var3 = TileEntityTypes.class.getDeclaredField("J");
         var3.setAccessible(true);
         HashSet var4 = new HashSet((Set)var3.get(TileEntityTypes.SIGN));
         var4.addAll(var0);
         var3.set(TileEntityTypes.SIGN, var4);
         var1.info("Таблички: текст на новых табличках включён (" + var0.size() + " блоков)");
      } catch (Throwable var5) {
         var1.log(Level.WARNING, "Таблички: не удалось подключить блок-сущность", var5);
      }
   }

   static int segment(float var0) {
      return MathHelper.floor((double)(var0 / 22.5F + 0.5F)) & 15;
   }

   static int segment(EnumDirection var0) {
      switch (var0) {
         case SOUTH:
            return 0;
         case WEST:
            return 4;
         case NORTH:
            return 8;
         case EAST:
            return 12;
         default:
            return 0;
      }
   }

   static EnumDirection ofSegment(int var0) {
      switch (var0) {
         case 0:
            return EnumDirection.SOUTH;
         case 4:
            return EnumDirection.WEST;
         case 8:
            return EnumDirection.NORTH;
         case 12:
            return EnumDirection.EAST;
         default:
            return null;
      }
   }

   public static final class Ceiling extends Signs.Hanging {
      public Ceiling(Info var1, BlockDef var2, VoxelShape[] var3) {
         super(var1, var2, var3);
      }

      public boolean canPlace(IBlockData var1, IWorldReader var2, BlockPosition var3) {
         BlockPosition var4 = var3.up();
         IBlockData var5 = var2.getType(var4);
         return var5.getBlock() instanceof Signs.Hanging || Block.a(var2, var4, EnumDirection.DOWN);
      }

      @Override
      public IBlockData getPlacedState(BlockActionContext var1) {
         IBlockData var2 = super.getPlacedState(var1);
         if (var2 == null) {
            return null;
         } else {
            World var3 = var1.getWorld();
            BlockPosition var4 = var1.getClickPosition().up();
            IBlockData var5 = var3.getType(var4);
            float var6 = var1.h();
            EnumDirection var7 = EnumDirection.fromAngle((double)var6);
            boolean var8 = !Block.a(var5.getCollisionShape(var3, var4), EnumDirection.DOWN) || var1.isSneaking();
            if (var5.getBlock() instanceof Signs.Hanging && !var1.isSneaking()) {
               GenericBlock var9 = (GenericBlock)var5.getBlock();
               IBlockState var10 = var9.prop("facing");
               IBlockState var11 = var9.prop("rotation");
               if (var10 != null) {
                  if (((EnumDirection)var5.get(var10)).n().test(var7)) {
                     var8 = false;
                  }
               } else if (var11 != null) {
                  EnumDirection var12 = Signs.ofSegment((Integer)var5.get(var11));
                  if (var12 != null && var12.n().test(var7)) {
                     var8 = false;
                  }
               }
            }

            int var13 = !var8 ? Signs.segment(var7.opposite()) : Signs.segment(var6 + 180.0F);
            IBlockState var14 = this.prop("rotation");
            IBlockState var15 = this.prop("attached");
            if (var14 != null) {
               var2 = (IBlockData)var2.set(var14, var13);
            }

            if (var15 != null) {
               var2 = (IBlockData)var2.set(var15, var8);
            }

            return var2;
         }
      }

      @Override
      public IBlockData updateState(IBlockData var1, EnumDirection var2, IBlockData var3, GeneratorAccess var4, BlockPosition var5, BlockPosition var6) {
         return var2 == EnumDirection.UP && !this.canPlace(var1, var4, var5)
            ? Blocks.AIR.getBlockData()
            : super.updateState(var1, var2, var3, var4, var5, var6);
      }
   }

   public abstract static class Hanging extends Waterloggable implements ITileEntity {
      protected Hanging(Info var1, BlockDef var2, VoxelShape[] var3) {
         super(var1, var2, var3);
      }

      public TileEntity createTile(IBlockAccess var1) {
         return new Signs.Tile();
      }

      public EnumInteractionResult interact(IBlockData var1, World var2, BlockPosition var3, EntityHuman var4, EnumHand var5, MovingObjectPositionBlock var6) {
         ItemStack var7 = var4.b(var5);
         if (var7.getItem() instanceof Signs.HangingItem) {
            return EnumInteractionResult.PASS;
         } else {
            boolean var8 = var7.getItem() instanceof ItemDye && var4.abilities.mayBuild;
            if (var2.isClientSide) {
               return var8 ? EnumInteractionResult.SUCCESS : EnumInteractionResult.CONSUME;
            } else if (!(var2.getTileEntity(var3) instanceof TileEntitySign var10)) {
               return EnumInteractionResult.PASS;
            } else {
               if (var8 && var10.setColor(((ItemDye)var7.getItem()).d()) && !var4.isCreative()) {
                  var7.subtract(1);
               }

               return var10.b(var4) ? EnumInteractionResult.SUCCESS : EnumInteractionResult.PASS;
            }
         }
      }
   }

   public static final class HangingItem extends ItemSign {
      private final Block wall;

      public HangingItem(net.minecraft.server.v1_16_R3.Item.Info var1, Block var2, Block var3) {
         super(var1, var2, var3);
         this.wall = var3;
      }

      protected IBlockData c(BlockActionContext var1) {
         IBlockData var2 = this.wall.getPlacedState(var1);
         World var3 = var1.getWorld();
         BlockPosition var4 = var1.getClickPosition();

         for (EnumDirection var8 : var1.e()) {
            if (var8 != EnumDirection.DOWN) {
               IBlockData var9 = var8 == EnumDirection.UP ? this.getBlock().getPlacedState(var1) : var2;
               if (var9 != null && var9.canPlace(var3, var4)) {
                  return var9;
               }
            }
         }

         return null;
      }
   }

   public static final class Tile extends TileEntitySign {
      public NBTTagCompound b() {
         NBTTagCompound var1 = super.b();

         try {
            if (this.hasWorld() && this.getBlock().getBlock() instanceof Signs.Hanging) {
               var1.setBoolean("pb_hanging", true);
            }
         } catch (Throwable var3) {
         }

         return var1;
      }
   }

   public static final class Wall extends Signs.Hanging {
      public Wall(Info var1, BlockDef var2, VoxelShape[] var3) {
         super(var1, var2, var3);
      }

      private IBlockState<EnumDirection> facing() {
         return this.prop("facing");
      }

      public boolean canPlace(IBlockData var1, IWorldReader var2, BlockPosition var3) {
         IBlockState var4 = this.facing();
         if (var4 == null) {
            return true;
         } else {
            EnumDirection var5 = (EnumDirection)var1.get(var4);
            EnumDirection var6 = var5.g();
            EnumDirection var7 = var5.h();
            return this.attach(var2, var1, var3.shift(var6), var7) || this.attach(var2, var1, var3.shift(var7), var6);
         }
      }

      private boolean attach(IWorldReader var1, IBlockData var2, BlockPosition var3, EnumDirection var4) {
         IBlockData var5 = var1.getType(var3);
         if (!(var5.getBlock() instanceof Signs.Wall)) {
            return var5.d(var1, var3, var4);
         } else {
            IBlockState var6 = ((Signs.Wall)var5.getBlock()).facing();
            return var6 != null && ((EnumDirection)var5.get(var6)).n().test((EnumDirection)var2.get(this.facing()));
         }
      }

      @Override
      public IBlockData getPlacedState(BlockActionContext var1) {
         IBlockData var2 = super.getPlacedState(var1);
         IBlockState var3 = this.facing();
         if (var2 != null && var3 != null) {
            EnumDirection var4 = var1.getClickedFace();

            for (EnumDirection var8 : var1.e()) {
               if (var8.n().d() && !var8.n().test(var4)) {
                  IBlockData var9 = (IBlockData)var2.set(var3, var8.opposite());
                  if (this.canPlace(var9, var1.getWorld(), var1.getClickPosition())) {
                     return var9;
                  }
               }
            }

            return null;
         } else {
            return var2;
         }
      }

      @Override
      public IBlockData updateState(IBlockData var1, EnumDirection var2, IBlockData var3, GeneratorAccess var4, BlockPosition var5, BlockPosition var6) {
         IBlockState var7 = this.facing();
         return var7 != null && var2.n() == ((EnumDirection)var1.get(var7)).g().n() && !this.canPlace(var1, var4, var5)
            ? Blocks.AIR.getBlockData()
            : super.updateState(var1, var2, var3, var4, var5, var6);
      }
   }
}
