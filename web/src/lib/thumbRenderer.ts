import { buildShaderUniforms, FRAGMENT_SHADER, VERTEX_SHADER } from "./shader";
import type { RecipeSettings } from "../types/recipe";

const thumbCache = new Map<string, string>();
const inFlight = new Map<string, Promise<string>>();
let sharedCanvas: HTMLCanvasElement | null = null;
let sharedGl: WebGLRenderingContext | null = null;
let sharedProgram: WebGLProgram | null = null;
let sharedTexture: WebGLTexture | null = null;
let sharedUniforms: Record<string, WebGLUniformLocation | null> | null = null;

function ensureGl(): boolean {
  if (sharedGl && sharedProgram && sharedTexture && !sharedGl.isContextLost()) {
    return true;
  }
  sharedCanvas = document.createElement("canvas");
  const gl = sharedCanvas.getContext("webgl", { preserveDrawingBuffer: true });
  if (!gl) return false;

  const compile = (type: number, src: string) => {
    const s = gl.createShader(type);
    if (!s) return null;
    gl.shaderSource(s, src);
    gl.compileShader(s);
    if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) {
      gl.deleteShader(s);
      return null;
    }
    return s;
  };

  const vs = compile(gl.VERTEX_SHADER, VERTEX_SHADER);
  const fs = compile(gl.FRAGMENT_SHADER, FRAGMENT_SHADER);
  if (!vs || !fs) return false;

  const program = gl.createProgram()!;
  gl.attachShader(program, vs);
  gl.attachShader(program, fs);
  gl.linkProgram(program);
  gl.deleteShader(vs);
  gl.deleteShader(fs);
  gl.useProgram(program);

  const verts = new Float32Array([
    -1, -1, 0, 1,
     1, -1, 1, 1,
    -1,  1, 0, 0,
     1,  1, 1, 0,
  ]);
  const buf = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, buf);
  gl.bufferData(gl.ARRAY_BUFFER, verts, gl.STATIC_DRAW);

  const aPos = gl.getAttribLocation(program, "aPosition");
  const aTex = gl.getAttribLocation(program, "aTexCoord");
  gl.enableVertexAttribArray(aPos);
  gl.vertexAttribPointer(aPos, 2, gl.FLOAT, false, 16, 0);
  gl.enableVertexAttribArray(aTex);
  gl.vertexAttribPointer(aTex, 2, gl.FLOAT, false, 16, 8);

  const texture = gl.createTexture()!;
  gl.bindTexture(gl.TEXTURE_2D, texture);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);

  sharedGl = gl;
  sharedProgram = program;
  sharedTexture = texture;
  sharedUniforms = {
    uTexture: gl.getUniformLocation(program, "uTexture"),
    uBypass: gl.getUniformLocation(program, "uBypass"),
    uSplitMode: gl.getUniformLocation(program, "uSplitMode"),
    uSplitPos: gl.getUniformLocation(program, "uSplitPos"),
    uIsMono: gl.getUniformLocation(program, "uIsMono"),
    uSaturation: gl.getUniformLocation(program, "uSaturation"),
    uContrast: gl.getUniformLocation(program, "uContrast"),
    uWbGain: gl.getUniformLocation(program, "uWbGain"),
    uHighlight: gl.getUniformLocation(program, "uHighlight"),
    uShadow: gl.getUniformLocation(program, "uShadow"),
    uClarity: gl.getUniformLocation(program, "uClarity"),
    uColorChrome: gl.getUniformLocation(program, "uColorChrome"),
    uColorChromeBlue: gl.getUniformLocation(program, "uColorChromeBlue"),
    uGrainAmount: gl.getUniformLocation(program, "uGrainAmount"),
    uGrainScale: gl.getUniformLocation(program, "uGrainScale"),
    uMonoShift: gl.getUniformLocation(program, "uMonoShift"),
    uMonoWeights: gl.getUniformLocation(program, "uMonoWeights"),
  };
  return true;
}

const queue: Array<() => void> = [];
let running = false;

function scheduleNext() {
  if (queue.length === 0) {
    running = false;
    return;
  }
  setTimeout(() => {
    const next = queue.shift();
    if (!next) {
      running = false;
      return;
    }
    next();
  }, 4);
}

