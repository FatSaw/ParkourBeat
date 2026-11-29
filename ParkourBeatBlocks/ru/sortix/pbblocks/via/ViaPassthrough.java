package ru.sortix.pbblocks.via;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.data.FullMappings;
import com.viaversion.viaversion.api.data.MappingData;
import com.viaversion.viaversion.api.data.MappingDataBase;
import com.viaversion.viaversion.api.data.Mappings;
import com.viaversion.viaversion.api.protocol.AbstractProtocol;
import com.viaversion.viaversion.api.protocol.Protocol;
import com.viaversion.viaversion.api.protocol.ProtocolManager;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMapping;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMappings;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import com.viaversion.viaversion.exception.InformativeException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import ru.sortix.pbblocks.NewBlocks;

public final class ViaPassthrough {
   private static final String P = "com.viaversion.viaversion.protocols.";
   private static final String[] CHAIN = new String[]{
      "v1_16_4to1_17.Protocol1_16_4To1_17",
      "v1_17to1_17_1.Protocol1_17To1_17_1",
      "v1_17_1to1_18.Protocol1_17_1To1_18",
      "v1_18to1_18_2.Protocol1_18To1_18_2",
      "v1_18_2to1_19.Protocol1_18_2To1_19",
      "v1_19to1_19_1.Protocol1_19To1_19_1",
      "v1_19_1to1_19_3.Protocol1_19_1To1_19_3",
      "v1_19_3to1_19_4.Protocol1_19_3To1_19_4",
      "v1_19_4to1_20.Protocol1_19_4To1_20",
      "v1_20to1_20_2.Protocol1_20To1_20_2",
      "v1_20_2to1_20_3.Protocol1_20_2To1_20_3",
      "v1_20_3to1_20_5.Protocol1_20_3To1_20_5",
      "v1_20_5to1_21.Protocol1_20_5To1_21",
      "v1_21to1_21_2.Protocol1_21To1_21_2",
      "v1_21_2to1_21_4.Protocol1_21_2To1_21_4",
      "v1_21_4to1_21_5.Protocol1_21_4To1_21_5",
      "v1_21_5to1_21_6.Protocol1_21_5To1_21_6",
      "v1_21_6to1_21_7.Protocol1_21_6To1_21_7",
      "v1_21_7to1_21_9.Protocol1_21_7To1_21_9",
      "v1_21_9to1_21_11.Protocol1_21_9To1_21_11",
      "v1_21_11to26_1.Protocol1_21_11To26_1",
      "v26_1to26_2.Protocol26_1To26_2"
   };
   private static final int FIRST_OUTPUT_PROTOCOL = 755;

   private ViaPassthrough() {
   }

   public static boolean install(NewBlocks var0, Logger var1) {
      ProtocolManager var2 = Via.getManager().getProtocolManager();
      ArrayList var3 = new ArrayList();
      ArrayList var4 = new ArrayList();

      for (String var8 : CHAIN) {
         Class var9;
         try {
            var9 = Class.forName("com.viaversion.viaversion.protocols." + var8);
         } catch (ClassNotFoundException var14) {
            var1.severe("ViaVersion: нет шага " + var8 + " - новые блоки клиенту не отправляются как настоящие");
            return false;
         }

         Protocol var10 = var2.getProtocol(var9);
         if (var10 == null) {
            var1.severe("ViaVersion: шаг " + var8 + " не зарегистрирован");
            return false;
         }

         var2.completeMappingDataLoading(var9);
         var3.add(var10);
         var4.add(var8.substring(var8.indexOf(46) + 1));
      }

      try {
         hookClientVersion((Protocol<?, ?, ?, ?>)var3.get(0), var1);
      } catch (Throwable var13) {
         var1.log(Level.WARNING, "ViaVersion: не удалось подключить заглушки для старых клиентов", var13);
      }

      try {
         return wrap(ViaPassthrough.Kind.STATES, var3, var4, var0.states, var0.baseStates, var0.targetStates, var1)
            & wrap(ViaPassthrough.Kind.BLOCKS, var3, var4, var0.blocks, var0.baseBlocks, var0.targetBlocks, var1)
            & wrap(ViaPassthrough.Kind.ITEMS, var3, var4, var0.items, var0.baseItems, var0.targetItems, var1);
      } catch (Throwable var12) {
         var1.log(Level.SEVERE, "ViaVersion: не удалось подключить новые блоки", var12);
         return false;
      }
   }

