import React from "react";
import { ChevronLeft, ChevronRight, ImagePlus } from "lucide-react";
import { PREVIEW_SCENE_CATEGORIES, SCENE_PHOTO_COUNT } from "../types/recipe";

interface Props {
  categoryId: string;
  photoIndex: number;
  onCategoryChange: (catId: string) => void;
  onPhotoIndexChange: (idx: number) => void;
  onCustomPhotoFile: (file: File) => void;
}

export const ScenePhotoPicker: React.FC<Props> = ({
  categoryId,
  photoIndex,
  onCategoryChange,
  onPhotoIndexChange,
  onCustomPhotoFile,
}) => {
  const prevPhoto = () => {
    onPhotoIndexChange(photoIndex <= 1 ? SCENE_PHOTO_COUNT : photoIndex - 1);
  };
  const nextPhoto = () => {
    onPhotoIndexChange(photoIndex >= SCENE_PHOTO_COUNT ? 1 : photoIndex + 1);
  };

  return (
    <div className="scene-picker-row">
      <select
        className="input select-sm"
        style={{ width: "auto", flex: "1 1 150px" }}
        value={categoryId}
        onChange={(e) => {
          onCategoryChange(e.target.value);
          onPhotoIndexChange(1);
        }}
      >
        {PREVIEW_SCENE_CATEGORIES.map((c) => (
          <option key={c.id} value={c.id}>
            Сцена: {c.titleRu}
          </option>
        ))}
      </select>

      <div className="photo-stepper">
        <button type="button" className="step-btn" onClick={prevPhoto} title="Предыдущее фото">
          <ChevronLeft size={14} />
        </button>
        <span className="muted small" style={{ minWidth: 38, textAlign: "center" }}>
          {photoIndex}/{SCENE_PHOTO_COUNT}
        </span>
        <button type="button" className="step-btn" onClick={nextPhoto} title="Следующее фото">
          <ChevronRight size={14} />
        </button>
      </div>

      <label className="btn btn-secondary btn-sm" style={{ cursor: "pointer" }}>
        <ImagePlus size={15} /> Своё фото
        <input
          type="file"
          accept="image/*,.heic,.heif,image/heic,image/heif"
          hidden
          onChange={(e) => {
            const file = e.target.files?.[0];
            if (file) onCustomPhotoFile(file);
            e.target.value = "";
          }}
        />
      </label>
    </div>
  );
};
