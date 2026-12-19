import QRCode from "qrcode";
import jsQR from "jsqr";
import {
  DEFAULT_RECIPE_SETTINGS,
  FILM_SIM_MAP,
  RECIPE_CATEGORIES,
  type Recipe,
  type RecipeSettings,
} from "../types/recipe";
import { decodeImageFile } from "./photoToRecipe";

const SHARE_BASE = "https://nqam.github.io/fujifilm-recipe-creator/";

function toBase64Url(str: string): string {
  const bytes = new TextEncoder().encode(str);
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function fromBase64Url(b64: string): string {
  const pad = b64.length % 4 === 0 ? "" : "=".repeat(4 - (b64.length % 4));
  const norm = b64.replace(/-/g, "+").replace(/_/g, "/") + pad;
  const bin = atob(norm);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return new TextDecoder().decode(bytes);
}

/**
 * Compact payload for QR codes so scanning works fast even on small screens.
 * Encodes as a direct link: https://nqam.github.io/fujifilm-recipe-creator/?r=<base64url>
 */
export function encodeRecipeToQrUrl(recipe: Recipe): string {
  const compact = {
    v: 1,
    n: (recipe.name || "Recipe").slice(0, 60),
    c: recipe.category,
    s: recipe.simulation,
    d: (recipe.description || "").slice(0, 140),
    p: recipe.settings,
  };
  const payload = toBase64Url(JSON.stringify(compact));
  return `${SHARE_BASE}?r=${payload}`;
}

export async function generateRecipeQrDataUrl(recipe: Recipe): Promise<string> {
  const url = encodeRecipeToQrUrl(recipe);
  return QRCode.toDataURL(url, {
    width: 512,
    margin: 2,
    errorCorrectionLevel: "M",
    color: { dark: "#111317", light: "#ffffff" },
  });
}

export function decodeRecipeFromString(raw: string): Recipe | null {
  const trimmed = raw.trim();
  if (!trimmed) return null;

  try {
    // 1. URL with ?r=<base64url>
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
      const u = new URL(trimmed);
      const rParam = u.searchParams.get("r");
      if (rParam) {
        return parseDecodedObject(JSON.parse(fromBase64Url(rParam)));
      }
    }
    // 2. FR1:<base64url>
    if (trimmed.startsWith("FR1:")) {
      return parseDecodedObject(JSON.parse(fromBase64Url(trimmed.slice(4))));
    }
    // 3. Raw JSON (either compact or full Recipe JSON)
    if (trimmed.startsWith("{")) {
      return parseDecodedObject(JSON.parse(trimmed));
    }
  } catch {
    return null;
  }
  return null;
}

function clampNum(val: unknown, fallback: number, min: number, max: number, step = 1): number {
  const n = typeof val === "number" ? val : typeof val === "string" ? Number(val) : NaN;
  if (!Number.isFinite(n)) return fallback;
  const clamped = Math.max(min, Math.min(max, n));
  return Math.round(clamped / step) * step;
}

function sanitizeSettings(raw: Record<string, unknown>): RecipeSettings {
  const d = DEFAULT_RECIPE_SETTINGS;
  return {
    dynamic_range: typeof raw.dynamic_range === "string" ? raw.dynamic_range : d.dynamic_range,
    d_range_priority: typeof raw.d_range_priority === "string" ? raw.d_range_priority : d.d_range_priority,
    white_balance: typeof raw.white_balance === "string" ? raw.white_balance : d.white_balance,
    wb_color_temp: clampNum(raw.wb_color_temp, d.wb_color_temp, 2500, 10000, 100),
    wb_shift_r: clampNum(raw.wb_shift_r, d.wb_shift_r, -9, 9, 1),
    wb_shift_b: clampNum(raw.wb_shift_b, d.wb_shift_b, -9, 9, 1),
    highlight: clampNum(raw.highlight, d.highlight, -2, 4, 0.5),
    shadow: clampNum(raw.shadow, d.shadow, -2, 4, 0.5),
    color: clampNum(raw.color, d.color, -4, 4, 1),
    sharpness: clampNum(raw.sharpness, d.sharpness, -4, 4, 1),
    high_iso_nr: clampNum(raw.high_iso_nr, d.high_iso_nr, -4, 4, 1),
    clarity: clampNum(raw.clarity, d.clarity, -5, 5, 1),
    grain_effect: typeof raw.grain_effect === "string" ? raw.grain_effect : d.grain_effect,
    color_chrome_effect: typeof raw.color_chrome_effect === "string" ? raw.color_chrome_effect : d.color_chrome_effect,
    color_chrome_fx_blue: typeof raw.color_chrome_fx_blue === "string" ? raw.color_chrome_fx_blue : d.color_chrome_fx_blue,
    mono_wc: clampNum(raw.mono_wc, d.mono_wc, -18, 18, 1),
    mono_mg: clampNum(raw.mono_mg, d.mono_mg, -18, 18, 1),
  };
}

