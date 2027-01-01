package com.wf.wflib.gas.sim;

public interface GasWorld {
   int AIR = 0;
   int THIN = 1;
   int BLOCKED = 2;
   int DUCT = 4;
   int LEAK_BREEZE = 0;
   int LEAK_WIND = 1;
   int LEAK_HISS = 2;
   int LEAK_DECOMPRESSION = 3;
   int LOST_TO_SKY = 0;
   int LOST_TO_AIR = 1;
   int LOST_TO_FIRE = 2;
   int LOST_TO_WARMTH = 3;

   static int duct(int sides) {
      return 4 | sides << 3;
   }

   static boolean isDuct(int kind) {
      return (kind & 4) != 0;
   }

   static boolean holdsGas(int kind) {
      return kind == 0 || isDuct(kind);
   }

   static boolean opens(int kind, int dir) {
      return kind == 0 || isDuct(kind) && (kind >> 3 + dir & 1) != 0;
   }

   int kind(int var1, int var2, int var3);

   boolean ignitionNear(int var1, int var2, int var3, int var4);

   boolean openToSky(int var1, int var2, int var3);

   default boolean nearWorldTop(int y) {
      return false;
   }

   default float airCelsius(int x, int y, int z) {
      return 20.0F;
   }

   default float airCooledBy(int x, int y, int z) {
      return 0.0F;
   }

   default float windX(int x, int y, int z) {
      return 0.0F;
   }

   default float windZ(int x, int y, int z) {
      return 0.0F;
   }

   default boolean simulates(int cx, int cz) {
      return true;
   }

   default void dissipated(int x, int y, int z, int gasId, int volume, int cause) {
   }

   void gasLeak(int var1, int var2, int var3, int var4, float var5);

   default void smother(int x, int y, int z) {
   }

   default void gasJet(int x, int y, int z, int dx, int dy, int dz, float strength) {
   }

   void explode(int var1, int var2, int var3, float var4);

   void placeFire(int var1, int var2, int var3);

   void removeFire(int var1, int var2, int var3);

   void smoke(int var1, int var2, int var3);

   void gasParticles(int var1, int var2, int var3, int var4);
}
