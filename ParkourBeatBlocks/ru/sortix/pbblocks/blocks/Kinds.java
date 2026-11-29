package ru.sortix.pbblocks.blocks;

import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.BlockChain;
import net.minecraft.server.v1_16_R3.BlockCobbleWall;
import net.minecraft.server.v1_16_R3.BlockDoor;
import net.minecraft.server.v1_16_R3.BlockFence;
import net.minecraft.server.v1_16_R3.BlockFenceGate;
import net.minecraft.server.v1_16_R3.BlockIronBars;
import net.minecraft.server.v1_16_R3.BlockLantern;
import net.minecraft.server.v1_16_R3.BlockPressurePlateBinary;
import net.minecraft.server.v1_16_R3.BlockRotatable;
import net.minecraft.server.v1_16_R3.BlockStairs;
import net.minecraft.server.v1_16_R3.BlockStepAbstract;
import net.minecraft.server.v1_16_R3.BlockStoneButton;
import net.minecraft.server.v1_16_R3.BlockTorch;
import net.minecraft.server.v1_16_R3.BlockTorchWall;
import net.minecraft.server.v1_16_R3.BlockTrapdoor;
import net.minecraft.server.v1_16_R3.BlockWoodButton;
import net.minecraft.server.v1_16_R3.Blocks;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.Particles;
import net.minecraft.server.v1_16_R3.BlockBase.Info;
import net.minecraft.server.v1_16_R3.BlockPressurePlateBinary.EnumMobType;

public final class Kinds {
   private Kinds() {
   }

   public static Block create(String var0, Info var1, boolean var2) {
      switch (var0) {
         case "STAIRS":
            return new Kinds.Stairs((var2 ? Blocks.OAK_PLANKS : Blocks.STONE).getBlockData(), var1);
         case "SLAB":
            return new BlockStepAbstract(var1);
         case "PILLAR":
            return new BlockRotatable(var1);
         case "WALL":
            return new BlockCobbleWall(var1);
         case "FENCE":
            return new BlockFence(var1);
         case "FENCE_GATE":
            return new BlockFenceGate(var1);
         case "DOOR":
            return new Kinds.Door(var1);
         case "TRAPDOOR":
            return new Kinds.Trapdoor(var1);
         case "BUTTON":
            return (Block)(var2 ? new Kinds.WoodButton(var1) : new Kinds.StoneButton(var1));
         case "PLATE":
            return new Kinds.Plate(var2 ? EnumMobType.EVERYTHING : EnumMobType.MOBS, var1);
         case "BARS":
            return new Kinds.Bars(var1);
         case "LANTERN":
            return new BlockLantern(var1);
         case "CHAIN":
            return new BlockChain(var1);
         case "TORCH":
            return new Kinds.Torch(var1);
         case "WALL_TORCH":
            return new Kinds.WallTorch(var1);
         case "DRIPSTONE":
            return new PointedDripstoneBlock(var1);
         default:
            return null;
      }
   }

   static final class Bars extends BlockIronBars {
      Bars(Info var1) {
         super(var1);
      }
   }

   static final class Door extends BlockDoor {
      Door(Info var1) {
         super(var1);
      }
   }

   static final class Plate extends BlockPressurePlateBinary {
      Plate(EnumMobType var1, Info var2) {
         super(var1, var2);
      }
   }

   static final class Stairs extends BlockStairs {
      Stairs(IBlockData var1, Info var2) {
         super(var1, var2);
      }
   }

   static final class StoneButton extends BlockStoneButton {
      StoneButton(Info var1) {
         super(var1);
      }
   }

   static final class Torch extends BlockTorch {
      Torch(Info var1) {
         super(var1, Particles.FLAME);
      }
   }

   static final class Trapdoor extends BlockTrapdoor {
      Trapdoor(Info var1) {
         super(var1);
      }
   }

   static final class WallTorch extends BlockTorchWall {
      WallTorch(Info var1) {
         super(var1, Particles.FLAME);
      }
   }

   static final class WoodButton extends BlockWoodButton {
      WoodButton(Info var1) {
         super(var1);
      }
   }
}