   private static void hookClientVersion(Protocol<?, ?, ?, ?> var0, Logger var1) throws Exception {
      Field var2 = AbstractProtocol.class.getDeclaredField("clientboundMappings");
      var2.setAccessible(true);
      PacketMappings var3 = (PacketMappings)var2.get(var0);
      int var4 = 0;

      for (int var5 = 0; var5 < 256; var5++) {
         PacketMapping var6 = var3.mappedPacket(State.PLAY, var5);
         if (var6 != null) {
            PacketHandler var7 = var6.handler();
            if (!(var7 instanceof ViaPassthrough.VersionHook)) {
               var6.setHandler(new ViaPassthrough.VersionHook(var7));
               var4++;
            }
         }
      }

      var1.info("ViaVersion: заглушки для клиентов старее блока - на " + var4 + " пакетах");
   }

   private static boolean wrap(
      ViaPassthrough.Kind var0, List<Protocol<?, ?, ?, ?>> var1, List<String> var2, List<NewBlocks.Extra> var3, int var4, int var5, Logger var6
   ) throws Exception {
      if (var3.isEmpty()) {
         return true;
      } else {
         Field var7 = MappingDataBase.class.getDeclaredField(var0.field);
         var7.setAccessible(true);
         ArrayList var8 = new ArrayList();

         for (int var9 = 0; var9 < var1.size(); var9++) {
            MappingData var10 = ((Protocol)var1.get(var9)).getMappingData();
            if (var10 instanceof MappingDataBase) {
               Mappings var11 = (Mappings)var7.get(var10);
               if (var11 != null) {
                  if (var11 instanceof ExtMappings) {
                     var6.warning("ViaVersion " + var0 + ": уже подключено (перезагрузка?) - пропуск");
                     return true;
                  }

                  var8.add(new ViaPassthrough.Step((String)var2.get(var9), (MappingDataBase)var10, var7, var11, 755 + var9));
               }
            }
         }

         if (var8.isEmpty()) {
            return true;
         } else if (((ViaPassthrough.Step)var8.get(0)).orig.size() != var4) {
            var6.severe(
               "ViaVersion " + var0 + ": таблица 1.16 на " + ((ViaPassthrough.Step)var8.get(0)).orig.size() + ", а на сервере было " + var4 + " - не подключаю"
            );
            return false;
         } else {
            for (int var34 = 0; var34 + 1 < var8.size(); var34++) {
               if (((ViaPassthrough.Step)var8.get(var34)).orig.mappedSize() != ((ViaPassthrough.Step)var8.get(var34 + 1)).orig.size()) {
                  var6.severe(
                     "ViaVersion "
                        + var0
                        + ": таблицы "
                        + ((ViaPassthrough.Step)var8.get(var34)).name
                        + " и "
                        + ((ViaPassthrough.Step)var8.get(var34 + 1)).name
                        + " не стыкуются - не подключаю"
                  );
                  return false;
               }
            }

            ViaPassthrough.Step var35 = (ViaPassthrough.Step)var8.get(var8.size() - 1);
            if (var5 > 0 && var35.orig.mappedSize() != var5) {
               var6.severe(
                  "ViaVersion " + var0 + ": в 26.2 " + var5 + ", а у ViaVersion " + var35.orig.mappedSize() + " - данные блоков от другой версии, не подключаю"
               );
               return false;
            } else {
               for (int var36 = 0; var36 < var3.size(); var36++) {
                  if (((NewBlocks.Extra)var3.get(var36)).serverId != var4 + var36) {
                     var6.severe("ViaVersion " + var0 + ": номера новых объектов идут не подряд - не подключаю");
                     return false;
                  }
               }

               for (ViaPassthrough.Step var39 : var8) {
                  int[] var12 = new int[var39.orig.mappedSize()];
                  Arrays.fill(var12, -1);
                  int var13 = var39.orig.size();

                  for (int var14 = 0; var14 < var13; var14++) {
                     int var15 = var39.orig.getNewId(var14);
                     if (var15 >= 0 && var15 < var12.length && var12[var15] == -1) {
                        var12[var15] = var14;
                     }
                  }

                  var39.inv = var12;
               }

               ArrayList var38 = new ArrayList(var3.size());
               int var40 = 0;

               for (NewBlocks.Extra var43 : var3) {
                  ViaPassthrough.Track var47 = new ViaPassthrough.Track(var43);
                  int var51 = var43.realId;
                  int var16 = var51;
                  var47.resolveStep = -1;

                  for (int var17 = var8.size() - 1; var17 >= 0; var17--) {
                     int[] var18 = ((ViaPassthrough.Step)var8.get(var17)).inv;
                     int var19 = var51 >= 0 && var51 < var18.length ? var18[var51] : -1;
                     if (var19 == -1) {
                        var47.resolveStep = var17;
                        var47.realOut = var51;
                        break;
                     }

                     var16 = var51;
                     var51 = var19;
                  }

                  if (var47.resolveStep == -1) {
                     var47.resolveStep = 0;
                     var47.realOut = var16;
                     var40++;
                  }

                  var38.add(var47);
               }

               if (var40 > 0) {
                  var6.warning("ViaVersion " + var0 + ": " + var40 + " новых объектов уже есть в 1.16 под другим именем");
               }

               HashMap var42 = new HashMap();

               for (ViaPassthrough.Track var48 : var38) {
                  int[] var52 = new int[var8.size()];
                  int var55 = var48.extra.fallbackId;

                  for (int var58 = 0; var58 < var8.size(); var58++) {
                     int var60 = var55 >= 0 ? ((ViaPassthrough.Step)var8.get(var58)).orig.getNewId(var55) : -1;
                     var55 = var60 >= 0 ? var60 : 0;
                     var52[var58] = var55;
                  }

                  var42.put(var48, var52);
               }

               for (int var45 = 0; var45 < var8.size(); var45++) {
                  ViaPassthrough.Step var49 = (ViaPassthrough.Step)var8.get(var45);
                  int var53 = var49.orig.size();
                  int var56 = var49.orig.mappedSize();
                  ArrayList var59 = new ArrayList();
                  ArrayList var61 = new ArrayList();

                  for (ViaPassthrough.Track var20 : var38) {
                     if (var20.resolveStep >= var45) {
                        var59.add(var20);
                     }

                     if (var20.resolveStep > var45) {
                        var61.add(var20);
                     }
                  }

                  HashMap var63 = new HashMap();

                  for (int var64 = 0; var64 < var61.size(); var64++) {
                     var63.put((ViaPassthrough.Track)var61.get(var64), var64);
                  }

                  int[] var65 = new int[var59.size()];
                  int[] var21 = new int[var61.size()];
                  HashMap var22 = new HashMap();
                  String[] var23 = new String[var59.size()];
                  String[] var24 = new String[var61.size()];
                  HashMap var25 = new HashMap();
                  HashMap var26 = new HashMap();

                  for (int var27 = 0; var27 < var59.size(); var27++) {
                     ViaPassthrough.Track var28 = (ViaPassthrough.Track)var59.get(var27);
                     int var29 = var53 + var27;
                     var23[var27] = var28.extra.name;
                     var25.putIfAbsent(var28.extra.name, var29);
                     if (var28.resolveStep == var45) {
                        var65[var27] = var28.realOut;
                        var22.putIfAbsent(var28.realOut, var29);
                     } else {
                        int var30 = (Integer)var63.get(var28);
                        var65[var27] = var56 + var30;
                        var21[var30] = var29;
                        var24[var30] = var28.extra.name;
                        var26.putIfAbsent(var28.extra.name, var56 + var30);
                     }
                  }

                  Mappings var68 = var49.orig.inverse();
                  Object var66;
                  Object var67;
                  if (var0.bi && var49.orig instanceof FullMappings && var68 instanceof FullMappings) {
                     var66 = new ExtFullMappings((FullMappings)var49.orig, var53, var56, var65, var61.size(), null, var23, var24, var25, var26);
                     var67 = new ExtFullMappings((FullMappings)var68, var56, var53, var21, var59.size(), var22, var24, var23, var26, var25);
                  } else {
                     var66 = new ExtMappings(var49.orig, var53, var56, var65, var61.size(), null);
                     var67 = new ExtMappings(var68, var56, var53, var21, var59.size(), var22);
                  }

                  ((ExtMappings)var66).inverse = (ExtMappings)var67;
                  ((ExtMappings)var67).inverse = (ExtMappings)var66;
                  int[] var69 = new int[var59.size()];
                  int[] var31 = new int[var59.size()];

                  for (int var32 = 0; var32 < var59.size(); var32++) {
                     ViaPassthrough.Track var33 = (ViaPassthrough.Track)var59.get(var32);
                     var69[var32] = ((int[])var42.get(var33))[var45];
                     var31[var32] = ((ViaPassthrough.Step)var8.get(var33.resolveStep)).outVersion;
                  }

                  ((ExtMappings)var66).fallbackOut = var69;
                  ((ExtMappings)var66).resolveVersion = var31;
                  var49.field.set(var49.data, var66);
               }

               StringBuilder var46 = new StringBuilder();
               LinkedHashMap var50 = new LinkedHashMap();

               for (ViaPassthrough.Track var57 : var38) {
                  var50.merge(((ViaPassthrough.Step)var8.get(var57.resolveStep)).name, 1, Integer::sum);
               }

               var50.forEach((var1x, var2x) -> var46.append(var46.length() == 0 ? "" : ", ").append(var1x).append(": ").append(var2x));
               var6.info("ViaVersion " + var0 + ": подключено " + var3.size() + " (становятся настоящими на шагах: " + var46 + ")");
               return true;
            }
         }
      }
   }

