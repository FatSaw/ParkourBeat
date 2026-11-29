package ru.sortix.pbblocks;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import net.minecraft.server.v1_16_R3.EntityPlayer;
import net.minecraft.server.v1_16_R3.ItemStack;
import net.minecraft.server.v1_16_R3.PacketPlayInSetCreativeSlot;
import net.minecraft.server.v1_16_R3.Slot;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.craftbukkit.v1_16_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_16_R3.inventory.CraftItemStack;
import org.bukkit.craftbukkit.v1_16_R3.util.CraftMagicNumbers;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

public final class CreativeFix implements Listener {
   private static final String HANDLER = "pbblocks_creative";
   private static final long TTL_NANOS = 3000000000L;
   private final Plugin plugin;
   private final NewBlocks blocks;
   private final Map<UUID, Deque<CreativeFix.Pending>> pending = new ConcurrentHashMap<>();

   public CreativeFix(Plugin var1, NewBlocks var2) {
      this.plugin = var1;
      this.blocks = var2;
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onJoin(PlayerJoinEvent var1) {
      this.inject(var1.getPlayer());
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      this.pending.remove(var1.getPlayer().getUniqueId());
   }

   public void inject(final Player var1) {
      try {
         Channel var2 = ((CraftPlayer)var1).getHandle().playerConnection.networkManager.channel;
         if (var2 == null || var2.pipeline().get("pbblocks_creative") != null) {
            return;
         }

         final UUID var3 = var1.getUniqueId();
         var2.pipeline().addBefore("packet_handler", "pbblocks_creative", new ChannelDuplexHandler() {
            public void channelRead(ChannelHandlerContext var1x, Object var2) throws Exception {
               if (var2 instanceof PacketPlayInSetCreativeSlot var3x) {
                  ItemStack var4 = var3x.getItemStack();
                  if (var4 != null && !var4.isEmpty() && CreativeFix.this.blocks.isNew(var4.getItem())) {
                     CreativeFix.Pending var5 = new CreativeFix.Pending(var3x.b(), var4.cloneItemStack());
                     Deque var6 = CreativeFix.this.pending.computeIfAbsent(var3, var0 -> new ConcurrentLinkedDeque<>());
                     var6.addLast(var5);

                     while (var6.size() > 32) {
                        var6.pollFirst();
                     }

                     CreativeFix.this.plugin.getServer().getScheduler().runTaskLater(CreativeFix.this.plugin, () -> CreativeFix.this.repair(var1, var5), 2L);
                  }
               }

               super.channelRead(var1x, var2);
            }
         });
      } catch (Throwable var4) {
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onCreative(InventoryCreativeEvent var1) {
      Deque var2 = this.pending.get(var1.getWhoClicked().getUniqueId());
      if (var2 != null && !var2.isEmpty()) {
         org.bukkit.inventory.ItemStack var3 = var1.getCursor();
         if (var3 != null) {
            int var4 = var1.getSlot();
            long var5 = System.nanoTime();
            Iterator var7 = var2.iterator();

            while (var7.hasNext()) {
               CreativeFix.Pending var8 = (CreativeFix.Pending)var7.next();
               if (var5 - var8.time > 3000000000L) {
                  var7.remove();
               } else {
                  boolean var9 = var8.slot < 0 ? var4 == -999 : var1.getRawSlot() == var8.slot || var4 == var8.slot;
                  Material var10 = CraftMagicNumbers.getMaterial(var8.stack.getItem());
                  if (var9 && var3.getType() == var10) {
                     var7.remove();
                     ItemStack var11 = var8.stack.cloneItemStack();
                     var11.setCount(Math.max(1, var3.getAmount()));
                     var1.setCursor(CraftItemStack.asCraftMirror(var11));
                     return;
                  }
               }
            }
         }
      }
   }

   private void repair(Player var1, CreativeFix.Pending var2) {
      Deque var3 = this.pending.get(var1.getUniqueId());
      if (var3 != null) {
         var3.remove(var2);
      }

      if (var1.isOnline() && var1.getGameMode() == GameMode.CREATIVE) {
         if (var2.slot >= 1 && var2.slot <= 45) {
            try {
               EntityPlayer var4 = ((CraftPlayer)var1).getHandle();
               Slot var5 = var4.defaultContainer.getSlot(var2.slot);
               ItemStack var6 = var5.getItem();
               if (var6 == null || var6.isEmpty() || var6.getItem() == var2.stack.getItem()) {
                  return;
               }

               if (this.blocks.isNew(var6.getItem())) {
                  return;
               }

               if (CraftMagicNumbers.getMaterial(var6.getItem()) != CraftMagicNumbers.getMaterial(var2.stack.getItem())) {
                  return;
               }

               ItemStack var7 = var2.stack.cloneItemStack();
               var7.setCount(var6.getCount());
               if (var6.getTag() != null && var7.getTag() == null) {
                  var7.setTag(var6.getTag().clone());
               }

               var5.set(var7);
               var4.defaultContainer.c();
            } catch (Throwable var8) {
            }
         }
      }
   }

   private static final class Pending {
      final int slot;
      final ItemStack stack;
      final long time = System.nanoTime();

      Pending(int var1, ItemStack var2) {
         this.slot = var1;
         this.stack = var2;
      }
   }
}
