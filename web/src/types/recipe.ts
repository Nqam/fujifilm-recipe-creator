export interface FilmSimulationInfo {
  id: string;
  ptpCode: number;
  displayName: string;
  shortName: string;
  isMonochrome: boolean;
  supportsMonoToning: boolean;
  description: string;
}

export const FILM_SIMULATIONS: FilmSimulationInfo[] = [
  { id: "PROVIA", ptpCode: 1, displayName: "PROVIA / Standard", shortName: "Provia", isMonochrome: false, supportsMonoToning: false, description: "Стандартная естественная цветопередача" },
  { id: "VELVIA", ptpCode: 2, displayName: "Velvia / Vivid", shortName: "Velvia", isMonochrome: false, supportsMonoToning: false, description: "Насыщенные цвета и высокий контраст для пейзажей" },
  { id: "ASTIA", ptpCode: 3, displayName: "ASTIA / Soft", shortName: "Astia", isMonochrome: false, supportsMonoToning: false, description: "Мягкий контраст и деликатные оттенки кожи" },
  { id: "PRO_NEG_HI", ptpCode: 4, displayName: "PRO Neg. Hi", shortName: "PRO Neg. Hi", isMonochrome: false, supportsMonoToning: false, description: "Портретный профиль с повышенным контрастом" },
  { id: "PRO_NEG_STD", ptpCode: 5, displayName: "PRO Neg. Std", shortName: "PRO Neg. Std", isMonochrome: false, supportsMonoToning: false, description: "Мягкие нейтральные тона для студийного портрета" },
  { id: "MONOCHROME", ptpCode: 6, displayName: "MONOCHROME", shortName: "Monochrome", isMonochrome: true, supportsMonoToning: true, description: "Классический чёрно-белый режим" },
  { id: "MONOCHROME_YE", ptpCode: 7, displayName: "MONOCHROME + Ye Filter", shortName: "Mono+Ye", isMonochrome: true, supportsMonoToning: true, description: "Ч/Б с жёлтым фильтром" },
  { id: "MONOCHROME_R", ptpCode: 8, displayName: "MONOCHROME + R Filter", shortName: "Mono+R", isMonochrome: true, supportsMonoToning: true, description: "Ч/Б с красным фильтром (драматичное небо)" },
  { id: "MONOCHROME_G", ptpCode: 9, displayName: "MONOCHROME + G Filter", shortName: "Mono+G", isMonochrome: true, supportsMonoToning: true, description: "Ч/Б с зелёным фильтром (портреты и листва)" },
  { id: "SEPIA", ptpCode: 10, displayName: "SEPIA", shortName: "Sepia", isMonochrome: true, supportsMonoToning: false, description: "Тёплая винтажная сепия" },
  { id: "CLASSIC_CHROME", ptpCode: 11, displayName: "CLASSIC CHROME", shortName: "Classic Chrome", isMonochrome: false, supportsMonoToning: false, description: "Приглушённые цвета и глубокие тени в стиле документального кино" },
  { id: "ACROS", ptpCode: 12, displayName: "ACROS", shortName: "Acros", isMonochrome: true, supportsMonoToning: true, description: "Премиальная Ч/Б эмуляция с богатой текстурой зерна" },
  { id: "ACROS_YE", ptpCode: 13, displayName: "ACROS + Ye Filter", shortName: "Acros+Ye", isMonochrome: true, supportsMonoToning: true, description: "ACROS с жёлтым фильтром" },
  { id: "ACROS_R", ptpCode: 14, displayName: "ACROS + R Filter", shortName: "Acros+R", isMonochrome: true, supportsMonoToning: true, description: "ACROS с красным фильтром для высокого контраста" },
  { id: "ACROS_G", ptpCode: 15, displayName: "ACROS + G Filter", shortName: "Acros+G", isMonochrome: true, supportsMonoToning: true, description: "ACROS с зелёным фильтром для мягких тонов кожи" },
  { id: "ETERNA", ptpCode: 16, displayName: "ETERNA / Cinema", shortName: "Eterna", isMonochrome: false, supportsMonoToning: false, description: "Кинематографичный профиль с мягким контрастом и широкими тенями" },
  { id: "CLASSIC_NEG", ptpCode: 17, displayName: "CLASSIC Neg.", shortName: "Classic Neg.", isMonochrome: false, supportsMonoToning: false, description: "Аналоговая бытовая плёнка с выразительным контрастом и цветовыми сдвигами" },
  { id: "ETERNA_BLEACH_BYPASS", ptpCode: 18, displayName: "ETERNA BLEACH BYPASS", shortName: "Bleach Bypass", isMonochrome: false, supportsMonoToning: false, description: "Высокий контраст и низкая насыщенность с металлическим оттенком" },
  { id: "NOSTALGIC_NEG", ptpCode: 19, displayName: "NOSTALGIC Neg.", shortName: "Nostalgic Neg.", isMonochrome: false, supportsMonoToning: false, description: "Янтарные света и глубокие насыщенные тени в стиле New Color 70-х" },
  { id: "REALA_ACE", ptpCode: 20, displayName: "REALA ACE", shortName: "Reala Ace", isMonochrome: false, supportsMonoToning: false, description: "Точная цветопередача с плотным тональным контрастом (X-Processor 5)" },
];