function parseDecodedObject(obj: Record<string, unknown>): Recipe | null {
  if (!obj || typeof obj !== "object") return null;
  const now = new Date().toISOString().slice(0, 10);

  // Compact QR format
  if (typeof obj.n === "string" && typeof obj.s === "string" && obj.p && typeof obj.p === "object") {
    const sim = FILM_SIM_MAP[obj.s] ? obj.s : "PROVIA";
    const cat = typeof obj.c === "string" && RECIPE_CATEGORIES.some((c) => c.id === obj.c) ? obj.c : "universal";
    return {
      id: `qr-${Date.now().toString(36)}`,
      name: obj.n.slice(0, 80) || "Рецепт из QR",
      description: typeof obj.d === "string" ? obj.d.slice(0, 500) : "",
      camera_models: ["Fujifilm X-M5"],
      category: cat,
      tags: ["qr-import"],
      author: "Импорт из QR",
      version: 1,
      simulation: sim,
      settings: sanitizeSettings(obj.p as Record<string, unknown>),
      preview: cat === "black-and-white" ? "assets/recipe-previews/black-and-white-01.jpg" : "assets/recipe-previews/universal-01.jpg",
      created_at: now,
      updated_at: now,
      isUserCreated: true,
    };
  }

  // Full Recipe JSON format
  if (typeof obj.name === "string" && typeof obj.simulation === "string" && obj.settings && typeof obj.settings === "object") {
    const sim = FILM_SIM_MAP[obj.simulation] ? obj.simulation : "PROVIA";
    const cat = typeof obj.category === "string" && RECIPE_CATEGORIES.some((c) => c.id === obj.category) ? obj.category : "universal";
    const safePreview =
      typeof obj.preview === "string" && obj.preview.startsWith("assets/")
        ? obj.preview
        : cat === "black-and-white"
          ? "assets/recipe-previews/black-and-white-01.jpg"
          : "assets/recipe-previews/universal-01.jpg";
    return {
      id: typeof obj.id === "string" ? `${obj.id}-imp-${Date.now().toString(36).slice(-4)}` : `imp-${Date.now().toString(36)}`,
      name: obj.name.slice(0, 80) || "Импорт",
      description: typeof obj.description === "string" ? obj.description.slice(0, 500) : "",
      camera_models: Array.isArray(obj.camera_models) ? (obj.camera_models as string[]) : ["Fujifilm X-M5"],
      category: cat,
      tags: Array.isArray(obj.tags) ? (obj.tags as string[]) : [],
      author: typeof obj.author === "string" ? obj.author : "Импорт",
      version: typeof obj.version === "number" ? obj.version : 1,
      simulation: sim,
      settings: sanitizeSettings(obj.settings as Record<string, unknown>),
      preview: safePreview,
      created_at: now,
      updated_at: now,
      isUserCreated: true,
    };
  }

  return null;
}

export async function decodeQrFromImageFile(file: File): Promise<string | null> {
  let bitmap: ImageBitmap | null = null;
  try {
    bitmap = await createImageBitmap(file);
    const maxDim = 1024;
    const scale = Math.min(1, maxDim / Math.max(bitmap.width, bitmap.height, 1));
    const width = Math.max(1, Math.round(bitmap.width * scale));
    const height = Math.max(1, Math.round(bitmap.height * scale));
    const canvas = document.createElement("canvas");
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    if (!ctx) return null;
    ctx.drawImage(bitmap, 0, 0, width, height);
    const imgData = ctx.getImageData(0, 0, width, height);
    const code = jsQR(imgData.data, imgData.width, imgData.height);
    return code?.data ?? null;
  } catch {
    try {
      const decoded = await decodeImageFile(file, 1024, false);
      const code = jsQR(decoded.data, decoded.width, decoded.height);
      return code?.data ?? null;
    } catch {
      return null;
    }
  } finally {
    bitmap?.close();
  }
}
