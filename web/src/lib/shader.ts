import { getSimInfo, type RecipeSettings } from "../types/recipe";

export function computeFilmSimParameters(simId: string): [number, number, number, number] {
  switch (simId) {
    case "PROVIA": return [1.0, 1.0, 0.0, 0.0];
    case "VELVIA": return [1.38, 1.15, 0.02, 0.02];
    case "ASTIA": return [1.05, 0.94, 0.02, 0.01];
    case "PRO_NEG_HI": return [0.9, 1.06, 0.0, 0.0];
    case "PRO_NEG_STD": return [0.8, 0.88, 0.0, 0.0];
    case "CLASSIC_CHROME": return [0.72, 1.12, 0.03, -0.02];
    case "REALA_ACE": return [0.98, 1.06, 0.01, 0.0];
    case "CLASSIC_NEG": return [0.88, 1.18, 0.05, -0.03];
    case "NOSTALGIC_NEG": return [0.95, 0.96, 0.08, 0.03];
    case "ETERNA": return [0.62, 0.82, -0.01, 0.0];
    case "ETERNA_BLEACH_BYPASS": return [0.36, 1.28, -0.02, 0.0];
    case "ACROS":
    case "ACROS_YE":
    case "ACROS_R":
    case "ACROS_G":
      return [0.0, 1.16, 0.0, 0.0];
    case "MONOCHROME":
    case "MONOCHROME_YE":
    case "MONOCHROME_R":
    case "MONOCHROME_G":
      return [0.0, 1.04, 0.0, 0.0];
    case "SEPIA":
      return [0.0, 1.02, 0.08, 0.02];
    default:
      return [1.0, 1.0, 0.0, 0.0];
  }
}

export function computeMonoFilterWeights(simId: string): [number, number, number] {
  if (simId.endsWith("_YE")) return [0.42, 0.52, 0.06];
  if (simId.endsWith("_R")) return [0.65, 0.30, 0.05];
  if (simId.endsWith("_G")) return [0.18, 0.72, 0.10];
  return [0.2126, 0.7152, 0.0722];
}

export function computeWbGains(s: RecipeSettings, warmTint: number, magTint: number): [number, number, number] {
  let kelvinDelta = 0;
  switch (s.white_balance) {
    case "COLOR_TEMP":
      kelvinDelta = (s.wb_color_temp - 5500) / 4500;
      break;
    case "SHADE":
      kelvinDelta = 0.16;
      break;
    case "INCANDESCENT":
      kelvinDelta = -0.22;
      break;
    case "AUTO_AMBIENCE_PRIORITY":
      kelvinDelta = 0.08;
      break;
    case "AUTO_WHITE_PRIORITY":
      kelvinDelta = -0.05;
      break;
  }
  const gainR = 1 + s.wb_shift_r * 0.025 + warmTint + kelvinDelta * 0.18;
  const gainB = 1 + s.wb_shift_b * 0.028 - warmTint - kelvinDelta * 0.18;
  const gainG = 1 - magTint * 0.5;
  return [gainR, gainG, gainB];
}

export const VERTEX_SHADER = `
  attribute vec2 aPosition;
  attribute vec2 aTexCoord;
  varying vec2 vTexCoord;
  void main() {
    gl_Position = vec4(aPosition, 0.0, 1.0);
    vTexCoord = aTexCoord;
  }
`;

