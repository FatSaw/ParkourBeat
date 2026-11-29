package ru.sortix.pbblocks;

import com.google.common.collect.UnmodifiableIterator;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Map.Entry;
import java.util.logging.Logger;
import net.minecraft.server.v1_16_R3.Block;
import net.minecraft.server.v1_16_R3.BlockFloorSign;
import net.minecraft.server.v1_16_R3.BlockFlowerPot;
import net.minecraft.server.v1_16_R3.BlockPropertyWood;
import net.minecraft.server.v1_16_R3.BlockWallSign;
import net.minecraft.server.v1_16_R3.Blocks;
import net.minecraft.server.v1_16_R3.CreativeModeTab;
import net.minecraft.server.v1_16_R3.IBlockData;
import net.minecraft.server.v1_16_R3.IBlockState;
import net.minecraft.server.v1_16_R3.IRegistry;
import net.minecraft.server.v1_16_R3.Item;
import net.minecraft.server.v1_16_R3.ItemBlock;
import net.minecraft.server.v1_16_R3.ItemBlockWallable;
import net.minecraft.server.v1_16_R3.ItemSign;
import net.minecraft.server.v1_16_R3.MinecraftKey;
import net.minecraft.server.v1_16_R3.SoundEffectType;
import net.minecraft.server.v1_16_R3.VoxelShape;
import net.minecraft.server.v1_16_R3.VoxelShapes;
import net.minecraft.server.v1_16_R3.Item.Info;
import org.bukkit.Material;
import org.bukkit.craftbukkit.v1_16_R3.util.CraftMagicNumbers;
import ru.sortix.pbblocks.blocks.Candles;
import ru.sortix.pbblocks.blocks.GenericBlock;
import ru.sortix.pbblocks.blocks.Kinds;
import ru.sortix.pbblocks.blocks.PotentSulfurBlock;
import ru.sortix.pbblocks.blocks.Signs;
import ru.sortix.pbblocks.data.BlockDef;

public final class NewBlocks {
   public int targetStates;
   public int targetBlocks;
   public int targetItems;
   public int baseStates;
   public int baseBlocks;
   public int baseItems;
   public final List<NewBlocks.Extra> states = new ArrayList<>();
   public final List<NewBlocks.Extra> blocks = new ArrayList<>();
   public final List<NewBlocks.Extra> items = new ArrayList<>();
   private final Map<Block, String> byBlock = new IdentityHashMap<>();
   private final Map<Item, String> byItem = new IdentityHashMap<>();
   private final Map<String, Item> itemByName = new LinkedHashMap<>();
   private final List<BlockDef> defs = new ArrayList<>();
   private final Map<String, List<String>> tags = new LinkedHashMap<>();
   private final Map<Integer, String> shapeSources = new HashMap<>();
   private VoxelShape[] shapes;
   private static final Map<String, SoundEffectType> SOUNDS = new HashMap<>();

   public boolean isNew(Block var1) {
      return this.byBlock.containsKey(var1);
   }

   public boolean isNew(Item var1) {
      return this.byItem.containsKey(var1);
   }

   public Map<String, Item> items() {
      return Collections.unmodifiableMap(this.itemByName);
   }

   public Map<String, List<String>> tags() {
      return this.tags;
   }

