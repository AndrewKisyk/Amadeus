#version 100

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

varying vec2 vuv;

uniform vec2 uResolution;
uniform vec2 uOffset;
uniform float uPhase;
uniform float uTime;
uniform sampler2D uDigits;

float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 addBlob(vec3 col, vec2 frag, vec2 at, float size, float s, vec3 tint) {
    float d2 = dot(frag - at, frag - at);
    float core = exp(-d2 / (size * size));
    float halo = exp(-d2 / (size * size * 40.0));
    return col + tint * (core + halo * 0.75) * s;
}

vec3 stars(vec2 frag) {
    float cell = 150.0;
    vec2 base = floor(frag / cell);
    vec3 col = vec3(0.0);
    for (int j = 0; j < 3; j++) {
        for (int i = 0; i < 3; i++) {
            vec2 id = base + vec2(float(i - 1), float(j - 1));
            float stagger = hash(id);
            float period = mix(2.4, 4.8, hash(id + 8.0));
            float age = uTime + stagger * period;
            float life = fract(age / period);
            float generation = floor(age / period);
            vec2 born = id + vec2(generation, 0.0);
            float show = step(0.78, hash(born + 2.2));
            vec2 jitter = vec2(hash(born + 1.1), hash(born + 7.3));
            vec2 center = (id + jitter) * cell;
            float env = sin(life * 3.14159);
            float tw = 0.7 + 0.3 * sin(uPhase + stagger * 6.28318);
            float s = show * env * tw;
            float pick = hash(born + 9.0);
            vec3 tint = vec3(0.145, 0.463, 0.557);
            tint = mix(tint, vec3(0.224, 0.592, 0.769), step(0.33, pick));
            tint = mix(tint, vec3(0.188, 0.918, 0.965), step(0.66, pick));
            float kind = hash(born + 11.0);
            if (kind > 0.91) {
                float b = 3.5;
                col = addBlob(col, frag, center + vec2(-6.0, 16.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(1.0, 16.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(2.0, 8.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(2.0, 0.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(2.0, -8.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(-7.0, -16.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(2.0, -16.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(11.0, -16.0), b, s, tint);
            } else if (kind > 0.82) {
                float b = 3.8;
                col = addBlob(col, frag, center + vec2(5.0, 16.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(6.0, 8.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(5.0, 0.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(2.0, -8.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(-6.0, -15.0), b, s, tint);
                col = addBlob(col, frag, center + vec2(-14.0, -17.0), b, s, tint);
            } else {
                float size = mix(2.6, 5.4, hash(born + 5.5));
                col = addBlob(col, frag, center, size, s, tint);
            }
        }
    }
    return col;
}

float digitRow(vec2 frag) {
    float cellH = 48.0;
    float cellW = 22.05;
    vec2 p = vec2(frag.x / cellW, frag.y / cellH);
    float span = uResolution.x / cellW;
    float rowW = 10.0;
    float columns = max(floor((span + 2.0) / (rowW + 2.0)), 1.0);
    float gap = (span - columns * rowW) / max(columns - 1.0, 1.0);
    float slot = rowW + gap;
    float lane = floor(p.x / slot);
    float laneOk = step(0.0, lane) * step(lane, columns - 0.5);
    float speed = mix(0.42, 0.78, mod(lane, 2.0));
    float rise = uTime * max(uResolution.y / cellH, 1.0) * speed + lane * 5.0;
    float rowId = floor(p.y - rise);
    float localY = fract(p.y - rise);
    float show = step(0.55, hash(vec2(rowId, lane + 3.1))) * laneOk;
    float x = p.x - lane * slot;
    float col = floor(x);
    float inRow = step(0.0, col) * step(col, 9.0);
    float index = min(floor(hash(vec2(rowId, col + lane)) * 10.0), 9.0);
    vec2 g = vec2(fract(x), localY);
    vec2 tuv = vec2((index + clamp(g.x, 0.0, 0.999)) / 10.0, clamp(g.y, 0.0, 0.999));
    float y = frag.y / max(uResolution.y, 1.0);
    float fade = smoothstep(0.0, 0.07, y) * smoothstep(1.0, 0.93, y);
    return texture2D(uDigits, tuv).a * show * inRow * fade;
}

float digits(vec2 frag) {
    return digitRow(frag);
}

float hair(float d) {
    return 1.0 - smoothstep(0.15, 0.7, d);
}

float pair(float dist) {
    return hair(abs(abs(dist) - 1.7));
}

void grid(vec2 frag, out vec3 rgb, out float cover) {
    float scale = 118.0;
    vec2 gp = frag / scale;
    rgb = vec3(0.0);
    cover = 0.0;
    vec3 glow = vec3(0.251, 0.333, 0.314);

    for (int axis = 0; axis < 2; axis++) {
        float alongCoord = gp.y;
        float acrossCoord = gp.x;
        float alongPx = frag.y;
        if (axis == 1) {
            alongCoord = gp.x;
            acrossCoord = gp.y;
            alongPx = frag.x;
        }
        float seg = floor(alongCoord);
        float lineIndex = floor(acrossCoord);
        for (int side = 0; side < 2; side++) {
            float lineId = lineIndex + float(side);
            float acrossDist = (acrossCoord - lineId) * scale;
            for (int k = 0; k < 3; k++) {
                float segId = seg + float(k - 1);
                vec2 seedP = vec2(lineId, segId + float(axis) * 19.0);
                if (axis == 1) {
                    seedP = vec2(segId, lineId + 19.0);
                }
                float seed = hash(seedP + 5.0);
                float t = mix(0.15, 0.85, hash(seedP + 9.0));
                float origin = (segId + t) * scale;
                float alongDist = alongPx - origin;
                float s = step(0.55, seed) * pow(max(sin(uPhase * 2.0 + seed * 6.28318), 0.0), 2.0);
                float rails = pair(acrossDist);
                float arm = exp(-alongDist * alongDist / 2116.0) * rails;
                float core = exp(-alongDist * alongDist / 12.0) * rails;
                rgb += glow * arm * s * 0.7;
                rgb += glow * core * s * 0.24;
                cover = max(cover, max(arm * s * 0.4, core * s * 0.45));
            }
        }
    }
}

vec4 over(vec4 src, vec4 dst) {
    return src + dst * (1.0 - src.a);
}

void main() {
    vec2 frag = vuv * uResolution + uOffset * uResolution.y;

    float digitMask = digits(frag) * 0.1;
    vec4 color = vec4(vec3(0.62, 0.64, 0.66) * digitMask, digitMask);

    vec3 gridRgb;
    float gridA;
    grid(frag, gridRgb, gridA);
    gridA = clamp(gridA, 0.0, 1.0);
    color = over(vec4(gridRgb, gridA), color);

    vec3 starRgb = stars(frag);
    float starA = clamp(max(starRgb.r, max(starRgb.g, starRgb.b)), 0.0, 1.0);
    color = over(vec4(starRgb, starA), color);

    gl_FragColor = color;
}
