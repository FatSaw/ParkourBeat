package ru.sortix.pbblocks.blocks;

import net.minecraft.server.v1_16_R3.BlockPosition;
import net.minecraft.server.v1_16_R3.Fluid;
import net.minecraft.server.v1_16_R3.FluidType;
import net.minecraft.server.v1_16_R3.FluidTypes;
import net.minecraft.server.v1_16_R3.GeneratorAccess;
import net.minecraft.server.v1_16_R3.IBlockAccess;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.IBlockState;
import net.minecraft.server.v1_16_R3.IFluidContainer;
import net.minecraft.server.v1_16_R3.IFluidSource;
import net.minecraft.server.v1_16_R3.VoxelShape;
import net.minecraft.server.v1_16_R3.BlockBase.Info;
import ru.sortix.pbblocks.data.BlockDef;

public class Waterloggable extends GenericBlock implements IFluidSource, IFluidContainer {
   protected Waterloggable(Info var1, BlockDef var2, VoxelShape[] var3) {
      super(var1, var2, var3);
   }

   public boolean canPlace(IBlockAccess var1, BlockPosition var2, IBlockData var3, FluidType var4) {
      IBlockState var5 = this.prop("waterlogged");
      return var5 != null && !(Boolean)var3.get(var5) && var4 == FluidTypes.WATER;
   }

   public boolean place(GeneratorAccess var1, BlockPosition var2, IBlockData var3, Fluid var4) {
      IBlockState var5 = this.prop("waterlogged");
      if (var5 != null && !(Boolean)var3.get(var5) && var4.getType() == FluidTypes.WATER) {
         var1.setTypeAndData(var2, this.onWaterlogged((IBlockData)var3.set(var5, true)), 3);
         var1.getFluidTickList().a(var2, var4.getType(), var4.getType().a(var1));
         return true;
      } else {
         return false;
      }
   }

   public FluidType removeFluid(GeneratorAccess var1, BlockPosition var2, IBlockData var3) {
      IBlockState var4 = this.prop("waterlogged");
      if (var4 != null && (Boolean)var3.get(var4)) {
         var1.setTypeAndData(var2, (IBlockData)var3.set(var4, false), 3);
         return FluidTypes.WATER;
      } else {
         return FluidTypes.EMPTY;
      }
   }

   protected IBlockData onWaterlogged(IBlockData var1) {
      return var1;
   }
}
