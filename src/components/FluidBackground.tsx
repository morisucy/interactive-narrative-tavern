import React, { useEffect, useRef } from 'react';

const vertexShaderSource = `
attribute vec2 a_position;
varying vec2 v_uv;

void main() {
  v_uv = a_position * 0.5 + 0.5;
  gl_Position = vec4(a_position, 0.0, 1.0);
}
`;

const fragmentShaderSource = `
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
  density *= intensity;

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

vec3 tonemap(vec3 color) {
  color = max(color, vec3(0.0));
  color = 1.0 - exp(-color);
  return pow(color, vec3(0.92));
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

  vec4 layer1 = auroraLayer(p, 0.56, 0.105, 0.82, 0.070, 1.4, 1.00);
  vec4 layer2 = auroraLayer(p + vec2(0.035, 0.055), 0.70, 0.135, 0.58, 0.145, 3.2, 0.62);
  vec4 layer3 = auroraLayer(p + vec2(-0.05, -0.035), 0.40, 0.052, 1.35, 0.055, 5.1, 0.56);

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

  float airglow = exp(-pow((uv.y - 0.5) / 0.42, 2.0)) * fbm(vec2(uv.x * 2.0 + t * 0.01, uv.y * 1.5));
  color += vec3(0.02, 0.11, 0.09) * airglow * 0.14;

  float vignette = smoothstep(0.96, 0.24, distance(uv, vec2(0.5, 0.5)));
  color *= mix(0.42, 1.0, vignette);
  color *= 1.0 - smoothstep(0.0, 0.18, 1.0 - uv.y) * 0.36;

  gl_FragColor = vec4(tonemap(color), 1.0);
}
`;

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

function createProgram(gl: WebGLRenderingContext) {
  const vertexShader = createShader(gl, gl.VERTEX_SHADER, vertexShaderSource);
  const fragmentShader = createShader(gl, gl.FRAGMENT_SHADER, fragmentShaderSource);
  if (!vertexShader || !fragmentShader) return null;

  const program = gl.createProgram();
  if (!program) return null;

  gl.attachShader(program, vertexShader);
  gl.attachShader(program, fragmentShader);
  gl.linkProgram(program);

  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
    console.error(gl.getProgramInfoLog(program));
    gl.deleteProgram(program);
    return null;
  }

  return program;
}

export const FluidBackground: React.FC = () => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const frameRef = useRef<number | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;

    const gl = canvas.getContext('webgl', {
      alpha: false,
      antialias: false,
      depth: false,
      premultipliedAlpha: false,
      preserveDrawingBuffer: false,
      stencil: false,
    });
    if (!gl) return;

    const program = createProgram(gl);
    if (!program) return;

    const positionBuffer = gl.createBuffer();
    if (!positionBuffer) return;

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

    const resize = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      width = window.innerWidth;
      height = window.innerHeight;
      canvas.width = Math.max(1, Math.round(width * dpr));
      canvas.height = Math.max(1, Math.round(height * dpr));
      canvas.style.width = `${width}px`;
      canvas.style.height = `${height}px`;
      gl.viewport(0, 0, canvas.width, canvas.height);
    };

    const render = (timestamp: number) => {
      const elapsed = (timestamp - start) / 1000;
      const isPageHidden = document.visibilityState === 'hidden';

      gl.useProgram(program);
      gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
      gl.enableVertexAttribArray(positionLocation);
      gl.vertexAttribPointer(positionLocation, 2, gl.FLOAT, false, 0, 0);
      gl.uniform2f(resolutionLocation, canvas.width, canvas.height);
      gl.uniform1f(timeLocation, elapsed);
      gl.uniform1f(motionLocation, reduceMotionQuery.matches || isPageHidden ? 0 : 1);
      gl.drawArrays(gl.TRIANGLES, 0, 3);

      frameRef.current = window.requestAnimationFrame(render);
    };

    resize();
    frameRef.current = window.requestAnimationFrame(render);
    window.addEventListener('resize', resize);

    return () => {
      if (frameRef.current !== null) {
        window.cancelAnimationFrame(frameRef.current);
      }
      window.removeEventListener('resize', resize);
      gl.deleteBuffer(positionBuffer);
      gl.deleteProgram(program);
    };
  }, []);

  return (
    <div className="fixed inset-0 -z-10 overflow-hidden bg-[#010205]">
      <canvas ref={canvasRef} className="block h-full w-full" aria-hidden="true" />
      <div className="pointer-events-none absolute inset-0 bg-[linear-gradient(180deg,rgba(0,0,0,0)_0%,rgba(0,0,0,0.08)_58%,rgba(0,0,0,0.38)_100%)]" />
    </div>
  );
};
