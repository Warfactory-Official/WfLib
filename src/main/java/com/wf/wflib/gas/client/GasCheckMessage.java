package com.wf.wflib.gas.client;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class GasCheckMessage {
   private GasCheckMessage() {
   }

   public static void show(List<String> gases) {
      Minecraft.getInstance()
         .gui
         .getChat()
         .addMessage(Component.translatable("message.wflib.gases_differ", new Object[]{String.join(", ", gases)}).withStyle(ChatFormatting.YELLOW));
   }
}
