#version 100
precision highp float;

varying vec2 vuv;
uniform sampler2D uText;
uniform sampler2D uPlate;
uniform float uAlpha;

void main(void) {
    vec3 plate = texture2D(uPlate, vuv).rgb;
    float ink = texture2D(uText, vuv).a;
    float scan = 0.82 + 0.18 * sin(gl_FragCoord.y * 3.14159);
    float glyph = ink * scan * (1.0 - smoothstep(0.72, 0.9, vuv.x));
    vec3 red = vec3(0.86, 0.12, 0.08);
    vec3 color = mix(plate, red, glyph);
    gl_FragColor = vec4(color, uAlpha);
}
