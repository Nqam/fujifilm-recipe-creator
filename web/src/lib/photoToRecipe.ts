import {
  DEFAULT_RECIPE_SETTINGS,
  getSimInfo,
  type Recipe,
  type RecipeSettings,
} from "../types/recipe";

export interface PhotoAnalysisResult {
  recipe: Recipe;
  reasonRu: string;
}

function isHeicFile(file: File): boolean {
  const name = file.name.toLowerCase();
  const type = file.type.toLowerCase();
  return (
    type === "image/heic" ||
    type === "image/heif" ||
    type === "image/heic-sequence" ||
    type === "image/heif-sequence" ||
    name.endsWith(".heic") ||
    name.endsWith(".heif")
  );
}

/**
 * Decodes JPEG, PNG, WebP, AVIF, and HEIC/HEIF files into a downscaled RGBA buffer
 * plus a browser-renderable preview Blob URL.
 */
export async function decodeImageFile(
  file: File,
  maxDim = 256,
  withPreviewUrl = true
): Promise<{ data: Uint8ClampedArray; width: number; height: number; previewUrl: string }> {
  let renderBlob: Blob = file;
  let bitmap: ImageBitmap | null = null;

  try {
    bitmap = await createImageBitmap(file);
  } catch {
    bitmap = null;
  }

  if (!bitmap) {
    if (!isHeicFile(file)) {
      throw new Error("Unsupported or corrupt image file");
    }
    // HEIC/HEIF fallback via heic2any (lazy-loaded when browser lacks native HEIC)
    const mod = await import("heic2any");
    const heic2any = mod.default;
    const converted = await heic2any({
      blob: file,
      toType: "image/jpeg",
      quality: 0.92,
    });
    renderBlob = Array.isArray(converted) ? converted[0] : converted;
    bitmap = await createImageBitmap(renderBlob);
  }

  const scale = Math.min(1, maxDim / Math.max(bitmap.width, bitmap.height, 1));
  const width = Math.max(16, Math.round(bitmap.width * scale));
  const height = Math.max(16, Math.round(bitmap.height * scale));

  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    bitmap.close();
    throw new Error("Canvas 2D context unavailable");
  }
  ctx.drawImage(bitmap, 0, 0, width, height);
  bitmap.close();

  const imgData = ctx.getImageData(0, 0, width, height);
  const previewUrl = withPreviewUrl ? URL.createObjectURL(renderBlob) : "";
  return { data: imgData.data, width, height, previewUrl };
}

/**
 * Returns a browser-renderable ObjectURL for JPEG/PNG/WebP/HEIC without expensive pixel readback.
 */
export async function decodeImageFileToPreviewUrl(file: File): Promise<string> {
  try {
    const bmp = await createImageBitmap(file);
    bmp.close();
    return URL.createObjectURL(file);
  } catch {
    if (!isHeicFile(file)) {
      throw new Error("Unsupported image file");
    }
    const mod = await import("heic2any");
    const heic2any = mod.default;
    const converted = await heic2any({
      blob: file,
      toType: "image/jpeg",
      quality: 0.92,
    });
    const renderBlob = Array.isArray(converted) ? converted[0] : converted;
    return URL.createObjectURL(renderBlob);
  }
}

function clamp(v: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, v));
}

function roundHalf(v: number, min: number, max: number): number {
  return clamp(Math.round(v * 2) / 2, min, max);
}

function roundInt(v: number, min: number, max: number): number {
  return clamp(Math.round(v), min, max);
}

/**
 * Analyzes RGBA pixels (without EXIF/metadata) and estimates the closest Fujifilm X-M5 recipe
 * to recreate the look in-camera.
 */
