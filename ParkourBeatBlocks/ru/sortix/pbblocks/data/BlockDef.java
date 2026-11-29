package ru.sortix.pbblocks.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class BlockDef {
   public final String name;
   public final int blockId;
   public final int itemId;
   public final String kind;
   public final String material;
   public final String sound;
   public final float hardness;
   public final float resistance;
   public final String offset;
   public final float maxHorizontalOffset;
   public final float maxVerticalOffset;
   public final float friction;
   public final float speedFactor;
   public final float jumpFactor;
   public final String fallback;
   public final boolean occludes;
   public final String vanillaClass;
   public final List<BlockDef.PropDef> props = new ArrayList<>();
   public final List<BlockDef.StateDef> states = new ArrayList<>();
   public final Map<String, BlockDef.StateDef> byProps = new HashMap<>();
   public BlockDef.StateDef defaultState;

   public BlockDef(String[] var1) {
      this.name = var1[1];
      this.blockId = Integer.parseInt(var1[2]);
      this.itemId = Integer.parseInt(var1[3]);
      this.kind = var1[4];
      this.material = var1[5];
      this.sound = var1[6];
      this.hardness = Float.parseFloat(var1[7]);
      this.resistance = Float.parseFloat(var1[8]);
      this.offset = var1[9];
      this.maxHorizontalOffset = Float.parseFloat(var1[10]);
      this.maxVerticalOffset = Float.parseFloat(var1[11]);
      this.friction = Float.parseFloat(var1[12]);
      this.speedFactor = Float.parseFloat(var1[13]);
      this.jumpFactor = Float.parseFloat(var1[14]);
      this.fallback = var1[15];
      this.occludes = var1[16].equals("1");
      this.vanillaClass = var1[17];
   }

   public boolean hasCollision() {
      for (BlockDef.StateDef var2 : this.states) {
         if (var2.collision != 0) {
            return true;
         }
      }

      return false;
   }

   public BlockDef.PropDef prop(String var1) {
      for (BlockDef.PropDef var3 : this.props) {
         if (var3.name.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public static final class PropDef {
      public final String name;
      public final String[] values;

      public PropDef(String var1, String[] var2) {
         this.name = var1;
         this.values = var2;
      }
   }

   public static final class StateDef {
      public final int id;
      public final String props;
      public final int light;
      public final int dampening;
      public final int outline;
      public final int collision;
      public final boolean isDefault;

      public StateDef(String[] var1) {
         this.id = Integer.parseInt(var1[1]);
         this.props = var1[2].equals("-") ? "" : var1[2];
         this.light = Integer.parseInt(var1[3]);
         this.dampening = Integer.parseInt(var1[4]);
         this.outline = Integer.parseInt(var1[5]);
         this.collision = Integer.parseInt(var1[6]);
         this.isDefault = var1.length > 7 && var1[7].equals("D");
      }
   }
}
