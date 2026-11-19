#version 100
precision highp float;

varying vec2 vuv;
uniform sampler2D uScene;
uniform vec2 uResolution;
uniform float uTime;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float dashes(float d, float x, float pass, float at, float seed) {
    float on = 1.0 - step(0.51, abs(d - at));
    float cell = 0.04 + hash(vec2(seed, 2.0)) * 0.05;
    float column = floor(x / cell);
    float pick = hash(vec2(column, seed + pass));
    float local = fract(x / cell);
    float span = 0.18 + hash(vec2(column + pass, seed)) * 0.62;
    float mark = step(0.38, pick) * step(local, span);
    float bright = 0.18 + 0.16 * hash(vec2(seed, column));
    return on * mark * bright;
}

float rowMark(float d, float x, float pass, float at, float seed) {
    float keep = step(0.22, hash(vec2(pass, seed)));
    float wobble = (hash(vec2(pass, seed + 4.0)) - 0.5) * 4.0;
    return keep * dashes(d + wobble, x, pass, at, seed);
}

float pack(float d, float x, float pass, float seed) {
    float burst = rowMark(d, x, pass, -8.0, seed);
    burst += rowMark(d, x, pass, -6.0, seed + 1.0);
    burst += rowMark(d, x, pass, -4.0, seed + 2.0);
    burst += rowMark(d, x, pass, -2.0, seed + 3.0);
    burst += rowMark(d, x, pass, 0.0, seed + 4.0);
    burst += rowMark(d, x, pass, 2.0, seed + 5.0);
    burst += rowMark(d, x, pass, 4.0, seed + 6.0);
    burst += rowMark(d, x, pass, 6.0, seed + 7.0);
    return burst;
}

float flicker(float row, float x, float slot) {
    float cycle = 1.8 + slot * 0.55;
    float shifted = uTime + slot * 1.1;
    float local = mod(shifted, cycle);
    float life = 0.4;
    float fade = smoothstep(0.0, 0.04, local) * (1.0 - smoothstep(0.05, life, local));
    float born = floor(shifted / cycle);
    float shape = floor(local * 16.0);
    float head = 0.08 + hash(vec2(born, slot + 3.0)) * 0.84;
    float dir = hash(vec2(born, slot + 9.0)) > 0.5 ? 1.0 : -1.0;
    float slide = (local / life) * (110.0 + hash(vec2(born, slot + 13.0)) * 70.0) * dir;
    float d = row - (head * uResolution.y + slide);
    return fade * pack(d, x, born * 20.0 + shape, slot * 17.0 + 1.0);
}

void main(void) {
    vec2 uv = vuv;
    vec2 px = 1.0 / uResolution;
    vec2 fromCenter = uv - vec2(0.5);
    float radial = length(fromCenter);
    vec2 outward = fromCenter / max(radial, 0.001);
    float shift = radial * radial * 0.016;

    float red = texture2D(uScene, uv + outward * shift).r;
    float blue = texture2D(uScene, uv - outward * shift).b;
    vec3 center = texture2D(uScene, uv).rgb;
    vec3 soft = center;
    soft += texture2D(uScene, uv + vec2(px.x, 0.0)).rgb;
    soft += texture2D(uScene, uv - vec2(px.x, 0.0)).rgb;
    soft += texture2D(uScene, uv + vec2(0.0, px.y)).rgb;
    soft += texture2D(uScene, uv - vec2(0.0, px.y)).rgb;
    soft *= 0.2;

    vec3 color = mix(vec3(red, center.g, blue), soft, 0.42);

    float row = floor(uv.y * uResolution.y);
    float scan = 0.74 + 0.26 * sin(row * 3.14159 / 2.0);
    color *= scan;

    float burst = flicker(row, uv.x, 0.0) + flicker(row, uv.x, 1.0);

    float vignette = mix(0.78, 1.0, smoothstep(0.78, 0.22, radial));
    color *= vignette;
    color += burst;

    gl_FragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