   public static NewBlocks register(InputStream var0, Logger var1) throws Exception {
      NewBlocks var2 = new NewBlocks();
      var2.parse(var0);
      var2.buildShapes();
      var2.baseStates = Block.REGISTRY_ID.a();
      var2.baseBlocks = IRegistry.BLOCK.keySet().size();
      var2.baseItems = IRegistry.ITEM.keySet().size();
      Map var3 = craftMap("BLOCK_MATERIAL");
      Map var4 = craftMap("ITEM_MATERIAL");
      LinkedHashMap var5 = new LinkedHashMap();
      HashMap var6 = new HashMap();
      int var7 = 0;
      ArrayList var8 = new ArrayList();
      ArrayList var9 = new ArrayList();

      for (BlockDef var11 : var2.defs) {
         MinecraftKey var12 = new MinecraftKey(var11.name);
         if (IRegistry.BLOCK.get(var12) != Blocks.AIR) {
            var1.warning("Блок " + var11.name + " уже есть в реестре (перезагрузка плагина?) - пропуск");
         } else {
            boolean var13 = var11.sound.equals("WOOD");
            Block var14 = special(var11, var5, var2.shapes);
            if (var14 != null && !sameProperties(var14, var11)) {
               var8.add(var11.name);
               var14 = null;
            }

            if (var14 == null && !var11.kind.equals("GENERIC")) {
               var14 = Kinds.create(var11.kind, info(var11), var13);
               if (var14 != null && !sameProperties(var14, var11)) {
                  var8.add(var11.name);
                  var14 = null;
               }
            }

            if (var14 == null && var11.vanillaClass.equals("PotentSulfurBlock")) {
               var14 = PotentSulfurBlock.create(info(var11), var11, var2.shapes);
            }

            if (var14 == null) {
               var14 = GenericBlock.create(info(var11), var11, var2.shapes);
               var7++;
            }

            var14 = (Block)IRegistry.a(IRegistry.BLOCK, var11.name, var14);
            UnmodifiableIterator var15 = var14.getStates().a().iterator();

            while (var15.hasNext()) {
               IBlockData var16 = (IBlockData)var15.next();
               Block.REGISTRY_ID.b(var16);
            }

            var15 = var14.getStates().a().iterator();

            while (var15.hasNext()) {
               IBlockData var36 = (IBlockData)var15.next();
               var36.a();
            }

            var14.r();
            Material var34 = placeholder(var11.fallback);
            Block var37 = CraftMagicNumbers.getBlock(var34);
            if (var37 == null || var37 == Blocks.AIR) {
               var37 = Blocks.STONE;
            }

            if (var3 != null) {
               var3.put(var14, var34);
            }

            var2.byBlock.put(var14, var11.name);
            var5.put(var11.name, var14);
            if (var11.vanillaClass.endsWith("SignBlock")) {
               var9.add(var14);
            }

            var6.put(var11.name, var11);
            var2.blocks.add(new NewBlocks.Extra(IRegistry.BLOCK.a(var14), var11.blockId, var11.name, IRegistry.BLOCK.a(var37)));
            UnmodifiableIterator var17 = var14.getStates().a().iterator();

            while (var17.hasNext()) {
               IBlockData var18 = (IBlockData)var17.next();
               String var19 = props(var18);
               BlockDef.StateDef var20 = var11.byProps.get(var19);
               if (var20 == null) {
                  var1.warning("Состояние " + var11.name + "[" + var19 + "] не найдено в 26.2 - покажется основным");
                  var20 = var11.defaultState;
               }

               int var21 = var20.id;
               if (var14 instanceof PotentSulfurBlock) {
                  BlockDef.StateDef var22 = var11.byProps.get(PotentSulfurBlock.clientProps(var19));
                  if (var22 != null) {
                     var21 = var22.id;
                  }
               }

               var2.states
                  .add(
                     new NewBlocks.Extra(
                        Block.getCombinedId(var18), var21, var11.name + "[" + var19 + "]", Block.getCombinedId(copyProps(var18, var37.getBlockData()))
                     )
                  );
            }
         }
      }

      for (Entry var25 : var5.entrySet()) {
         BlockDef var27 = (BlockDef)var6.get(var25.getKey());
         if (var27.itemId >= 0) {
            Block var29 = (Block)var25.getValue();
            Block var32 = (Block)var5.get(wallVariant(var27.name, var5));
            ItemBlock var35 = item(var27, var29, var32);
            var35.a(Item.e, var35);
            if (var32 != null) {
               Item.e.put(var32, var35);
            }

            IRegistry.a(IRegistry.ITEM, var27.name, var35);
            Material var38 = placeholder(var27.fallback);
            Item var39 = CraftMagicNumbers.getItem(var38);
            if (var4 != null) {
               var4.put(var35, var38);
            }

            var2.byItem.put(var35, var27.name);
            var2.itemByName.put(var27.name, var35);
            var2.items.add(new NewBlocks.Extra(IRegistry.ITEM.a(var35), var27.itemId, var27.name, var39 != null ? IRegistry.ITEM.a(var39) : 1));
         }
      }

      for (Entry var26 : var5.entrySet()) {
         if (((BlockDef)var6.get(var26.getKey())).vanillaClass.equals("CandleBlock")) {
            Block var28 = (Block)var5.get((String)var26.getKey() + "_cake");
            Item var30 = var2.itemByName.get(var26.getKey());
            if (var28 != null && var30 != null) {
               Candles.linkCake(var30, var28);
            }
         }
      }

      Signs.install(var9, var1);
      var1.info(
         "Новые блоки: "
            + var2.blocks.size()
            + " блоков ("
            + var7
            + " общим классом), "
            + var2.states.size()
            + " состояний, "
            + var2.items.size()
            + " предметов (сервер: состояния с "
            + var2.baseStates
            + ", блоки с "
            + var2.baseBlocks
            + ", предметы с "
            + var2.baseItems
            + ")"
      );
      if (!var8.isEmpty()) {
         var1.warning("Свойства класса 1.16 не совпали с 26.2, сделаны общим классом: " + var8);
      }

      return var2;
   }