function pumpQueue() {
  if (running) return;
  const next = queue.shift();
  if (!next) return;
  running = true;
  next();
}

export function getCachedThumbnail(
  imageUrl: string,
  simulation: string,
  settings: RecipeSettings,
  splitMode = true
): string | undefined {
  const key = `${imageUrl}|${simulation}|${JSON.stringify(settings)}|${splitMode}`;
  return thumbCache.get(key);
}

export function renderRecipeThumbnail(
  imageUrl: string,
  simulation: string,
  settings: RecipeSettings,
  splitMode = true
): Promise<string> {
  const key = `${imageUrl}|${simulation}|${JSON.stringify(settings)}|${splitMode}`;
  const cached = thumbCache.get(key);
  if (cached) return Promise.resolve(cached);
  const existing = inFlight.get(key);
  if (existing) return existing;

  const promise = new Promise<string>((resolve) => {
    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onload = () => {
      queue.push(() => {
        try {
          if (!ensureGl() || !sharedCanvas || !sharedGl || !sharedProgram || !sharedTexture || !sharedUniforms) {
            resolve(imageUrl);
            scheduleNext();
            return;
          }
          const maxDim = 540;
          const scale = Math.min(1, maxDim / Math.max(img.width, img.height));
          const w = Math.max(1, Math.round(img.width * scale));
          const h = Math.max(1, Math.round(img.height * scale));
          sharedCanvas.width = w;
          sharedCanvas.height = h;

          const gl = sharedGl;
          const program = sharedProgram;
          const locs = sharedUniforms;
          gl.viewport(0, 0, w, h);
          gl.useProgram(program);
          gl.activeTexture(gl.TEXTURE0);
          gl.bindTexture(gl.TEXTURE_2D, sharedTexture);
          gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img);

          const u = buildShaderUniforms(simulation, settings);
          gl.uniform1i(locs.uTexture, 0);
          gl.uniform1i(locs.uBypass, 0);
          gl.uniform1i(locs.uSplitMode, splitMode ? 1 : 0);
          gl.uniform1f(locs.uSplitPos, 0.5);
          gl.uniform1i(locs.uIsMono, u.isMono);
          gl.uniform1f(locs.uSaturation, u.saturation);
          gl.uniform1f(locs.uContrast, u.contrast);
          gl.uniform3fv(locs.uWbGain, u.wbGain);
          gl.uniform1f(locs.uHighlight, u.highlight);
          gl.uniform1f(locs.uShadow, u.shadow);
          gl.uniform1f(locs.uClarity, u.clarity);
          gl.uniform1f(locs.uColorChrome, u.colorChrome);
          gl.uniform1f(locs.uColorChromeBlue, u.colorChromeBlue);
          gl.uniform1f(locs.uGrainAmount, u.grainAmount);
          gl.uniform1f(locs.uGrainScale, u.grainScale);
          gl.uniform2fv(locs.uMonoShift, u.monoShift);
          gl.uniform3fv(locs.uMonoWeights, u.monoWeights);

          gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);

          sharedCanvas.toBlob(
            (blob) => {
              if (!blob) {
                resolve(imageUrl);
                scheduleNext();
                return;
              }
              const objUrl = URL.createObjectURL(blob);
              if (thumbCache.size >= 250) {
                const firstKey = thumbCache.keys().next().value;
                if (firstKey) {
                  const oldUrl = thumbCache.get(firstKey);
                  if (oldUrl && oldUrl.startsWith("blob:")) URL.revokeObjectURL(oldUrl);
                  thumbCache.delete(firstKey);
                }
              }
              thumbCache.set(key, objUrl);
              resolve(objUrl);
              scheduleNext();
            },
            "image/jpeg",
            0.90
          );
        } catch {
          resolve(imageUrl);
          scheduleNext();
        }
      });
      pumpQueue();
    };
    img.onerror = () => resolve(imageUrl);
    img.src = imageUrl;
  }).finally(() => {
    inFlight.delete(key);
  });

  inFlight.set(key, promise);
  return promise;
}
