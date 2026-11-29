package ru.sortix.pbblocks.blocks;

import com.google.common.collect.UnmodifiableIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.BlockActionContext;
import net.minecraft.server.v1_16_R3.BlockPosition;
import net.minecraft.server.v1_16_R3.BlockProperties;
import net.minecraft.server.v1_16_R3.BlockStateBoolean;
import net.minecraft.server.v1_16_R3.BlockStateDirection;
import net.minecraft.server.v1_16_R3.BlockStateEnum;
import net.minecraft.server.v1_16_R3.BlockStateInteger;
import net.minecraft.server.v1_16_R3.Blocks;
import net.minecraft.server.v1_16_R3.EntityHuman;
import net.minecraft.server.v1_16_R3.EntityLiving;
import net.minecraft.server.v1_16_R3.EnumDirection;
import net.minecraft.server.v1_16_R3.Fluid;
import net.minecraft.server.v1_16_R3.FluidTypes;
import net.minecraft.server.v1_16_R3.GeneratorAccess;
import net.minecraft.server.v1_16_R3.IBlockAccess;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.IBlockState;
import net.minecraft.server.v1_16_R3.ItemStack;
import net.minecraft.server.v1_16_R3.MathHelper;
import net.minecraft.server.v1_16_R3.VoxelShape;
import net.minecraft.server.v1_16_R3.VoxelShapeCollision;
import net.minecraft.server.v1_16_R3.VoxelShapes;
import net.minecraft.server.v1_16_R3.World;
import net.minecraft.server.v1_16_R3.BlockBase.Info;
import net.minecraft.server.v1_16_R3.BlockStateList.a;
import net.minecraft.server.v1_16_R3.EnumDirection.EnumAxis;
import ru.sortix.pbblocks.NewBlocks;
import ru.sortix.pbblocks.data.BlockDef;

public class GenericBlock extends Block {
   private static final ThreadLocal<List<IBlockState<?>>> PENDING = new ThreadLocal<>();
   private final BlockDef def;
   private final VoxelShape[] shapes;
   private final Map<IBlockData, BlockDef.StateDef> stateDefs = new IdentityHashMap<>();
   private final Map<String, IBlockState<?>> properties = new HashMap<>();
   private final boolean offsetXz;
   private final boolean offsetXyz;

   public static GenericBlock create(Info var0, BlockDef var1, VoxelShape[] var2) {
      PENDING.set(buildProperties(var1));

      Object var3;
      try {
         var3 = var1.prop("waterlogged") != null ? new Waterloggable(var0, var1, var2) : new GenericBlock(var0, var1, var2);
      } finally {
         PENDING.remove();
      }

      return (GenericBlock)var3;
   }

   protected static <T extends GenericBlock> T createWith(BlockDef var0, Supplier<T> var1) {
      PENDING.set(buildProperties(var0));

      GenericBlock var2;
      try {
         var2 = (GenericBlock)var1.get();
      } finally {
         PENDING.remove();
      }

      return (T)var2;
   }

   public static <T extends GenericBlock> T create(Info var0, BlockDef var1, VoxelShape[] var2, GenericBlock.Factory<T> var3) {
      PENDING.set(buildProperties(var1));

      GenericBlock var4;
      try {
         var4 = var3.make(var0, var1, var2);
      } finally {
         PENDING.remove();
      }

      return (T)var4;
   }

   protected GenericBlock(Info var1, BlockDef var2, VoxelShape[] var3) {
      super(var1);
      this.def = var2;
      this.shapes = var3;
      this.offsetXz = !var2.offset.equals("none");
      this.offsetXyz = var2.offset.equals("xyz");

      for (IBlockState var5 : this.getStates().d()) {
         this.properties.put(var5.getName(), var5);
      }

      IBlockData var8 = null;
      UnmodifiableIterator var9 = this.getStates().a().iterator();

      while (var9.hasNext()) {
         IBlockData var6 = (IBlockData)var9.next();
         BlockDef.StateDef var7 = var2.byProps.get(NewBlocks.props(var6));
         if (var7 == null) {
            var7 = var2.defaultState;
         }

         this.stateDefs.put(var6, var7);
         if (var7 == var2.defaultState && var8 == null) {
            var8 = var6;
         }
      }

      if (var8 != null) {
         this.j(var8);
      }
   }

   public static List<IBlockState<?>> buildProperties(BlockDef var0) {
      ArrayList var1 = new ArrayList();

      for (BlockDef.PropDef var3 : var0.props) {
         var1.add(property(var3));
      }

      return var1;
   }

