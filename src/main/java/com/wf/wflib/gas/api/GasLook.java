package com.wf.wflib.gas.api;

public record GasLook(float red, float green, float blue, float opacity, float fogRed, float fogGreen, float fogBlue, float fullAt) {
   public static final GasLook DEFAULT = of(0.47F, 0.67F, 0.78F, 0.5F);

   public static GasLook of(float red, float green, float blue, float opacity) {
      return new GasLook(red, green, blue, opacity, red, green, blue, 1.0F);
   }

   public GasLook fog(float red, float green, float blue) {
      return new GasLook(this.red, this.green, this.blue, this.opacity, red, green, blue, this.fullAt);
   }

   public GasLook fullAt(float fraction) {
      return new GasLook(this.red, this.green, this.blue, this.opacity, this.fogRed, this.fogGreen, this.fogBlue, fraction);
   }
}
