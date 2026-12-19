import React, { useCallback, useEffect, useRef, useState } from "react";
import { buildShaderUniforms, FRAGMENT_SHADER, VERTEX_SHADER } from "../lib/shader";
import type { RecipeSettings } from "../types/recipe";

interface Props {
  imageUrl: string;
  simulation: string;
  settings: RecipeSettings;
  splitMode?: boolean;
  initialSplit?: number;
  interactiveSplit?: boolean;
  bypass?: boolean;
  className?: string;
}

type UniformLocations = {
  uTexture: WebGLUniformLocation | null;
  uBypass: WebGLUniformLocation | null;
  uSplitMode: WebGLUniformLocation | null;
  uSplitPos: WebGLUniformLocation | null;
  uIsMono: WebGLUniformLocation | null;
  uSaturation: WebGLUniformLocation | null;
  uContrast: WebGLUniformLocation | null;
  uWbGain: WebGLUniformLocation | null;
  uHighlight: WebGLUniformLocation | null;
  uShadow: WebGLUniformLocation | null;
  uClarity: WebGLUniformLocation | null;
  uColorChrome: WebGLUniformLocation | null;
  uColorChromeBlue: WebGLUniformLocation | null;
  uGrainAmount: WebGLUniformLocation | null;
  uGrainScale: WebGLUniformLocation | null;
  uMonoShift: WebGLUniformLocation | null;
  uMonoWeights: WebGLUniformLocation | null;
};

function compileShader(gl: WebGLRenderingContext, type: number, src: string): WebGLShader | null {
  const s = gl.createShader(type);
  if (!s) return null;
  gl.shaderSource(s, src);
  gl.compileShader(s);
  if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) {
    gl.deleteShader(s);
    return null;
  }
  return s;
}