   static IBlockState<?> property(BlockDef.PropDef var0) {
      String[] var1 = var0.values;
      if (var0.name.equals("waterlogged")) {
         return BlockProperties.C;
      } else if (var1.length != 2 || (!var1[0].equals("true") || !var1[1].equals("false")) && (!var1[0].equals("false") || !var1[1].equals("true"))) {
         int[] var2 = new int[var1.length];
         boolean var3 = true;

         for (int var4 = 0; var4 < var1.length; var4++) {
            try {
               var2[var4] = Integer.parseInt(var1[var4]);
            } catch (NumberFormatException var10) {
               var3 = false;
               break;
            }
         }

         if (var3) {
            int var11 = Integer.MAX_VALUE;
            int var5 = Integer.MIN_VALUE;

            for (int var9 : var2) {
               var11 = Math.min(var11, var9);
               var5 = Math.max(var5, var9);
            }

            if (var5 - var11 + 1 == var1.length && var11 >= 0) {
               return BlockStateInteger.of(var0.name, var11, var5);
            }
         }

         EnumDirection[] var12 = new EnumDirection[var1.length];
         boolean var13 = true;

         for (int var14 = 0; var14 < var1.length; var14++) {
            var12[var14] = direction(var1[var14]);
            if (var12[var14] == null) {
               var13 = false;
               break;
            }
         }

         if (var13) {
            return BlockStateDirection.a(var0.name, var12);
         } else {
            if (var0.name.equals("axis")) {
               EnumAxis[] var15 = new EnumAxis[var1.length];
               boolean var16 = true;

               for (int var17 = 0; var17 < var1.length; var17++) {
                  var15[var17] = var1[var17].equals("x") ? EnumAxis.X : (var1[var17].equals("y") ? EnumAxis.Y : (var1[var17].equals("z") ? EnumAxis.Z : null));
                  if (var15[var17] == null) {
                     var16 = false;
                  }
               }

               if (var16) {
                  return BlockStateEnum.of(var0.name, EnumAxis.class, var15);
               }
            }

            return NamedProperty.of(var0.name, var1);
         }
      } else {
         return BlockStateBoolean.of(var0.name);
      }
   }

   static EnumDirection direction(String var0) {
      for (EnumDirection var4 : EnumDirection.values()) {
         if (var4.m().equals(var0)) {
            return var4;
         }
      }

      return null;
   }

   protected void a(a<Block, IBlockData> var1) {
      List var2 = PENDING.get();
      if (var2 != null && !var2.isEmpty()) {
         var1.a(var2.toArray(new IBlockState[0]));
      }
   }

   public BlockDef def() {
      return this.def;
   }

   protected BlockDef.StateDef stateDef(IBlockData var1) {
      BlockDef.StateDef var2 = this.stateDefs.get(var1);
      return var2 != null ? var2 : this.def.defaultState;
   }

   private VoxelShape shape(int var1, BlockPosition var2) {
      VoxelShape var3 = var1 >= 0 && var1 < this.shapes.length ? this.shapes[var1] : VoxelShapes.b();
      if (this.offsetXz && !var3.isEmpty()) {
         long var4 = MathHelper.c(var2.getX(), 0, var2.getZ());
         double var6 = (double)this.def.maxHorizontalOffset;
         double var8 = clamp(((double)((float)(var4 & 15L) / 15.0F) - 0.5) * 0.5, var6);
         double var10 = clamp(((double)((float)(var4 >> 8 & 15L) / 15.0F) - 0.5) * 0.5, var6);
         double var12 = this.offsetXyz ? ((double)((float)(var4 >> 4 & 15L) / 15.0F) - 1.0) * (double)this.def.maxVerticalOffset : 0.0;
         return var3.a(var8, var12, var10);
      } else {
         return var3;
      }
   }

   private static double clamp(double var0, double var2) {
      return var0 < -var2 ? -var2 : Math.min(var0, var2);
   }

   public VoxelShape b(IBlockData var1, IBlockAccess var2, BlockPosition var3, VoxelShapeCollision var4) {
      return this.shape(this.stateDef(var1).outline, var3);
   }

   public VoxelShape c(IBlockData var1, IBlockAccess var2, BlockPosition var3, VoxelShapeCollision var4) {
      return this.shape(this.stateDef(var1).collision, var3);
   }

   public int f(IBlockData var1, IBlockAccess var2, BlockPosition var3) {
      return this.stateDef(var1).dampening;
   }

   protected <T extends Comparable<T>> IBlockState<T> prop(String var1) {
      return (IBlockState<T>)this.properties.get(var1);
   }

   protected boolean waterlogged(IBlockData var1) {
      IBlockState var2 = this.prop("waterlogged");
      return var2 != null && (Boolean)var1.get(var2);
   }

   public Fluid d(IBlockData var1) {
      return this.waterlogged(var1) ? FluidTypes.WATER.a(false) : super.d(var1);
   }

