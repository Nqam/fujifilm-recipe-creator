import React, { useEffect, useMemo, useRef, useState } from "react";
import { Bookmark, ChevronLeft, ChevronRight, Download, Edit3, Eye, QrCode, Usb, X } from "lucide-react";
import {
  D_RANGE_PRIORITY_OPTIONS,
  DYNAMIC_RANGE_OPTIONS,
  getCategoryTitle,
  getChromeLabel,
  getGrainLabel,
  getSimInfo,
  getWbLabel,
  RECIPE_CATEGORIES,
  type Recipe,
} from "../types/recipe";
import { FujiShaderPreview } from "./FujiShaderPreview";

interface Props {
  recipe: Recipe;
  baseUrl: string;
  isFavorite: boolean;
  onToggleFavorite: () => void;
  onEdit: () => void;
  onShowQr: () => void;
  onSendToCamera: () => void;
  onClose: () => void;
}

function buildCarouselImages(recipe: Recipe, baseUrl: string): string[] {
  const validCat = RECIPE_CATEGORIES.some((c) => c.id === recipe.category)
    ? recipe.category
    : "universal";
  const list: string[] = [];
  if (recipe.preview) {
    list.push(`${baseUrl}${recipe.preview}`);
  }
  for (let i = 1; i <= 6 && list.length < 5; i++) {
    const num = String(i).padStart(2, "0");
    const candidate = `${baseUrl}assets/recipe-previews/${validCat}-${num}.jpg`;
    if (!list.includes(candidate)) {
      list.push(candidate);
    }
  }
  return list.slice(0, 5);
}