export const FujiShaderPreview: React.FC<Props> = ({
  imageUrl,
  simulation,
  settings,
  splitMode = true,
  initialSplit = 0.5,
  interactiveSplit = false,
  bypass = false,
  className = "",
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const rafRef = useRef<number>(0);
  const glRef = useRef<{
    gl: WebGLRenderingContext;
    program: WebGLProgram;
    texture: WebGLTexture;
    uniforms: UniformLocations;
    loadedSrc: string;
  } | null>(null);
  const [splitPos, setSplitPos] = useState(initialSplit);
  const [textureReady, setTextureReady] = useState(false);

  const latestParams = useRef({ simulation, settings, splitMode, splitPos, bypass });
  latestParams.current = { simulation, settings, splitMode, splitPos, bypass };

  const scheduleDraw = useCallback(() => {
    if (rafRef.current) cancelAnimationFrame(rafRef.current);
    rafRef.current = requestAnimationFrame(() => {
      rafRef.current = 0;
      const ctx = glRef.current;
      const canvas = canvasRef.current;
      if (!ctx || !canvas || ctx.gl.isContextLost()) return;
      const { gl, program, texture, uniforms } = ctx;
      const p = latestParams.current;

      gl.viewport(0, 0, canvas.width, canvas.height);
      gl.useProgram(program);
      gl.activeTexture(gl.TEXTURE0);
      gl.bindTexture(gl.TEXTURE_2D, texture);

      const u = buildShaderUniforms(p.simulation, p.settings);
      const rect = canvas.getBoundingClientRect();
      const imgAspect = canvas.width / Math.max(1, canvas.height);
      const boxAspect = rect.width > 0 && rect.height > 0 ? rect.width / rect.height : imgAspect;
      const visFracX = imgAspect > boxAspect ? boxAspect / imgAspect : 1;
      const texSplitX = 0.5 + (p.splitPos - 0.5) * visFracX;

      gl.uniform1i(uniforms.uTexture, 0);
      gl.uniform1i(uniforms.uBypass, p.bypass ? 1 : 0);
      gl.uniform1i(uniforms.uSplitMode, p.splitMode && !p.bypass ? 1 : 0);
      gl.uniform1f(uniforms.uSplitPos, texSplitX);
      gl.uniform1i(uniforms.uIsMono, u.isMono);
      gl.uniform1f(uniforms.uSaturation, u.saturation);
      gl.uniform1f(uniforms.uContrast, u.contrast);
      gl.uniform3fv(uniforms.uWbGain, u.wbGain);
      gl.uniform1f(uniforms.uHighlight, u.highlight);
      gl.uniform1f(uniforms.uShadow, u.shadow);
      gl.uniform1f(uniforms.uClarity, u.clarity);
      gl.uniform1f(uniforms.uColorChrome, u.colorChrome);
      gl.uniform1f(uniforms.uColorChromeBlue, u.colorChromeBlue);
      gl.uniform1f(uniforms.uGrainAmount, u.grainAmount);
      gl.uniform1f(uniforms.uGrainScale, u.grainScale);
      gl.uniform2fv(uniforms.uMonoShift, u.monoShift);
      gl.uniform3fv(uniforms.uMonoWeights, u.monoWeights);

      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    });
  }, []);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const gl = canvas.getContext("webgl", { preserveDrawingBuffer: false });
    if (!gl) return;

    const vs = compileShader(gl, gl.VERTEX_SHADER, VERTEX_SHADER);
    const fs = compileShader(gl, gl.FRAGMENT_SHADER, FRAGMENT_SHADER);
    if (!vs || !fs) return;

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

    const uniforms: UniformLocations = {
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

    glRef.current = { gl, program, texture, uniforms, loadedSrc: "" };

    const onContextLost = (e: Event) => {
      e.preventDefault();
    };
    const onContextRestored = () => {
      scheduleDraw();
    };
    canvas.addEventListener("webglcontextlost", onContextLost);
    canvas.addEventListener("webglcontextrestored", onContextRestored);

    const ro = typeof ResizeObserver !== "undefined" ? new ResizeObserver(() => scheduleDraw()) : null;
    ro?.observe(canvas);

    return () => {
      if (rafRef.current) cancelAnimationFrame(rafRef.current);
      ro?.disconnect();
      canvas.removeEventListener("webglcontextlost", onContextLost);
      canvas.removeEventListener("webglcontextrestored", onContextRestored);
      gl.deleteBuffer(buf);
      gl.deleteTexture(texture);
      gl.deleteProgram(program);
      glRef.current = null;
    };
  }, [scheduleDraw]);

  useEffect(() => {
    const ctx = glRef.current;
    const canvas = canvasRef.current;
    if (!ctx || !canvas || !imageUrl) return;
    if (ctx.loadedSrc === imageUrl) {
      scheduleDraw();
      return;
    }

    let cancelled = false;
    setTextureReady(false);
    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onload = () => {
      if (cancelled || !glRef.current || !canvasRef.current) return;
      const maxDim = 1400;
      const scale = Math.min(1, maxDim / Math.max(img.width, img.height));
      const w = Math.max(1, Math.round(img.width * scale));
      const h = Math.max(1, Math.round(img.height * scale));
      canvasRef.current.width = w;
      canvasRef.current.height = h;

      const { gl, texture } = glRef.current;
      gl.bindTexture(gl.TEXTURE_2D, texture);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img);
      glRef.current.loadedSrc = imageUrl;
      setTextureReady(true);
      scheduleDraw();
    };
    img.onerror = () => {
      if (!cancelled) setTextureReady(false);
    };
    img.src = imageUrl;
    return () => {
      cancelled = true;
    };
  }, [imageUrl, scheduleDraw]);

  useEffect(() => {
    if (textureReady) scheduleDraw();
  }, [textureReady, simulation, settings, splitMode, splitPos, bypass, scheduleDraw]);

  const isDraggingRef = useRef(false);

  const handlePointer = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!interactiveSplit || !splitMode || bypass) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const x = Math.max(0.05, Math.min(0.95, (e.clientX - rect.left) / rect.width));
    setSplitPos(x);
  };

  return (
    <div
      className={`preview-stage ${interactiveSplit && splitMode && !bypass ? "interactive-split" : ""} ${className}`}
      onPointerDown={(e) => {
        if (interactiveSplit) {
          isDraggingRef.current = true;
          e.currentTarget.setPointerCapture(e.pointerId);
          handlePointer(e);
        }
      }}
      onPointerMove={(e) => {
        if (interactiveSplit && isDraggingRef.current) handlePointer(e);
      }}
      onPointerUp={() => {
        isDraggingRef.current = false;
      }}
      onPointerCancel={() => {
        isDraggingRef.current = false;
      }}
    >
      {!textureReady && (
        <img src={imageUrl} alt="" className="preview-canvas" />
      )}
      <canvas
        ref={canvasRef}
        className="preview-canvas"
        style={{ opacity: textureReady ? 1 : 0 }}
      />
      {splitMode && !bypass && (
        <div className="split-divider" style={{ left: `${splitPos * 100}%` }}>
          {interactiveSplit && <div className="split-handle">↔</div>}
        </div>
      )}
      {splitMode && !bypass && (
        <>
          <span className="preview-badge left">До</span>
          <span className="preview-badge right">После</span>
        </>
      )}
    </div>
  );
};
