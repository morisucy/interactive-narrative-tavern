import React, { useEffect, useRef } from 'react';

const vertexShaderSource = `
attribute vec2 a_position;
varying vec2 v_uv;

void main() {
  v_uv = a_position * 0.5 + 0.5;
  gl_Position = vec4(a_position, 0.0, 1.0);
}
`;

const AURORA_PHOTO_STUDY_IMAGE = '/backgrounds/aurora-photo-study.png';
const AURORA_DYNAMIC_VIDEO = '/backgrounds/aurora-dynamic.mp4';

export type FluidBackgroundPreset = 'arcAurora' | 'verdantMist' | 'auroraExperiment';

export const FLUID_BACKGROUND_PRESET_OPTIONS: Array<{
  value: FluidBackgroundPreset;
  label: string;
  description: string;
}> = [
  {
    value: 'auroraExperiment',
    label: '极光影片',
    description: '默认背景：实拍极光视频，硬件解码播放，发热与耗电最低。',
  },
  {
    value: 'verdantMist',
    label: '绿雾幕帘',
    description: '实时渲染的流动幕帘效果，资源占用高于视频背景。',
  },
  {
    value: 'arcAurora',
    label: '孤光极幕',
    description: '实时渲染的老极光版本，资源占用高于视频背景。',
  },
];

type FluidBackgroundPresetParts = {
  densityWindow: string;
  layerSetup: string;
  composition: string;
};

const FLUID_BACKGROUND_PRESETS: Record<FluidBackgroundPreset, FluidBackgroundPresetParts> = {
  verdantMist: {
    densityWindow: `
  density *= intensity;
`,
    layerSetup: `
  vec4 layer1 = auroraLayer(p, 0.56, 0.105, 0.82, 0.070, 1.4, 1.00);
  vec4 layer2 = auroraLayer(p + vec2(0.035, 0.055), 0.70, 0.135, 0.58, 0.145, 3.2, 0.62);
  vec4 layer3 = auroraLayer(p + vec2(-0.05, -0.035), 0.40, 0.052, 1.35, 0.055, 5.1, 0.56);
`,
    composition: `
  vec3 aurora = vec3(0.0);
  float density = 0.0;

  aurora += layer2.rgb * 0.72;
  aurora += layer1.rgb * 1.10;
  aurora += layer3.rgb * 0.82;

  density += layer1.a;
  density += layer2.a * 0.65;
  density += layer3.a * 0.55;

  float glow = smoothstep(0.10, 1.05, density);
  aurora += vec3(0.05, 0.32, 0.24) * glow * 0.38;

  float bottomHaze = smoothstep(0.0, 0.56, 1.0 - uv.y) * smoothstep(0.08, 0.58, density);
  aurora += vec3(0.05, 0.24, 0.18) * bottomHaze * 0.20;

  color += aurora * 0.72;
`,
  },
  arcAurora: {
    densityWindow: `
  density *= intensity;
`,
    layerSetup: `
  float highCanopy = auroraBand(p, 0.73, 0.13, 0.62, 0.23, 0.2);
  float mainArc = auroraBand(p, 0.55, 0.12, 0.92, 0.095, 1.5);
  float lowerArc = auroraBand(p, 0.38, 0.045, 1.45, 0.07, 2.4);
  float upperMagenta = auroraBand(p, 0.67, 0.15, 0.72, 0.18, 3.2);

  float curtainsA = curtainTexture(p + vec2(0.02 * sin(t * 0.09), 0.0), 0.7, 14.0, 2.2);
  float curtainsB = curtainTexture(p + vec2(0.08, 0.03), 3.1, 22.0, 2.8);
  float curtainsC = curtainTexture(p + vec2(-0.05, 0.05), 5.2, 32.0, 3.4);
`,
    composition: `
  float shapeMask = smoothstep(0.02, 0.42, highCanopy + mainArc * 1.2 + lowerArc);
  float curtainMask = (curtainsA * 0.34 + curtainsB * 0.2 + curtainsC * 0.12) * shapeMask;

  float detail = fbm(vec2(p.x * 5.6 + t * 0.036, p.y * 2.1 - t * 0.02));
  float folds = pow(ridge(fbm(vec2(p.x * 3.0 - t * 0.018, p.y * 1.4 + t * 0.012))), 1.7);
  float density = highCanopy * 0.42 + mainArc * 1.16 + lowerArc * 0.82 + curtainMask * 0.92;
  density *= mix(0.72, 1.22, detail);
  density += folds * mainArc * 0.42;

  vec3 oxygenGreen = vec3(0.20, 1.25, 0.68);
  vec3 coldCyan = vec3(0.18, 0.98, 1.05);
  vec3 nitrogenPink = vec3(1.10, 0.22, 0.86);
  vec3 violetBlue = vec3(0.35, 0.34, 1.0);

  vec3 aurora = vec3(0.0);
  aurora += oxygenGreen * (mainArc * 1.06 + lowerArc * 0.82 + curtainMask * 0.45);
  aurora += coldCyan * (highCanopy * 0.72 + mainArc * 0.26);
  aurora += nitrogenPink * (upperMagenta * 0.62 + curtainMask * 0.1) * smoothstep(0.45, 0.88, uv.y);
  aurora += violetBlue * highCanopy * 0.34;

  float luminousCore = pow(clamp(mainArc + lowerArc * 0.65, 0.0, 1.0), 2.1);
  aurora += vec3(0.95, 1.0, 0.82) * luminousCore * 0.18;

  float bottomHaze = smoothstep(0.0, 0.5, 1.0 - uv.y) * smoothstep(0.18, 0.62, density);
  aurora += vec3(0.08, 0.4, 0.3) * bottomHaze * 0.14;

  color += aurora * density * 0.78;
`,
  },
  auroraExperiment: {
    densityWindow: `
  density *= intensity;
`,
    layerSetup: `
  vec4 photoAurora = photoStudyAurora(uv);
`,
    composition: `
  vec3 aurora = photoAurora.rgb;
  float breath = 0.78 + 0.22 * sin(u_time * 0.42);

  color += aurora * breath * 0.86;
`,
  },
};