   private static Block special(BlockDef var0, Map<String, Block> var1, VoxelShape[] var2) {
      String var3 = var0.vanillaClass;
      switch (var3) {
         case "StandingSignBlock":
            return new BlockFloorSign(info(var0), BlockPropertyWood.a);
         case "WallSignBlock":
            return new BlockWallSign(info(var0), BlockPropertyWood.a);
         case "CeilingHangingSignBlock":
            return GenericBlock.create(info(var0), var0, var2, Signs.Ceiling::new);
         case "WallHangingSignBlock":
            return GenericBlock.create(info(var0), var0, var2, Signs.Wall::new);
         case "CandleBlock":
            return GenericBlock.create(info(var0), var0, var2, Candles.Candle::new);
         case "CandleCakeBlock":
            return GenericBlock.create(info(var0), var0, var2, Candles.CandleCake::new);
         case "FlowerPotBlock":
            Block var5 = potContent(var0.name, var1);
            return var5 != null ? new BlockFlowerPot(var5, info(var0)) : null;
         default:
            return null;
      }
   }

   private static Block potContent(String var0, Map<String, Block> var1) {
      String var2 = var0.replace("minecraft:potted_", "minecraft:");

      for (String var6 : new String[]{var2, var2.replace("_bush", "")}) {
         Block var7 = (Block)var1.get(var6);
         if (var7 != null) {
            return var7;
         }

         Block var8 = (Block)IRegistry.BLOCK.get(new MinecraftKey(var6));
         if (var8 != Blocks.AIR) {
            return var8;
         }
      }

      return null;
   }

   private static ItemBlock item(BlockDef var0, Block var1, Block var2) {
      Info var3 = new Info().a(CreativeModeTab.b);
      if (var2 != null && var0.vanillaClass.equals("CeilingHangingSignBlock")) {
         return new Signs.HangingItem(var3.a(16), var1, var2);
      } else if (var2 != null && var0.vanillaClass.equals("StandingSignBlock")) {
         return new ItemSign(var3.a(16), var1, var2);
      } else {
         return (ItemBlock)(var2 != null ? new ItemBlockWallable(var1, var2, var3) : new ItemBlock(var1, var3));
      }
   }

   private static String wallVariant(String var0, Map<String, Block> var1) {
      String var2 = var0.substring(var0.indexOf(58) + 1);
      String[] var3 = var2.split("_");

      for (int var4 = 1; var4 < var3.length; var4++) {
         StringBuilder var5 = new StringBuilder("minecraft:");

         for (int var6 = 0; var6 < var3.length; var6++) {
            if (var6 == var4) {
               var5.append("wall_");
            }

            var5.append(var3[var6]).append(var6 + 1 < var3.length ? "_" : "");
         }

         if (var1.containsKey(var5.toString())) {
            return var5.toString();
         }
      }

      return null;
   }

