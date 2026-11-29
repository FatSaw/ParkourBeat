package ru.sortix.pbblocks.via;

import com.viaversion.viaversion.api.data.BiMappings;
import com.viaversion.viaversion.api.data.Mappings;
import java.util.Map;

public class ExtMappings implements BiMappings {
   protected final Mappings orig;
   protected final int baseSize;
   protected final int baseMapped;
   protected final int[] overflow;
   protected final int overflowOut;
   protected final Map<Integer, Integer> special;
   protected ExtMappings inverse;
   int[] resolveVersion;
   int[] fallbackOut;

   protected ExtMappings(Mappings var1, int var2, int var3, int[] var4, int var5, Map<Integer, Integer> var6) {
      this.orig = var1;
      this.baseSize = var2;
      this.baseMapped = var3;
      this.overflow = var4;
      this.overflowOut = var5;
      this.special = var6;
   }

   public Mappings original() {
      return this.orig;
   }

   public int getNewId(int var1) {
      if (var1 >= this.baseSize) {
         int var4 = var1 - this.baseSize;
         if (var4 >= this.overflow.length) {
            return -1;
         } else {
            if (this.fallbackOut != null) {
               int var5 = ClientContext.get();
               if (var5 >= 0 && var5 < this.resolveVersion[var4]) {
                  return this.fallbackOut[var4];
               }
            }

            return this.overflow[var4];
         }
      } else {
         int var2 = this.orig != null ? this.orig.getNewId(var1) : -1;
         if (var2 == -1 && this.special != null) {
            Integer var3 = this.special.get(var1);
            if (var3 != null) {
               var2 = var3;
            }
         }

         return var2;
      }
   }

   public void setNewId(int var1, int var2) {
      if (var1 < this.baseSize && this.orig != null) {
         this.orig.setNewId(var1, var2);
      }
   }

   public int size() {
      return this.baseSize + this.overflow.length;
   }

   public int mappedSize() {
      return this.baseMapped + this.overflowOut;
   }

   public ExtMappings inverse() {
      return this.inverse;
   }

   public boolean isIdentity() {
      return false;
   }
}
