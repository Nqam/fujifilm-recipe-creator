import React, { useEffect, useRef, useState } from "react";
import jsQR from "jsqr";
import { Camera, Copy, Download, QrCode, Upload, X } from "lucide-react";
import {
  decodeQrFromImageFile,
  decodeRecipeFromString,
  encodeRecipeToQrUrl,
  generateRecipeQrDataUrl,
} from "../lib/qr";
import type { Recipe } from "../types/recipe";

interface ExportModalProps {
  recipe: Recipe;
  onClose: () => void;
}

export const QrExportModal: React.FC<ExportModalProps> = ({ recipe, onClose }) => {
  const [qrUrl, setQrUrl] = useState<string>("");
  const [qrError, setQrError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [copyError, setCopyError] = useState(false);
  const shareLink = encodeRecipeToQrUrl(recipe);

  useEffect(() => {
    let cancelled = false;
    setQrUrl("");
    setQrError(null);
    generateRecipeQrDataUrl(recipe)
      .then((url) => {
        if (!cancelled) setQrUrl(url);
      })
      .catch(() => {
        if (!cancelled) setQrError("Не удалось сгенерировать QR-код (слишком длинные данные).");
      });
    return () => {
      cancelled = true;
    };
  }, [recipe]);

  const copyLink = async () => {
    try {
      await navigator.clipboard.writeText(shareLink);
      setCopyError(false);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopyError(true);
      setTimeout(() => setCopyError(false), 2500);
    }
  };

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h3><QrCode size={18} /> Экспорт QR-кода</h3>
          <button className="icon-btn" onClick={onClose}><X size={18} /></button>
        </div>
        <p className="muted">
          Отсканируйте QR-код на другом устройстве (iPhone или ПК) или через «Мои рецепты → Импорт QR».
        </p>
        <div className="qr-box">
          {qrError ? (
            <div className="alert error">{qrError}</div>
          ) : qrUrl ? (
            <img src={qrUrl} alt={recipe.name} className="qr-image" />
          ) : (
            <div className="muted">Генерация QR…</div>
          )}
          <div className="qr-caption">{recipe.name}</div>
        </div>
        <div className="modal-actions wrap">
          <button className="btn btn-secondary" onClick={copyLink}>
            <Copy size={16} /> {copied ? "Ссылка скопирована" : copyError ? "Нет доступа к буферу" : "Копировать ссылку"}
          </button>
          {qrUrl && (
            <a className="btn btn-primary" href={qrUrl} download={`${recipe.name.replace(/\s+/g, "_")}_qr.png`}>
              <Download size={16} /> Скачать PNG
            </a>
          )}
        </div>
      </div>
    </div>
  );
};

interface ImportModalProps {
  onImport: (recipe: Recipe) => void;
  onClose: () => void;
}

export const QrImportModal: React.FC<ImportModalProps> = ({ onImport, onClose }) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const rafRef = useRef<number>(0);
  const mountedRef = useRef(true);
  const startingRef = useRef(false);
  const [scanning, setScanning] = useState(false);
  const [manualText, setManualText] = useState("");
  const [error, setError] = useState<string | null>(null);

  const stopCamera = () => {
    if (rafRef.current) {
      cancelAnimationFrame(rafRef.current);
      rafRef.current = 0;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    setScanning(false);
  };

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      stopCamera();
    };
  }, []);

  const handleDecoded = (raw: string): boolean => {
    const recipe = decodeRecipeFromString(raw);
    if (!recipe) {
      setError("QR-код не содержит корректный рецепт FujiRecipe.");
      return false;
    }
    stopCamera();
    onImport(recipe);
    onClose();
    return true;
  };

  useEffect(() => {
    if (!scanning || !streamRef.current || !videoRef.current) return;
    const video = videoRef.current;
    video.srcObject = streamRef.current;
    video.play().catch(() => {});

    const canvas = document.createElement("canvas");
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    let lastScanAt = 0;

    const tick = (now: number) => {
      if (!streamRef.current || !videoRef.current || !mountedRef.current) return;
      const v = videoRef.current;
      if (now - lastScanAt >= 200 && v.readyState >= v.HAVE_ENOUGH_DATA && ctx && v.videoWidth > 0) {
        lastScanAt = now;
        const scale = Math.min(1, 640 / Math.max(v.videoWidth, v.videoHeight));
        const tw = Math.max(1, Math.round(v.videoWidth * scale));
        const th = Math.max(1, Math.round(v.videoHeight * scale));
        if (canvas.width !== tw || canvas.height !== th) {
          canvas.width = tw;
          canvas.height = th;
        }
        ctx.drawImage(v, 0, 0, tw, th);
        const img = ctx.getImageData(0, 0, tw, th);
        const code = jsQR(img.data, img.width, img.height);
        if (code?.data && handleDecoded(code.data)) {
          return;
        }
      }
      rafRef.current = requestAnimationFrame(tick);
    };
    rafRef.current = requestAnimationFrame(tick);
    return () => {
      if (rafRef.current) {
        cancelAnimationFrame(rafRef.current);
        rafRef.current = 0;
      }
    };
  }, [scanning]);

  const startCameraScan = async () => {
    if (startingRef.current || scanning) return;
    startingRef.current = true;
    setError(null);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: "environment" },
      });
      if (!mountedRef.current) {
        stream.getTracks().forEach((t) => t.stop());
        return;
      }
      streamRef.current = stream;
      setScanning(true);
    } catch {
      setError("Нет доступа к камере. Можно загрузить фото QR-кода или вставить ссылку/JSON ниже.");
    } finally {
      startingRef.current = false;
    }
  };

  const handleImageFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    setError(null);
    try {
      const data = await decodeQrFromImageFile(file);
      if (!data) {
        setError("Не удалось распознать QR-код на изображении.");
        return;
      }
      handleDecoded(data);
    } catch {
      setError("Не удалось прочитать изображение.");
    }
  };

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true" onClick={() => { stopCamera(); onClose(); }}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h3><QrCode size={18} /> Импорт из QR-кода</h3>
          <button className="icon-btn" onClick={() => { stopCamera(); onClose(); }}><X size={18} /></button>
        </div>

        {error && <div className="alert error">{error}</div>}

        {scanning ? (
          <div className="qr-scanner-box">
            <video ref={videoRef} autoPlay playsInline muted className="qr-video" />
            <button className="btn btn-secondary" onClick={stopCamera}>Остановить камеру</button>
          </div>
        ) : (
          <div className="qr-import-buttons">
            <button className="btn btn-primary" onClick={startCameraScan}>
              <Camera size={16} /> Сканировать камерой
            </button>
            <label className="btn btn-secondary" style={{ cursor: "pointer" }}>
              <Upload size={16} /> Загрузить фото QR
              <input type="file" accept="image/*,.heic,.heif" hidden onChange={handleImageFile} />
            </label>
          </div>
        )}

        <div className="divider-label">или вставьте ссылку / JSON рецепта</div>
        <textarea
          className="input textarea"
          rows={3}
          placeholder="https://nqam.github.io/fujifilm-recipe-creator/?r=... или JSON"
          value={manualText}
          onChange={(e) => setManualText(e.target.value)}
        />
        <div className="modal-actions wrap">
          <button className="btn btn-primary" onClick={() => handleDecoded(manualText)} disabled={!manualText.trim()}>
            Импортировать рецепт
          </button>
        </div>
      </div>
    </div>
  );
};
