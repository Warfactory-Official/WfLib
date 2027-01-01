package com.wf.wflib.compat.spacecore;

import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;
import com.wf.wflib.world.api.client.PlanetGlobe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.jetbrains.annotations.Nullable;

/**
 * The space map's globe of the level the player is in.
 * TODO: own world only; a client of a dedicated server has no generator or seed to draw the land from.
 */
final class SpaceCoreMapLand {

    private SpaceCoreMapLand() {
    }

    @Nullable
    static PlanetGlobe.Land of(ClientLevel level) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        ServerLevel served = server == null ? null : server.getLevel(level.dimension());
        if (served == null) {
            return null;
        }
        ChunkGenerator generator = served.getChunkSource().getGenerator();
        PlanetShape shape = PlanetShapes.of(generator);
        if (shape == null || !(generator instanceof NoiseBasedChunkGenerator noise)) {
            return null;
        }
        return new PlanetGlobe.Land(Ids.of(level.dimension()) + "#" + served.getSeed(), shape,
                served.registryAccess(), noise.generatorSettings().value(), noise.getBiomeSource(),
                served.getChunkSource().randomState(), served.getSeed());
    }
}
