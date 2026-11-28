import React, { useState } from "react";
import { Bookmark, Download, Edit3, Eye, QrCode, Usb, X } from "lucide-react";
import {
  getCategoryTitle,
  getChromeLabel,
  getGrainLabel,
  getSimInfo,
  getWbLabel,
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
  const sim = getSimInfo(recipe.simulation);
  const s = recipe.settings;
  const imgUrl = `${baseUrl}${recipe.preview || "assets/recipe-previews/universal-01.jpg"}`;

  const exportJson = () => {
    const blob = new Blob([JSON.stringify(recipe, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `${recipe.id}.json`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const rows: Array<[string, string]> = [
    ["Симуляция плёнки", sim.displayName],
    ["Динамический диапазон", s.dynamic_range],
    ["Приоритет D-Range", s.d_range_priority],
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
    <div className="modal-backdrop" onClick={onClose}>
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

        <FujiShaderPreview
          imageUrl={imgUrl}
          simulation={recipe.simulation}
          settings={s}
          splitMode={splitMode}
          interactiveSplit
          bypass={bypass}
          className="detail-preview"
        />

        <div className="preview-controls">
          <button className={`chip ${splitMode && !bypass ? "active" : ""}`} onClick={() => { setBypass(false); setSplitMode(!splitMode); }}>
            До / После
          </button>
          <button className={`chip ${bypass ? "active" : ""}`} onClick={() => setBypass(!bypass)}>
            <Eye size={14} /> {bypass ? "Показать эффект" : "Оригинал"}
          </button>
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