function createFragmentShaderSource(preset: FluidBackgroundPreset) {
  const presetParts = FLUID_BACKGROUND_PRESETS[preset];
  return `
precision highp float;

uniform vec2 u_resolution;
uniform float u_time;
uniform float u_motion;
varying vec2 v_uv;

#define PI 3.14159265359

float hash(vec2 p) {
  p = fract(p * vec2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);
}

float noise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  f = f * f * (3.0 - 2.0 * f);

  float a = hash(i);
  float b = hash(i + vec2(1.0, 0.0));
  float c = hash(i + vec2(0.0, 1.0));
  float d = hash(i + vec2(1.0, 1.0));

  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
  float value = 0.0;
  float amplitude = 0.5;
  mat2 rotate = mat2(0.8, -0.6, 0.6, 0.8);

  for (int i = 0; i < 6; i++) {
    value += amplitude * noise(p);
    p = rotate * p * 2.03 + 17.31;
    amplitude *= 0.5;
  }

  return value;
}

float ridge(float value) {
  return 1.0 - abs(value * 2.0 - 1.0);
}

vec2 curlFlow(vec2 p) {
  float e = 0.018;
  float n1 = fbm(p + vec2(0.0, e));
  float n2 = fbm(p - vec2(0.0, e));
  float n3 = fbm(p + vec2(e, 0.0));
  float n4 = fbm(p - vec2(e, 0.0));
  vec2 flow = vec2(n1 - n2, n4 - n3);
  return normalize(flow + vec2(0.0001));
}

vec2 auroraWarp(vec2 p, float phase) {
  float t = u_time * u_motion;
  vec2 q = p;
  q += curlFlow(q * 1.25 + vec2(phase, t * 0.035)) * 0.045;
  q += curlFlow(q * 3.0 + vec2(t * 0.024, phase * 0.7)) * 0.022;
  q += curlFlow(q * 7.4 - vec2(t * 0.05, phase)) * 0.007;
  return q;
}

float arcCenterY(vec2 p, float baseY, float amplitude, float frequency, float phase) {
  float t = u_time * u_motion;
  float slow = sin((p.x * frequency + phase + t * 0.035) * PI * 2.0);
  float broad = sin((p.x * frequency * 0.38 - phase * 0.8 - t * 0.022) * PI * 2.0);
  float irregular = fbm(vec2(p.x * 1.8 + phase * 2.0, t * 0.025 + p.y * 0.5)) * 2.0 - 1.0;
  return baseY
    + slow * amplitude
    + broad * amplitude * 0.45
    + irregular * amplitude * 0.28;
}

float arcBody(float dist, float thickness) {
  return exp(-pow(dist / thickness, 2.0));
}

float auroraBand(vec2 p, float baseY, float amplitude, float frequency, float thickness, float phase) {
  float t = u_time * u_motion;
  float slowWave = sin((p.x * frequency + phase + t * 0.055) * PI * 2.0);
  float broadWave = sin((p.x * frequency * 0.43 - phase * 0.7 - t * 0.038) * PI * 2.0);
  float warpedX = p.x + fbm(vec2(p.x * 2.1 + t * 0.025, p.y * 1.2 - phase)) * 0.11;
  float fineWave = sin((warpedX * frequency * 2.6 + t * 0.08 + phase) * PI * 2.0);
  float center = baseY + slowWave * amplitude + broadWave * amplitude * 0.52 + fineWave * amplitude * 0.16;
  float falloff = exp(-pow((p.y - center) / thickness, 2.0));
  float topFade = smoothstep(0.02, 0.24, p.y);
  float bottomFade = 1.0 - smoothstep(0.88, 1.05, p.y);
  return falloff * topFade * bottomFade;
}

float curtainTexture(vec2 p, float phase, float scale, float sharpness) {
  float t = u_time * u_motion;
  vec2 warp = vec2(
    fbm(vec2(p.x * 1.4 + phase + t * 0.022, p.y * 0.7)),
    fbm(vec2(p.x * 0.9 - phase, p.y * 1.1 - t * 0.018))
  );
  float columns = fbm(vec2((p.x + warp.x * 0.12) * scale, p.y * 1.2 + t * 0.035 + warp.y * 0.2));
  float strands = pow(ridge(columns), sharpness);
  float verticalFade = smoothstep(0.08, 0.42, p.y) * (1.0 - smoothstep(0.86, 1.03, p.y));
  float breath = 0.74 + 0.26 * sin(t * 0.45 + phase + p.x * 3.0);
  return strands * verticalFade * breath;
}

float curtainRays(vec2 p, float distToArc, float thickness, float phase) {
  float t = u_time * u_motion;
  float columnsA = ridge(fbm(vec2(p.x * 18.0 + phase, p.y * 0.9 + t * 0.035)));
  float columnsB = ridge(fbm(vec2(p.x * 36.0 - t * 0.05, p.y * 1.4 + phase)));
  float rays = pow(columnsA, 2.4) * 0.7 + pow(columnsB, 3.6) * 0.35;
  float belowArc = smoothstep(0.02, thickness * 3.8, -distToArc);
  float verticalFalloff = exp(-pow((distToArc + thickness * 1.8) / (thickness * 5.5), 2.0));
  float travel = 0.5 + 0.5 * sin(p.x * 9.0 - t * 0.9 + phase * 3.0);
  float pulse = mix(0.72, 1.25, pow(travel, 3.0));
  return rays * belowArc * verticalFalloff * pulse;
}

vec4 auroraLayer(
  vec2 p,
  float baseY,
  float amplitude,
  float frequency,
  float thickness,
  float phase,
  float intensity
) {
  vec2 q = auroraWarp(p, phase);
  float center = arcCenterY(q, baseY, amplitude, frequency, phase);
  float distToArc = q.y - center;

  float body = arcBody(distToArc, thickness);
  float softGlow = arcBody(distToArc, thickness * 3.2) * 0.32;
  float rays = curtainRays(q, distToArc, thickness, phase);
  float folds = pow(ridge(fbm(vec2(q.x * 4.0 - u_time * 0.018, q.y * 1.8 + phase))), 1.8);
  float travelingSurge = pow(
    0.5 + 0.5 * sin(q.x * 6.5 - u_time * 0.75 + phase * 5.0),
    4.0
  );

  float density = body * (0.82 + folds * 0.45) + rays * 0.92 + softGlow;
  density *= mix(0.84, 1.35, travelingSurge);
${presetParts.densityWindow}

  vec3 oxygenGreen = vec3(0.16, 1.08, 0.55);
  vec3 coldCyan = vec3(0.12, 0.82, 0.95);
  vec3 nitrogenPink = vec3(1.05, 0.18, 0.78);

  float upperPart = smoothstep(-thickness * 1.0, thickness * 2.5, distToArc);
  float lowerEdge = smoothstep(thickness * 3.5, thickness * 0.2, abs(distToArc + thickness * 2.4));

  vec3 col = vec3(0.0);
  col += oxygenGreen * (body * 1.05 + rays * 0.62);
  col += coldCyan * softGlow * upperPart * 0.8;
  col += nitrogenPink * rays * lowerEdge * 0.25;

  return vec4(col * density, density);
}

vec4 silkRibbonLayer(
  vec2 p,
  float baseY,
  float amplitude,
  float frequency,
  float thickness,
  float phase,
  float intensity
) {
  float t = u_time * u_motion;
  vec2 q = p;
  q += curlFlow(q * 1.55 + vec2(phase, t * 0.12)) * 0.065;
  q += curlFlow(q * 4.2 + vec2(t * 0.18, phase)) * 0.034;

  float broad = sin((q.x * frequency + phase + t * 0.18) * PI * 2.0);
  float fold = sin((q.x * frequency * 2.15 - phase * 0.6 - t * 0.34) * PI * 2.0);
  float flutter = fbm(vec2(q.x * 2.9 + phase * 1.3 + t * 0.16, q.y * 1.2 - t * 0.10)) * 2.0 - 1.0;
  float center = baseY + broad * amplitude + fold * amplitude * 0.22 + flutter * amplitude * 0.24;
  float d = q.y - center;

  float core = exp(-pow(d / thickness, 2.0));
  float halo = exp(-pow(d / (thickness * 2.25), 2.0)) * 0.16;
  float below = smoothstep(0.0, thickness * 4.6, -d);
  float curtainFade = exp(-pow((d + thickness * 3.1) / (thickness * 7.5), 2.0));

  float strandWarp = fbm(vec2(q.x * 9.5 - t * 0.58 + phase, q.y * 1.4 + t * 0.22));
  float fineStrands = sin((q.x + strandWarp * 0.085) * (92.0 + intensity * 22.0) + t * 3.2 + phase * 11.0) * 0.5 + 0.5;
  float broadStrands = ridge(fbm(vec2(q.x * 34.0 + phase * 2.0 - t * 0.58, q.y * 1.35 + t * 0.22)));
  float strands = pow(fineStrands, 5.6) * 0.82 + pow(broadStrands, 2.0) * 0.50;

  float surge = pow(0.5 + 0.5 * sin(q.x * 12.5 - t * 3.3 + phase * 4.0), 3.0);
  float shimmer = 0.9 + 0.24 * sin(t * 9.4 + q.x * 24.0 + phase);
  float curtain = strands * below * curtainFade * mix(0.82, 1.62, surge) * shimmer;
  float density = (core * 1.55 + curtain * 1.42 + halo) * intensity;
  density *= smoothstep(0.07, 0.22, q.y) * (1.0 - smoothstep(0.96, 1.04, q.y));

  vec3 oxygenGreen = vec3(0.12, 1.22, 0.58);
  vec3 iceCyan = vec3(0.16, 0.90, 1.08);
  vec3 violetFringe = vec3(0.80, 0.16, 0.95);
  vec3 whiteCore = vec3(0.82, 1.0, 0.82);

  float upper = smoothstep(-thickness * 1.2, thickness * 2.4, d);
  float lower = smoothstep(thickness * 5.0, thickness * 0.4, abs(d + thickness * 3.3));
  vec3 col = oxygenGreen * (core * 0.94 + curtain * 0.74)
    + iceCyan * (halo * 0.9 + upper * core * 0.18)
    + violetFringe * lower * curtain * 0.18
    + whiteCore * pow(core, 2.2) * 0.18;

  return vec4(col * density, density);
}

vec4 realAuroraRibbon(
  vec2 p,
  float baseY,
  float amplitude,
  float frequency,
  float thickness,
  float phase,
  float intensity
) {
  float t = u_time * u_motion;
  vec2 q = p;

  float slowFlow = fbm(vec2(q.x * 1.05 + t * 0.16 + phase, q.y * 0.48 - t * 0.06)) * 2.0 - 1.0;
  float fastFlow = fbm(vec2(q.x * 2.8 - t * 0.48 + phase * 0.7, q.y * 1.1 + t * 0.24)) * 2.0 - 1.0;
  q.x += slowFlow * 0.034 + fastFlow * 0.008 + sin(t * 0.28 + phase) * 0.018;
  q.y += curlFlow(q * 1.8 + vec2(phase, t * 0.24)).y * 0.006;

  float broad = sin((q.x * frequency + phase + t * 0.36) * PI * 2.0);
  float counter = sin((q.x * frequency * 0.42 - phase * 0.8 - t * 0.22) * PI * 2.0);
  float ripple = sin((q.x * frequency * 2.65 + phase * 1.3 + t * 0.92) * PI * 2.0);
  float center = baseY + broad * amplitude + counter * amplitude * 0.42 + ripple * amplitude * 0.10 + slowFlow * amplitude * 0.12;
  float d = q.y - center;

  float needle = exp(-pow(d / (thickness * 0.62), 2.0));
  float core = exp(-pow(d / thickness, 2.0));
  float sheet = exp(-pow(d / (thickness * 2.9), 2.0));
  float softHalo = exp(-pow(d / (thickness * 7.2), 2.0)) * 0.22;

  float below = 1.0 - smoothstep(-thickness * 0.2, thickness * 0.95, d);
  float tailDepth = clamp(-d / max(thickness, 0.001), 0.0, 11.0);
  float verticalFalloff = exp(-pow((tailDepth - 3.8) / 6.4, 2.0));

  float columnWarp = slowFlow * 0.026 + sin(q.y * 5.4 + t * 1.25 + phase) * 0.004;
  float fineColumns = 0.5 + 0.5 * sin((q.x + columnWarp) * (58.0 + intensity * 12.0) + t * 4.2 + phase * 13.0);
  fineColumns = pow(fineColumns, 3.6);
  float veilColumns = fbm(vec2((q.x + columnWarp) * 14.0 - t * 0.92 + phase, q.y * 1.15 + t * 0.28));
  float strands = mix(0.42, 1.0, fineColumns * 0.38 + veilColumns * 0.62);

  float travelingHotspot = pow(0.5 + 0.5 * sin(q.x * 12.0 - t * 2.8 + phase * 4.6), 3.2);
  float tremble = 0.92 + 0.08 * sin(t * 13.0 + q.x * 34.0 + phase * 5.0);
  float curtain = strands * below * verticalFalloff * mix(0.72, 1.26, travelingHotspot) * tremble;
  float density = (needle * 0.22 + core * 0.92 + sheet * 0.76 + curtain * 0.68 + softHalo * 0.82) * intensity;
  density *= smoothstep(0.09, 0.24, q.y) * (1.0 - smoothstep(0.97, 1.05, q.y));

  vec3 oxygenGreen = vec3(0.10, 1.08, 0.50);
  vec3 glassCyan = vec3(0.12, 0.78, 1.00);
  vec3 violetEdge = vec3(0.74, 0.12, 0.88);
  vec3 whiteHot = vec3(0.76, 0.92, 0.74);

  float upperEdge = smoothstep(-thickness * 0.5, thickness * 2.4, d);
  float lowerEdge = smoothstep(0.8, 3.4, tailDepth) * (1.0 - smoothstep(5.8, 9.6, tailDepth));
  vec3 col = oxygenGreen * (core * 0.74 + sheet * 0.42 + curtain * 0.72)
    + glassCyan * (softHalo * 1.02 + upperEdge * sheet * 0.22)
    + violetEdge * lowerEdge * curtain * 0.13
    + whiteHot * (needle * 0.035 + pow(core, 2.2) * 0.035);

  return vec4(col * density, density);
}

vec4 overheadAuroraLayer(
  vec2 uv,
  float baseDepth,
  float amplitude,
  float frequency,
  float thickness,
  float phase,
  float intensity
) {
  float t = u_time * u_motion;
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);
  vec2 centered = vec2((uv.x - 0.5) * aspect, uv.y);

  float skyMask = smoothstep(0.48, 0.70, uv.y);
  float horizonKill = 1.0 - smoothstep(0.0, 0.52, 0.52 - uv.y);
  float dome = pow(clamp((uv.y - 0.44) / 0.56, 0.0, 1.0), 0.74);
  float perspective = mix(1.55, 0.58, dome);
  vec2 sky = vec2(centered.x * perspective, dome);
  sky.x += (fbm(vec2(sky.x * 1.25 + phase - t * 0.22, sky.y * 1.1 + t * 0.10)) - 0.5) * 0.055;
  sky.y += (fbm(vec2(sky.x * 0.85 + phase, sky.y * 1.4 + t * 0.16)) - 0.5) * 0.025;

  float longWave = sin((sky.x * frequency + phase + t * 0.24) * PI * 2.0);
  float crossWave = sin((sky.x * frequency * 0.38 - phase * 0.7 - t * 0.13) * PI * 2.0);
  float foldWave = sin((sky.x * frequency * 2.1 + phase * 1.2 + t * 0.62) * PI * 2.0);
  float center = baseDepth + longWave * amplitude + crossWave * amplitude * 0.28 + foldWave * amplitude * 0.08;
  float d = sky.y - center;

  float arc = exp(-pow(d / thickness, 2.0));
  float veil = exp(-pow(d / (thickness * 4.8), 2.0)) * 0.26;
  float belowArc = 1.0 - smoothstep(-thickness * 0.25, thickness * 1.15, d);
  float tailDepth = clamp(-d / max(thickness, 0.001), 0.0, 10.0);
  float tailFalloff = exp(-pow((tailDepth - 3.6) / 6.4, 2.0));

  float vanishing = mix(0.42, 1.0, dome);
  float rayX = centered.x / vanishing;
  float rayWarp = fbm(vec2(rayX * 2.8 + phase - t * 0.34, dome * 2.0 + t * 0.20)) * 0.055;
  float fineRays = 0.5 + 0.5 * sin((rayX + rayWarp) * 52.0 + t * 3.3 + phase * 9.0);
  fineRays = pow(fineRays, 3.8);
  float broadRays = fbm(vec2((rayX + rayWarp) * 12.0 - t * 0.58 + phase, dome * 2.0 + t * 0.14));
  float rays = mix(0.18, 0.82, fineRays * 0.42 + broadRays * 0.58);

  float waveFront = pow(0.5 + 0.5 * sin(rayX * 6.2 - t * 2.0 + phase * 4.0), 2.7);
  float curtains = rays * belowArc * tailFalloff * mix(0.52, 1.18, waveFront);
  float topFade = 1.0 - smoothstep(1.00, 1.08, uv.y);
  float density = (arc * 0.88 + veil * 0.78 + curtains * 0.42) * intensity * skyMask * horizonKill * topFade;

  vec3 green = vec3(0.10, 1.06, 0.50);
  vec3 cyan = vec3(0.12, 0.78, 1.00);
  vec3 violet = vec3(0.70, 0.12, 0.86);
  vec3 pale = vec3(0.76, 0.96, 0.75);

  float upper = smoothstep(-thickness * 0.8, thickness * 2.2, d);
  float lower = smoothstep(1.0, 4.6, tailDepth) * (1.0 - smoothstep(7.5, 11.0, tailDepth));
  vec3 col = green * (arc * 0.72 + curtains * 0.52)
    + cyan * (veil * 0.96 + upper * arc * 0.14)
    + violet * lower * curtains * 0.10
    + pale * pow(arc, 2.1) * 0.045;

  return vec4(col * density, density);
}

vec4 zenithAuroraArc(
  vec2 uv,
  float baseY,
  float amplitude,
  float frequency,
  float thickness,
  float phase,
  float intensity
) {
  float t = u_time * u_motion;
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);
  vec2 q = vec2((uv.x - 0.5) * aspect, uv.y);

  float skyOnly = smoothstep(0.52, 0.70, uv.y);
  float topFade = 1.0 - smoothstep(1.0, 1.08, uv.y);
  float perspective = mix(1.18, 0.58, smoothstep(0.52, 1.0, uv.y));
  float x = q.x * perspective;

  float broad = sin((x * frequency + phase + t * 0.18) * PI * 2.0);
  float slow = sin((x * frequency * 0.34 - phase * 0.7 - t * 0.09) * PI * 2.0);
  float flutter = sin((x * frequency * 2.1 + phase * 1.4 + t * 0.58) * PI * 2.0);
  float center = baseY + broad * amplitude + slow * amplitude * 0.34 + flutter * amplitude * 0.07;
  float d = uv.y - center;

  float core = exp(-pow(d / thickness, 2.0));
  float sheet = exp(-pow(d / (thickness * 3.4), 2.0)) * 0.34;
  float below = 1.0 - smoothstep(-thickness * 0.15, thickness * 1.1, d);
  float tailDepth = clamp(-d / max(thickness, 0.001), 0.0, 8.0);
  float tailFade = exp(-pow((tailDepth - 2.7) / 5.0, 2.0));

  float rayX = q.x / mix(0.48, 1.08, smoothstep(0.52, 1.0, uv.y));
  float rayWarp = sin(uv.y * 8.0 + t * 0.9 + phase) * 0.010
    + (fbm(vec2(rayX * 1.5 + phase - t * 0.20, uv.y * 1.5)) - 0.5) * 0.028;
  float fineRays = 0.5 + 0.5 * sin((rayX + rayWarp) * 44.0 + t * 3.0 + phase * 8.0);
  fineRays = pow(fineRays, 3.2);
  float softRays = fbm(vec2((rayX + rayWarp) * 8.0 - t * 0.42 + phase, uv.y * 2.2 + t * 0.12));
  float rays = mix(0.22, 0.86, fineRays * 0.38 + softRays * 0.62);

  float pulse = pow(0.5 + 0.5 * sin(rayX * 5.6 - t * 1.8 + phase * 4.0), 2.4);
  float curtains = rays * below * tailFade * mix(0.58, 1.18, pulse);
  float density = (core * 0.82 + sheet * 0.78 + curtains * 0.34) * intensity * skyOnly * topFade;

  vec3 green = vec3(0.10, 1.02, 0.50);
  vec3 deepGreen = vec3(0.05, 0.42, 0.26);
  vec3 pale = vec3(0.68, 0.90, 0.70);

  float lower = smoothstep(1.0, 3.8, tailDepth) * (1.0 - smoothstep(5.8, 8.0, tailDepth));
  vec3 col = green * (core * 0.72 + sheet * 0.42 + curtains * 0.44)
    + deepGreen * sheet * 0.42
    + pale * pow(core, 2.0) * 0.05
    + green * lower * curtains * 0.06;

  return vec4(col * density, density);
}

vec4 zenithAuroraVeil(vec2 uv, float phase, float intensity) {
  float t = u_time * u_motion;
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);
  vec2 q = vec2((uv.x - 0.5) * aspect, uv.y);

  float sky = smoothstep(0.50, 0.72, uv.y) * (1.0 - smoothstep(1.0, 1.08, uv.y));
  float dome = clamp((uv.y - 0.48) / 0.52, 0.0, 1.0);
  float perspective = mix(1.30, 0.62, pow(dome, 0.72));
  float x = q.x * perspective;

  float flow = fbm(vec2(x * 1.15 + phase - t * 0.18, dome * 1.8 + t * 0.10));
  float overheadWave = sin((x * 0.78 + flow * 0.34 + t * 0.16 + phase) * PI * 2.0);
  float canopy = exp(-pow((dome - (0.70 + overheadWave * 0.13)) / 0.22, 2.0));

  float columnWarp = (flow - 0.5) * 0.09 + sin(dome * 10.0 + t * 0.85 + phase) * 0.012;
  float fine = 0.5 + 0.5 * sin((x + columnWarp) * 64.0 + t * 3.6 + phase * 7.0);
  fine = pow(fine, 4.6);
  float broad = fbm(vec2((x + columnWarp) * 10.0 - t * 0.46 + phase, dome * 2.6 + t * 0.12));
  float rays = mix(0.18, 0.86, fine * 0.34 + broad * 0.66);

  float vertical = smoothstep(0.58, 0.92, dome) + smoothstep(0.12, 0.62, dome) * 0.36;
  float shimmer = 0.86 + 0.14 * sin(t * 7.0 + x * 18.0 + phase);
  float density = canopy * rays * vertical * shimmer * sky * intensity * 0.52;

  vec3 green = vec3(0.08, 0.86, 0.42);
  vec3 deepGreen = vec3(0.04, 0.36, 0.24);
  float topColor = smoothstep(0.74, 1.0, uv.y);
  vec3 col = mix(green, deepGreen, 0.18 + topColor * 0.16);

  return vec4(col * density, density);
}

vec4 photoAuroraCurtain(vec2 uv, float phase, float intensity) {
  float t = u_time * u_motion;
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);
  float horizon = 0.275;
  vec2 p = vec2((uv.x - 0.5) * aspect, uv.y);

  float skyMask = smoothstep(horizon + 0.025, horizon + 0.150, uv.y);
  float topFade = 1.0 - smoothstep(1.00, 1.08, uv.y);
  float height = clamp((uv.y - horizon) / (1.0 - horizon), 0.0, 1.0);

  float drift = fbm(vec2(p.x * 0.80 + phase - t * 0.16, height * 1.2 + t * 0.06)) - 0.5;
  float warpedX = p.x + drift * 0.28 + sin(height * 4.8 + t * 0.22 + phase) * 0.045;
  float broadSheetA = 0.5 + 0.5 * sin(warpedX * 5.2 + height * 1.5 - t * 0.36 + phase);
  float broadSheetB = 0.5 + 0.5 * sin(warpedX * 8.4 - height * 2.1 + t * 0.22 - phase * 0.7);
  float broadSheets = pow(broadSheetA, 1.8) * 0.62 + pow(broadSheetB, 2.2) * 0.34;
  float fineVeins = pow(ridge(fbm(vec2(warpedX * 16.0 - t * 0.42, height * 3.4 + phase))), 2.0) * 0.30;

  float verticalReach = smoothstep(0.04, 0.42, height) * (1.0 - smoothstep(0.92, 1.05, height));
  float heightFade = exp(-pow((height - 0.48) / 0.48, 2.0));
  float curtain = (broadSheets + fineVeins) * verticalReach * heightFade * (0.72 + drift * 0.28);

  float baseWave = horizon + 0.070 + sin((uv.x * 1.15 + phase + t * 0.10) * PI * 2.0) * 0.030
    + sin((uv.x * 2.4 - phase * 0.7 - t * 0.07) * PI * 2.0) * 0.018;
  float baseArc = exp(-pow((uv.y - baseWave) / 0.045, 2.0));
  float baseGlow = exp(-pow((uv.y - (horizon + 0.030)) / 0.090, 2.0));

  float density = (curtain * 0.54 + baseArc * 0.82 + baseGlow * 0.30) * intensity * skyMask * topFade;

  vec3 brightGreen = vec3(0.16, 1.20, 0.50);
  vec3 softGreen = vec3(0.05, 0.54, 0.32);
  vec3 paleCore = vec3(0.74, 1.0, 0.66);
  vec3 col = brightGreen * (curtain * 0.46 + baseArc * 0.70)
    + softGreen * baseGlow * 0.55
    + paleCore * pow(baseArc, 2.0) * 0.08;

  return vec4(col * density, density);
}

float photoStudyBeam(vec2 uv, float anchor, float lean, float curve, float width, float phase) {
  float t = u_time * u_motion;
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);
  float horizon = 0.285;
  float height = clamp((uv.y - horizon) / (1.0 - horizon), 0.0, 1.0);
  float center = anchor
    + lean * height
    + curve * sin((height * 1.6 + phase + t * 0.035) * PI * 2.0)
    + (fbm(vec2(height * 1.4 + phase, t * 0.06)) - 0.5) * 0.045;
  float dist = (uv.x - center) * aspect;
  float spread = width * mix(0.78, 1.52, height);
  float body = exp(-pow(dist / spread, 2.0));
  float strand = ridge(fbm(vec2((dist / max(spread, 0.001)) * 1.8 + phase, height * 5.2 - t * 0.12)));
  float vertical = smoothstep(0.04, 0.22, height) * (1.0 - smoothstep(0.95, 1.06, height));
  float flow = 0.72 + 0.34 * sin(height * 7.0 - t * 0.62 + phase * 4.0);
  return body * mix(0.56, 1.18, pow(strand, 1.7)) * vertical * flow;
}

vec4 photoStudyAurora(vec2 uv) {
  float t = u_time * u_motion;
  float horizon = 0.285;
  float sky = smoothstep(horizon + 0.010, horizon + 0.110, uv.y);
  float topFade = 1.0 - smoothstep(1.0, 1.08, uv.y);

  float arcCenter = horizon + 0.095
    + sin((uv.x * 0.95 + t * 0.030) * PI * 2.0) * 0.032
    + sin((uv.x * 2.2 - t * 0.018 + 1.3) * PI * 2.0) * 0.018;
  float baseArc = exp(-pow((uv.y - arcCenter) / 0.050, 2.0));
  float lowerGlow = exp(-pow((uv.y - (horizon + 0.030)) / 0.105, 2.0));

  float beams = 0.0;
  beams += photoStudyBeam(uv, 0.18, 0.08, 0.050, 0.085, 0.2) * 0.78;
  beams += photoStudyBeam(uv, 0.36, 0.05, 0.070, 0.070, 1.3) * 0.92;
  beams += photoStudyBeam(uv, 0.51, -0.01, 0.050, 0.060, 2.2) * 1.12;
  beams += photoStudyBeam(uv, 0.67, -0.08, 0.075, 0.095, 3.4) * 0.86;
  beams += photoStudyBeam(uv, 0.82, -0.12, 0.050, 0.120, 4.6) * 0.62;

  float overheadMist = fbm(vec2(uv.x * 1.7 - t * 0.045, uv.y * 2.0 + 2.0));
  float canopy = exp(-pow((uv.y - (0.72 + overheadMist * 0.16)) / 0.30, 2.0)) * smoothstep(0.45, 0.95, uv.y);
  float density = (baseArc * 1.12 + lowerGlow * 0.34 + beams * 0.92 + canopy * 0.28) * sky * topFade;

  vec3 brightGreen = vec3(0.14, 1.08, 0.45);
  vec3 deepGreen = vec3(0.035, 0.34, 0.22);
  vec3 pale = vec3(0.72, 0.98, 0.64);
  float core = pow(clamp(baseArc + beams * 0.62, 0.0, 1.2), 2.0);
  vec3 col = brightGreen * (baseArc * 0.78 + beams * 0.66)
    + deepGreen * (lowerGlow * 0.55 + canopy * 0.34)
    + pale * core * 0.10;

  return vec4(col * density, density);
}

float mountainProfile(float x) {
  float line = 0.105;
  line = max(line, 0.255 - abs(x + 0.74) * 0.90);
  line = max(line, 0.215 - abs(x + 0.48) * 1.15);
  line = max(line, 0.150 - abs(x + 0.16) * 0.75);
  line = max(line, 0.155 - abs(x - 0.18) * 0.78);
  line = max(line, 0.230 - abs(x - 0.56) * 1.05);
  line = max(line, 0.285 - abs(x - 0.84) * 0.88);
  line += (fbm(vec2(x * 9.0 + 4.0, 1.7)) - 0.5) * 0.026;
  line += (fbm(vec2(x * 22.0 - 3.0, 4.1)) - 0.5) * 0.012;
  return clamp(line, 0.080, 0.310);
}

vec3 composeAuroraScene(vec2 uv, vec3 color, float auroraDensity) {
  float t = u_time * u_motion;
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);
  float x = (uv.x - 0.5) * aspect;
  float horizon = 0.255;
  float mountains = mountainProfile(x);

  float waterMask = 1.0 - smoothstep(horizon - 0.015, horizon + 0.020, uv.y);
  float waterDepth = clamp((horizon - uv.y) / max(horizon, 0.001), 0.0, 1.0);
  float ripple = sin(uv.y * 90.0 + t * 0.45 + x * 4.0) * 0.006
    + (fbm(vec2(uv.x * 8.0, uv.y * 38.0 - t * 0.18)) - 0.5) * 0.014;
  float reflection = smoothstep(0.0, 0.95, waterDepth) * (1.0 - smoothstep(0.72, 1.0, waterDepth));
  float reflectedColumns = fbm(vec2((uv.x + ripple) * 5.2, uv.y * 18.0 - t * 0.12));
  float verticalStreaks = pow(0.5 + 0.5 * sin((uv.x + ripple) * 72.0 + t * 0.35), 7.0);
  float reflectedGlow = reflection * mix(0.26, 1.0, reflectedColumns * 0.55 + verticalStreaks * 0.45) * 0.70;
  vec3 water = mix(vec3(0.006, 0.020, 0.032), vec3(0.018, 0.080, 0.074), reflection);
  water += vec3(0.03, 0.46, 0.25) * reflectedGlow;
  water += vec3(0.03, 0.22, 0.17) * auroraDensity * reflection * 0.36;
  color = mix(color, water, waterMask * 0.92);

  float mountainMask = smoothstep(mountains + 0.010, mountains - 0.010, uv.y)
    * smoothstep(0.055, 0.22, uv.y);
  float mountainBody = clamp((mountains - uv.y) / max(mountains, 0.001), 0.0, 1.0);
  float ridgeLight = pow(1.0 - abs(fract((x + 0.13) * 5.5) - 0.5) * 2.0, 2.2);
  float snowLine = smoothstep(0.42, 0.94, mountainBody) * smoothstep(0.18, 0.34, mountains);
  float rockTexture = fbm(vec2(x * 12.0 + 2.0, uv.y * 28.0));
  vec3 mountainDark = vec3(0.018, 0.026, 0.030);
  vec3 mountainSnow = vec3(0.62, 0.70, 0.62) * (0.50 + rockTexture * 0.38);
  vec3 mountain = mix(mountainDark, mountainSnow, snowLine * (0.24 + ridgeLight * 0.38));
  mountain += vec3(0.035, 0.16, 0.10) * smoothstep(0.14, 0.34, mountains) * 0.38;
  mountain *= 0.72 + mountainBody * 0.36;
  color = mix(color, mountain, mountainMask);

  float shore = exp(-pow((uv.y - horizon) / 0.010, 2.0));
  color += vec3(0.05, 0.28, 0.17) * shore * 0.28;

  return color;
}

vec3 tonemap(vec3 color) {
  color = max(color, vec3(0.0));
  color = 1.0 - exp(-color * 1.12);
  return pow(color, vec3(0.86));
}

void main() {
  vec2 uv = v_uv;
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);
  vec2 p = uv;
  p.x = (p.x - 0.5) * aspect + 0.5;

  float t = u_time * u_motion;

  vec3 skyTop = vec3(0.012, 0.035, 0.095);
  vec3 skyMid = vec3(0.008, 0.018, 0.043);
  vec3 skyLow = vec3(0.002, 0.006, 0.015);
  vec3 color = mix(skyLow, skyMid, smoothstep(0.0, 0.62, uv.y));
  color = mix(color, skyTop, smoothstep(0.52, 1.0, uv.y));

  float nightGrain = fbm(uv * vec2(7.0, 4.0) + vec2(0.0, t * 0.01));
  color += vec3(0.006, 0.012, 0.028) * nightGrain;

  vec2 starCell = floor(uv * vec2(170.0, 96.0));
  vec2 starLocal = fract(uv * vec2(170.0, 96.0)) - 0.5;
  float starSeed = hash(starCell);
  float starMask = step(0.986, starSeed);
  float starShape = exp(-dot(starLocal, starLocal) * mix(36.0, 190.0, hash(starCell + 2.3)));
  float starTwinkle = 0.65 + 0.35 * sin(t * 0.8 + starSeed * 42.0);
  color += vec3(0.62, 0.78, 1.0) * starMask * starShape * starTwinkle * 0.55;

${presetParts.layerSetup}
${presetParts.composition}

  float airglow = exp(-pow((uv.y - 0.5) / 0.42, 2.0)) * fbm(vec2(uv.x * 2.0 + t * 0.01, uv.y * 1.5));
  color += vec3(0.02, 0.11, 0.09) * airglow * 0.14;

  float vignette = smoothstep(0.96, 0.24, distance(uv, vec2(0.5, 0.5)));
  color *= mix(0.42, 1.0, vignette);
  color *= 1.0 - smoothstep(0.0, 0.18, 1.0 - uv.y) * 0.36;

  gl_FragColor = vec4(tonemap(color), 1.0);
}
`;
}

