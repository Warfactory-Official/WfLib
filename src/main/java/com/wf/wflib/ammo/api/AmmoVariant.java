package com.wf.wflib.ammo.api;

import com.google.gson.JsonObject;
import com.wf.wflib.damage.api.Core;
import com.wf.wflib.damage.api.Penetrator;
import com.wf.wflib.damage.api.ThreatKind;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.round.api.ImpactTrigger;
import com.wf.wflib.round.api.Rounds;
import java.util.ArrayList;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * One load of a {@link Calibre}; SI units: speed m/s, masses kg, gravity m/s^2, {@code quadraticDrag} 1/m,
 * {@code drag} fraction per tick, {@code blockPen} / {@code armorPenMm} mm. {@code tracer} / {@code tip} rgb, -1 =
 * none. {@code look} = override onto the per-shape defaults in {@link ProjectileLook#resolve}. {@code threat}: null =>
 * derived from the warhead / pen ({@code Rounds.threat}). {@code patternDeg}: pellet cone half-angle about the shot
 * line, 0 => every pellet draws the gun's cone. {@code cartridge}: override onto {@link CartridgeLook#resolve}. {@code core}: {@link Core} class, scales armour ratings. {@code penExponent}: armour pen x {@code (v / v0)^n}, {@link Penetrator}; {@code ricochetDeg} /
 * {@code slopeExp} / {@code overmatchTD}: NaN => {@link ThreatKind} default; {@code fillerKg}: APHE burst, 0 = none. {@code coneMul}: x gun cone, 1 = service ball. {@code light}: point light carried in flight, range blocks, 0 = none.
 * {@code headshot}: x preset head factor, NaN => default.
 */
public record AmmoVariant(ResourceLocation id, ResourceLocation calibre, String name, float speed,
                          float projectileMassKg, float drag, float quadraticDrag, float gravity, float damagePerKJ,
                          int pellets, float patternDeg, float coneMul, int tracer, int tip, float light, @Nullable Pierce pierce,
                          @Nullable Explosive explosive, @Nullable Motor motor, float blockPen, float armorPenMm,
                          List<Effect> effects, ProjectileLook.Override look, @Nullable ThreatKind threat,
                          float penExponent, float ricochetDeg, float slopeExp, float overmatchTD, float fillerKg,
                          Core core, CartridgeLook.Override cartridge, float headshot) {

    public static final int NONE = -1;
    public static final float MIN_CONE_MUL = 0.5f;
    public static final float MAX_CONE_MUL = 2f;
    /** Unset {@code armorPenMm}, no explosive => {@code blockPen} x this. Estimate. */
    public static final float RHA_PER_BLOCK_PEN = 0.5f;

    /** Small-arms class: exponent 2, {@link ThreatKind} defaults. */
    public AmmoVariant(ResourceLocation id, ResourceLocation calibre, String name, float speed,
                       float projectileMassKg, float drag, float quadraticDrag, float gravity, float damagePerKJ,
                       int pellets, float patternDeg, float coneMul, int tracer, int tip, float light,
                       @Nullable Pierce pierce, @Nullable Explosive explosive, @Nullable Motor motor, float blockPen,
                       float armorPenMm, List<Effect> effects, ProjectileLook.Override look,
                       @Nullable ThreatKind threat) {
        this(id, calibre, name, speed, projectileMassKg, drag, quadraticDrag, gravity, damagePerKJ, pellets,
                patternDeg, coneMul, tracer, tip, light, pierce, explosive, motor, blockPen, armorPenMm, effects, look,
                threat, Penetrator.SMALL_ARMS.penExponent, Float.NaN, Float.NaN, Float.NaN, 0, Core.SOFT,
                CartridgeLook.Override.NONE, Float.NaN);
    }

    /** Default cartridge look. */
    public AmmoVariant(ResourceLocation id, ResourceLocation calibre, String name, float speed,
                       float projectileMassKg, float drag, float quadraticDrag, float gravity, float damagePerKJ,
                       int pellets, float patternDeg, float coneMul, int tracer, int tip, float light,
                       @Nullable Pierce pierce, @Nullable Explosive explosive, @Nullable Motor motor, float blockPen,
                       float armorPenMm, List<Effect> effects, ProjectileLook.Override look,
                       @Nullable ThreatKind threat, float penExponent, float ricochetDeg, float slopeExp,
                       float overmatchTD, float fillerKg, Core core) {
        this(id, calibre, name, speed, projectileMassKg, drag, quadraticDrag, gravity, damagePerKJ, pellets,
                patternDeg, coneMul, tracer, tip, light, pierce, explosive, motor, blockPen, armorPenMm, effects, look,
                threat, penExponent, ricochetDeg, slopeExp, overmatchTD, fillerKg, core, CartridgeLook.Override.NONE,
                Float.NaN);
    }

    public AmmoVariant withCartridge(CartridgeLook.Override c) {
        return new AmmoVariant(id, calibre, name, speed, projectileMassKg, drag, quadraticDrag, gravity, damagePerKJ,
                pellets, patternDeg, coneMul, tracer, tip, light, pierce, explosive, motor, blockPen, armorPenMm,
                effects, look, threat, penExponent, ricochetDeg, slopeExp, overmatchTD, fillerKg, core, c, headshot);
    }

    public AmmoVariant {
        effects = List.copyOf(effects);
        if (!(speed > 0) || !(projectileMassKg > 0)) {
            throw new IllegalArgumentException(id + ": speed " + speed + " / projectileMassKg " + projectileMassKg);
        }
        if (drag < 0 || drag >= 1 || quadraticDrag < 0 || gravity < 0 || damagePerKJ < 0 || blockPen < 0
                || armorPenMm < 0) {
            throw new IllegalArgumentException(id + ": negative or out-of-range ballistics");
        }
        if (pellets < 1 || pellets > 256) {
            throw new IllegalArgumentException(id + ": pellets " + pellets + " not 1..256");
        }
        if (!(patternDeg >= 0 && patternDeg < 90) || !(light >= 0 && light <= 256)) {
            throw new IllegalArgumentException(id + ": patternDeg " + patternDeg + " / light " + light);
        }
        if (!(coneMul >= MIN_CONE_MUL && coneMul <= MAX_CONE_MUL)) {
            throw new IllegalArgumentException(id + ": coneMul " + coneMul + " not " + MIN_CONE_MUL + ".." + MAX_CONE_MUL);
        }
        if (!(penExponent > 0) || ricochetDeg <= 0 || ricochetDeg > 90 || slopeExp <= 0 || overmatchTD < 0
                || !(fillerKg >= 0)) {
            throw new IllegalArgumentException(id + ": penExponent " + penExponent + " / ricochetDeg " + ricochetDeg
                    + " / slopeExp " + slopeExp + " / overmatchTD " + overmatchTD + " / fillerKg " + fillerKg);
        }
        if (core == null || headshot <= 0) {
            throw new IllegalArgumentException(id + ": core / headshot " + headshot);
        }
        if (tracer == 0) {
            throw new IllegalArgumentException(id + ": tracer 0 (WFLib none); use -1");
        }
        if (motor != null && explosive == null) {
            throw new IllegalArgumentException(id + ": motor without explosive");
        }
        if (motor != null && blockPen > 0) {
            throw new IllegalArgumentException(id + ": blockPen with motor");
        }
    }

    /** {@code coneMul}, 1 when {@code RoundConfig.ammoAccuracy} is off. */
    public float effectiveConeMul() {
        return Rounds.ammoAccuracy() ? coneMul : 1f;
    }

    public record Pierce(float dt, float dr) {
    }

    /** {@code size <= 0} => warhead's own. {@code payload} null => derived in {@link AmmoPresets}. */
    public record Explosive(ResourceLocation warhead, float size, @Nullable BlastPayload payload) {
        public Explosive(ResourceLocation warhead, float size) {
            this(warhead, size, null);
        }
    }

    /** accel m/s^2, burn s. */
    public record Motor(float accel, float burn) {
    }

    /** WFLib impact effect; {@code params} = entry minus {@code id}/{@code on}/{@code chance}. */
    public record Effect(ResourceLocation id, ImpactTrigger on, float chance, JsonObject params) {
    }

    public static Builder builder(ResourceLocation id, ResourceLocation calibre, String name) {
        return new Builder(id, calibre, name);
    }

    public static final class Builder {
        private final ResourceLocation id;
        private final ResourceLocation calibre;
        private final String name;
        private float speed;
        private float mass;
        private float drag;
        private float quadraticDrag;
        private float gravity = 9.8f;
        private float damagePerKJ;
        private int pellets = 1;
        private float pattern;
        private float coneMul = 1f;
        private int tracer = NONE;
        private int tip = NONE;
        private float light;
        private Pierce pierce;
        private Explosive explosive;
        private Motor motor;
        private float blockPen;
        private float armorPenMm;
        private final List<Effect> effects = new ArrayList<>();
        private ProjectileLook.Override look = ProjectileLook.Override.NONE;
        private CartridgeLook.Override cartridge = CartridgeLook.Override.NONE;
        @Nullable
        private ThreatKind threat;
        private float penExponent = Penetrator.SMALL_ARMS.penExponent;
        private float ricochetDeg = Float.NaN;
        private float slopeExp = Float.NaN;
        private float overmatchTD = Float.NaN;
        private float fillerKg;
        private Core core = Core.SOFT;
        @Nullable
        private BlastPayload payload;
        private float headshot = Float.NaN;

        private Builder(ResourceLocation id, ResourceLocation calibre, String name) {
            this.id = id;
            this.calibre = calibre;
            this.name = name;
        }

        public Builder flight(float speed, float projectileMassKg, float quadraticDrag) {
            this.speed = speed;
            this.mass = projectileMassKg;
            this.quadraticDrag = quadraticDrag;
            return this;
        }

        public Builder drag(float drag) {
            this.drag = drag;
            return this;
        }

        public Builder gravity(float g) {
            this.gravity = g;
            return this;
        }

        public Builder damagePerKJ(float d) {
            this.damagePerKJ = d;
            return this;
        }

        public Builder pellets(int n) {
            this.pellets = n;
            return this;
        }

        public Builder coneMul(float m) {
            this.coneMul = m;
            return this;
        }

        public Builder pattern(float halfAngleDeg) {
            this.pattern = halfAngleDeg;
            return this;
        }

        public Builder light(float rangeBlocks) {
            this.light = rangeBlocks;
            return this;
        }

        public Builder tracer(int rgb) {
            this.tracer = rgb;
            return this;
        }

        public Builder tip(int rgb) {
            this.tip = rgb;
            return this;
        }

        public Builder pierce(float dt, float dr) {
            this.pierce = new Pierce(dt, dr);
            return this;
        }

        public Builder explosive(ResourceLocation warhead, float size) {
            this.explosive = new Explosive(warhead, size);
            return this;
        }

        /** Explicit payload over the one derived from warhead, size and pen; needs {@link #explosive}. */
        public Builder payload(BlastPayload payload) {
            this.payload = payload;
            return this;
        }

        public Builder motor(float accel, float burn) {
            this.motor = new Motor(accel, burn);
            return this;
        }

        public Builder blockPen(float mm) {
            this.blockPen = mm;
            return this;
        }

        public Builder armorPen(float mm) {
            this.armorPenMm = mm;
            return this;
        }

        public Builder effect(Effect e) {
            this.effects.add(e);
            return this;
        }

        public Builder look(ProjectileLook.Override look) {
            this.look = look;
            return this;
        }

        public Builder cartridge(CartridgeLook.Override cartridge) {
            this.cartridge = cartridge;
            return this;
        }

        public Builder threat(ThreatKind threat) {
            this.threat = threat;
            return this;
        }

        public Builder penetrator(Penetrator p) {
            this.penExponent = p.penExponent;
            this.ricochetDeg = p.ricochetDeg;
            this.slopeExp = p.slopeExp;
            this.overmatchTD = p.overmatchTD;
            this.core = p.core;
            return this;
        }

        public Builder core(Core core) {
            this.core = core;
            return this;
        }

        public Builder filler(float kg) {
            this.fillerKg = kg;
            return this;
        }

        public Builder headshot(float multiplier) {
            this.headshot = multiplier;
            return this;
        }

        public AmmoVariant build() {
            if (payload != null) {
                if (explosive == null) {
                    throw new IllegalArgumentException(id + ": payload without explosive");
                }
                explosive = new Explosive(explosive.warhead(), explosive.size(), payload);
            }
            float armor = armorPenMm > 0 || explosive != null ? armorPenMm
                    : Math.round(blockPen * RHA_PER_BLOCK_PEN * 2) / 2f;
            return new AmmoVariant(id, calibre, name, speed, mass, drag, quadraticDrag, gravity, damagePerKJ,
                    pellets, pattern, coneMul, tracer, tip, light, pierce, explosive, motor, blockPen, armor, effects, look,
                    threat, penExponent, ricochetDeg, slopeExp, overmatchTD, fillerKg, core, cartridge, headshot);
        }
    }
}
