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

  float highCanopy = auroraBand(p, 0.73, 0.13, 0.62, 0.23, 0.2);
  float mainArc = auroraBand(p, 0.55, 0.12, 0.92, 0.095, 1.5);
  float lowerArc = auroraBand(p, 0.38, 0.045, 1.45, 0.07, 2.4);
  float upperMagenta = auroraBand(p, 0.67, 0.15, 0.72, 0.18, 3.2);

  float curtainsA = curtainTexture(p + vec2(0.02 * sin(t * 0.09), 0.0), 0.7, 14.0, 2.2);
  float curtainsB = curtainTexture(p + vec2(0.08, 0.03), 3.1, 22.0, 2.8);
  float curtainsC = curtainTexture(p + vec2(-0.05, 0.05), 5.2, 32.0, 3.4);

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