export const FRAGMENT_SHADER = `
  #ifdef GL_FRAGMENT_PRECISION_HIGH
  precision highp float;
  #else
  precision mediump float;
  #endif
  varying vec2 vTexCoord;
  uniform sampler2D uTexture;
  uniform int uBypass;
  uniform int uSplitMode;
  uniform float uSplitPos;
  uniform int uIsMono;
  uniform float uSaturation;
  uniform float uContrast;
  uniform vec3 uWbGain;
  uniform float uHighlight;
  uniform float uShadow;
  uniform float uClarity;
  uniform float uColorChrome;
  uniform float uColorChromeBlue;
  uniform float uGrainAmount;
  uniform float uGrainScale;
  uniform vec2 uMonoShift;
  uniform vec3 uMonoWeights;

  float rand(vec2 co) {
    return fract(sin(dot(co.xy, vec2(12.9898, 78.233))) * 43758.5453);
  }

  vec3 applyToneCurve(vec3 c, float contrast, float hi, float sh, float clarity) {
    vec3 res = vec3(0.5) + (c - vec3(0.5)) * contrast;
    vec3 hiMask = clamp((res - 0.45) / 0.55, 0.0, 1.0);
    res += hi * 0.045 * hiMask;
    vec3 shMask = clamp((0.55 - res) / 0.55, 0.0, 1.0);
    res -= sh * 0.045 * shMask;
    vec3 midMask = 1.0 - abs(res - 0.5) * 2.0;
    res += (res - 0.5) * clarity * 0.04 * midMask;
    return clamp(res, 0.0, 1.0);
  }

  void main() {
    vec4 src = texture2D(uTexture, vTexCoord);
    if (uBypass == 1 || (uSplitMode == 1 && vTexCoord.x < uSplitPos)) {
      gl_FragColor = src;
      return;
    }

    vec3 col = src.rgb * uWbGain;

    if (uIsMono == 1) {
      float m = clamp(dot(col, uMonoWeights), 0.0, 1.0);
      vec3 mono = applyToneCurve(vec3(m), uContrast, uHighlight, uShadow, uClarity);
      float toneWeight = clamp(sin(mono.r * 3.14159) * 1.15, 0.0, 1.0);
      col = vec3(
        mono.r + (uMonoShift.x + uMonoShift.y * 0.6) * toneWeight,
        mono.g - uMonoShift.y * toneWeight,
        mono.b + (-uMonoShift.x + uMonoShift.y * 0.6) * toneWeight
      );
    } else {
      float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
      vec3 chroma = col - vec3(luma);
      col = vec3(luma) + chroma * uSaturation;

      float satMeasure = length(chroma);
      col *= (1.0 - uColorChrome * satMeasure * 0.45);

      float blueDominance = clamp(col.b - max(col.r, col.g), 0.0, 1.0);
      col.rgb *= (1.0 - uColorChromeBlue * blueDominance * 0.55);

      col = applyToneCurve(col, uContrast, uHighlight, uShadow, uClarity);
    }

    if (uGrainAmount > 0.001) {
      float n = rand(floor(vTexCoord * uGrainScale)) - 0.5;
      col += vec3(n * uGrainAmount);
    }

    gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
  }
`;

export function buildShaderUniforms(simulation: string, s: RecipeSettings) {
  const simInfo = getSimInfo(simulation);
  const [baseSat, baseContrast, warmTint, magTint] = computeFilmSimParameters(simulation);
  const wbGains = computeWbGains(s, warmTint, magTint);

  const sat = simInfo.isMonochrome ? 0 : Math.max(0, Math.min(2, baseSat * (1 + s.color * 0.08)));
  const contrast = Math.max(0.5, Math.min(1.8, baseContrast));

  const ccLevel = s.color_chrome_effect === "STRONG" ? 0.24 : s.color_chrome_effect === "WEAK" ? 0.12 : 0.0;
  const ccBlueLevel = s.color_chrome_fx_blue === "STRONG" ? 0.28 : s.color_chrome_fx_blue === "WEAK" ? 0.14 : 0.0;

  let grainAmount = 0;
  let grainScale = 900;
  switch (s.grain_effect) {
    case "WEAK_SMALL": grainAmount = 0.028; grainScale = 1100; break;
    case "STRONG_SMALL": grainAmount = 0.055; grainScale = 1100; break;
    case "WEAK_LARGE": grainAmount = 0.035; grainScale = 600; break;
    case "STRONG_LARGE": grainAmount = 0.07; grainScale = 600; break;
  }

  let monoShift: [number, number] = [0, 0];
  if (simulation === "SEPIA") {
    monoShift = [14 * 0.0022, 3 * 0.0022];
  } else if (simInfo.supportsMonoToning) {
    monoShift = [s.mono_wc * 0.0022, s.mono_mg * 0.0022];
  }

  return {
    isMono: simInfo.isMonochrome ? 1 : 0,
    saturation: sat,
    contrast,
    wbGain: wbGains,
    highlight: s.highlight,
    shadow: s.shadow,
    clarity: s.clarity + s.sharpness * 0.35,
    colorChrome: ccLevel,
    colorChromeBlue: ccBlueLevel,
    grainAmount,
    grainScale,
    monoShift,
    monoWeights: computeMonoFilterWeights(simulation),
  };
}
