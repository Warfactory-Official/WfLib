#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 Along;
uniform float Blur;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 size = vec2(textureSize(DiffuseSampler, 0));
    float reach = Blur * size.y / 90.0;
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = -8; i <= 8; i++) {
        float x = float(i) / 8.0, w = exp(-3.0 * x * x);
        sum += texture(DiffuseSampler, clamp(texCoord + Along * x * reach / size, 0.0, 1.0)).rgb * w;
        total += w;
    }
    fragColor = vec4(sum / total, 1.0);
}