export const FILM_SIM_MAP = Object.fromEntries(FILM_SIMULATIONS.map((s) => [s.id, s]));

export interface CategoryInfo {
  id: string;
  titleRu: string;
  previewAsset: string;
}

export const RECIPE_CATEGORIES: CategoryInfo[] = [
  { id: "universal", titleRu: "Универсальные", previewAsset: "assets/recipe-previews/universal-01.jpg" },
  { id: "city-architecture", titleRu: "Город и архитектура", previewAsset: "assets/recipe-previews/city-architecture-01.jpg" },
  { id: "nature-landscape", titleRu: "Природа и пейзажи", previewAsset: "assets/recipe-previews/nature-landscape-01.jpg" },
  { id: "portrait", titleRu: "Портреты", previewAsset: "assets/recipe-previews/portrait-01.jpg" },
  { id: "street", titleRu: "Уличная фотография", previewAsset: "assets/recipe-previews/street-01.jpg" },
  { id: "travel", titleRu: "Путешествия", previewAsset: "assets/recipe-previews/travel-01.jpg" },
  { id: "food-drinks", titleRu: "Еда и напитки", previewAsset: "assets/recipe-previews/food-drinks-01.jpg" },
  { id: "sunsets-sunrises", titleRu: "Закаты и рассветы", previewAsset: "assets/recipe-previews/sunsets-sunrises-01.jpg" },
  { id: "night", titleRu: "Ночная фотография", previewAsset: "assets/recipe-previews/night-01.jpg" },
  { id: "interiors", titleRu: "Интерьеры", previewAsset: "assets/recipe-previews/interiors-01.jpg" },
  { id: "transport-tech", titleRu: "Транспорт и техника", previewAsset: "assets/recipe-previews/transport-tech-01.jpg" },
  { id: "black-and-white", titleRu: "Монохромная", previewAsset: "assets/recipe-previews/black-and-white-01.jpg" },
];

export const PREVIEW_SCENE_CATEGORIES = RECIPE_CATEGORIES.filter(
  (c) => c.id !== "black-and-white"
);

export const SCENE_PHOTO_COUNT = 15;

export function getScenePhotoPath(categoryId: string, photoIndex: number): string {
  const validCat = PREVIEW_SCENE_CATEGORIES.some((c) => c.id === categoryId)
    ? categoryId
    : "universal";
  const clamped = Math.max(1, Math.min(SCENE_PHOTO_COUNT, photoIndex));
  const num = String(clamped).padStart(2, "0");
  return `assets/recipe-previews/${validCat}-${num}.jpg`;
}

export const DYNAMIC_RANGE_OPTIONS = [
  { id: "AUTO", label: "Авто", ptpWire: 0xffff },
  { id: "DR100", label: "DR100", ptpWire: 100 },
  { id: "DR200", label: "DR200", ptpWire: 200 },
  { id: "DR400", label: "DR400", ptpWire: 400 },
] as const;

export const D_RANGE_PRIORITY_OPTIONS = [
  { id: "OFF", label: "Выкл", ptpWire: 0 },
  { id: "AUTO", label: "Авто", ptpWire: 0x8000 },
  { id: "WEAK", label: "Слабый", ptpWire: 1 },
  { id: "STRONG", label: "Сильный", ptpWire: 2 },
] as const;

export const WHITE_BALANCE_MODES = [
  { id: "AUTO", label: "Авто", ptpWire: 0x0002 },
  { id: "AUTO_WHITE_PRIORITY", label: "Авто (приоритет белого)", ptpWire: 0x8020 },
  { id: "AUTO_AMBIENCE_PRIORITY", label: "Авто (атмосфера)", ptpWire: 0x8021 },
  { id: "DAYLIGHT", label: "Солнечно", ptpWire: 0x0004 },
  { id: "SHADE", label: "Тень", ptpWire: 0x8006 },
  { id: "FLUORESCENT_1", label: "Дневной свет 1", ptpWire: 0x8001 },
  { id: "FLUORESCENT_2", label: "Тёплый белый 2", ptpWire: 0x8002 },
  { id: "FLUORESCENT_3", label: "Холодный белый 3", ptpWire: 0x8003 },
  { id: "INCANDESCENT", label: "Лампа накаливания", ptpWire: 0x0006 },
  { id: "UNDERWATER", label: "Под водой", ptpWire: 0x0008 },
  { id: "COLOR_TEMP", label: "Кельвин (K)", ptpWire: 0x8007 },
  { id: "CUSTOM_1", label: "Свой 1", ptpWire: 0x8008 },
  { id: "CUSTOM_2", label: "Свой 2", ptpWire: 0x8009 },
  { id: "CUSTOM_3", label: "Свой 3", ptpWire: 0x800a },
] as const;

