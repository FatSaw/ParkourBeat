package ru.sortix.pbblocks.blocks;

import net.minecraft.server.v1_16_R3.INamable;

public enum NamedValue implements INamable {
   ACTIVE("active"),
   AWAKE("awake"),
   BASE("base"),
   BOTTOM("bottom"),
   CEILING("ceiling"),
   CENTER("center"),
   CONTINUOUS("continuous"),
   COOLDOWN("cooldown"),
   DORMANT("dormant"),
   DOUBLE("double"),
   DOWN_EAST("down_east"),
   DOWN_NORTH("down_north"),
   DOWN_SOUTH("down_south"),
   DOWN_WEST("down_west"),
   DRY("dry"),
   EAST_UP("east_up"),
   EJECTING("ejecting"),
   EJECTING_REWARD("ejecting_reward"),
   ERUPTING("erupting"),
   FLOOR("floor"),
   FRUSTUM("frustum"),
   FULL("full"),
   INACTIVE("inactive"),
   INNER_LEFT("inner_left"),
   INNER_RIGHT("inner_right"),
   LEFT("left"),
   LOW("low"),
   LOWER("lower"),
   MIDDLE("middle"),
   NONE("none"),
   NORTH_UP("north_up"),
   OUTER_LEFT("outer_left"),
   OUTER_RIGHT("outer_right"),
   PARTIAL("partial"),
   RIGHT("right"),
   SOUTH_UP("south_up"),
   STRAIGHT("straight"),
   TALL("tall"),
   TIP("tip"),
   TIP_MERGE("tip_merge"),
   TOP("top"),
   UNCONNECTED("unconnected"),
   UNLOCKING("unlocking"),
   UNSTABLE("unstable"),
   UP_EAST("up_east"),
   UP_NORTH("up_north"),
   UP_SOUTH("up_south"),
   UP_WEST("up_west"),
   UPPER("upper"),
   UPROOTED("uprooted"),
   WAITING_FOR_PLAYERS("waiting_for_players"),
   WAITING_FOR_REWARD_EJECTION("waiting_for_reward_ejection"),
   WALL("wall"),
   WEST_UP("west_up"),
   WET("wet");

   private final String name;

   private NamedValue(String nullxx) {
      this.name = nullxx;
   }

   public String getName() {
      return this.name;
   }

   public static NamedValue byName(String var0) {
      for (NamedValue var4 : values()) {
         if (var4.name.equals(var0)) {
            return var4;
         }
      }

      return null;
   }
}
