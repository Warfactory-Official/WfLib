package com.wf.wflib.platform.stage;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Unnamed default-skin player; belongs to the joined world ({@link RemotePlayer} takes no other level), never added to it. */
final class StagePlayer extends RemotePlayer {
    private static final GameProfile PROFILE =
            new GameProfile(UUID.nameUUIDFromBytes("wflib:stage".getBytes(StandardCharsets.UTF_8)), "Stage");

    private final PlayerTeam team = new PlayerTeam(new Scoreboard(), "stage");

    StagePlayer() {
        super(Minecraft.getInstance().level, PROFILE);
        team.setNameTagVisibility(Team.Visibility.NEVER);
    }

    @Override
    public PlayerTeam getTeam() {
        return team;
    }

    @Override
    public boolean isModelPartShown(PlayerModelPart part) {
        return true;
    }
}
