import React, { useEffect, useRef, useState } from "react";
import { QrCode, RotateCcw, Save, Usb, Wand2 } from "lucide-react";
import {
  COLOR_CHROME_OPTIONS,
  createNewRecipe,
  D_RANGE_PRIORITY_OPTIONS,
  DYNAMIC_RANGE_OPTIONS,
  FILM_SIMULATIONS,
  getScenePhotoPath,
  getSimInfo,
  GRAIN_EFFECT_OPTIONS,
  PREVIEW_SCENE_CATEGORIES,
  RECIPE_CATEGORIES,
  WHITE_BALANCE_MODES,
  type Recipe,
  type RecipeSettings,
} from "../types/recipe";
import { FujiShaderPreview } from "./FujiShaderPreview";
import { ScenePhotoPicker } from "./ScenePhotoPicker";
import { analyzePhotoFileToRecipe, decodeImageFileToPreviewUrl } from "../lib/photoToRecipe";

interface Props {
  recipe: Recipe;
  baseUrl: string;
  initialMatchNotice?: string | null;
  onChange: (r: Recipe) => void;
  onSave: (r: Recipe) => void;
  onExportQr: (r: Recipe) => void;
  onSendToCamera: (r: Recipe) => void;
}

export const RecipeEditorView: React.FC<Props> = ({
  recipe,
  baseUrl,
  initialMatchNotice,
  onChange,
  onSave,
  onExportQr,
  onSendToCamera,
}) => {
  const [customPhoto, setCustomPhoto] = useState<string | null>(null);
  const initialCat = PREVIEW_SCENE_CATEGORIES.some((c) => c.id === recipe.category)
    ? recipe.category
    : "universal";
  const [sceneCat, setSceneCat] = useState(initialCat);
  const [photoIdx, setPhotoIdx] = useState(1);
  const [savedNotice, setSavedNotice] = useState(false);
  const [analyzingPhoto, setAnalyzingPhoto] = useState(false);
  const [photoMatchBanner, setPhotoMatchBanner] = useState<string | null>(initialMatchNotice || null);
  const mountedRef = useRef(true);
  const savedTimerRef = useRef<number | null>(null);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      if (savedTimerRef.current !== null) clearTimeout(savedTimerRef.current);
    };
  }, []);

  useEffect(() => {
    setPhotoMatchBanner(initialMatchNotice || null);
  }, [initialMatchNotice]);

  useEffect(() => {
    const nextCat = PREVIEW_SCENE_CATEGORIES.some((c) => c.id === recipe.category)
      ? recipe.category
      : "universal";
    setCustomPhoto(null);
    setSceneCat(nextCat);
    setPhotoIdx(1);
  }, [recipe.id]);

  useEffect(() => {
    return () => {
      if (customPhoto) URL.revokeObjectURL(customPhoto);
    };
  }, [customPhoto]);

  const s = recipe.settings;
  const simInfo = getSimInfo(recipe.simulation);
  const sceneAsset = getScenePhotoPath(sceneCat, photoIdx);
  const previewUrl = customPhoto || `${baseUrl}${sceneAsset}`;

  const updateSettings = <K extends keyof RecipeSettings>(key: K, val: RecipeSettings[K]) => {
    onChange({
      ...recipe,
      updated_at: new Date().toISOString().slice(0, 10),
      settings: { ...s, [key]: val },
    });
  };

  const handleAnalyzePhoto = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    setAnalyzingPhoto(true);
    try {
      const res = await analyzePhotoFileToRecipe(file);
      onChange(res.recipe);
      setPhotoMatchBanner(`Подобрано по фото: ${res.reasonRu}`);
    } catch {
      setPhotoMatchBanner("Не удалось декодировать фото. Поддерживаются JPEG, PNG, WebP и HEIC/HEIF.");
    } finally {
      setAnalyzingPhoto(false);
    }
  };

  const handleCustomPhotoFile = async (file: File) => {
    try {
      const url = await decodeImageFileToPreviewUrl(file);
      if (!mountedRef.current) {
        URL.revokeObjectURL(url);
        return;
      }
      setCustomPhoto(url);
    } catch {
      setPhotoMatchBanner("Не удалось загрузить фото (поддерживаются JPEG, PNG, WebP, HEIC/HEIF).");
    }
  };

  const handleSave = () => {
    const savedPreview =
      recipe.category === "black-and-white"
        ? "assets/recipe-previews/black-and-white-01.jpg"
        : sceneAsset;
    onSave({ ...recipe, preview: savedPreview, isUserCreated: true });
    setSavedNotice(true);
    if (savedTimerRef.current !== null) clearTimeout(savedTimerRef.current);
    savedTimerRef.current = window.setTimeout(() => setSavedNotice(false), 2000);
  };

  const handleReset = () => {
    setPhotoMatchBanner(null);
    onChange(createNewRecipe());
  };

  return (
    <div className="editor-layout">
      <div className="editor-preview-col">
        <FujiShaderPreview
          imageUrl={previewUrl}
          simulation={recipe.simulation}
          settings={s}
          splitMode
          interactiveSplit
          className="editor-preview"
        />
        <div className="preview-toolbar">
          <ScenePhotoPicker
            categoryId={sceneCat}
            photoIndex={photoIdx}
            onCategoryChange={(cat) => {
              setCustomPhoto(null);
              setSceneCat(cat);
            }}
            onPhotoIndexChange={(idx) => {
              setCustomPhoto(null);
              setPhotoIdx(idx);
            }}
            onCustomPhotoFile={handleCustomPhotoFile}
          />
        </div>

        {photoMatchBanner && (
          <div className="card" style={{ padding: "10px 12px", fontSize: "0.85rem", marginBottom: 8 }}>
            {photoMatchBanner}
          </div>
        )}

        <div className="editor-actions desktop-only">
          <label className="btn btn-secondary" style={{ cursor: "pointer" }} title="Загрузите JPEG, PNG или HEIC/HEIF — подберём параметры">
            <Wand2 size={16} /> {analyzingPhoto ? "Анализ фото..." : "Рецепт по фото"}
            <input
              type="file"
              accept="image/*,.heic,.heif,image/heic,image/heif"
              hidden
              disabled={analyzingPhoto}
              onChange={handleAnalyzePhoto}
            />
          </label>
          <button className="btn btn-primary" onClick={handleSave}>
            <Save size={16} /> {savedNotice ? "Сохранено!" : "Сохранить в Мои рецепты"}
          </button>
          <button className="btn btn-secondary" onClick={() => onExportQr(recipe)}>
            <QrCode size={16} /> QR-код
          </button>
          <button className="btn btn-secondary" onClick={() => onSendToCamera(recipe)}>
            <Usb size={16} /> В камеру (ПК)
          </button>
          <button className="btn btn-secondary" onClick={handleReset} title="Сбросить к новому рецепту">
            <RotateCcw size={16} /> Сброс
          </button>
        </div>
      </div>

      <div className="editor-controls-col">
        <div className="form-group">
          <label>Название рецепта</label>
          <input
            className="input"
            value={recipe.name}
            onChange={(e) => onChange({ ...recipe, name: e.target.value })}
            placeholder="Например: Kodak Portra 400"
          />
        </div>

        <div className="form-row-2">
          <div className="form-group">
            <label>Категория</label>
            <select
              className="input"
              value={recipe.category}
              onChange={(e) => onChange({ ...recipe, category: e.target.value })}
            >
              {RECIPE_CATEGORIES.map((c) => (
                <option key={c.id} value={c.id}>{c.titleRu}</option>
              ))}
            </select>
          </div>

          <div className="form-group">
            <label>Симуляция плёнки</label>
            <select
              className="input"
              value={recipe.simulation}
              onChange={(e) => onChange({ ...recipe, simulation: e.target.value })}
            >
              {FILM_SIMULATIONS.map((f) => (
                <option key={f.id} value={f.id}>{f.displayName}</option>
              ))}
            </select>
          </div>
        </div>

        <div className="form-row-2">
          <div className="form-group">
            <label>Динамический диапазон</label>
            <select
              className="input"
              value={s.dynamic_range}
              disabled={s.d_range_priority !== "OFF"}
              onChange={(e) => updateSettings("dynamic_range", e.target.value)}
            >
              {DYNAMIC_RANGE_OPTIONS.map((o) => (
                <option key={o.id} value={o.id}>{o.label}</option>
              ))}
            </select>
          </div>
          <div className="form-group">
            <label>D-Range Priority</label>
            <select
              className="input"
              value={s.d_range_priority}
              onChange={(e) => updateSettings("d_range_priority", e.target.value)}
            >
              {D_RANGE_PRIORITY_OPTIONS.map((o) => (
                <option key={o.id} value={o.id}>{o.label}</option>
              ))}
            </select>
          </div>
        </div>

        <div className="form-row-2">
          <div className="form-group">
            <label>Баланс белого</label>
            <select
              className="input"
              value={s.white_balance}
              onChange={(e) => updateSettings("white_balance", e.target.value)}
            >
              {WHITE_BALANCE_MODES.map((w) => (
                <option key={w.id} value={w.id}>{w.label}</option>
              ))}
            </select>
          </div>
          {s.white_balance === "COLOR_TEMP" && (
            <div className="form-group">
              <label>Температура ({s.wb_color_temp} K)</label>
              <input
                type="range"
                min={2500}
                max={10000}
                step={100}
                value={s.wb_color_temp}
                onChange={(e) => updateSettings("wb_color_temp", Number(e.target.value))}
              />
            </div>
          )}
        </div>

        <div className="sliders-grid">
          <SliderRow label="Сдвиг ББ: Красный (R)" value={s.wb_shift_r} min={-9} max={9} step={1} onChange={(v) => updateSettings("wb_shift_r", v)} />
          <SliderRow label="Сдвиг ББ: Синий (B)" value={s.wb_shift_b} min={-9} max={9} step={1} onChange={(v) => updateSettings("wb_shift_b", v)} />
          <SliderRow label="Света (Highlight)" value={s.highlight} min={-2} max={4} step={0.5} disabled={s.d_range_priority !== "OFF"} onChange={(v) => updateSettings("highlight", v)} />
          <SliderRow label="Тени (Shadow)" value={s.shadow} min={-2} max={4} step={0.5} disabled={s.d_range_priority !== "OFF"} onChange={(v) => updateSettings("shadow", v)} />
          <SliderRow label="Цвет (Color)" value={s.color} min={-4} max={4} step={1} disabled={simInfo.isMonochrome} onChange={(v) => updateSettings("color", v)} />
          <SliderRow label="Резкость (Sharpness)" value={s.sharpness} min={-4} max={4} step={1} onChange={(v) => updateSettings("sharpness", v)} />
          <SliderRow label="Шумоподавление (NR)" value={s.high_iso_nr} min={-4} max={4} step={1} onChange={(v) => updateSettings("high_iso_nr", v)} />
          <SliderRow label="Чёткость (Clarity)" value={s.clarity} min={-5} max={5} step={1} onChange={(v) => updateSettings("clarity", v)} />
        </div>

        <div className="form-row-3">
          <div className="form-group">
            <label>Зерно (Grain)</label>
            <select
              className="input"
              value={s.grain_effect}
              onChange={(e) => updateSettings("grain_effect", e.target.value)}
            >
              {GRAIN_EFFECT_OPTIONS.map((g) => (
                <option key={g.id} value={g.id}>{g.label}</option>
              ))}
            </select>
          </div>
          <div className="form-group">
            <label>Color Chrome</label>
            <select
              className="input"
              value={s.color_chrome_effect}
              onChange={(e) => updateSettings("color_chrome_effect", e.target.value)}
            >
              {COLOR_CHROME_OPTIONS.map((c) => (
                <option key={c.id} value={c.id}>{c.label}</option>
              ))}
            </select>
          </div>
          <div className="form-group">
            <label>Color Chrome Blue</label>
            <select
              className="input"
              value={s.color_chrome_fx_blue}
              onChange={(e) => updateSettings("color_chrome_fx_blue", e.target.value)}
            >
              {COLOR_CHROME_OPTIONS.map((c) => (
                <option key={c.id} value={c.id}>{c.label}</option>
              ))}
            </select>
          </div>
        </div>

        {simInfo.supportsMonoToning && (
          <div className="sliders-grid">
            <SliderRow label="Монохром: Тёплый/Холодный (WC)" value={s.mono_wc} min={-18} max={18} step={1} onChange={(v) => updateSettings("mono_wc", v)} />
            <SliderRow label="Монохром: Маджента/Зелёный (MG)" value={s.mono_mg} min={-18} max={18} step={1} onChange={(v) => updateSettings("mono_mg", v)} />
          </div>
        )}

        <div className="form-group">
          <label>Описание / заметки</label>
          <textarea
            className="input textarea"
            rows={2}
            value={recipe.description}
            onChange={(e) => onChange({ ...recipe, description: e.target.value })}
            placeholder="Для каких условий съёмки подходит рецепт..."
          />
        </div>

        <div className="editor-actions mobile-only">
          <label className="btn btn-secondary" style={{ cursor: "pointer" }} title="Рецепт по фото">
            <Wand2 size={16} /> {analyzingPhoto ? "Анализ..." : "По фото"}
            <input
              type="file"
              accept="image/*,.heic,.heif,image/heic,image/heif"
              hidden
              disabled={analyzingPhoto}
              onChange={handleAnalyzePhoto}
            />
          </label>
          <button className="btn btn-primary" onClick={handleSave}>
            <Save size={16} /> {savedNotice ? "Сохранено!" : "Сохранить"}
          </button>
          <button className="btn btn-secondary" onClick={() => onExportQr(recipe)}>
            <QrCode size={16} /> QR
          </button>
          <button className="btn btn-secondary" onClick={() => onSendToCamera(recipe)} title="В камеру">
            <Usb size={16} /> В камеру
          </button>
          <button className="btn btn-secondary" onClick={handleReset} title="Сброс">
            <RotateCcw size={16} />
          </button>
        </div>
      </div>
    </div>
  );
};

const SliderRow: React.FC<{
  label: string;
  value: number;
  min: number;
  max: number;
  step: number;
  disabled?: boolean;
  onChange: (v: number) => void;
}> = ({ label, value, min, max, step, disabled = false, onChange }) => {
  const clampStep = (next: number) => {
    const clamped = Math.max(min, Math.min(max, next));
    return Math.round(clamped * 10) / 10;
  };
  return (
    <div className="slider-row" style={disabled ? { opacity: 0.45, pointerEvents: "none" } : undefined}>
      <div className="slider-header">
        <span>{label}</span>
        <div className="slider-stepper">
          <button type="button" className="step-btn" disabled={disabled} onClick={() => onChange(clampStep(value - step))}>−</button>
          <strong>{value > 0 ? `+${value}` : value}</strong>
          <button type="button" className="step-btn" disabled={disabled} onClick={() => onChange(clampStep(value + step))}>+</button>
        </div>
      </div>
      <input
        type="range"
        min={min}
        max={max}
        step={step}
        value={value}
        disabled={disabled}
        onChange={(e) => onChange(Number(e.target.value))}
      />
    </div>
  );
};
