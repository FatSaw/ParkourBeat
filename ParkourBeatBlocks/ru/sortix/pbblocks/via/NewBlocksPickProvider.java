package ru.sortix.pbblocks.via;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.protocols.v1_21_2to1_21_4.provider.PickItemProvider;
import java.util.UUID;
import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.Item;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.craftbukkit.v1_16_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_16_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import ru.sortix.pbblocks.NewBlocks;

public final class NewBlocksPickProvider extends PickItemProvider {
   private final Plugin plugin;
   private final NewBlocks blocks;
   private final PickItemProvider fallback;

   private NewBlocksPickProvider(Plugin var1, NewBlocks var2, PickItemProvider var3) {
      this.plugin = var1;
      this.blocks = var2;
      this.fallback = var3;
   }

   public static void install(Plugin var0, NewBlocks var1) {
      PickItemProvider var2 = (PickItemProvider)Via.getManager().getProviders().get(PickItemProvider.class);
      if (var2 == null || !var2.getClass().getName().equals(NewBlocksPickProvider.class.getName())) {
         Via.getManager().getProviders().use(PickItemProvider.class, new NewBlocksPickProvider(var0, var1, var2));
      }
   }

   public void pickItemFromBlock(UserConnection var1, BlockPosition var2, boolean var3) {
      UUID var4 = var1.getProtocolInfo().getUuid();
      Player var5 = var4 == null ? null : Bukkit.getPlayer(var4);
      if (var5 == null) {
         if (this.fallback != null) {
            this.fallback.pickItemFromBlock(var1, var2, var3);
         }
      } else {
         Bukkit.getScheduler()
            .runTask(
               this.plugin,
               () -> {
                  if (var5.isOnline()) {
                     Location var5x = var5.getLocation();
                     double var6 = (double)var2.x() + 0.5 - var5x.getX();
                     double var8 = (double)var2.y() + 0.5 - var5x.getY();
                     double var10 = (double)var2.z() + 0.5 - var5x.getZ();
                     Block var12 = ((CraftWorld)var5.getWorld())
                        .getHandle()
                        .getType(new net.minecraft.server.v1_16_R3.BlockPosition(var2.x(), var2.y(), var2.z()))
                        .getBlock();
                     if (!this.blocks.isNew(var12)) {
                        if (this.fallback != null) {
                           this.fallback.pickItemFromBlock(var1, var2, var3);
                        }
                     } else if (!(var6 * var6 + var8 * var8 + var10 * var10 > 30.25)) {
                        this.pick(var5, var12.getItem());
                     }
                  }
               }
            );
      }
   }

   public void pickItemFromEntity(UserConnection var1, int var2, boolean var3) {
      if (this.fallback != null) {
         this.fallback.pickItemFromEntity(var1, var2, var3);
      }
   }

   private void pick(Player var1, Item var2) {
      PlayerInventory var3 = var1.getInventory();
      ItemStack[] var4 = var3.getStorageContents();
      int var5 = -1;

      for (int var6 = 0; var6 < var4.length; var6++) {
         if (isItem(var4[var6], var2)) {
            var5 = var6;
            break;
         }
      }

      if (var5 >= 0 && var5 < 9) {
         var3.setHeldItemSlot(var5);
      } else {
         int var9 = emptyHotbarSlot(var3);
         if (var5 >= 9) {
            ItemStack var10 = var3.getItem(var9);
            var3.setHeldItemSlot(var9);
            var3.setItem(var9, var4[var5]);
            var3.setItem(var5, var10);
         } else if (var1.getGameMode() == GameMode.CREATIVE) {
            ItemStack var7 = var3.getItem(var9);
            if (var7 != null && !var7.getType().isAir()) {
               for (int var8 = 9; var8 < var4.length; var8++) {
                  if (var4[var8] == null || var4[var8].getType().isAir()) {
                     var3.setItem(var8, var7);
                     break;
                  }
               }
            }

            var3.setHeldItemSlot(var9);
            var3.setItem(var9, CraftItemStack.asCraftMirror(new net.minecraft.server.v1_16_R3.ItemStack(var2)));
         }
      }
   }

   private static boolean isItem(ItemStack var0, Item var1) {
      return var0 == null ? false : CraftItemStack.asNMSCopy(var0).getItem() == var1;
   }

   private static int emptyHotbarSlot(PlayerInventory var0) {
      for (int var1 = 0; var1 < 9; var1++) {
         ItemStack var2 = var0.getItem(var1);
         if (var2 == null || var2.getType().isAir()) {
            return var1;
         }
      }

      return var0.getHeldItemSlot();
   }
}
