import React, { useEffect, useState } from "react";
import { AlertTriangle, CheckCircle2, Copy, Download, ImagePlus, RefreshCw, Smartphone, Unplug, Usb } from "lucide-react";
import { isBridgeRunning } from "../lib/bridge";
import {
  connectFujiCamera,
  isWebUsbSupported,
  readSlot,
  writeRecipeToSlot,
  type CameraSlotState,
  type ConnectedCamera,
} from "../lib/camera";
import { getCachedThumbnail, renderRecipeThumbnail } from "../lib/thumbRenderer";
import { createNewRecipe, getSimInfo, RECIPE_CATEGORIES, type Recipe, type RecipeSettings } from "../types/recipe";

interface Props {
  baseUrl: string;
  camera: ConnectedCamera | null;
  onCameraChange: (c: ConnectedCamera | null) => void;
  recipes: Recipe[];
  selectedRecipeToWrite: Recipe | null;
  onSelectRecipeToWrite: (r: Recipe) => void;
  onCopySlotToEditor: (r: Recipe) => void;
}

const StaticSplitThumb: React.FC<{
  imageUrl: string;
  simulation: string;
  settings: RecipeSettings;
  alt: string;
  className?: string;
}> = ({ imageUrl, simulation, settings, alt, className = "" }) => {
  const [src, setSrc] = useState(
    () => getCachedThumbnail(imageUrl, simulation, settings, true) || imageUrl
  );

  useEffect(() => {
    let cancelled = false;
    const cached = getCachedThumbnail(imageUrl, simulation, settings, true);
    if (cached) {
      setSrc(cached);
      return;
    }
    setSrc(imageUrl);
    renderRecipeThumbnail(imageUrl, simulation, settings, true).then((url) => {
      if (!cancelled) setSrc(url);
    });
    return () => {
      cancelled = true;
    };
  }, [imageUrl, simulation, settings]);

  return (
    <div className={`slot-preview-wrap ${className}`}>
      <div className="preview-stage">
        <img src={src} alt={alt} className="preview-canvas" />
        <div className="split-divider" style={{ left: "50%" }} />
        <span className="preview-badge left">До</span>
        <span className="preview-badge right">После</span>
      </div>
    </div>
  );
};

