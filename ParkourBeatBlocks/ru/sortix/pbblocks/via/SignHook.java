package ru.sortix.pbblocks.via;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntity;
import com.viaversion.viaversion.api.minecraft.chunks.Chunk;
import com.viaversion.viaversion.api.protocol.AbstractProtocol;
import com.viaversion.viaversion.api.protocol.Protocol;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMapping;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMappings;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.exception.InformativeException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class SignHook {
   private static final String PROTOCOL = "com.viaversion.viaversion.protocols.v1_19_4to1_20.Protocol1_19_4To1_20";
   private static final String PACKETS = "com.viaversion.viaversion.protocols.v1_19_3to1_19_4.packet.ClientboundPackets1_19_4";
   private static Field values;
   private static Method valueOf;

   private SignHook() {
   }

   public static void install(Logger var0) {
      try {
         Class var1 = Class.forName("com.viaversion.viaversion.protocols.v1_19_4to1_20.Protocol1_19_4To1_20");
         Protocol var2 = Via.getManager().getProtocolManager().getProtocol(var1);
         if (var2 == null) {
            var0.warning("Подвесные таблички: нет шага ViaVersion 1.19.4 -> 1.20, текст покажется только на обычных");
            return;
         }

         Field var3 = AbstractProtocol.class.getDeclaredField("clientboundMappings");
         var3.setAccessible(true);
         PacketMappings var4 = (PacketMappings)var3.get(var2);
         Class var5 = Class.forName("com.viaversion.viaversion.protocols.v1_19_3to1_19_4.packet.ClientboundPackets1_19_4");
         int var6 = packetId(var5, "BLOCK_ENTITY_DATA");
         int var7 = packetId(var5, "LEVEL_CHUNK_WITH_LIGHT");
         int var8 = 0;

         for (int var12 : new int[]{var6, var7}) {
            PacketMapping var13 = var4.mappedPacket(State.PLAY, var12);
            if (var13 != null && !(var13.handler() instanceof SignHook.Hook)) {
               var13.setHandler(new SignHook.Hook(var13.handler(), var12 == var7));
               var8++;
            }
         }

         var0.info("Подвесные таблички: ViaVersion подключена (" + var8 + " пакета)");
      } catch (Throwable var14) {
         var0.log(Level.WARNING, "Подвесные таблички: не удалось подключить ViaVersion", var14);
      }
   }

   private static int packetId(Class<? extends Enum> var0, String var1) throws Exception {
      Enum var2 = Enum.valueOf(var0, var1);
      return (Integer)var2.getClass().getMethod("getId").invoke(var2);
   }

   private static void fixBlockEntity(PacketWrapper var0) throws Exception {
      CompoundTag var1 = (CompoundTag)var0.get(Types.NAMED_COMPOUND_TAG, 0);
      if (var1 != null && var1.remove("pb_hanging") != null) {
         int var2 = (Integer)var0.get(Types.VAR_INT, 0);
         var0.set(Types.VAR_INT, 0, var2 + 1);
      }
   }

   private static void fixChunk(PacketWrapper var0) throws Exception {
      if (values == null) {
         values = var0.getClass().getDeclaredField("packetValues");
         values.setAccessible(true);
      }

      for (Object var2 : (List)values.get(var0)) {
         if (valueOf == null) {
            valueOf = var2.getClass().getDeclaredMethod("value");
            valueOf.setAccessible(true);
         }

         Object var3 = valueOf.invoke(var2);
         if (var3 instanceof Chunk) {
            List var4 = ((Chunk)var3).blockEntities();
            if (var4 == null) {
               return;
            }

            for (int var5 = 0; var5 < var4.size(); var5++) {
               BlockEntity var6 = (BlockEntity)var4.get(var5);
               CompoundTag var7 = var6.tag();
               if (var7 != null && var7.remove("pb_hanging") != null) {
                  var4.set(var5, var6.withTypeId(var6.typeId() + 1));
               }
            }

            return;
         }
      }
   }

   private static final class Hook implements PacketHandler {
      private final PacketHandler original;
      private final boolean chunk;

      Hook(PacketHandler var1, boolean var2) {
         this.original = var1;
         this.chunk = var2;
      }

      public void handle(PacketWrapper var1) throws InformativeException {
         if (this.original != null) {
            this.original.handle(var1);
         }

         try {
            if (this.chunk) {
               SignHook.fixChunk(var1);
            } else {
               SignHook.fixBlockEntity(var1);
            }
         } catch (Throwable var3) {
         }
      }
   }
}
