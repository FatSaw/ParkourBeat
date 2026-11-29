package ru.sortix.pbblocks;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URI;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class PacketEventsBridge {
   private static final String STATE_CLASS = "protocol/world/states/WrappedBlockState.class";
   private static final int SERVER_PROTOCOL = 754;

   private PacketEventsBridge() {
   }

   public static void install(NewBlocks var0, Logger var1) {
      HashSet var2 = new HashSet();

      for (Plugin var6 : Bukkit.getPluginManager().getPlugins()) {
         for (String var8 : findStateClasses(var6)) {
            String var9 = var6.getClass().getClassLoader().hashCode() + var8;
            if (var2.add(var9)) {
               try {
                  String var10 = var8.substring(0, var8.length() - "protocol.world.states.WrappedBlockState".length());
                  ClassLoader var11 = var6.getClass().getClassLoader();
                  int[] var12 = patch(var11, var10, var0);
                  var1.info("PacketEvents в " + var6.getName() + ": дописано " + var12[0] + " состояний блоков, " + var12[1] + " предметов");
               } catch (Throwable var13) {
                  var1.log(Level.WARNING, "PacketEvents в " + var6.getName() + ": не удалось дописать новые блоки (античит будет считать их воздухом)", var13);
               }
            }
         }
      }
   }

   private static List<String> findStateClasses(Plugin var0) {
      ArrayList var1 = new ArrayList();

      try {
         URI var2 = var0.getClass().getProtectionDomain().getCodeSource().getLocation().toURI();
         File var3 = new File(var2);
         if (!var3.isFile()) {
            return var1;
         }

         try (JarFile var4 = new JarFile(var3)) {
            Enumeration var5 = var4.entries();

            while (var5.hasMoreElements()) {
               String var6 = ((JarEntry)var5.nextElement()).getName();
               if (var6.endsWith("packetevents/protocol/world/states/WrappedBlockState.class") && !var6.startsWith("META-INF")) {
                  var1.add(var6.substring(0, var6.length() - ".class".length()).replace('/', '.'));
               }
            }
         }
      } catch (Throwable var9) {
      }

      return var1;
   }

   private static int[] patch(ClassLoader var0, String var1, NewBlocks var2) throws Exception {
      Class var3 = Class.forName(var1 + "protocol.world.states.WrappedBlockState", true, var0);
      Class var4 = Class.forName(var1 + "protocol.player.ClientVersion", true, var0);
      Class var5 = Class.forName(var1 + "protocol.world.states.type.StateType", true, var0);
      Object var6 = null;
      Object var7 = null;
      Method var8 = var4.getMethod("getProtocolVersion");

      for (Object var12 : var4.getEnumConstants()) {
         if (var6 == null && (Integer)var8.invoke(var12) == 754) {
            var6 = var12;
         }

         if (((Enum)var12).name().equals("V_26_2")) {
            var7 = var12;
         }
      }

      if (var6 != null && var7 != null) {
         Method var37 = var3.getMethod("getByGlobalId", var4, int.class, boolean.class);
         Field var38 = field(var3, "type");
         Field var39 = field(var3, "data");
         Field var40 = field(var3, "mappingsIndex");
         Map[] var13 = (Map[])field(var3, "BY_ID").get(null);
         Map[] var14 = (Map[])field(var3, "INTO_ID").get(null);
         Map[] var15 = (Map[])field(var3, "BY_STRING").get(null);
         Map[] var16 = (Map[])field(var3, "INTO_STRING").get(null);
         Map[] var17 = (Map[])field(var3, "DEFAULT_STATES").get(null);
         Constructor var18 = var3.getConstructor(var5, Map.class, int.class, byte.class);
         byte var19 = (Byte)var40.get(var37.invoke(null, var6, 1, false));
         Object var20 = var37.invoke(null, var7, 1, false);
         byte var21 = (Byte)var40.get(var20);
         Object var22 = var38.get(var37.invoke(null, var7, 0, false));
         Map var23 = mutable(var13, var19);
         Map var24 = mutable(var14, var19);
         Map var25 = mutable(var15, var19);
         Map var26 = mutable(var16, var19);
         Map var27 = mutable(var17, var19);
         Map var28 = var17[var21];
         Map var29 = var16[var21];
         int var30 = 0;

         for (NewBlocks.Extra var32 : var2.states) {
            Object var33 = var37.invoke(null, var7, var32.realId, false);
            Object var34 = var38.get(var33);
            if (var34 != var22) {
               Object var35 = var18.newInstance(var34, var39.get(var33), var32.serverId, var19);
               var23.put(var32.serverId, var35);
               var24.put(var35, var32.serverId);
               Object var36 = var29.get(var33);
               if (var36 != null) {
                  var25.put(var36, var35);
                  var26.put(var35, var36);
               }

               if (var33.equals(var28.get(var34))) {
                  var27.put(var34, var35);
               }

               var30++;
            }
         }

         Method var41 = var3.getMethod("getGlobalId");

         for (NewBlocks.Extra var44 : var2.states) {
            Object var45 = var37.invoke(null, var6, var44.serverId, false);
            if (var38.get(var45) == var22 || (Integer)var41.invoke(var45) != var44.serverId) {
               throw new IllegalStateException("проверка не прошла на " + var44.name);
            }
         }

         patchRegistry(var0, var1 + "protocol.world.states.type.StateTypes", var4, var6, var7, var2.blocks);
         int var43 = patchRegistry(var0, var1 + "protocol.item.type.ItemTypes", var4, var6, var7, var2.items);
         return new int[]{var30, var43};
      } else {
         throw new IllegalStateException("PacketEvents без версий 1.16.4 / 26.2");
      }
   }

   private static int patchRegistry(ClassLoader var0, String var1, Class<?> var2, Object var3, Object var4, List<NewBlocks.Extra> var5) throws Exception {
      Class var6;
      try {
         var6 = Class.forName(var1, true, var0);
      } catch (ClassNotFoundException var22) {
         return 0;
      }

      Object var7 = var6.getMethod("getRegistry").invoke(null);
      Object var8 = var7.getClass().getMethod("getTypesBuilder").invoke(var7);
      int var9 = (Integer)var8.getClass().getMethod("getDataIndex", var2).invoke(var8, var3);
      Method var10 = var7.getClass().getMethod("getById", var2, int.class);
      Map[] var11 = (Map[])field(var7.getClass(), "typeIds").get(var7);
      Map[] var12 = (Map[])field(var7.getClass(), "typeNames").get(var7);
      Map var13 = mutable(var11, var9);
      Map var14 = mutable(var12, var9);
      int var15 = 0;

      for (NewBlocks.Extra var17 : var5) {
         Object var18 = var10.invoke(var7, var4, var17.realId);
         if (var18 != null) {
            var13.put(var17.serverId, var18);
            var14.put(var17.name, var18);

            try {
               Object var19 = field(var18.getClass(), "data").get(var18);
               int[] var20 = (int[])field(var19.getClass(), "ids").get(var19);
               if (var9 < var20.length) {
                  var20[var9] = var17.serverId;
               }
            } catch (Throwable var21) {
            }

            var15++;
         }
      }

      return var15;
   }

   private static Map mutable(Map[] var0, int var1) {
      Map var2 = var0[var1];
      if (var2 instanceof HashMap) {
         return var2;
      } else {
         HashMap var3 = new HashMap((Map)(var2 == null ? new HashMap() : var2));
         var0[var1] = var3;
         return var3;
      }
   }

   private static Field field(Class<?> var0, String var1) throws NoSuchFieldException {
      for (Class var2 = var0; var2 != null; var2 = var2.getSuperclass()) {
         try {
            Field var3 = var2.getDeclaredField(var1);
            var3.setAccessible(true);
            return var3;
         } catch (NoSuchFieldException var4) {
         }
      }

      throw new NoSuchFieldException(var0.getName() + "." + var1);
   }
}
