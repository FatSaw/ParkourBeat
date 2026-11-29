package ru.sortix.pbblocks.blocks;

import java.util.ArrayList;
import net.minecraft.server.v1_16_R3.BlockStateEnum;

public final class NamedProperty {
   private NamedProperty() {
   }

   public static BlockStateEnum<NamedValue> of(String var0, String... var1) {
      ArrayList var2 = new ArrayList(var1.length);

      for (String var6 : var1) {
         NamedValue var7 = NamedValue.byName(var6);
         if (var7 == null) {
            throw new IllegalArgumentException("Нет значения " + var6 + " в NamedValue (перегенерируй tools/gen_all.py)");
         }

         var2.add(var7);
      }

      return BlockStateEnum.a(var0, NamedValue.class, var2);
   }
}
