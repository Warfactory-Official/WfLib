#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;

in vec2 at;

out vec4 fragColor;

const float GAIN = 2.8;        // 1 px dot averaged below full cover
const float SPREAD = 0.35;     // px
const float NEAR = 2.0, FAR = 5.5;     // px, halo rings
const float HALO = 3.2;        // halo density
const float CORE_LIGHT = 0.95, CORE_COVER = 0.84;     // light added > background hidden => glows
const float HALO_LIGHT = 0.55, HALO_COVER = 0.30;
const float HOT = 0.08;
const vec2[4] CROSS = vec2[4](vec2(1.0, 0.0), vec2(-1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, -1.0));
const float STEP = 0.7853982;

vec4 mark(vec2 p, float lod) {
    vec4 t = textureLod(Sampler0, p, lod);
    return vec4(t.rgb * t.a, t.a);
}

// Premultiplied out.
void main() {
    vec2 dx = dFdx(at), dy = dFdy(at), size = vec2(textureSize(Sampler0, 0));
    float full = max(0.0, 0.5 * log2(max(dot(dx * size, dx * size), dot(dy * size, dy * size))));
    float lod = max(0.0, full - 1.0);
    vec4 sum = mark(at, lod) * 0.4;
    for (int i = 0; i < 4; i++) {
        sum += mark(at + (CROSS[i].x * dx + CROSS[i].y * dy) * SPREAD, lod) * 0.15;
    }
    vec4 halo = vec4(0.0);
    for (int i = 0; i < 8; i++) {
        float n = float(i) * STEP, f = n + STEP * 0.5;
        halo += mark(at + (cos(n) * dx + sin(n) * dy) * NEAR, full + 1.0);
        halo += mark(at + (cos(f) * dx + sin(f) * dy) * FAR, full + 2.0);
    }
    halo /= 16.0;
    float cover = min(sum.a * GAIN, 1.0);
    float glow = (1.0 - exp(-halo.a * HALO)) * (1.0 - cover);
    if (cover + glow < 0.004) {
        discard;
    }
    vec3 hue = halo.rgb / max(halo.a, 1e-4) * ColorModulator.rgb;
    vec3 core = sum.a > 0.001 ? sum.rgb / sum.a * ColorModulator.rgb : hue;
    core += (1.0 - core) * HOT * cover;
    fragColor = vec4(core * cover * CORE_LIGHT + hue * glow * HALO_LIGHT, cover * CORE_COVER + glow * HALO_COVER)
            * ColorModulator.a;
}
