package com.wf.wflib.gas.client;

import com.mojang.logging.LogUtils;
import com.wf.wflib.gas.api.GasDataPacks;
import java.util.Map;
import net.minecraft.client.Minecraft;

public final class GasEdits {
   private GasEdits() {
   }

   public static void use(Map<String, String> edits) {
      if (!Minecraft.getInstance().hasSingleplayerServer()) {
         GasDataPacks.useServerEdits(edits);
         LogUtils.getLogger().info("{} gas edits from the server", edits.size());
      }

      ClientGasGrid.redraw();
   }
}