export function analyzeRgbaToRecipe(
  data: Uint8ClampedArray,
  width: number,
  height: number,
  sourceName?: string
): { recipe: Recipe; reasonRu: string } {
  const total = width * height;
  const lumaHist = new Int32Array(256);
  const satValues: number[] = [];

  let sumR = 0;
  let sumG = 0;
  let sumB = 0;
  let sumSat = 0;
  let midCount = 0;
  let midRB = 0;
  let midGM = 0;
  let shadowCount = 0;
  let shadowRB = 0;
  let highCount = 0;
  let highRB = 0;
  let highSatCount = 0;
  let warmHueCount = 0;
  let greenHueCount = 0;
  let blueHueCount = 0;
  let hueTotal = 0;

  for (let i = 0; i < total; i++) {
    const idx = i * 4;
    const r = data[idx] / 255;
    const g = data[idx + 1] / 255;
    const b = data[idx + 2] / 255;

    sumR += r;
    sumG += g;
    sumB += b;

    const luma = 0.2126 * r + 0.7152 * g + 0.0722 * b;
    const bin = clamp(Math.round(luma * 255), 0, 255);
    lumaHist[bin]++;

    const maxC = Math.max(r, g, b);
    const minC = Math.min(r, g, b);
    const delta = maxC - minC;
    const sat = maxC > 0.001 ? delta / maxC : 0;

    if (luma > 0.05 && luma < 0.96) {
      satValues.push(sat);
      sumSat += sat;
      if (sat > 0.52) highSatCount++;
    }

    const rb = r - b;
    const gm = g - (r + b) * 0.5;
    if (luma < 0.26) {
      shadowCount++;
      shadowRB += rb;
    } else if (luma > 0.74) {
      highCount++;
      highRB += rb;
    } else {
      midCount++;
      midRB += rb;
      midGM += gm;
    }

    if (sat > 0.14 && delta > 0.01) {
      let hue = 0;
      if (maxC === r) hue = ((g - b) / delta) % 6;
      else if (maxC === g) hue = (b - r) / delta + 2;
      else hue = (r - g) / delta + 4;
      hue *= 60;
      if (hue < 0) hue += 360;

      hueTotal++;
      if (hue < 65 || hue > 330) warmHueCount++;
      else if (hue >= 70 && hue <= 165) greenHueCount++;
      else if (hue > 165 && hue <= 265) blueHueCount++;
    }
  }

  // Percentiles from luminance histogram
  const percentile = (q: number): number => {
    const target = total * q;
    let acc = 0;
    for (let b = 0; b < 256; b++) {
      acc += lumaHist[b];
      if (acc >= target) return b / 255;
    }
    return 1;
  };

  const p05 = percentile(0.05);
  const p25 = percentile(0.25);
  const p75 = percentile(0.75);
  const p95 = percentile(0.95);
  const contrastSpan = p95 - p05;

  satValues.sort((a, b) => a - b);
  const avgSat = satValues.length > 0 ? sumSat / satValues.length : 0;
  const p90Sat =
    satValues.length > 0
      ? satValues[Math.min(satValues.length - 1, Math.floor(satValues.length * 0.9))]
      : 0;
  const highSatRatio = satValues.length > 0 ? highSatCount / satValues.length : 0;

  const meanR = sumR / total;
  const meanG = sumG / total;
  const meanB = sumB / total;
  const globalRB = meanR - meanB;
  const globalGM = meanG - (meanR + meanB) * 0.5;

  const midCastRB = midCount > 0 ? midRB / midCount : globalRB;
  const midCastGM = midCount > 0 ? midGM / midCount : globalGM;
  const shadowWarmth = shadowCount > 0 ? shadowRB / shadowCount : midCastRB;
  const highWarmth = highCount > 0 ? highRB / highCount : midCastRB;
  const splitWarmHighCoolShadow = highWarmth - shadowWarmth;

  // Edge energy & flat-area noise (grain estimation)
  let edgeSum = 0;
  let edgeSamples = 0;
  let flatNoiseSum = 0;
  let flatSamples = 0;
  for (let y = 1; y < height - 1; y += 2) {
    for (let x = 1; x < width - 1; x += 2) {
      const i = (y * width + x) * 4;
      const c = 0.2126 * data[i] + 0.7152 * data[i + 1] + 0.0722 * data[i + 2];
      const rIdx = i + 4;
      const dIdx = i + width * 4;
      const lIdx = i - 4;
      const uIdx = i - width * 4;
      const cr = 0.2126 * data[rIdx] + 0.7152 * data[rIdx + 1] + 0.0722 * data[rIdx + 2];
      const cd = 0.2126 * data[dIdx] + 0.7152 * data[dIdx + 1] + 0.0722 * data[dIdx + 2];
      const cl = 0.2126 * data[lIdx] + 0.7152 * data[lIdx + 1] + 0.0722 * data[lIdx + 2];
      const cu = 0.2126 * data[uIdx] + 0.7152 * data[uIdx + 1] + 0.0722 * data[uIdx + 2];

      const grad = Math.abs(cr - cl) + Math.abs(cd - cu);
      const lap = Math.abs(4 * c - cr - cl - cd - cu) / 255;
      edgeSum += lap;
      edgeSamples++;
      if (grad < 18) {
        flatNoiseSum += lap;
        flatSamples++;
      }
    }
  }
  const edgeEnergy = edgeSamples > 0 ? edgeSum / edgeSamples : 0.04;
  const flatNoise = flatSamples > 10 ? flatNoiseSum / flatSamples : 0.015;

  // 1. Choose Film Simulation & base color/WB strategy
  let simulation = "PROVIA";
  let category = "universal";
  let simBaselineSat = 0.34;
  let reasonParts: string[] = [];
  let isTintedMono = false;

  const isMonochromeLike = p90Sat < 0.125 || avgSat < 0.065;

  if (isMonochromeLike) {
    const tintStrength = Math.hypot(globalRB, globalGM);
    if (tintStrength < 0.025) {
      // Pure Black & White
      if (contrastSpan > 0.72 || p05 < 0.08) {
        simulation = "ACROS";
        reasonParts.push("контрастное ч/б без цветового сдвига — выбрана плёнка ACROS");
      } else {
        simulation = "MONOCHROME";
        reasonParts.push("мягкое ч/б без цветового сдвига — выбрана плёнка MONOCHROME");
      }
      category = "black-and-white";
      simBaselineSat = 0;
    } else if (globalRB > 0.03 && globalRB < 0.085 && Math.abs(globalGM) < 0.025) {
      simulation = "SEPIA";
      category = "black-and-white";
      simBaselineSat = 0;
      reasonParts.push("тёплое винтажное тонирование — выбрана плёнка SEPIA");
    } else {
      // Strong colored monochrome / duotone -> ETERNA_BLEACH_BYPASS + Color -4 + WB Shift
      simulation = "ETERNA_BLEACH_BYPASS";
      category = "black-and-white";
      isTintedMono = true;
      simBaselineSat = 0.08;
      reasonParts.push(
        "цветной монохром/дуотон — выбран ETERNA BLEACH BYPASS (Color -4) с тонированием ББ для заметного эффекта в камере"
      );
    }
  } else {
    // Score color film simulations
    const warmRatio = hueTotal > 0 ? warmHueCount / hueTotal : 0.33;
    const blueRatio = hueTotal > 0 ? blueHueCount / hueTotal : 0.33;
    const greenRatio = hueTotal > 0 ? greenHueCount / hueTotal : 0.33;

    const scores: Record<string, number> = {
      VELVIA:
        (avgSat > 0.36 ? (avgSat - 0.32) * 8 : -2) +
        highSatRatio * 3.5 +
        (contrastSpan > 0.62 ? 1.2 : 0),
      ASTIA:
        (avgSat >= 0.25 && avgSat <= 0.44 ? 2.2 : 0.5) +
        (p05 > 0.07 ? 1.4 : -0.5) +
        (contrastSpan < 0.68 ? 1.0 : 0),
      CLASSIC_CHROME:
        (avgSat >= 0.14 && avgSat <= 0.31 ? 2.6 : 0) +
        (p05 < 0.11 ? 1.3 : 0) +
        (blueRatio > 0.25 ? 0.9 : 0),
      CLASSIC_NEG:
        (contrastSpan > 0.64 ? 2.1 : 0.4) +
        (splitWarmHighCoolShadow > 0.025 ? 2.4 : 0) +
        (avgSat >= 0.18 && avgSat <= 0.36 ? 1.4 : 0),
      NOSTALGIC_NEG:
        (highWarmth > 0.03 ? 2.2 : 0) +
        (midCastRB > 0.03 ? 1.8 : 0) +
        (warmRatio > 0.4 ? 1.5 : 0) +
        (p05 < 0.12 ? 0.8 : 0),
      ETERNA:
        (avgSat < 0.27 ? 2.0 : -1) +
        (contrastSpan < 0.58 ? 2.5 : -0.5) +
        (p05 > 0.09 ? 1.5 : 0),
      ETERNA_BLEACH_BYPASS:
        (avgSat < 0.22 ? 2.4 : -1.5) +
        (contrastSpan > 0.62 ? 2.6 : -0.5),
      REALA_ACE:
        (avgSat >= 0.22 && avgSat <= 0.39 ? 1.9 : 0.5) +
        (contrastSpan >= 0.56 && contrastSpan <= 0.74 ? 1.5 : 0) +
        (Math.abs(midCastRB) < 0.04 ? 1.0 : 0),
      PRO_NEG_STD:
        (avgSat >= 0.18 && avgSat <= 0.32 ? 1.6 : 0) +
        (contrastSpan < 0.56 ? 1.4 : 0) +
        (warmRatio > 0.35 ? 0.9 : 0),
      PROVIA: 1.5,
    };

    let bestSim = "PROVIA";
    let bestScore = -999;
    for (const [sim, sc] of Object.entries(scores)) {
      if (sc > bestScore) {
        bestScore = sc;
        bestSim = sim;
      }
    }
    simulation = bestSim;

    const baselineBySim: Record<string, number> = {
      VELVIA: 0.48,
      ASTIA: 0.37,
      PROVIA: 0.34,
      REALA_ACE: 0.32,
      PRO_NEG_STD: 0.28,
      NOSTALGIC_NEG: 0.33,
      CLASSIC_NEG: 0.29,
      CLASSIC_CHROME: 0.24,
      ETERNA: 0.22,
      ETERNA_BLEACH_BYPASS: 0.15,
    };
    simBaselineSat = baselineBySim[simulation] ?? 0.32;

    if (blueRatio > 0.45 && contrastSpan > 0.6) category = "city-architecture";
    else if (greenRatio > 0.42) category = "nature-landscape";
    else if (warmRatio > 0.52 && highWarmth > 0.05) category = "sunsets-sunrises";
    else if (p75 < 0.35) category = "night";
    else if (simulation === "CLASSIC_NEG" || simulation === "ETERNA") category = "street";
    else if (simulation === "NOSTALGIC_NEG") category = "travel";
    else category = "universal";

    reasonParts.push(`подобрана симуляция ${getSimInfo(simulation).shortName}`);
  }

  // 2. Tone curve: Dynamic Range, Highlight, Shadow
  const dynamic_range =
    contrastSpan > 0.76 && p95 < 0.96 && p05 > 0.03
      ? "DR400"
      : contrastSpan < 0.52
        ? "DR100"
        : "DR200";

  // High p95 or steep highlight roll -> lower highlight; punchy brights -> positive highlight
  const highlightRaw = (p95 - 0.84) * 14 - (p95 - p75 - 0.22) * 4;
  const shadowRaw = (0.14 - p05) * 16 + (0.28 - p25) * 4;
  const highlight = roundHalf(highlightRaw, -2, 4);
  const shadow = roundHalf(shadowRaw, -2, 4);

  // 3. Color saturation
  const color = isTintedMono
    ? -4
    : isMonochromeLike
      ? 0
      : roundInt((avgSat - simBaselineSat) * 18, -4, 4);

  // 4. White Balance (Kelvin + R/B shift)
  let wb_color_temp = 5500;
  let wb_shift_r = 0;
  let wb_shift_b = 0;

  if (isTintedMono) {
    // Map strong cast to Kelvin + WB Shift so ETERNA_BLEACH_BYPASS reproduces the tint
    wb_color_temp = roundInt((5500 + globalRB * 18000) / 100, 25, 100) * 100;
    wb_shift_r = roundInt(globalRB * 45 - globalGM * 35, -9, 9);
    wb_shift_b = roundInt(-globalRB * 45 - globalGM * 25, -9, 9);
  } else if (!isMonochromeLike) {
    // Moderate Kelvin & shift for color photos (avoid over-correcting natural scenes)
    wb_color_temp = roundInt((5500 + midCastRB * 11000) / 100, 29, 85) * 100;
    wb_shift_r = roundInt(midCastRB * 18 - midCastGM * 22, -6, 6);
    wb_shift_b = roundInt(-midCastRB * 18 - midCastGM * 18, -6, 6);
  }

  // 5. Color Chrome & FX Blue
  const color_chrome_effect = isMonochromeLike
    ? "OFF"
    : p90Sat > 0.68
      ? "STRONG"
      : p90Sat > 0.5
        ? "WEAK"
        : "OFF";
  const color_chrome_fx_blue = isMonochromeLike
    ? "OFF"
    : blueHueCount / Math.max(1, hueTotal) > 0.35 && p90Sat > 0.55
      ? "STRONG"
      : blueHueCount / Math.max(1, hueTotal) > 0.2 && p90Sat > 0.42
        ? "WEAK"
        : "OFF";

  // 6. Grain, Sharpness, Clarity, NR
  const grain_effect =
    flatNoise > 0.036
      ? "STRONG_LARGE"
      : flatNoise > 0.026
        ? "STRONG_SMALL"
        : flatNoise > 0.017
          ? "WEAK_SMALL"
          : "OFF";

  const sharpness = roundInt((edgeEnergy - 0.042) * 65, -3, 3);
  const clarity = roundInt((contrastSpan - 0.62) * 8 + (edgeEnergy - 0.045) * 30, -4, 4);
  const high_iso_nr = flatNoise > 0.02 ? -4 : -2;

  const settings: RecipeSettings = {
    ...DEFAULT_RECIPE_SETTINGS,
    dynamic_range,
    d_range_priority: "OFF",
    white_balance: isMonochromeLike && !isTintedMono ? "DAYLIGHT" : "COLOR_TEMP",
    wb_color_temp,
    wb_shift_r,
    wb_shift_b,
    highlight,
    shadow,
    color,
    sharpness,
    high_iso_nr,
    clarity,
    grain_effect,
    color_chrome_effect,
    color_chrome_fx_blue,
    mono_wc: 0,
    mono_mg: 0,
  };

  if (highlight !== 0 || shadow !== 0) {
    reasonParts.push(
      `тона H${highlight >= 0 ? `+${highlight}` : highlight} / S${shadow >= 0 ? `+${shadow}` : shadow}`
    );
  }
  if (settings.white_balance === "COLOR_TEMP") {
    reasonParts.push(
      `ББ ${wb_color_temp}K (R:${wb_shift_r >= 0 ? `+${wb_shift_r}` : wb_shift_r}, B:${wb_shift_b >= 0 ? `+${wb_shift_b}` : wb_shift_b})`
    );
  }
  if (grain_effect !== "OFF") {
    reasonParts.push(`зерно ${grain_effect.toLowerCase().replace("_", " ")}`);
  }

  const baseName = sourceName
    ? sourceName.replace(/\.[^.]+$/, "").slice(0, 26)
    : "Стиль по фото";
  const today = new Date().toISOString().slice(0, 10);
  const reasonRu = reasonParts.join(", ");

  const recipe: Recipe = {
    id: `photo-${Date.now().toString(36)}`,
    name: `По фото: ${baseName}`,
    description: `Автоподбор по референсу: ${reasonRu}.`,
    camera_models: ["Fujifilm X-M5"],
    category,
    tags: ["по-фото", "x-m5"],
    author: "Анализ фото",
    version: 1,
    simulation,
    settings,
    preview: "assets/recipe-previews/universal-01.jpg",
    created_at: today,
    updated_at: today,
    isUserCreated: true,
  };

  return { recipe, reasonRu };
}

export async function analyzePhotoFileToRecipe(file: File): Promise<PhotoAnalysisResult> {
  const { data, width, height } = await decodeImageFile(file, 256, false);
  const { recipe, reasonRu } = analyzeRgbaToRecipe(data, width, height, file.name);
  return { recipe, reasonRu };
}
