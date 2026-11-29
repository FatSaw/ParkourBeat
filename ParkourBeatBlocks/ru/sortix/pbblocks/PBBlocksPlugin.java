package ru.sortix.pbblocks;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.logging.Level;
import net.minecraft.server.v1_16_R3.Item;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.craftbukkit.v1_16_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import ru.sortix.pbblocks.via.GeyserEffects;
import ru.sortix.pbblocks.via.NewBlocksPickProvider;
import ru.sortix.pbblocks.via.ParticleFix26_2;
import ru.sortix.pbblocks.via.SignHook;
import ru.sortix.pbblocks.via.ViaPassthrough;

public final class PBBlocksPlugin extends JavaPlugin {
   private NewBlocks blocks;
   private boolean viaReady;

   public void onLoad() {
      try (InputStream var1 = this.getResource("newblocks.txt")) {
         if (var1 == null) {
            throw new IllegalStateException("newblocks.txt нет в плагине");
         }

         this.blocks = NewBlocks.register(var1, this.getLogger());
         FaweBridge.install(this.blocks, this.getLogger());
      } catch (Throwable var6) {
         this.getLogger().log(Level.SEVERE, "Не удалось добавить новые блоки", var6);
      }
   }

   public void onEnable() {
      if (this.blocks != null) {
         CreativeFix var1 = new CreativeFix(this, this.blocks);
         this.getServer().getPluginManager().registerEvents(var1, this);

         for (Player var3 : this.getServer().getOnlinePlayers()) {
            var1.inject(var3);
         }

         this.getServer().getPluginManager().registerEvents(new CakeCandles(), this);
         NewBlockTags.apply(this.blocks, this.getLogger());
         PacketEventsBridge.install(this.blocks, this.getLogger());
         if (this.getServer().getPluginManager().getPlugin("ViaVersion") == null) {
            this.getLogger().warning("ViaVersion нет - новые блоки есть на сервере, но клиенты их не увидят");
         } else {
            ParticleFix26_2.install(this.getLogger());
            GeyserEffects.install(this.getLogger());

            try {
               this.viaReady = ViaPassthrough.install(this.blocks, this.getLogger());
               if (this.viaReady) {
                  NewBlocksPickProvider.install(this, this.blocks);
               }

               if (this.viaReady) {
                  SignHook.install(this.getLogger());
               }
            } catch (Throwable var4) {
               this.getLogger().log(Level.SEVERE, "ViaVersion: не удалось подключить новые блоки", var4);
            }
         }
      }
   }

   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      if (this.blocks == null) {
         var1.sendMessage(ChatColor.RED + "Новые блоки не загружены - смотри лог запуска");
         return true;
      } else if (var4.length >= 2 && var4[0].equalsIgnoreCase("give") && var1 instanceof Player) {
         String var8 = var4[1].contains(":") ? var4[1] : "minecraft:" + var4[1];
         Item var6 = this.blocks.items().get(var8.toLowerCase());
         if (var6 == null) {
            var1.sendMessage(ChatColor.RED + "Нет такого нового блока: " + var8);
            return true;
         } else {
            int var7 = var4.length >= 3 ? Math.max(1, Math.min(64, parseInt(var4[2]))) : 64;
            ((Player)var1).getInventory().addItem(new ItemStack[]{CraftItemStack.asCraftMirror(new net.minecraft.server.v1_16_R3.ItemStack(var6, var7))});
            var1.sendMessage(ChatColor.GREEN + "Выдано: " + var8 + " x" + var7);
            return true;
         }
      } else {
         ArrayList var5 = new ArrayList<>(this.blocks.items().keySet());
         var1.sendMessage(
            ChatColor.GOLD
               + "Новые блоки ("
               + var5.size()
               + "), ViaVersion: "
               + (this.viaReady ? ChatColor.GREEN + "подключено" : ChatColor.RED + "НЕ подключено")
         );
         if (var4.length >= 1 && var4[0].equalsIgnoreCase("list")) {
            var1.sendMessage(ChatColor.GRAY + String.join(", ", var5));
         }

         var1.sendMessage(
            ChatColor.GRAY + "Взять: креатив-меню, колёсико по блоку, /give @s minecraft:<имя> или /" + var3 + " give <имя>. Весь список: /" + var3 + " list"
         );
         return true;
      }
   }

   private static int parseInt(String var0) {
      try {
         return Integer.parseInt(var0);
      } catch (NumberFormatException var2) {
         return 64;
      }
   }
}