export const GRAIN_EFFECT_OPTIONS = [
  { id: "OFF", label: "Выкл", ptpWrite: 1 },
  { id: "WEAK_SMALL", label: "Слабое · Мелкое", ptpWrite: 2 },
  { id: "STRONG_SMALL", label: "Сильное · Мелкое", ptpWrite: 3 },
  { id: "WEAK_LARGE", label: "Слабое · Крупное", ptpWrite: 4 },
  { id: "STRONG_LARGE", label: "Сильное · Крупное", ptpWrite: 5 },
] as const;

export const COLOR_CHROME_OPTIONS = [
  { id: "OFF", label: "Выкл", ptpWire: 1 },
  { id: "WEAK", label: "Слабый", ptpWire: 2 },
  { id: "STRONG", label: "Сильный", ptpWire: 3 },
] as const;

export interface RecipeSettings {
  dynamic_range: string;
  d_range_priority: string;
  white_balance: string;
  wb_color_temp: number;
  wb_shift_r: number;
  wb_shift_b: number;
  highlight: number;
  shadow: number;
  color: number;
  sharpness: number;
  high_iso_nr: number;
  clarity: number;
  grain_effect: string;
  color_chrome_effect: string;
  color_chrome_fx_blue: string;
  mono_wc: number;
  mono_mg: number;
}

export interface Recipe {
  id: string;
  name: string;
  description: string;
  camera_models?: string[];
  category: string;
  tags?: string[];
  author?: string;
  version?: number;
  simulation: string;
  settings: RecipeSettings;
  preview?: string;
  created_at?: string;
  updated_at?: string;
  isUserCreated?: boolean;
}

export interface RecipeIndexEntry {
  id: string;
  name: string;
  category: string;
  simulation: string;
  version: number;
  path: string;
  preview: string;
  updated_at: string;
}

export interface RecipeIndex {
  schema_version: number;
  library_version: number;
  updated_at: string;
  recipes: RecipeIndexEntry[];
}

export const DEFAULT_RECIPE_SETTINGS: RecipeSettings = {
  dynamic_range: "DR200",
  d_range_priority: "OFF",
  white_balance: "DAYLIGHT",
  wb_color_temp: 5500,
  wb_shift_r: 2,
  wb_shift_b: -3,
  highlight: -1,
  shadow: 2,
  color: -2,
  sharpness: -1,
  high_iso_nr: -4,
  clarity: -2,
  grain_effect: "WEAK_SMALL",
  color_chrome_effect: "STRONG",
  color_chrome_fx_blue: "WEAK",
  mono_wc: 0,
  mono_mg: 0,
};

export function createNewRecipe(partial?: Partial<Recipe>): Recipe {
  const now = new Date().toISOString().slice(0, 10);
  return {
    id: `user-${Date.now().toString(36)}`,
    name: "Новый рецепт",
    description: "",
    camera_models: ["Fujifilm X-M5"],
    category: "universal",
    tags: [],
    author: "Мои рецепты",
    version: 1,
    simulation: "CLASSIC_CHROME",
    settings: { ...DEFAULT_RECIPE_SETTINGS },
    preview: "assets/recipe-previews/universal-01.jpg",
    created_at: now,
    updated_at: now,
    isUserCreated: true,
    ...partial,
  };
}

export function getSimInfo(simId: string): FilmSimulationInfo {
  return FILM_SIM_MAP[simId] ?? FILM_SIM_MAP.CLASSIC_CHROME;
}

export function getCategoryTitle(catId: string): string {
  return RECIPE_CATEGORIES.find((c) => c.id === catId)?.titleRu ?? "Универсальные";
}

export function getWbLabel(wbId: string): string {
  return WHITE_BALANCE_MODES.find((w) => w.id === wbId)?.label ?? wbId;
}

export function getGrainLabel(grainId: string): string {
  return GRAIN_EFFECT_OPTIONS.find((g) => g.id === grainId)?.label ?? grainId;
}

export function getChromeLabel(chromeId: string): string {
  return COLOR_CHROME_OPTIONS.find((c) => c.id === chromeId)?.label ?? chromeId;
}
