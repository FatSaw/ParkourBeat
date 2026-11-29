package ru.sortix.pbblocks;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.logging.Logger;
import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.IRegistry;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class FaweBridge {
   private FaweBridge() {
   }

   public static void install(NewBlocks var0, Logger var1) {
      Plugin var2 = Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit");
      if (var2 == null) {
         var2 = Bukkit.getPluginManager().getPlugin("WorldEdit");
      }

      if (var2 != null) {
         try {
            ClassLoader var3 = var2.getClass().getClassLoader();
            Class var4 = Class.forName("com.sk89q.worldedit.bukkit.BukkitRegistries", true, var3);
            Class var5 = Class.forName("com.sk89q.worldedit.world.registry.BlockRegistry", true, var3);
            Method var6 = var4.getDeclaredMethod("getInstance");
            var6.setAccessible(true);
            Object var7 = var6.invoke(null);
            Field var8 = var4.getDeclaredField("blockRegistry");
            var8.setAccessible(true);
            Object var9 = var8.get(var7);
            if (Proxy.isProxyClass(var9.getClass())) {
               return;
            }

            ArrayList var10 = new ArrayList();

            for (NewBlocks.Extra var12 : var0.blocks) {
               Block var13 = (Block)IRegistry.BLOCK.fromId(var12.serverId);
               if (var13 != null) {
                  String var14 = NewBlocks.props(var13.getBlockData());
                  var10.add(var12.name + (var14.isEmpty() ? "" : "[" + var14 + "]"));
               }
            }

            Object var16 = Proxy.newProxyInstance(var3, new Class[]{var5}, (var2x, var3x, var4x) -> {
               try {
                  Object var5x = var3x.invoke(var9, var4x);
                  if (var3x.getName().equals("values") && var3x.getParameterCount() == 0 && var5x instanceof Collection) {
                     ArrayList var6x = new ArrayList((Collection)var5x);
                     var6x.addAll(var10);
                     return var6x;
                  } else {
                     return var5x;
                  }
               } catch (InvocationTargetException var7x) {
                  throw var7x.getCause();
               }
            });
            var8.set(var7, var16);
            var1.info(var2.getName() + ": новые блоки (" + var10.size() + ") добавлены в реестр WorldEdit");
         } catch (Throwable var15) {
            var1.warning(var2.getName() + ": не удалось добавить новые блоки (" + var15 + ") - WorldEdit их не увидит");
         }
      }
   }
}
