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
  const glRef = useRef<{
    gl: WebGLRenderingContext;
    program: WebGLProgram;
    texture: WebGLTexture;
    loadedSrc: string;
  } | null>(null);
  const [splitPos, setSplitPos] = useState(initialSplit);
  const [textureReady, setTextureReady] = useState(false);

  const drawFrame = useCallback(() => {
    const ctx = glRef.current;
    const canvas = canvasRef.current;
    if (!ctx || !canvas || ctx.gl.isContextLost()) return;
    const { gl, program, texture } = ctx;

    gl.viewport(0, 0, canvas.width, canvas.height);
    gl.useProgram(program);
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(gl.TEXTURE_2D, texture);

    const u = buildShaderUniforms(simulation, settings);
    gl.uniform1i(gl.getUniformLocation(program, "uTexture"), 0);
    gl.uniform1i(gl.getUniformLocation(program, "uBypass"), bypass ? 1 : 0);
    gl.uniform1i(gl.getUniformLocation(program, "uSplitMode"), splitMode && !bypass ? 1 : 0);
    gl.uniform1f(gl.getUniformLocation(program, "uSplitPos"), splitPos);
    gl.uniform1i(gl.getUniformLocation(program, "uIsMono"), u.isMono);
    gl.uniform1f(gl.getUniformLocation(program, "uSaturation"), u.saturation);
    gl.uniform1f(gl.getUniformLocation(program, "uContrast"), u.contrast);
    gl.uniform3fv(gl.getUniformLocation(program, "uWbGain"), u.wbGain);
    gl.uniform1f(gl.getUniformLocation(program, "uHighlight"), u.highlight);
    gl.uniform1f(gl.getUniformLocation(program, "uShadow"), u.shadow);
    gl.uniform1f(gl.getUniformLocation(program, "uClarity"), u.clarity);
    gl.uniform1f(gl.getUniformLocation(program, "uColorChrome"), u.colorChrome);
    gl.uniform1f(gl.getUniformLocation(program, "uColorChromeBlue"), u.colorChromeBlue);
    gl.uniform1f(gl.getUniformLocation(program, "uGrainAmount"), u.grainAmount);
    gl.uniform1f(gl.getUniformLocation(program, "uGrainScale"), u.grainScale);
    gl.uniform2fv(gl.getUniformLocation(program, "uMonoShift"), u.monoShift);

    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  }, [simulation, settings, splitMode, splitPos, bypass]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const gl = canvas.getContext("webgl", { preserveDrawingBuffer: true });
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

    glRef.current = { gl, program, texture, loadedSrc: "" };

    return () => {
      gl.deleteBuffer(buf);
      gl.deleteTexture(texture);
      gl.deleteProgram(program);
      glRef.current = null;
    };
  }, []);

  useEffect(() => {
    const ctx = glRef.current;
    const canvas = canvasRef.current;
    if (!ctx || !canvas || !imageUrl) return;
    if (ctx.loadedSrc === imageUrl) {
      drawFrame();
      return;
    }

    let cancelled = false;
    setTextureReady(false);
    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onload = () => {
      if (cancelled || !glRef.current || !canvasRef.current) return;
      const maxDim = 1024;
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
      drawFrame();
    };
    img.src = imageUrl;
    return () => {
      cancelled = true;
    };
  }, [imageUrl, drawFrame]);

  useEffect(() => {
    if (textureReady) drawFrame();
  }, [textureReady, drawFrame]);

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
          e.currentTarget.setPointerCapture(e.pointerId);
          handlePointer(e);
        }
      }}
      onPointerMove={(e) => {
        if (interactiveSplit && e.buttons === 1) handlePointer(e);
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