function createShader(gl: WebGLRenderingContext, type: number, source: string) {
  const shader = gl.createShader(type);
  if (!shader) return null;

  gl.shaderSource(shader, source);
  gl.compileShader(shader);

  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    console.error(gl.getShaderInfoLog(shader));
    gl.deleteShader(shader);
    return null;
  }

  return shader;
}

function createProgram(gl: WebGLRenderingContext, fragmentSource: string) {
  const vertexShader = createShader(gl, gl.VERTEX_SHADER, vertexShaderSource);
  const fragmentShader = createShader(gl, gl.FRAGMENT_SHADER, fragmentSource);
  if (!vertexShader || !fragmentShader) return null;

  const program = gl.createProgram();
  if (!program) return null;

  gl.attachShader(program, vertexShader);
  gl.attachShader(program, fragmentShader);
  gl.linkProgram(program);

  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
    console.error(gl.getProgramInfoLog(program));
    gl.deleteShader(vertexShader);
    gl.deleteShader(fragmentShader);
    gl.deleteProgram(program);
    return null;
  }

  gl.deleteShader(vertexShader);
  gl.deleteShader(fragmentShader);
  return program;
}

interface FluidBackgroundProps {
  preset?: FluidBackgroundPreset;
}

// The shader presets are decorative: render them at a reduced internal
// resolution and a capped frame rate so they stop competing with gameplay
// for GPU time and battery. The soft aurora content hides the upscale.
const SHADER_RESOLUTION_SCALE = 0.5;
const SHADER_FRAME_INTERVAL_MS = 1000 / 30;

