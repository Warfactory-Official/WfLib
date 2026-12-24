#version 150

uniform sampler2D DiffuseSampler;
uniform float Grey;
uniform float Close;

in vec2 texCoord;

out vec4 fragColor;

const float SOFT = 0.9;

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    c = mix(c, vec3(dot(c, vec3(0.2126, 0.7152, 0.0722))), Grey);
    // Corner = sqrt(2): Close 0 => untouched, 1 => black to the centre.
    float open = mix(1.42, -SOFT, Close);
    c *= 1.0 - smoothstep(open, open + SOFT, length(texCoord * 2.0 - 1.0));
    // Dark gradient bands at 8 bit.
    float n = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
    fragColor = vec4(c + n / 255.0 * step(0.001, Close) * step(Close, 0.999), 1.0);
}
