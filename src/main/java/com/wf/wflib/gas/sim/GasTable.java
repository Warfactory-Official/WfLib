package com.wf.wflib.gas.sim;

import com.wf.wflib.gas.api.GasBehavior;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class GasTable {
   private static final List<String> NAMES = new ArrayList<>();
   private static final List<GasBehavior> BEHAVIORS = new ArrayList<>();
   private static final Map<String, Integer> BY_NAME = new HashMap<>();
   private static final Map<GasBehavior, Integer> BY_BEHAVIOR = new IdentityHashMap<>();
   private static final Map<String, GasBehavior> WAITING = new TreeMap<>();
   private static boolean frozen;

   private GasTable() {
   }

   public static synchronized void register(String name, GasBehavior behavior) {
      checkOpen();
      if (!BY_NAME.containsKey(name) && !WAITING.containsKey(name)) {
         WAITING.put(name, behavior);
      } else {
         throw new IllegalArgumentException("Gas already registered: " + name);
      }
   }

   private static void add(String name, GasBehavior behavior) {
      int id = NAMES.size();
      NAMES.add(name);
      BEHAVIORS.add(behavior);
      BY_NAME.put(name, id);
      BY_BEHAVIOR.put(behavior, id);
   }

   public static synchronized void freeze() {
      if (!frozen) {
         WAITING.forEach(GasTable::add);
         WAITING.clear();
         frozen = true;
      }
   }

   public static boolean isFrozen() {
      return frozen;
   }

   public static synchronized GasBehavior find(String name) {
      Integer id = BY_NAME.get(name);
      return id == null ? WAITING.get(name) : BEHAVIORS.get(id);
   }

   public static int namesFingerprint() {
      return String.join("\n", NAMES).hashCode();
   }

   public static void checkOpen() {
      if (frozen) {
         throw new IllegalStateException("The gas registry is closed: register in your mod constructor");
      }
   }

   public static GasBehavior behavior(int id) {
      return BEHAVIORS.get(id);
   }

   public static boolean evaporates(int id) {
      return BEHAVIORS.get(id).evaporation() != null;
   }

   public static int count() {
      return NAMES.size();
   }

   public static String name(int id) {
      return NAMES.get(id);
   }

   public static int id(String name) {
      return BY_NAME.getOrDefault(name, 0);
   }

   public static int id(GasBehavior behavior) {
      return BY_BEHAVIOR.getOrDefault(behavior, 0);
   }

   static {
      NAMES.add("");
      BEHAVIORS.add(null);
   }
}
