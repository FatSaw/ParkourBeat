package ru.sortix.pbblocks.via;

import com.viaversion.viaversion.api.data.FullMappings;
import com.viaversion.viaversion.util.Key;
import java.util.Map;

public final class ExtFullMappings extends ExtMappings implements FullMappings {
   private final FullMappings origFull;
   private final String[] inNames;
   private final String[] outNames;
   private final Map<String, Integer> inByName;
   private final Map<String, Integer> outByName;

   ExtFullMappings(
      FullMappings var1,
      int var2,
      int var3,
      int[] var4,
      int var5,
      Map<Integer, Integer> var6,
      String[] var7,
      String[] var8,
      Map<String, Integer> var9,
      Map<String, Integer> var10
   ) {
      super(var1, var2, var3, var4, var5, var6);
      this.origFull = var1;
      this.inNames = var7;
      this.outNames = var8;
      this.inByName = var9;
      this.outByName = var10;
   }

   private static String norm(String var0) {
      return var0 == null ? null : Key.namespaced(var0);
   }

   public int id(String var1) {
      int var2 = this.origFull.id(var1);
      if (var2 != -1) {
         return var2;
      } else {
         Integer var3 = this.inByName.get(norm(var1));
         return var3 != null ? var3 : -1;
      }
   }

   public int mappedId(String var1) {
      int var2 = this.origFull.mappedId(var1);
      if (var2 != -1) {
         return var2;
      } else {
         Integer var3 = this.outByName.get(norm(var1));
         return var3 != null ? var3 : -1;
      }
   }

   public Key keyFromId(int var1) {
      if (var1 >= this.baseSize) {
         int var2 = var1 - this.baseSize;
         return var2 < this.inNames.length ? Key.of(this.inNames[var2]) : null;
      } else {
         return this.origFull.keyFromId(var1);
      }
   }

   public Key mappedKeyFromMappedId(int var1) {
      if (var1 >= this.baseMapped) {
         int var2 = var1 - this.baseMapped;
         return var2 < this.outNames.length ? Key.of(this.outNames[var2]) : null;
      } else {
         return this.origFull.mappedKeyFromMappedId(var1);
      }
   }

   public Key keyFromMappedKey(String var1) {
      Key var2 = this.origFull.keyFromMappedKey(var1);
      if (var2 != null) {
         return var2;
      } else {
         String var3 = norm(var1);
         return var3 != null && this.inByName.containsKey(var3) ? Key.of(var3) : null;
      }
   }

   public Key mappedKeyFromKey(String var1) {
      Key var2 = this.origFull.mappedKeyFromKey(var1);
      if (var2 != null) {
         return var2;
      } else {
         String var3 = norm(var1);
         return var3 != null && this.inByName.containsKey(var3) ? Key.of(var3) : null;
      }
   }

   public boolean isIntIdIdentity() {
      return false;
   }

   public ExtFullMappings inverse() {
      return (ExtFullMappings)this.inverse;
   }
}