   private static Material placeholder(String var0) {
      Material var1 = Material.matchMaterial(var0);
      return var1 != null && var1.isBlock() ? var1 : Material.STONE;
   }

   private static boolean sameProperties(Block var0, BlockDef var1) {
      TreeSet var2 = new TreeSet();

      for (IBlockState var4 : var0.getStates().d()) {
         TreeSet var5 = new TreeSet();

         for (Object var7 : var4.getValues()) {
            var5.add(name(var4, var7));
         }

         var2.add(var4.getName() + "=" + var5);
      }

      TreeSet var8 = new TreeSet();

      for (BlockDef.PropDef var10 : var1.props) {
         var8.add(var10.name + "=" + new TreeSet<String>(Arrays.asList(var10.values)));
      }

      return var2.equals(var8);
   }

   private static String name(IBlockState var0, Object var1) {
      return var0.a((Comparable)var1);
   }

   private static net.minecraft.server.v1_16_R3.BlockBase.Info info(BlockDef var0) {
      net.minecraft.server.v1_16_R3.Material var1;
      try {
         var1 = (net.minecraft.server.v1_16_R3.Material)net.minecraft.server.v1_16_R3.Material.class.getField(var0.material).get(null);
      } catch (Throwable var3) {
         var1 = net.minecraft.server.v1_16_R3.Material.STONE;
      }

      net.minecraft.server.v1_16_R3.BlockBase.Info var2 = net.minecraft.server.v1_16_R3.BlockBase.Info.a(var1)
         .a(var0.hardness, var0.resistance)
         .a(SOUNDS.getOrDefault(var0.sound, SoundEffectType.e))
         .a(var1x -> {
            BlockDef.StateDef var2x = var0.byProps.get(props(var1x));
            return var2x != null ? var2x.light : 0;
         });
      if (!var0.occludes) {
         var2 = var2.b();
      }

      if (!var0.hasCollision()) {
         var2 = var2.a();
      }

      if (!var0.offset.equals("none")) {
         var2 = var2.e();
      }

      if (var0.friction != 0.6F) {
         var2 = var2.a(var0.friction);
      }

      if (var0.speedFactor != 1.0F) {
         var2 = var2.b(var0.speedFactor);
      }

      if (var0.jumpFactor != 1.0F) {
         var2 = var2.c(var0.jumpFactor);
      }

      return var2;
   }

   private void parse(InputStream var1) throws Exception {
      BlockDef var2 = null;

      String var4;
      try (BufferedReader var3 = new BufferedReader(new InputStreamReader(var1, StandardCharsets.UTF_8))) {
         while ((var4 = var3.readLine()) != null) {
            if (!var4.isEmpty() && !var4.startsWith("#")) {
               String[] var5 = var4.split(" ");
               String var6 = var5[0];
               switch (var6) {
                  case "V":
                     this.targetStates = Integer.parseInt(var5[1]);
                     this.targetBlocks = Integer.parseInt(var5[2]);
                     this.targetItems = Integer.parseInt(var5[3]);
                     break;
                  case "B":
                     var2 = new BlockDef(var5);
                     this.defs.add(var2);
                     break;
                  case "P":
                     if (var2 != null) {
                        for (int var12 = 1; var12 < var5.length; var12++) {
                           int var9 = var5[var12].indexOf(61);
                           var2.props.add(new BlockDef.PropDef(var5[var12].substring(0, var9), var5[var12].substring(var9 + 1).split(",")));
                        }
                     }
                     break;
                  case "S":
                     if (var2 == null) {
                        break;
                     }

                     BlockDef.StateDef var8 = new BlockDef.StateDef(var5);
                     var2.states.add(var8);
                     var2.byProps.put(var8.props, var8);
                     if ((var8.isDefault || var2.defaultState == null) && (var8.isDefault || var2.states.size() == 1)) {
                        var2.defaultState = var8;
                     }
                     break;
                  case "T":
                     this.tags.put(var5[1], Arrays.asList(var5).subList(2, var5.length));
                     break;
                  case "X":
                     this.shapeSources.put(Integer.parseInt(var5[1]), var5.length > 2 ? var5[2] : "-");
               }
            }
         }
      }
   }