export const CameraView: React.FC<Props> = ({
  baseUrl,
  camera,
  onCameraChange,
  recipes,
  selectedRecipeToWrite,
  onSelectRecipeToWrite,
  onCopySlotToEditor,
}) => {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const [bridgeDetected, setBridgeDetected] = useState(false);
  const [sceneAsset, setSceneAsset] = useState("assets/recipe-previews/universal-01.jpg");
  const [customPhotoUrl, setCustomPhotoUrl] = useState<string | null>(null);

  const webUsbOk = isWebUsbSupported();
  const isWindows = typeof navigator !== "undefined" && /windows/i.test(navigator.userAgent);

  useEffect(() => {
    isBridgeRunning().then(setBridgeDetected);
  }, []);

  useEffect(() => {
    return () => {
      if (customPhotoUrl) URL.revokeObjectURL(customPhotoUrl);
    };
  }, [customPhotoUrl]);

  const handlePhotoUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setCustomPhotoUrl(URL.createObjectURL(file));
    e.target.value = "";
  };

  const handleConnect = async () => {
    setError(null);
    setStatusMsg(null);
    setBusy(true);
    try {
      const conn = await connectFujiCamera();
      onCameraChange(conn);
      setStatusMsg(`Подключено: ${conn.model} (${conn.usbModeLabel})`);
    } catch (err) {
      const msg = err instanceof Error ? err.message : "Не удалось подключиться к камере.";
      if (msg.includes("Access denied") || msg.includes("SecurityError") || msg.includes("claim")) {
        setError(
          "Windows/macOS заблокировал прямой доступ браузера к USB-порту камеры (Access denied). " +
          "1) Закройте Fujifilm X RAW Studio, Проводник/Фото и другие программы работы с камерой. " +
          "2) На Windows запустите FujiBridge.cmd (кнопка «Скачать FujiBridge для Windows») — установка драйверов не потребуется."
        );
      } else {
        setError(msg);
      }
    } finally {
      setBusy(false);
    }
  };

  const handleDisconnect = async () => {
    if (camera) {
      await camera.client.closeSession();
      onCameraChange(null);
      setStatusMsg(null);
      setError(null);
    }
  };

  const handleRefreshSlots = async () => {
    if (!camera) return;
    setBusy(true);
    setError(null);
    try {
      const slots: CameraSlotState[] = [];
      for (let i = 1; i <= 4; i++) {
        const s = await readSlot(camera.client, i);
        if (s) slots.push(s);
      }
      onCameraChange({ ...camera, slots });
      setStatusMsg("Слоты C1–C4 обновлены.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ошибка чтения слотов.");
    } finally {
      setBusy(false);
    }
  };

  const handleWriteSlot = async (slot: number) => {
    if (!camera || !selectedRecipeToWrite) return;
    setBusy(true);
    setError(null);
    setStatusMsg(null);
    try {
      const { slotState, warnings } = await writeRecipeToSlot(camera.client, slot, selectedRecipeToWrite);
      if (slotState) {
        onCameraChange({
          ...camera,
          slots: camera.slots.map((s) => (s.slot === slot ? slotState : s)),
        });
      }
      if (warnings.length > 0) {
        setStatusMsg(`Рецепт «${selectedRecipeToWrite.name}» записан в C${slot}. Пропущено камерой: ${warnings.join(", ")}.`);
      } else {
        setStatusMsg(`Рецепт «${selectedRecipeToWrite.name}» успешно записан в слот C${slot}!`);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ошибка записи в камеру.");
    } finally {
      setBusy(false);
    }
  };

  const copyToEditor = (slot: CameraSlotState) => {
    const r = createNewRecipe({
      name: slot.name || `Из камеры C${slot.slot}`,
      simulation: slot.simulation,
      settings: { ...slot.settings },
      description: `Скопировано из слота C${slot.slot} камеры`,
    });
    onCopySlotToEditor(r);
  };

  const activeSceneUrl = customPhotoUrl || `${baseUrl}${sceneAsset}`;

  return (
    <div className="camera-page">
      <div className="card">
        <div className="card-header-row">
          <div>
            <h2>Подключение камеры (Fujifilm X-M5)</h2>
            <p className="muted">
              На камере выберите: Настройки → Настройка подключения → Режим USB → <strong>USB RAW CONV. / BACKUP RESTORE</strong>.
            </p>
          </div>
        </div>

        {!webUsbOk && !bridgeDetected ? (
          <div className="alert warning">
            <Smartphone size={20} />
            <div>
              <strong>Прямой USB-перенос недоступен на iPhone / Safari</strong>
              <p>
                Браузеры на iOS (Safari и др.) блокируют WebUSB на уровне системы. Чтобы записать рецепт в камеру:
                создайте или отредактируйте его на iPhone, откройте <strong>«Мои рецепты → QR-код»</strong>, отсканируйте QR на ПК в Chrome/Edge и запишите в камеру там.
              </p>
            </div>
          </div>
        ) : !camera ? (
          <div className="camera-connect-box">
            <div className="row-gap wrap">
              <button className="btn btn-primary btn-lg" onClick={handleConnect} disabled={busy}>
                <Usb size={18} /> {busy ? "Подключение..." : bridgeDetected ? "Подключить через FujiBridge" : "Подключить Fujifilm по USB"}
              </button>
              {isWindows && !bridgeDetected && (
                <a
                  className="btn btn-secondary"
                  href={`${import.meta.env.BASE_URL}FujiBridge.cmd`}
                  download="FujiBridge.cmd"
                >
                  <Download size={16} /> Скачать FujiBridge для Windows
                </a>
              )}
            </div>
            {isWindows && (
              <p className="muted small" style={{ marginTop: 10 }}>
                {bridgeDetected
                  ? "FujiBridge запущен — подключение пройдёт через стандартный драйвер Windows без Zadig."
                  : "Для Windows без установки драйверов (Zadig): скачайте и запустите FujiBridge.cmd, затем нажмите «Подключить»."}
              </p>
            )}
          </div>
        ) : (
          <div className="camera-connected-bar">
            <div className="row-gap">
              <CheckCircle2 size={20} className="text-success" />
              <div>
                <strong>{camera.model}</strong>
                <div className="muted small">{camera.usbModeLabel}</div>
              </div>
            </div>
            <div className="row-gap">
              <button className="btn btn-secondary btn-sm" onClick={handleRefreshSlots} disabled={busy}>
                <RefreshCw size={15} /> Обновить
              </button>
              <button className="btn btn-secondary btn-sm" onClick={handleDisconnect}>
                <Unplug size={15} /> Отключить
              </button>
            </div>
          </div>
        )}

        {error && (
          <div className="alert error" style={{ marginTop: 12 }}>
            <AlertTriangle size={18} /> <span>{error}</span>
          </div>
        )}
        {statusMsg && (
          <div className="alert success" style={{ marginTop: 12 }}>
            <CheckCircle2 size={18} /> <span>{statusMsg}</span>
          </div>
        )}
      </div>

      {camera && !camera.canWrite && (
        <div className="alert warning">
          <AlertTriangle size={18} />
          <span>Камера подключена в режиме «{camera.usbModeLabel}». Переключите режим USB в меню камеры на «USB RAW CONV. / BACKUP RESTORE» и переподключитесь.</span>
        </div>
      )}

      {camera && camera.canWrite && (
        <>
          <div className="card">
            <div className="card-header-row" style={{ marginBottom: 10 }}>
              <h3 style={{ margin: 0 }}>Рецепт для записи в камеру</h3>
              <div className="row-gap wrap">
                <select
                  className="input select-sm"
                  style={{ width: "auto" }}
                  value={sceneAsset}
                  onChange={(e) => {
                    setCustomPhotoUrl(null);
                    setSceneAsset(e.target.value);
                  }}
                >
                  {RECIPE_CATEGORIES.map((c) => (
                    <option key={c.id} value={c.previewAsset}>
                      Фото: {c.titleRu}
                    </option>
                  ))}
                </select>
                <label className="btn btn-secondary btn-sm" style={{ cursor: "pointer" }}>
                  <ImagePlus size={15} /> Своё фото
                  <input type="file" accept="image/*" hidden onChange={handlePhotoUpload} />
                </label>
              </div>
            </div>
            <select
              className="input"
              value={selectedRecipeToWrite?.id || ""}
              onChange={(e) => {
                const found = recipes.find((r) => r.id === e.target.value);
                if (found) onSelectRecipeToWrite(found);
              }}
            >
              <option value="" disabled>Выберите рецепт...</option>
              {recipes.map((r) => (
                <option key={r.id} value={r.id}>
                  {r.name} ({getSimInfo(r.simulation).shortName})
                </option>
              ))}
            </select>

            {selectedRecipeToWrite && (
              <div className="selected-recipe-preview">
                <StaticSplitThumb
                  imageUrl={customPhotoUrl || `${baseUrl}${selectedRecipeToWrite.preview || sceneAsset}`}
                  simulation={selectedRecipeToWrite.simulation}
                  settings={selectedRecipeToWrite.settings}
                  alt={selectedRecipeToWrite.name}
                  className="selected-thumb-box"
                />
                <div className="selected-recipe-meta">
                  <strong>{selectedRecipeToWrite.name}</strong>
                  <div className="muted small">{getSimInfo(selectedRecipeToWrite.simulation).displayName}</div>
                  <div className="card-specs muted">
                    {selectedRecipeToWrite.settings.dynamic_range} · R{selectedRecipeToWrite.settings.wb_shift_r >= 0 ? `+${selectedRecipeToWrite.settings.wb_shift_r}` : selectedRecipeToWrite.settings.wb_shift_r} B{selectedRecipeToWrite.settings.wb_shift_b >= 0 ? `+${selectedRecipeToWrite.settings.wb_shift_b}` : selectedRecipeToWrite.settings.wb_shift_b} · H{selectedRecipeToWrite.settings.highlight} S{selectedRecipeToWrite.settings.shadow}
                  </div>
                </div>
              </div>
            )}
          </div>

          <div className="slots-grid">
            {camera.slots.map((slot) => (
              <div key={slot.slot} className="card slot-card">
                <StaticSplitThumb
                  imageUrl={activeSceneUrl}
                  simulation={slot.simulation}
                  settings={slot.settings}
                  alt={`Слот C${slot.slot}`}
                />
                <div className="slot-header" style={{ marginTop: 10 }}>
                  <span className="slot-badge">C{slot.slot}</span>
                  <strong>{slot.name}</strong>
                </div>
                <div className="muted small">{getSimInfo(slot.simulation).displayName}</div>
                <div className="muted small">
                  DR: {slot.settings.dynamic_range} · ББ: R{slot.settings.wb_shift_r} B{slot.settings.wb_shift_b} · H:{slot.settings.highlight} S:{slot.settings.shadow}
                </div>
                <div className="slot-actions">
                  <button className="btn btn-secondary btn-sm" onClick={() => copyToEditor(slot)}>
                    <Copy size={14} /> В конструктор
                  </button>
                  <button
                    className="btn btn-primary btn-sm"
                    disabled={busy || !selectedRecipeToWrite}
                    onClick={() => handleWriteSlot(slot.slot)}
                  >
                    <Usb size={14} /> Записать в C{slot.slot}
                  </button>
                </div>
              </div>
            ))}
          </div>
        </>
      )}
    </div>
  );
};