export const FluidBackground: React.FC<FluidBackgroundProps> = ({
  preset = 'auroraExperiment',
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const frameRef = useRef<number | null>(null);
  const isAuroraVideoPreset = preset === 'auroraExperiment';
  const fragmentShaderSource = isAuroraVideoPreset ? '' : createFragmentShaderSource(preset);

  useEffect(() => {
    if (isAuroraVideoPreset) return;

    const canvas = canvasRef.current;
    if (!canvas) return;

    const gl = canvas.getContext('webgl', {
      alpha: false,
      antialias: false,
      depth: false,
      powerPreference: 'low-power',
      premultipliedAlpha: false,
      preserveDrawingBuffer: false,
      stencil: false,
    });
    if (!gl) return;

    const program = createProgram(gl, fragmentShaderSource);
    if (!program) return;

    const positionBuffer = gl.createBuffer();
    if (!positionBuffer) {
      gl.deleteProgram(program);
      return;
    }

    const positionLocation = gl.getAttribLocation(program, 'a_position');
    const resolutionLocation = gl.getUniformLocation(program, 'u_resolution');
    const timeLocation = gl.getUniformLocation(program, 'u_time');
    const motionLocation = gl.getUniformLocation(program, 'u_motion');
    const reduceMotionQuery = window.matchMedia('(prefers-reduced-motion: reduce)');

    gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
    gl.bufferData(
      gl.ARRAY_BUFFER,
      new Float32Array([-1, -1, 3, -1, -1, 3]),
      gl.STATIC_DRAW
    );

    let width = 0;
    let height = 0;
    let start = performance.now();
    let lastDrawAt = -Infinity;
    let staticFrameDrawn = false;

    const resize = () => {
      width = window.innerWidth;
      height = window.innerHeight;
      // Ignore devicePixelRatio on purpose: a full-DPR aurora quadruples the
      // fragment work on retina screens for no visible gain on a blurred sky.
      canvas.width = Math.max(1, Math.round(width * SHADER_RESOLUTION_SCALE));
      canvas.height = Math.max(1, Math.round(height * SHADER_RESOLUTION_SCALE));
      canvas.style.width = `${width}px`;
      canvas.style.height = `${height}px`;
      gl.viewport(0, 0, canvas.width, canvas.height);
      staticFrameDrawn = false;
    };

    const handleMotionPreferenceChange = () => {
      staticFrameDrawn = false;
    };

    const render = (timestamp: number) => {
      frameRef.current = window.requestAnimationFrame(render);

      // A hidden page never needs a repaint; rAF throttling alone still burns
      // full frames on some browsers when the window is merely occluded.
      if (document.visibilityState === 'hidden') return;

      const reduceMotion = reduceMotionQuery.matches;
      if (reduceMotion && staticFrameDrawn) return;
      if (!reduceMotion && timestamp - lastDrawAt < SHADER_FRAME_INTERVAL_MS) return;

      const elapsed = (timestamp - start) / 1000;
      gl.useProgram(program);
      gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
      gl.enableVertexAttribArray(positionLocation);
      gl.vertexAttribPointer(positionLocation, 2, gl.FLOAT, false, 0, 0);
      gl.uniform2f(resolutionLocation, canvas.width, canvas.height);
      gl.uniform1f(timeLocation, elapsed);
      gl.uniform1f(motionLocation, reduceMotion ? 0 : 1);
      gl.drawArrays(gl.TRIANGLES, 0, 3);

      lastDrawAt = timestamp;
      staticFrameDrawn = reduceMotion;
    };

    resize();
    frameRef.current = window.requestAnimationFrame(render);
    window.addEventListener('resize', resize);
    reduceMotionQuery.addEventListener('change', handleMotionPreferenceChange);

    return () => {
      if (frameRef.current !== null) {
        window.cancelAnimationFrame(frameRef.current);
      }
      window.removeEventListener('resize', resize);
      reduceMotionQuery.removeEventListener('change', handleMotionPreferenceChange);
      gl.deleteBuffer(positionBuffer);
      gl.deleteProgram(program);
    };
  }, [fragmentShaderSource, isAuroraVideoPreset]);

  return (
    <div className="fixed inset-0 -z-10 overflow-hidden bg-[#010205]">
      {isAuroraVideoPreset && (
        <img
          src={AURORA_PHOTO_STUDY_IMAGE}
          alt=""
          aria-hidden="true"
          draggable={false}
          className="absolute inset-0 h-full w-full object-cover"
          decoding="async"
        />
      )}
      {isAuroraVideoPreset && (
        <video
          className="absolute inset-0 h-full w-full object-cover motion-reduce:hidden"
          poster={AURORA_PHOTO_STUDY_IMAGE}
          autoPlay
          muted
          loop
          playsInline
          preload="auto"
          aria-hidden="true"
          disablePictureInPicture
          controlsList="nodownload nofullscreen noremoteplayback"
        >
          <source src={AURORA_DYNAMIC_VIDEO} type="video/mp4" />
        </video>
      )}
      {!isAuroraVideoPreset && (
        <canvas ref={canvasRef} className="block h-full w-full" aria-hidden="true" />
      )}
      {isAuroraVideoPreset && (
        <>
          <div className="pointer-events-none absolute inset-0 bg-[radial-gradient(ellipse_at_center,rgba(1,6,14,0.03)_0%,rgba(1,6,14,0.12)_54%,rgba(0,0,0,0.36)_100%)]" />
          <div className="pointer-events-none absolute inset-0 bg-[linear-gradient(90deg,rgba(0,0,0,0.20)_0%,rgba(0,0,0,0.02)_28%,rgba(0,0,0,0.02)_72%,rgba(0,0,0,0.20)_100%)]" />
        </>
      )}
      <div className="pointer-events-none absolute inset-0 bg-[linear-gradient(180deg,rgba(0,0,0,0)_0%,rgba(0,0,0,0.08)_58%,rgba(0,0,0,0.38)_100%)]" />
    </div>
  );
};
