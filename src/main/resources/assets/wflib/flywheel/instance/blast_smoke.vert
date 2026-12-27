#include "gemrender:particle.glsl"

// Unrotated vanilla smoke sprite. tint.r < 0.5 => fades instead of shrinking; tint.g > 0.5 => never burns.

vec3 blast_fire(float t, vec3 smoke) {
    vec3 fire = mix(vec3(1.0, 0.95, 0.55), vec3(1.0, 0.62, 0.08), smoothstep(0.05, 0.3, t));
    fire = mix(fire, vec3(0.85, 0.22, 0.02), smoothstep(0.3, 0.7, t));
    return mix(fire, smoke, smoothstep(0.7, 1.1, t));
}

void flw_instanceVertex(in FlwInstance i) {
    GemRenderParticle p = gemrender_particle(i.particle);
    GemRenderStyle s = gemrender_style(p.style);

    float age = flw_renderSeconds - p.spawnTime;
    float unitAge = gemrender_particleUnitAge(p, age);
    bool fades = s.tint.r < 0.5;
    bool burns = s.tint.g < 0.5;

    vec2 corner = flw_vertexPos.xy;
    vec3 at = gemrender_particlePosition(p, s, age);
    vec3 center = i.origin + at;
    float size = gemrender_particleAlive(p, age)
            ? gemrender_particleSize(p, s, unitAge) * (1.0 - 0.65 * exp(-age * 9.0)) : 0.0;
    if (!fades) {
        size *= 1.0 - smoothstep(0.6, 1.0, unitAge);
    }
    float near = gemrender_nearFade(center, flw_cameraPos, size);
    size *= step(0.5, near);

    // Each puff cools at its own rate.
    float cooling = age * mix(0.8, 2.6, fract(p.spinPhase * 9.17));
    float mirror = fract(p.spinPhase * 3.37) < 0.5 ? -1.0 : 1.0;
    float height = smoothstep(-1.0, 3.0 * p.sizeScale, at.y - p.spawnPos.y);
    vec3 smoke = gemrender_particleLookColor(p) * p.tintScale * mix(0.75, 1.15, height)
            * mix(0.7, 1.15, smoothstep(0.3, 5.0, age));
    // Shader packs crush dark tones: dust trails turn black.
#if defined _CLRWL_IS_GBUFFERS_PASS || defined _CLRWL_IS_SHADOW_PASS
    if (!burns) {
        smoke *= 2.0;
    }
#endif
    float alpha = fades ? s.alphaScale * (1.0 - smoothstep(0.45, 1.0, unitAge)) : 1.0;

    flw_vertexPos = vec4(center + (corner.x * mirror * vec3(flw_viewInverse[0])
                                   + corner.y * vec3(flw_viewInverse[1])) * size, 1.0);
    flw_vertexNormal = -vec3(flw_viewInverse[2]);
    flw_vertexColor = vec4(clamp(burns ? blast_fire(cooling, smoke) : smoke, 0.0, 1.0), alpha);
    flw_vertexOverlay = ivec2(0, 10);
    flw_vertexLight = burns && cooling < 0.8 ? vec2(15.0 / 16.0) : gemrender_particleLight(p, s);
}
