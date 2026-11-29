package ru.sortix.pbblocks;

import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.BlockCake;
import net.minecraft.server.v1_16_R3.BlockPosition;
import net.minecraft.server.v1_16_R3.Blocks;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.WorldServer;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.craftbukkit.v1_16_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_16_R3.inventory.CraftItemStack;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import ru.sortix.pbblocks.blocks.Candles;

public final class CakeCandles implements Listener {
   @EventHandler(
      priority = EventPriority.LOW,
      ignoreCancelled = true
   )
   public void on(PlayerInteractEvent var1) {
      if (var1.getAction() == Action.RIGHT_CLICK_BLOCK && var1.getClickedBlock() != null) {
         if (var1.getClickedBlock().getType() == Material.CAKE && !var1.getPlayer().isSneaking()) {
            ItemStack var2 = var1.getItem();
            if (var2 != null && !var2.getType().isAir()) {
               Block var3 = Candles.cakeFor(CraftItemStack.asNMSCopy(var2).getItem());
               if (var3 != null) {
                  org.bukkit.block.Block var4 = var1.getClickedBlock();
                  WorldServer var5 = ((CraftWorld)var4.getWorld()).getHandle();
                  BlockPosition var6 = new BlockPosition(var4.getX(), var4.getY(), var4.getZ());
                  IBlockData var7 = var5.getType(var6);
                  if (var7.getBlock() == Blocks.CAKE && (Integer)var7.get(BlockCake.BITES) == 0) {
                     var1.setCancelled(true);
                     var5.setTypeAndData(var6, var3.getBlockData(), 3);
                     var4.getWorld().playSound(var4.getLocation().add(0.5, 0.5, 0.5), "block.cake.add_candle", SoundCategory.BLOCKS, 1.0F, 1.0F);
                     if (var1.getPlayer().getGameMode() != GameMode.CREATIVE) {
                        var2.setAmount(var2.getAmount() - 1);
                     }
                  }
               }
            }
         }
      }
   }
}
