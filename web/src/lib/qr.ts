import QRCode from "qrcode";
import jsQR from "jsqr";
import { DEFAULT_RECIPE_SETTINGS, type Recipe } from "../types/recipe";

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
    n: recipe.name,
    c: recipe.category,
    s: recipe.simulation,
    d: recipe.description || "",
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

function parseDecodedObject(obj: Record<string, unknown>): Recipe | null {
  if (!obj || typeof obj !== "object") return null;
  const now = new Date().toISOString().slice(0, 10);

  // Compact QR format
  if (typeof obj.n === "string" && typeof obj.s === "string" && obj.p && typeof obj.p === "object") {
    return {
      id: `qr-${Date.now().toString(36)}`,
      name: obj.n,
      description: typeof obj.d === "string" ? obj.d : "",
      camera_models: ["Fujifilm X-M5"],
      category: typeof obj.c === "string" ? obj.c : "universal",
      tags: ["qr-import"],
      author: "Импорт из QR",
      version: 1,
      simulation: obj.s,
      settings: { ...DEFAULT_RECIPE_SETTINGS, ...(obj.p as Record<string, unknown>) },
      preview: "assets/recipe-previews/universal-01.jpg",
      created_at: now,
      updated_at: now,
      isUserCreated: true,
    };
  }

  // Full Recipe JSON format
  if (typeof obj.name === "string" && typeof obj.simulation === "string" && obj.settings && typeof obj.settings === "object") {
    return {
      id: typeof obj.id === "string" ? `${obj.id}-imp-${Date.now().toString(36).slice(-4)}` : `imp-${Date.now().toString(36)}`,
      name: obj.name,
      description: typeof obj.description === "string" ? obj.description : "",
      camera_models: Array.isArray(obj.camera_models) ? (obj.camera_models as string[]) : ["Fujifilm X-M5"],
      category: typeof obj.category === "string" ? obj.category : "universal",
      tags: Array.isArray(obj.tags) ? (obj.tags as string[]) : [],
      author: typeof obj.author === "string" ? obj.author : "Импорт",
      version: typeof obj.version === "number" ? obj.version : 1,
      simulation: obj.simulation,
      settings: { ...DEFAULT_RECIPE_SETTINGS, ...(obj.settings as Record<string, unknown>) },
      preview: typeof obj.preview === "string" ? obj.preview : "assets/recipe-previews/universal-01.jpg",
      created_at: now,
      updated_at: now,
      isUserCreated: true,
    };
  }

  return null;
}

export async function decodeQrFromImageFile(file: File): Promise<string | null> {
  const bitmap = await createImageBitmap(file);
  const canvas = document.createElement("canvas");
  canvas.width = bitmap.width;
  canvas.height = bitmap.height;
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  ctx.drawImage(bitmap, 0, 0);
  const imgData = ctx.getImageData(0, 0, canvas.width, canvas.height);
  const code = jsQR(imgData.data, imgData.width, imgData.height);
  return code?.data ?? null;
}
