package ru.sortix.pbblocks.blocks;

import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.BlockActionContext;
import net.minecraft.server.v1_16_R3.BlockPosition;
import net.minecraft.server.v1_16_R3.BlockProperties;
import net.minecraft.server.v1_16_R3.BlockStateBoolean;
import net.minecraft.server.v1_16_R3.BlockStateDirection;
import net.minecraft.server.v1_16_R3.BlockStateEnum;
import net.minecraft.server.v1_16_R3.EntityHuman;
import net.minecraft.server.v1_16_R3.EnumDirection;
import net.minecraft.server.v1_16_R3.Fluid;
import net.minecraft.server.v1_16_R3.FluidTypes;
import net.minecraft.server.v1_16_R3.GeneratorAccess;
import net.minecraft.server.v1_16_R3.IBlockAccess;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.IBlockState;
import net.minecraft.server.v1_16_R3.IBlockWaterlogged;
import net.minecraft.server.v1_16_R3.MathHelper;
import net.minecraft.server.v1_16_R3.VoxelShape;
import net.minecraft.server.v1_16_R3.VoxelShapeCollision;
import net.minecraft.server.v1_16_R3.World;
import net.minecraft.server.v1_16_R3.BlockBase.Info;
import net.minecraft.server.v1_16_R3.BlockStateList.a;

public final class PointedDripstoneBlock extends Block implements IBlockWaterlogged {
   public static final BlockStateEnum<NamedValue> THICKNESS = NamedProperty.of("thickness", "tip_merge", "tip", "frustum", "middle", "base");
   public static final BlockStateDirection TIP_DIRECTION = BlockStateDirection.a(
      "vertical_direction", new EnumDirection[]{EnumDirection.UP, EnumDirection.DOWN}
   );
   public static final BlockStateBoolean WATERLOGGED = BlockProperties.C;
   private static final NamedValue TIP_MERGE = NamedValue.TIP_MERGE;
   private static final NamedValue TIP = NamedValue.TIP;
   private static final NamedValue FRUSTUM = NamedValue.FRUSTUM;
   private static final NamedValue MIDDLE = NamedValue.MIDDLE;
   private static final NamedValue BASE = NamedValue.BASE;
   private static final VoxelShape SHAPE_TIP_MERGE = column(6.0, 0.0, 16.0);
   private static final VoxelShape SHAPE_TIP_UP = column(6.0, 0.0, 11.0);
   private static final VoxelShape SHAPE_TIP_DOWN = column(6.0, 5.0, 16.0);
   private static final VoxelShape SHAPE_FRUSTUM = column(8.0, 0.0, 16.0);
   private static final VoxelShape SHAPE_MIDDLE = column(10.0, 0.0, 16.0);
   private static final VoxelShape SHAPE_BASE = column(12.0, 0.0, 16.0);
   private static final double MAX_HORIZONTAL_OFFSET = 0.125;

   public PointedDripstoneBlock(Info var1) {
      super(var1);
      this.j((IBlockData)((IBlockData)((IBlockData)this.getBlockData().set(TIP_DIRECTION, EnumDirection.UP)).set(THICKNESS, TIP)).set(WATERLOGGED, false));
   }

   private static VoxelShape column(double var0, double var2, double var4) {
      double var6 = var0 / 2.0;
      return Block.a(8.0 - var6, var2, 8.0 - var6, 8.0 + var6, var4, 8.0 + var6);
   }

   protected void a(a<Block, IBlockData> var1) {
      var1.a(new IBlockState[]{TIP_DIRECTION, THICKNESS, WATERLOGGED});
   }

