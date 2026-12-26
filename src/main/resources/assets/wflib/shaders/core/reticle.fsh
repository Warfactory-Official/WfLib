#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;

in vec2 at;

out vec4 fragColor;

const float GAIN = 1.6;        // hairline averaged below full cover
const float SPREAD = 0.35;     // px
const float EDGE = 1.3;        // px, contrast edge
const float EDGE_DARK = 0.32, EDGE_LIGHT = 0.24;
const vec2[4] CROSS = vec2[4](vec2(1.0, 0.0), vec2(-1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, -1.0));
const vec2[4] DIAGONAL = vec2[4](vec2(0.7, 0.7), vec2(-0.7, 0.7), vec2(0.7, -0.7), vec2(-0.7, -0.7));

vec4 mark(vec2 p, float lod) {
    vec4 t = textureLod(Sampler0, p, lod);
    return vec4(t.rgb * t.a, t.a);
}

void main() {
    vec2 dx = dFdx(at), dy = dFdy(at), size = vec2(textureSize(Sampler0, 0));
    float lod = max(0.0, 0.5 * log2(max(dot(dx * size, dx * size), dot(dy * size, dy * size))) - 1.0);
    vec4 sum = mark(at, lod) * 0.4;
    float beside = 0.0;
    for (int i = 0; i < 4; i++) {
        vec2 o = CROSS[i].x * dx + CROSS[i].y * dy, d = DIAGONAL[i].x * dx + DIAGONAL[i].y * dy;
        sum += mark(at + o * SPREAD, lod) * 0.15;
        beside = max(beside, max(textureLod(Sampler0, at + o * EDGE, lod).a, textureLod(Sampler0, at + d * EDGE, lod).a));
    }
    float cover = min(sum.a * GAIN, 1.0);
    vec4 around = sum.a > 0.001 ? sum : mark(at, lod + 3.0);
    vec3 ink = around.rgb / max(around.a, 1e-4) * ColorModulator.rgb;
    float bright = step(0.35, max(ink.r, max(ink.g, ink.b)));
    float edge = smoothstep(0.15, 0.7, beside) * mix(EDGE_LIGHT, EDGE_DARK, bright) * (1.0 - cover);
    float a = cover + edge;
    if (a < 0.004) {
        discard;
    }
    fragColor = vec4((ink * cover + vec3(1.0 - bright) * edge) / a, a * ColorModulator.a);
}