   private static enum Kind {
      STATES("blockStateMappings", false),
      BLOCKS("blockMappings", true),
      ITEMS("itemMappings", true);

      final String field;
      final boolean bi;

      private Kind(String nullxx, boolean nullxxx) {
         this.field = nullxx;
         this.bi = nullxxx;
      }
   }

   private static final class Step {
      final String name;
      final MappingDataBase data;
      final Field field;
      final Mappings orig;
      final int outVersion;
      int[] inv;

      Step(String var1, MappingDataBase var2, Field var3, Mappings var4, int var5) {
         this.outVersion = var5;
         this.name = var1;
         this.data = var2;
         this.field = var3;
         this.orig = var4;
      }
   }

   private static final class Track {
      final NewBlocks.Extra extra;
      int resolveStep;
      int realOut;

      Track(NewBlocks.Extra var1) {
         this.extra = var1;
      }
   }

   private static final class VersionHook implements PacketHandler {
      private final PacketHandler original;

      VersionHook(PacketHandler var1) {
         this.original = var1;
      }

      public void handle(PacketWrapper var1) throws InformativeException {
         int var2 = -1;

         try {
            var2 = var1.user().getProtocolInfo().protocolVersion().getVersion();
         } catch (Throwable var4) {
         }

         ClientContext.set(var2);
         if (this.original != null) {
            this.original.handle(var1);
         }
      }
   }
}
