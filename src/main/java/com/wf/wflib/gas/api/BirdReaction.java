package com.wf.wflib.gas.api;

import java.util.Locale;

public final class BirdReaction {
   public static final int DEFAULT_RADIUS = 4;
   public static final int MAX_RADIUS = 8;
   public static final float DEFAULT_PANIC = 0.5F;
   private static final BirdReaction IGNORE = new BirdReaction(BirdReaction.Kind.IGNORE, 0, 0, 0.5F);
   private static final BirdReaction RESTLESS = new BirdReaction(BirdReaction.Kind.RESTLESS, 0, 4, 0.5F);
   private static final BirdReaction AGITATED = new BirdReaction(BirdReaction.Kind.AGITATED, 0, 4, 0.5F);
   static final BirdReaction DEFAULT_LETHAL_GAS = lethal(5);
   static final BirdReaction DEFAULT_DANGEROUS_GAS = lethal(30);
   private final BirdReaction.Kind kind;
   private final int seconds;
   private final int senseRadius;
   private final float panicAt;

   private BirdReaction(BirdReaction.Kind kind, int seconds, int senseRadius, float panicAt) {
      this.kind = kind;
      this.seconds = seconds;
      this.senseRadius = senseRadius;
      this.panicAt = panicAt;
   }

   public static BirdReaction ignore() {
      return IGNORE;
   }

   public static BirdReaction restless() {
      return RESTLESS;
   }

   public static BirdReaction agitated() {
      return AGITATED;
   }

   public static BirdReaction lethal(int seconds) {
      if (seconds < 1) {
         throw new IllegalArgumentException("BirdReaction.lethal: seconds must be at least 1, got " + seconds);
      } else {
         return new BirdReaction(BirdReaction.Kind.LETHAL, seconds, 4, 0.5F);
      }
   }

   public BirdReaction senseRadius(int blocks) {
      if (blocks >= 0 && blocks <= 8) {
         return this.kind == BirdReaction.Kind.IGNORE ? this : new BirdReaction(this.kind, this.seconds, blocks, this.panicAt);
      } else {
         throw new IllegalArgumentException("BirdReaction.senseRadius: must be between 0 and 8, got " + blocks);
      }
   }

   public BirdReaction panicAt(float fraction) {
      if (this.kind != BirdReaction.Kind.LETHAL) {
         throw new IllegalStateException("BirdReaction.panicAt only applies to lethal(seconds)");
      } else if (fraction > 0.0F && fraction <= 1.0F) {
         return new BirdReaction(this.kind, this.seconds, this.senseRadius, fraction);
      } else {
         throw new IllegalArgumentException("BirdReaction.panicAt: must be above 0 and at most 1, got " + fraction);
      }
   }

   public BirdReaction.Kind kind() {
      return this.kind;
   }

   public int seconds() {
      return this.seconds;
   }

   public int senseRadius() {
      return this.senseRadius;
   }

   public float panicAt() {
      return this.panicAt;
   }

   @Override
   public String toString() {
      return switch (this.kind) {
         case IGNORE -> "BirdReaction[ignore]";
         case RESTLESS, AGITATED -> "BirdReaction[" + this.kind.name().toLowerCase(Locale.ROOT) + ", radius " + this.senseRadius + "]";
         case LETHAL -> "BirdReaction[lethal " + this.seconds + " s, radius " + this.senseRadius + ", panic at " + this.panicAt + "]";
      };
   }

   public enum Kind {
      IGNORE,
      RESTLESS,
      AGITATED,
      LETHAL;
   }
}