   public VoxelShape b(IBlockData var1, IBlockAccess var2, BlockPosition var3, VoxelShapeCollision var4) {
      NamedValue var5 = (NamedValue)var1.get(THICKNESS);
      VoxelShape var6;
      if (var5 == TIP_MERGE) {
         var6 = SHAPE_TIP_MERGE;
      } else if (var5 == TIP) {
         var6 = var1.get(TIP_DIRECTION) == EnumDirection.DOWN ? SHAPE_TIP_DOWN : SHAPE_TIP_UP;
      } else if (var5 == FRUSTUM) {
         var6 = SHAPE_FRUSTUM;
      } else if (var5 == MIDDLE) {
         var6 = SHAPE_MIDDLE;
      } else {
         var6 = SHAPE_BASE;
      }

      long var7 = MathHelper.c(var3.getX(), 0, var3.getZ());
      double var9 = clamp(((double)((float)(var7 & 15L) / 15.0F) - 0.5) * 0.5);
      double var11 = clamp(((double)((float)(var7 >> 8 & 15L) / 15.0F) - 0.5) * 0.5);
      return var6.a(var9, 0.0, var11);
   }

   private static double clamp(double var0) {
      return var0 < -0.125 ? -0.125 : Math.min(var0, 0.125);
   }

   public IBlockData getPlacedState(BlockActionContext var1) {
      World var2 = var1.getWorld();
      BlockPosition var3 = var1.getClickPosition();
      EntityHuman var4 = var1.getEntity();
      EnumDirection var5 = var4 != null && var4.pitch < 0.0F ? EnumDirection.UP : EnumDirection.DOWN;
      EnumDirection var6 = var5.opposite();
      if (!this.canAttach(var2, var3, var6) && this.canAttach(var2, var3, var6.opposite())) {
         var6 = var6.opposite();
      }

      boolean var7 = !var1.isSneaking();
      Fluid var8 = var2.getFluid(var3);
      return (IBlockData)((IBlockData)((IBlockData)this.getBlockData().set(TIP_DIRECTION, var6)).set(THICKNESS, this.thickness(var2, var3, var6, var7)))
         .set(WATERLOGGED, var8.getType() == FluidTypes.WATER);
   }

   public IBlockData updateState(IBlockData var1, EnumDirection var2, IBlockData var3, GeneratorAccess var4, BlockPosition var5, BlockPosition var6) {
      if ((Boolean)var1.get(WATERLOGGED)) {
         var4.getFluidTickList().a(var5, FluidTypes.WATER, FluidTypes.WATER.a(var4));
      }

      if (var2 != EnumDirection.UP && var2 != EnumDirection.DOWN) {
         return var1;
      } else {
         boolean var7 = var1.get(THICKNESS) == TIP_MERGE;
         return (IBlockData)var1.set(THICKNESS, this.thickness(var4, var5, (EnumDirection)var1.get(TIP_DIRECTION), var7));
      }
   }

   public Fluid d(IBlockData var1) {
      return var1.get(WATERLOGGED) ? FluidTypes.WATER.a(false) : super.d(var1);
   }

   private boolean canAttach(IBlockAccess var1, BlockPosition var2, EnumDirection var3) {
      BlockPosition var4 = var2.shift(var3.opposite());
      IBlockData var5 = var1.getType(var4);
      return var5.d(var1, var4, var3) || this.isWithDirection(var5, var3);
   }

   private boolean isWithDirection(IBlockData var1, EnumDirection var2) {
      return var1.getBlock() == this && var1.get(TIP_DIRECTION) == var2;
   }

   private NamedValue thickness(IBlockAccess var1, BlockPosition var2, EnumDirection var3, boolean var4) {
      EnumDirection var5 = var3.opposite();
      IBlockData var6 = var1.getType(var2.shift(var3));
      if (!this.isWithDirection(var6, var5)) {
         if (!this.isWithDirection(var6, var3)) {
            return TIP;
         } else {
            NamedValue var7 = (NamedValue)var6.get(THICKNESS);
            if (var7 != TIP && var7 != TIP_MERGE) {
               IBlockData var8 = var1.getType(var2.shift(var5));
               return this.isWithDirection(var8, var3) ? MIDDLE : BASE;
            } else {
               return FRUSTUM;
            }
         }
      } else {
         return !var4 && var6.get(THICKNESS) != TIP_MERGE ? TIP : TIP_MERGE;
      }
   }
}
