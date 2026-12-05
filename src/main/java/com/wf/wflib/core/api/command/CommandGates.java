package com.wf.wflib.core.api.command;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.function.Predicate;

/** Command visibility gates. */
public final class CommandGates {
    /** {@code hasPermission(2)}. */
    public static final Predicate<CommandSourceStack> OPS = src -> src.hasPermission(2);

    /** Server-side dev gate: dev run, integrated server, or op. */
    public static final Predicate<CommandSourceStack> DEV =
            src -> dev(!FMLEnvironment.production, src.getServer().isSingleplayer(), src.hasPermission(2));

    private CommandGates() {
    }

    /** Client-side dev gate: dev run, own integrated server, or op on a remote server. Client dist only. */
    public static boolean devClient() {
        if (!FMLEnvironment.production) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        return dev(false, mc.getSingleplayerServer() != null, mc.player != null && mc.player.hasPermissions(2));
    }

    static boolean dev(boolean devRun, boolean singleplayer, boolean op) {
        return devRun || singleplayer || op;
    }
}