export const RecipeDetailModal: React.FC<Props> = ({
  recipe,
  baseUrl,
  isFavorite,
  onToggleFavorite,
  onEdit,
  onShowQr,
  onSendToCamera,
  onClose,
}) => {
  const [bypass, setBypass] = useState(false);
  const [splitMode, setSplitMode] = useState(true);
  const [slideIdx, setSlideIdx] = useState(0);
  const touchStart = useRef<{ x: number; y: number } | null>(null);

  useEffect(() => {
    setSlideIdx(0);
  }, [recipe.id]);

  const sim = getSimInfo(recipe.simulation);
  const s = recipe.settings;
  const images = useMemo(() => buildCarouselImages(recipe, baseUrl), [recipe, baseUrl]);
  const currentImgUrl = images[slideIdx] || images[0];

  const prevSlide = () => setSlideIdx((i) => (i - 1 + images.length) % images.length);
  const nextSlide = () => setSlideIdx((i) => (i + 1) % images.length);

  const exportJson = () => {
    const blob = new Blob([JSON.stringify(recipe, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `${recipe.id}.json`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  const drLabel = DYNAMIC_RANGE_OPTIONS.find((o) => o.id === s.dynamic_range)?.label || s.dynamic_range;
  const drpLabel = D_RANGE_PRIORITY_OPTIONS.find((o) => o.id === s.d_range_priority)?.label || s.d_range_priority;

  const rows: Array<[string, string]> = [
    ["Симуляция плёнки", sim.displayName],
    ["Динамический диапазон", drLabel],
    ["Приоритет D-Range", drpLabel],
    ["Баланс белого", `${getWbLabel(s.white_balance)}${s.white_balance === "COLOR_TEMP" ? ` (${s.wb_color_temp}K)` : ""}`],
    ["Сдвиг ББ (R / B)", `R: ${s.wb_shift_r >= 0 ? `+${s.wb_shift_r}` : s.wb_shift_r}  ·  B: ${s.wb_shift_b >= 0 ? `+${s.wb_shift_b}` : s.wb_shift_b}`],
    ["Света (Highlight)", `${s.highlight >= 0 ? `+${s.highlight}` : s.highlight}`],
    ["Тени (Shadow)", `${s.shadow >= 0 ? `+${s.shadow}` : s.shadow}`],
    ["Цвет (Color)", `${s.color >= 0 ? `+${s.color}` : s.color}`],
    ["Резкость (Sharpness)", `${s.sharpness >= 0 ? `+${s.sharpness}` : s.sharpness}`],
    ["Шумоподавление (NR)", `${s.high_iso_nr >= 0 ? `+${s.high_iso_nr}` : s.high_iso_nr}`],
    ["Чёткость (Clarity)", `${s.clarity >= 0 ? `+${s.clarity}` : s.clarity}`],
    ["Зерно (Grain Effect)", getGrainLabel(s.grain_effect)],
    ["Color Chrome Effect", getChromeLabel(s.color_chrome_effect)],
    ["Color Chrome FX Blue", getChromeLabel(s.color_chrome_fx_blue)],
  ];
  if (sim.supportsMonoToning) {
    rows.push(["Монохромный тон (WC / MG)", `WC: ${s.mono_wc} · MG: ${s.mono_mg}`]);
  }

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true" onClick={onClose}>
      <div className="modal-card modal-large" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <div>
            <h3>{recipe.name}</h3>
            <div className="muted small">{sim.displayName} · {getCategoryTitle(recipe.category)}</div>
          </div>
          <div className="row-gap">
            <button className={`icon-btn ${isFavorite ? "active" : ""}`} onClick={onToggleFavorite} title="В избранное">
              <Bookmark size={18} fill={isFavorite ? "currentColor" : "none"} />
            </button>
            <button className="icon-btn" onClick={onClose}><X size={18} /></button>
          </div>
        </div>

        <div
          className="carousel-wrap"
          onTouchStart={(e) => {
            touchStart.current = { x: e.touches[0].clientX, y: e.touches[0].clientY };
          }}
          onTouchEnd={(e) => {
            if (!touchStart.current) return;
            const dx = e.changedTouches[0].clientX - touchStart.current.x;
            const dy = e.changedTouches[0].clientY - touchStart.current.y;
            touchStart.current = null;
            if (Math.abs(dx) > 40 && Math.abs(dx) > Math.abs(dy) * 1.3) {
              if (dx > 0) prevSlide();
              else nextSlide();
            }
          }}
        >
          <FujiShaderPreview
            imageUrl={currentImgUrl}
            simulation={recipe.simulation}
            settings={s}
            splitMode={splitMode}
            initialSplit={0.5}
            interactiveSplit={false}
            bypass={bypass}
            className="detail-preview"
          />
          <button type="button" className="carousel-btn prev" onClick={prevSlide} title="Предыдущее фото">
            <ChevronLeft size={18} />
          </button>
          <button type="button" className="carousel-btn next" onClick={nextSlide} title="Следующее фото">
            <ChevronRight size={18} />
          </button>
          <div className="carousel-dots">
            {images.map((_, idx) => (
              <button
                key={idx}
                type="button"
                className={`carousel-dot ${idx === slideIdx ? "active" : ""}`}
                onClick={() => setSlideIdx(idx)}
                aria-label={`Фото ${idx + 1}`}
              />
            ))}
          </div>
        </div>

        <div className="preview-controls">
          <button className={`chip ${splitMode && !bypass ? "active" : ""}`} onClick={() => { setBypass(false); setSplitMode(!splitMode); }}>
            До / После
          </button>
          <button className={`chip ${bypass ? "active" : ""}`} onClick={() => setBypass(!bypass)}>
            <Eye size={14} /> {bypass ? "Показать эффект" : "Оригинал"}
          </button>
          <span className="muted small" style={{ marginLeft: "auto", alignSelf: "center" }}>
            Фото {slideIdx + 1} из {images.length}
          </span>
        </div>

        {recipe.description && <p className="recipe-desc">{recipe.description}</p>}

        <div className="settings-table">
          {rows.map(([label, val]) => (
            <div key={label} className="settings-row">
              <span className="muted">{label}</span>
              <strong>{val}</strong>
            </div>
          ))}
        </div>

        <div className="modal-actions wrap">
          <button className="btn btn-primary" onClick={onSendToCamera}>
            <Usb size={16} /> В камеру (ПК)
          </button>
          <button className="btn btn-secondary" onClick={onEdit}>
            <Edit3 size={16} /> В конструктор
          </button>
          <button className="btn btn-secondary" onClick={onShowQr}>
            <QrCode size={16} /> QR-код
          </button>
          <button className="btn btn-secondary" onClick={exportJson}>
            <Download size={16} /> JSON
          </button>
        </div>
      </div>
    </div>
  );
};
