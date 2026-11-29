package ru.sortix.pbblocks.via;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.Protocol;
import com.viaversion.viaversion.api.protocol.packet.ClientboundPacketType;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import ru.sortix.pbblocks.blocks.PotentSulfurBlock;

public final class GeyserEffects {
   private static final int V26_2 = 776;
   private static final String PROTOCOL = "com.viaversion.viaversion.protocols.v26_1to26_2.Protocol26_1To26_2";
   private static final String PACKETS = "com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1";

   private GeyserEffects() {
   }

   public static void install(Logger var0) {
      try {
         Class var1 = Class.forName("com.viaversion.viaversion.protocols.v26_1to26_2.Protocol26_1To26_2");
         Protocol var2 = Via.getManager().getProtocolManager().getProtocol(var1);
         if (var2 == null) {
            return;
         }

         int var3 = var2.getMappingData().getParticleMappings().mappedId("geyser");
         if (var3 < 0) {
            var0.warning("Гейзер: в ViaVersion нет частицы minecraft:geyser - у клиентов 26.2 будут простые частицы");
            return;
         }

         ClientboundPacketType var4 = Enum.valueOf(
            (Class<ClientboundPacketType>)Class.forName("com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1"), "LEVEL_PARTICLES"
         );
         PotentSulfurBlock.effects = (var3x, var4x, var6x, var8, var10) -> {
            UserConnection var11 = connection(var3x);
            if (var11 != null && var11.getProtocolInfo().protocolVersion().getVersion() >= 776) {
               ByteBuf var12 = Unpooled.buffer(64);
               var12.writeBoolean(false);
               var12.writeBoolean(true);
               var12.writeDouble(var4x);
               var12.writeDouble(var6x);
               var12.writeDouble(var8);
               var12.writeFloat(0.0F);
               var12.writeFloat(0.0F);
               var12.writeFloat(0.0F);
               var12.writeFloat(0.0F);
               var12.writeInt(0);
               Types.VAR_INT.writePrimitive(var12, var3);
               var12.writeInt(var10);

               try {
                  PacketWrapper.create(var4, var12, var11).scheduleSend(var1);
                  return true;
               } catch (Exception var14) {
                  return false;
               }
            } else {
               return false;
            }
         };
         PotentSulfurBlock.modernClient = GeyserEffects::modern;
         var0.info("Гейзеры: частицы 26.2 включены (minecraft:geyser = " + var3 + ")");
      } catch (ClassNotFoundException var5) {
      } catch (Throwable var6) {
         var0.warning("Гейзер: частицы 26.2 не подключились (" + var6 + ") - у всех будут простые частицы");
      }
   }

   private static UserConnection connection(Player var0) {
      return Via.getManager().getConnectionManager().getConnectedClient(var0.getUniqueId());
   }

   private static boolean modern(Player var0) {
      UserConnection var1 = connection(var0);
      return var1 != null && var1.getProtocolInfo().protocolVersion().getVersion() >= 776;
   }
}
