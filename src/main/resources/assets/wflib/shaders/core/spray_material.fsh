#version 150

// Spray parcel materials, shaded per fragment (no texture): the billboard's uv carries which material and a per-parcel seed,
//   uv.x = local u (0..1) + 2 * (material + 4 * seed),   uv.y = local v (0..1)
// material 1 = foam (a billowing white cloud: turbulent soft edge, lit from one side), 2 = droplet (a lensing drop with a rim and
// a glint), 3 = grain (a dusty cloud with grains caught in it).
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

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * vnoise(p);
        p = p * 2.03 + 17.0;
        a *= 0.5;
    }
    return v;
}

// a puff: density 0..1 at p, a soft turbulent disc; lit gives its self shadow (the underside of a puff is greyer)
vec2 puff(vec2 p, float seed, float edgeNoise) {
    float d = length(p) / 0.5;
    float n = fbm(p * 4.5 + seed * 3.7);
    float density = smoothstep(1.0, 0.15, d + (n - 0.5) * edgeNoise);
    float lit = 0.72 + 0.28 * smoothstep(-0.4, 0.5, -p.y * 2.0 + (n - 0.5) * 0.9);
    return vec2(density, lit);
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
    float fade = smoothstep(0.5, 0.44, length(p)); // keeps the quad's corners and edges invisible
    vec3 light = normalize(vec3(-0.45, 0.65, 0.6));

    vec3 rgb = vertexColor.rgb;
    float alpha = 0.0;

    if (material < 1.5) {                          // foam: a billowing cloud
        vec2 c = puff(p, seed, 0.9);
        rgb *= c.y;
        rgb = mix(rgb, vec3(1.0), 0.12 * c.x);     // a little lift so a thick bank still reads white
        alpha = c.x * 0.85;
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
    } else {                                       // sand: a dusty cloud, grains caught in it
        vec2 c = puff(p * 1.15, seed, 1.1);
        rgb *= c.y;
        alpha = c.x * 0.62;
        vec2 g = (p + 0.5) * 9.0;
        vec2 id = floor(g);
        vec2 f = fract(g) - 0.5;
        float present = step(0.62, hash(id + seed * 3.1));
        vec2 jitter = (hash2(seed + id.x * 1.7, id.y) - 0.5) * 0.4;
        float d = length(f - jitter);
        float grain = present * step(d, 0.13 + 0.12 * hash(id * 1.3 + seed)) * step(0.08, c.x);
        float tone = 0.7 + 0.5 * hash(id + 11.0 + seed);
        rgb = mix(rgb, vertexColor.rgb * tone, grain);
        alpha = max(alpha, grain);
    }

    alpha *= fade * vertexColor.a;
    if (alpha < 0.01) {
        discard;
    }
    fragColor = vec4(rgb, alpha) * ColorModulator;
}
