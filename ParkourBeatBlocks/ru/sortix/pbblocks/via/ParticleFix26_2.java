package ru.sortix.pbblocks.via;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.minecraft.Particle;
import com.viaversion.viaversion.api.protocol.AbstractProtocol;
import com.viaversion.viaversion.api.protocol.Protocol;
import com.viaversion.viaversion.api.protocol.packet.ClientboundPacketType;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMapping;
import com.viaversion.viaversion.api.protocol.packet.mapping.PacketMappings;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.rewriter.ParticleRewriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public final class ParticleFix26_2 {
   private static final String PROTOCOL = "com.viaversion.viaversion.protocols.v26_1to26_2.Protocol26_1To26_2";
   private static final String PACKETS = "com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1";
   private static final AtomicInteger REPORTS = new AtomicInteger();

   private ParticleFix26_2() {
   }

   public static void install(Logger var0) {
      try {
         Class var1 = Class.forName("com.viaversion.viaversion.protocols.v26_1to26_2.Protocol26_1To26_2");
         Protocol var2 = Via.getManager().getProtocolManager().getProtocol(var1);
         if (var2 == null) {
            return;
         }

         Method var3 = var1.getMethod("getParticleRewriter");
         ParticleRewriter var4 = (ParticleRewriter)var3.invoke(var2);
         Class var5 = Class.forName("com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1");
         Enum var6 = Enum.valueOf(var5, "LEVEL_PARTICLES");
         int var7 = var2.getMappingData().getParticleMappings().mappedSize();
         PacketHandler var8 = var3x -> {
            try {
               var3x.passthrough(Types.BOOLEAN);
               var3x.passthrough(Types.BOOLEAN);
               var3x.passthrough(Types.DOUBLE);
               var3x.passthrough(Types.DOUBLE);
               var3x.passthrough(Types.DOUBLE);
               var3x.passthrough(Types.FLOAT);
               var3x.passthrough(Types.FLOAT);
               var3x.passthrough(Types.FLOAT);
               var3x.passthrough(Types.FLOAT);
               var3x.passthrough(Types.INT);
               Particle var4x = var4.passthroughParticle(var3x);
               byte[] var5x = (byte[])var3x.read(Types.REMAINING_BYTES);
               if (var4x.id() < 0 || var4x.id() >= var7) {
                  report(var0, "частица с неизвестным номером " + var4x.id() + " - пакет не отправлен", var4x, var5x);
                  var3x.cancel();
               } else if (var5x.length > 0) {
                  report(var0, "лишние " + var5x.length + " байт после частицы - отрезаны", var4x, var5x);
               }
            } catch (Exception var6x) {
               report(var0, "пакет не читается (" + var6x + ") - не отправлен", null, null);
               var3x.cancel();
            }
         };
         PacketMapping var9 = mapping(var2, var6);
         String var10 = var9 != null && var9.handler() != null ? var9.handler().getClass().getName() : "нет";
         if (var9 != null) {
            var9.setHandler(var8);
         } else {
            ((AbstractProtocol)var2).registerClientbound((ClientboundPacketType)var6, var8);
         }

         var0.info("ViaVersion: защита частиц для клиентов 26.2+ включена (заменён обработчик: " + var10 + ")");
      } catch (ClassNotFoundException var11) {
      } catch (Throwable var12) {
         var0.warning("ViaVersion: не удалось исправить частицы для 26.2 (" + var12 + ")");
      }
   }

   private static void report(Logger var0, String var1, Particle var2, byte[] var3) {
      int var4 = REPORTS.incrementAndGet();
      if (var4 <= 10) {
         StringBuilder var5 = new StringBuilder();
         if (var3 != null) {
            for (int var6 = 0; var6 < Math.min(var3.length, 64); var6++) {
               var5.append(String.format("%02x", var3[var6]));
            }
         }

         var0.warning(
            "Частицы 26.2: "
               + var1
               + (var2 != null ? "; частица " + var2 : "")
               + (var5.length() > 0 ? "; хвост " + var5 : "")
               + (var4 == 10 ? " (дальше молчу)" : "")
         );
      }
   }

   private static PacketMapping mapping(Protocol<?, ?, ?, ?> var0, Object var1) throws Exception {
      Field var2 = AbstractProtocol.class.getDeclaredField("clientboundMappings");
      var2.setAccessible(true);
      PacketMappings var3 = (PacketMappings)var2.get(var0);
      int var4 = (Integer)var1.getClass().getMethod("getId").invoke(var1);
      return var3.mappedPacket(State.PLAY, var4);
   }
}
