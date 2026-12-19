import type { Recipe } from "../types/recipe";

const USER_RECIPES_KEY = "fujirecipe_user_recipes_v1";
const FAVORITES_KEY = "fujirecipe_favorites_v1";
const THEME_KEY = "fujirecipe_theme_v1";
const VIEW_MODE_KEY = "fujirecipe_view_mode_v1";

export type ViewMode = "desktop" | "mobile";

export function loadViewMode(): ViewMode {
  try {
    const saved = localStorage.getItem(VIEW_MODE_KEY);
    if (saved === "desktop" || saved === "mobile") return saved;
  } catch {
    // ignore storage errors
  }
  return typeof window !== "undefined" && window.innerWidth < 768 ? "mobile" : "desktop";
}

export function saveViewMode(mode: ViewMode): void {
  try {
    localStorage.setItem(VIEW_MODE_KEY, mode);
  } catch {
    // ignore storage errors
  }
}

export function loadUserRecipes(): Recipe[] {
  try {
    const raw = localStorage.getItem(USER_RECIPES_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export function saveUserRecipes(recipes: Recipe[]): void {
  try {
    localStorage.setItem(USER_RECIPES_KEY, JSON.stringify(recipes));
  } catch {
    // ignore storage quota errors
  }
}

export function loadFavorites(): Set<string> {
  try {
    const raw = localStorage.getItem(FAVORITES_KEY);
    if (!raw) return new Set();
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? new Set(parsed) : new Set();
  } catch {
    return new Set();
  }
}

export function saveFavorites(favs: Set<string>): void {
  try {
    localStorage.setItem(FAVORITES_KEY, JSON.stringify([...favs]));
  } catch {
    // ignore storage quota errors
  }
}

export function loadTheme(): "dark" | "light" {
  try {
    const saved = localStorage.getItem(THEME_KEY);
    if (saved === "light" || saved === "dark") return saved;
  } catch {
    // ignore storage errors
  }
  return "dark";
}

export function saveTheme(theme: "dark" | "light"): void {
  try {
    localStorage.setItem(THEME_KEY, theme);
  } catch {
    // ignore storage quota errors
  }
}

export interface RemoteVersionInfo {
  version: string;
  builtAt: string;
}

export async function checkRemoteVersion(baseUrl: string): Promise<RemoteVersionInfo | null> {
  try {
    const res = await fetch(`${baseUrl}version.json?t=${Date.now()}`, { cache: "no-store" });
    if (!res.ok) return null;
    return (await res.json()) as RemoteVersionInfo;
  } catch {
    return null;
  }
}
