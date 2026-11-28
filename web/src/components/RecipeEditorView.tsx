import React, { useEffect, useState } from "react";
import { ImagePlus, QrCode, RotateCcw, Save, Usb } from "lucide-react";
import {
  COLOR_CHROME_OPTIONS,
  createNewRecipe,
  D_RANGE_PRIORITY_OPTIONS,
  DYNAMIC_RANGE_OPTIONS,
  FILM_SIMULATIONS,
  getSimInfo,
  GRAIN_EFFECT_OPTIONS,
  RECIPE_CATEGORIES,
  WHITE_BALANCE_MODES,
  type Recipe,
  type RecipeSettings,
} from "../types/recipe";
import { FujiShaderPreview } from "./FujiShaderPreview";

interface Props {
  recipe: Recipe;
  baseUrl: string;
  onChange: (r: Recipe) => void;
  onSave: (r: Recipe) => void;
  onExportQr: (r: Recipe) => void;
  onSendToCamera: (r: Recipe) => void;
}

export const RecipeEditorView: React.FC<Props> = ({
  recipe,
  baseUrl,
  onChange,
  onSave,
  onExportQr,
  onSendToCamera,
}) => {
  const [customPhoto, setCustomPhoto] = useState<string | null>(null);
  const [sceneAsset, setSceneAsset] = useState(
    recipe.preview || "assets/recipe-previews/universal-01.jpg"
  );
  const [savedNotice, setSavedNotice] = useState(false);

  useEffect(() => {
    setSceneAsset(recipe.preview || "assets/recipe-previews/universal-01.jpg");
  }, [recipe.id, recipe.preview]);

  useEffect(() => {
    return () => {
      if (customPhoto) URL.revokeObjectURL(customPhoto);
    };
  }, [customPhoto]);

  const s = recipe.settings;
  const simInfo = getSimInfo(recipe.simulation);
  const previewUrl = customPhoto || `${baseUrl}${sceneAsset}`;

  const updateSettings = <K extends keyof RecipeSettings>(key: K, val: RecipeSettings[K]) => {
    onChange({
      ...recipe,
      updated_at: new Date().toISOString().slice(0, 10),
      settings: { ...s, [key]: val },
    });
  };

  const handlePhotoUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const url = URL.createObjectURL(file);
    setCustomPhoto(url);
    e.target.value = "";
  };

  const handleSave = () => {
    onSave({ ...recipe, preview: sceneAsset, isUserCreated: true });
    setSavedNotice(true);
    setTimeout(() => setSavedNotice(false), 2000);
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
          <select
            className="input select-sm"
            value={sceneAsset}
            onChange={(e) => {
              setCustomPhoto(null);
              setSceneAsset(e.target.value);
            }}
          >
            {RECIPE_CATEGORIES.map((c) => (
              <option key={c.id} value={c.previewAsset}>
                Сцена: {c.titleRu}
              </option>
            ))}
          </select>
          <label className="btn btn-secondary btn-sm" style={{ cursor: "pointer" }}>
            <ImagePlus size={15} /> Своё фото
            <input type="file" accept="image/*" hidden onChange={handlePhotoUpload} />
          </label>
        </div>

        <div className="editor-actions desktop-only">
          <button className="btn btn-primary" onClick={handleSave}>
            <Save size={16} /> {savedNotice ? "Сохранено!" : "Сохранить в Мои рецепты"}
          </button>
          <button className="btn btn-secondary" onClick={() => onExportQr(recipe)}>
            <QrCode size={16} /> QR-код
          </button>
          <button className="btn btn-secondary" onClick={() => onSendToCamera(recipe)}>
            <Usb size={16} /> В камеру (ПК)
          </button>
          <button className="btn btn-secondary" onClick={() => onChange(createNewRecipe())} title="Сбросить к новому рецепту">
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
          <SliderRow label="Света (Highlight)" value={s.highlight} min={-2} max={4} step={0.5} onChange={(v) => updateSettings("highlight", v)} />
          <SliderRow label="Тени (Shadow)" value={s.shadow} min={-2} max={4} step={0.5} onChange={(v) => updateSettings("shadow", v)} />
          <SliderRow label="Цвет (Color)" value={s.color} min={-4} max={4} step={1} onChange={(v) => updateSettings("color", v)} />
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
          <button className="btn btn-primary" onClick={handleSave}>
            <Save size={16} /> {savedNotice ? "Сохранено!" : "Сохранить"}
          </button>
          <button className="btn btn-secondary" onClick={() => onExportQr(recipe)}>
            <QrCode size={16} /> QR
          </button>
          <button className="btn btn-secondary" onClick={() => onChange(createNewRecipe())} title="Сброс">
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
  onChange: (v: number) => void;
}> = ({ label, value, min, max, step, onChange }) => {
  const clampStep = (next: number) => {
    const clamped = Math.max(min, Math.min(max, next));
    return Math.round(clamped * 10) / 10;
  };
  return (
    <div className="slider-row">
      <div className="slider-header">
        <span>{label}</span>
        <div className="slider-stepper">
          <button type="button" className="step-btn" onClick={() => onChange(clampStep(value - step))}>−</button>
          <strong>{value > 0 ? `+${value}` : value}</strong>
          <button type="button" className="step-btn" onClick={() => onChange(clampStep(value + step))}>+</button>
        </div>
      </div>
      <input
        type="range"
        min={min}
        max={max}
        step={step}
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
      />
    </div>
  );
};