   public IBlockData getPlacedState(BlockActionContext var1) {
      IBlockData var2 = this.getBlockData();
      EnumDirection var3 = var1.getClickedFace();
      EntityHuman var4 = var1.getEntity();
      EnumDirection var5 = var1.f();
      IBlockState var6 = this.properties.get("face");
      IBlockState var7 = this.properties.get("facing");
      if (var7 instanceof BlockStateDirection var8) {
         EnumDirection var9;
         if (var6 != null) {
            var9 = var3.n() == EnumAxis.Y ? var5 : var3;
         } else if (!var8.getValues().contains(EnumDirection.UP) && !var8.getValues().contains(EnumDirection.DOWN)) {
            var9 = var5.opposite();
         } else {
            var9 = var3;
         }

         if (var8.getValues().contains(var9)) {
            var2 = (IBlockData)var2.set(var8, var9);
         }
      }

      if (var6 != null) {
         String var17 = var3 == EnumDirection.UP ? "floor" : (var3 == EnumDirection.DOWN ? "ceiling" : "wall");
         var2 = setNamed(var2, var6, var17);
      }

      IBlockState var18 = this.properties.get("axis");
      if (var18 instanceof BlockStateEnum && var18.getValues().contains(var3.n())) {
         var2 = (IBlockData)var2.set(var18, var3.n());
      }

      IBlockState var19 = this.properties.get("rotation");
      if (var19 instanceof BlockStateInteger && var4 != null) {
         int var10 = MathHelper.floor((double)((180.0F + var4.yaw) * 16.0F / 360.0F) + 0.5) & 15;
         if (var19.getValues().contains(var10)) {
            var2 = (IBlockData)var2.set(var19, var10);
         }
      }

      IBlockState var20 = this.properties.get("hanging");
      if (var20 instanceof BlockStateBoolean) {
         var2 = (IBlockData)var2.set(var20, var3 == EnumDirection.DOWN);
      }

      IBlockState var11 = this.properties.get("half");
      if (var11 != null && var11.b("lower").isPresent() && var11.b("upper").isPresent()) {
         var2 = setNamed(var2, var11, "lower");
         if (!var1.getWorld().getType(var1.getClickPosition().up()).getMaterial().isReplaceable()) {
            return null;
         }
      }

      if (var7 == null
         && this.properties.containsKey("north")
         && this.properties.containsKey("up")
         && this.properties.get("north") instanceof BlockStateBoolean) {
         for (EnumDirection var15 : EnumDirection.values()) {
            IBlockState var16 = this.properties.get(var15.m());
            if (var16 instanceof BlockStateBoolean) {
               var2 = (IBlockData)var2.set(var16, var15 == var3.opposite());
            }
         }
      }

      IBlockState var21 = this.properties.get("waterlogged");
      if (var21 instanceof BlockStateBoolean) {
         var2 = (IBlockData)var2.set(var21, var1.getWorld().getFluid(var1.getClickPosition()).getType() == FluidTypes.WATER);
      }

      return var2;
   }

   private static IBlockData setNamed(IBlockData var0, IBlockState var1, String var2) {
      Optional var3 = var1.b(var2);
      return var3.isPresent() ? (IBlockData)var0.set(var1, (Comparable)var3.get()) : var0;
   }

   public void postPlace(World var1, BlockPosition var2, IBlockData var3, EntityLiving var4, ItemStack var5) {
      IBlockState var6 = this.properties.get("half");
      if (var6 != null && var6.b("upper").isPresent() && var6.a(var3.get(var6)).equals("lower")) {
         var1.setTypeAndData(var2.up(), setNamed(var3, var6, "upper"), 3);
      }
   }

   public IBlockData updateState(IBlockData var1, EnumDirection var2, IBlockData var3, GeneratorAccess var4, BlockPosition var5, BlockPosition var6) {
      if (this.waterlogged(var1)) {
         var4.getFluidTickList().a(var5, FluidTypes.WATER, FluidTypes.WATER.a(var4));
      }

      IBlockState var7 = this.properties.get("half");
      if (var7 != null && var7.b("upper").isPresent() && var7.b("lower").isPresent() && var2.n() == EnumAxis.Y) {
         String var8 = var7.a(var1.get(var7));
         boolean var9 = var8.equals("lower");
         if (var9 && var2 == EnumDirection.UP || !var9 && var2 == EnumDirection.DOWN) {
            boolean var10 = var3.getBlock() == this && !var7.a(var3.get(var7)).equals(var8);
            if (!var10) {
               return Blocks.AIR.getBlockData();
            }
         }
      }

      return var1;
   }

   public interface Factory<T extends GenericBlock> {
      T make(Info var1, BlockDef var2, VoxelShape[] var3);
   }
}
