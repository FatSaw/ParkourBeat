package ru.sortix.pbblocks.via;

final class ClientContext {
   private static final ThreadLocal<int[]> CURRENT = ThreadLocal.withInitial(() -> new int[]{-1});

   private ClientContext() {
   }

   static void set(int var0) {
      CURRENT.get()[0] = var0;
   }

   static int get() {
      return CURRENT.get()[0];
   }
}
