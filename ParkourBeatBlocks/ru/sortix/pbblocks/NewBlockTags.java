package ru.sortix.pbblocks;

import com.google.common.collect.ImmutableList;
import java.lang.reflect.Field;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.logging.Logger;
import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.IRegistry;
import net.minecraft.server.v1_16_R3.MinecraftKey;
import net.minecraft.server.v1_16_R3.Tag;
import net.minecraft.server.v1_16_R3.TagSet;
import net.minecraft.server.v1_16_R3.TagsBlock;

public final class NewBlockTags {
   private NewBlockTags() {
   }

   public static void apply(NewBlocks var0, Logger var1) {
      int var2 = 0;
      int var3 = 0;

      try {
         Map var4 = TagsBlock.a().a();
         Field var5 = TagSet.class.getDeclaredField("b");
         Field var6 = TagSet.class.getDeclaredField("c");
         Field var7 = TagSet.class.getDeclaredField("a");
         var5.setAccessible(true);
         var6.setAccessible(true);
         var7.setAccessible(true);

         for (Entry var9 : var0.tags().entrySet()) {
            Tag var10 = (Tag)var4.get(new MinecraftKey((String)var9.getKey()));
            if (var10 instanceof TagSet) {
               Set var11 = (Set)var6.get(var10);
               LinkedHashSet var12 = new LinkedHashSet(var11);

               for (String var14 : (List)var9.getValue()) {
                  Block var15 = (Block)IRegistry.BLOCK.get(new MinecraftKey(var14));
                  if (var0.isNew(var15) && var12.add(var15)) {
                     var2++;
                  }
               }

               var6.set(var10, var12);
               var5.set(var10, ImmutableList.copyOf(var12));
               var7.set(var10, Block.class);
               var3++;
            }
         }

         var1.info("Теги: новые блоки добавлены в " + var3 + " тегов (" + var2 + " записей)");
      } catch (Throwable var16) {
         var1.warning("Теги: не удалось добавить новые блоки (" + var16 + ") - заборы/стены не будут соединяться друг с другом");
      }
   }
}