   private void buildShapes() {
      int var1 = 0;

      for (int var3 : this.shapeSources.keySet()) {
         var1 = Math.max(var1, var3);
      }

      this.shapes = new VoxelShape[var1 + 1];

      for (Entry var13 : this.shapeSources.entrySet()) {
         String var4 = (String)var13.getValue();
         VoxelShape var5 = VoxelShapes.a();
         if (!var4.equals("-") && !var4.isEmpty()) {
            for (String var9 : var4.split(";")) {
               String[] var10 = var9.split(",");
               VoxelShape var11 = Block.a(
                  Double.parseDouble(var10[0]),
                  Double.parseDouble(var10[1]),
                  Double.parseDouble(var10[2]),
                  Double.parseDouble(var10[3]),
                  Double.parseDouble(var10[4]),
                  Double.parseDouble(var10[5])
               );
               var5 = var5.isEmpty() ? var11 : VoxelShapes.a(var5, var11);
            }
         }

         this.shapes[var13.getKey()] = var5;
      }
   }

   public static String props(IBlockData var0) {
      TreeMap var1 = new TreeMap();
      UnmodifiableIterator var2 = var0.getStateMap().entrySet().iterator();

      while (var2.hasNext()) {
         Entry var3 = (Entry)var2.next();
         IBlockState var4 = (IBlockState)var3.getKey();
         var1.put(var4.getName(), var4.a((Comparable)var3.getValue()));
      }

      StringBuilder var5 = new StringBuilder();

      for (Entry var7 : var1.entrySet()) {
         if (var5.length() > 0) {
            var5.append(',');
         }

         var5.append((String)var7.getKey()).append('=').append((String)var7.getValue());
      }

      return var5.toString();
   }

   private static IBlockData copyProps(IBlockData var0, IBlockData var1) {
      UnmodifiableIterator var2 = var0.getStateMap().entrySet().iterator();

      while (var2.hasNext()) {
         Entry var3 = (Entry)var2.next();
         IBlockState var4 = (IBlockState)var3.getKey();
         String var5 = var4.a((Comparable)var3.getValue());
         UnmodifiableIterator var6 = var1.getStateMap().keySet().iterator();

         while (var6.hasNext()) {
            IBlockState var7 = (IBlockState)var6.next();
            if (var7.getName().equals(var4.getName())) {
               Optional var8 = var7.b(var5);
               if (var8.isPresent()) {
                  var1 = (IBlockData)var1.set(var7, (Comparable)var8.get());
               }
            }
         }
      }

      return var1;
   }

   private static Map<Object, Material> craftMap(String var0) {
      try {
         Field var1 = CraftMagicNumbers.class.getDeclaredField(var0);
         var1.setAccessible(true);
         return (Map<Object, Material>)var1.get(null);
      } catch (Throwable var2) {
         return null;
      }
   }

   static {
      SOUNDS.put("WOOD", SoundEffectType.a);
      SOUNDS.put("GRAVEL", SoundEffectType.b);
      SOUNDS.put("EARTH", SoundEffectType.b);
      SOUNDS.put("GRASS", SoundEffectType.c);
      SOUNDS.put("STONE", SoundEffectType.e);
      SOUNDS.put("METAL", SoundEffectType.f);
      SOUNDS.put("GLASS", SoundEffectType.g);
      SOUNDS.put("WOOL", SoundEffectType.h);
      SOUNDS.put("SAND", SoundEffectType.i);
      SOUNDS.put("SNOW", SoundEffectType.j);
   }

   public static final class Extra {
      public final int serverId;
      public final int realId;
      public final String name;
      public final int fallbackId;

      Extra(int var1, int var2, String var3, int var4) {
         this.serverId = var1;
         this.realId = var2;
         this.name = var3;
         this.fallbackId = var4;
      }
   }
}
