package com.wf.wflib.orbital.payload;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.orbital.OrbitalCommandBus;
import com.wf.wflib.orbital.OrbitalConfig;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatPayload;
import com.wf.wflib.orbital.api.SatVerb;
import com.wf.wflib.orbital.api.Satellite;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import com.wf.wflib.platform.nbt.Nbt;

public final class RodsPayload implements SatPayload {

    private int salvo = OrbitalConfig.ROD_SALVO;
    private int fired;

    @Override
    public List<SatVerb> verbs() {
        return List.of(
                SatVerb.action("fire", 2, "ok", "drop a salvo on x z"),
                SatVerb.action("salvo", 1, "ok", "rods per salvo"),
                SatVerb.value("rounds", "number", "rods left, and the salvo size"));
    }

    @Override
    public String command(ServerLevel level, Satellite self, String verb, String[] args) {
        switch (verb) {
            case "rounds" -> {
                return String.format(Locale.ROOT, "%d rod(s), salvo %d, %d fired",
                        self.magazine(), salvo, fired);
            }
            case "salvo" -> {
                Integer n = integer(args[0]);
                if (n == null || n < 1 || n > 12) {
                    return "err: salvo takes 1 to 12";
                }
                salvo = n;
                return "salvo " + salvo;
            }
            case "fire" -> {
                return fire(level, self, args);
            }
            default -> {
                return null;
            }
        }
    }

    private String fire(ServerLevel level, Satellite self, String[] args) {
        Vec3 target = OrbitalCommandBus.ground(level, args[0], args[1]);
        if (target == null) {
            return "err: fire takes two coordinates";
        }
        double x = target.x;
        double z = target.z;
        if (self.magazine() <= 0) {
            return "err: no rods left - resupply is another launch";
        }
        Ground ground = Ground.of(level);
        Vec3 at = self.position(ground, level.getGameTime());
        double off = Math.sqrt(ground.horizontalSq(at.x, at.z, x, z));
        double swath = self.swath();
        if (!(off <= swath)) {
            return String.format(Locale.ROOT, "err: target is outside the footprint (%.0f blocks of %.0f)",
                    off, swath);
        }

        int away = 0;
        for (int i = 0; i < salvo; i++) {
            if (!self.spendRound()) {
                break;
            }
            if (!self.spendPower(OrbitalConfig.ROD_POWER)) {
                break;
            }
            double spreadX = away == 0 ? 0.0 : level.getRandom().nextGaussian() * OrbitalConfig.ROD_DISPERSION;
            double spreadZ = away == 0 ? 0.0 : level.getRandom().nextGaussian() * OrbitalConfig.ROD_DISPERSION;
            OrbitalNet.dropRod(level, self, x + spreadX, z + spreadZ);
            away++;
            fired++;
        }
        if (away == 0) {
            return "err: no power to release";
        }
        return String.format(Locale.ROOT, "%d rod(s) away, %d left, impact in about %ds",
                away, self.magazine(),
                (int) (OrbitalConfig.RELEASE_DISTANCE / OrbitalConfig.ROD_SPEED / 20.0));
    }

    private static Integer integer(String raw) {
        try {
            return Integer.valueOf(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Salvo", salvo);
        tag.putInt("Fired", fired);
        return tag;
    }

    @Override
    public void load(CompoundTag tag) {
        salvo = Math.max(1, Nbt.getInt(tag, "Salvo"));
        fired = Nbt.getInt(tag, "Fired");
    }
}
