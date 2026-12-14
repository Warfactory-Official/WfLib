#version 150

// Spray parcel materials, shaded per fragment (no texture): the billboard's uv carries which material and a per-parcel seed,
//   uv.x = local u (0..1) + 2 * (material + 4 * seed),   uv.y = local v (0..1)
// material 1 = foam (a clump of shaded bubbles), 2 = droplet (a lensing drop with a rim and a glint), 3 = grain (hard grains).
// vertexColor = tint x lightmap, alpha = parcel alpha.

in vec2 texCoord0;
in vec4 vertexColor;

uniform vec4 ColorModulator;

out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

vec2 hash2(float seed, float i) {
    return vec2(hash(vec2(seed * 0.173 + 1.0, i * 7.31)), hash(vec2(i * 3.17 + 5.0, seed * 0.911 + 2.0)));
}

// one lit sphere of radius r at c: returns coverage in x, shading in y, rim highlight in z
vec3 bubble(vec2 p, vec2 c, float r, vec3 light) {
    vec2 q = (p - c) / r;
    float d2 = dot(q, q);
    if (d2 >= 1.0) {
        return vec3(0.0);
    }
    float h = sqrt(1.0 - d2);
    vec3 n = vec3(q, h);
    float diffuse = clamp(dot(n, light) * 0.5 + 0.5, 0.0, 1.0);
    float rim = pow(1.0 - h, 2.5);
    float edge = smoothstep(1.0, 0.82, sqrt(d2));
    return vec3(edge, diffuse, rim);
}

void main() {
    float cell = floor(texCoord0.x / 2.0);
    float u = texCoord0.x - cell * 2.0;
    float material = mod(cell, 4.0);
    float seed = floor(cell / 4.0);
    vec2 p = vec2(u, texCoord0.y) - 0.5;          // -0.5 .. 0.5 across the billboard
    float fade = smoothstep(0.5, 0.36, length(p)); // keeps the quad's corners and edges invisible
    vec3 light = normalize(vec3(-0.45, 0.65, 0.6));

    vec3 rgb = vertexColor.rgb;
    float alpha = 0.0;

    if (material < 1.5) {                          // foam
        float cover = 0.0;
        float shade = 0.0;
        float rim = 0.0;
        for (int i = 0; i < 9; i++) {
            vec2 c = (hash2(seed, float(i)) - 0.5) * 0.46;
            float r = 0.10 + 0.13 * hash(vec2(float(i), seed));
            vec3 b = bubble(p, c, r, light);
            // later bubbles sit in front: where they cover, they set the shading
            shade = mix(shade, b.y, step(0.001, b.x) * b.x);
            rim = max(rim, b.z * b.x);
            cover = max(cover, b.x);
        }
        float body = 0.62 + 0.38 * shade;
        rgb *= body;
        rgb += vec3(0.20) * rim;                   // wet edge catching light
        rgb += vec3(0.25) * smoothstep(0.88, 1.0, shade);
        alpha = cover * 0.9;
    } else if (material < 2.5) {                   // droplet
        float r = length(p) / 0.34;
        if (r < 1.0) {
            float h = sqrt(1.0 - r * r);
            vec3 n = vec3(p / 0.34, h);
            float fres = pow(1.0 - h, 3.0);
            float glint = pow(max(dot(n, normalize(light + vec3(0.0, 0.0, 1.0))), 0.0), 40.0);
            float lens = smoothstep(0.0, 0.7, h);
            rgb = mix(rgb * 0.8, rgb * 1.15 + vec3(0.1), fres) + vec3(glint);
            alpha = mix(0.18, 0.62, fres) * lens + glint * 0.8;
        }
    } else {                                       // grains
        vec2 g = (p + 0.5) * 7.0;
        vec2 id = floor(g);
        vec2 f = fract(g) - 0.5;
        float present = step(0.55, hash(id + seed * 3.1));
        vec2 jitter = (hash2(seed + id.x * 1.7, id.y) - 0.5) * 0.4;
        float size = 0.16 + 0.2 * hash(id * 1.3 + seed);
        float d = length(f - jitter);
        float tone = 0.65 + 0.4 * hash(id + 11.0 + seed);
        float shade = clamp(dot(normalize(vec3(f - jitter, 0.35)), light) * 0.5 + 0.6, 0.0, 1.0);
        rgb *= tone * (0.7 + 0.5 * shade);
        alpha = present * step(d, size);
    }

    alpha *= fade * vertexColor.a;
    if (alpha < 0.01) {
        discard;
    }
    fragColor = vec4(rgb, alpha) * ColorModulator;
}
