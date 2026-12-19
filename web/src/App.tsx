import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  Bookmark,
  Camera,
  ChevronLeft,
  ChevronRight,
  Film,
  FolderHeart,
  Monitor,
  Moon,
  Plus,
  QrCode,
  RefreshCw,
  Search,
  Sliders,
  Smartphone,
  Sun,
  Trash2,
  Upload,
  Usb,
  Wand2,
  X,
} from "lucide-react";
import { CameraView } from "./components/CameraView";
import { QrExportModal, QrImportModal } from "./components/QrModal";
import { RecipeDetailModal } from "./components/RecipeDetailModal";
import { RecipeEditorView } from "./components/RecipeEditorView";
import { isWebUsbSupported, type ConnectedCamera } from "./lib/camera";
import { decodeRecipeFromString } from "./lib/qr";
import { analyzePhotoFileToRecipe } from "./lib/photoToRecipe";
import { getCachedThumbnail, renderRecipeThumbnail } from "./lib/thumbRenderer";
import {
  checkRemoteVersion,
  loadFavorites,
  loadTheme,
  loadUserRecipes,
  loadViewMode,
  saveFavorites,
  saveTheme,
  saveUserRecipes,
  saveViewMode,
  type ViewMode,
} from "./lib/storage";
import {
  createNewRecipe,
  getCategoryTitle,
  getSimInfo,
  RECIPE_CATEGORIES,
  type Recipe,
  type RecipeIndex,
} from "./types/recipe";

declare const __APP_VERSION__: string;
type TabId = "library" | "my" | "editor" | "camera";

const BASE_URL = import.meta.env.BASE_URL || "/fujifilm-recipe-creator/";

export const App: React.FC = () => {
  const [tab, setTab] = useState<TabId>("library");
  const [theme, setTheme] = useState<"dark" | "light">(loadTheme);
  const [viewMode, setViewMode] = useState<ViewMode>(loadViewMode);
  const [catalogRecipes, setCatalogRecipes] = useState<Recipe[]>([]);
  const [userRecipes, setUserRecipes] = useState<Recipe[]>(loadUserRecipes);
  const [favorites, setFavorites] = useState<Set<string>>(loadFavorites);
  const [loading, setLoading] = useState(true);

  const [search, setSearch] = useState("");
  const [selectedCat, setSelectedCat] = useState<string>("all");
  const [onlyFavs, setOnlyFavs] = useState(false);

  const [detailRecipe, setDetailRecipe] = useState<Recipe | null>(null);
  const [editorRecipe, setEditorRecipe] = useState<Recipe>(() => createNewRecipe());
  const [cameraRecipe, setCameraRecipe] = useState<Recipe | null>(null);
  const [camera, setCamera] = useState<ConnectedCamera | null>(null);
  const cameraRef = React.useRef<ConnectedCamera | null>(null);
  cameraRef.current = camera;

  useEffect(() => {
    if (!isWebUsbSupported()) return;
    const onDisconnect = (ev: USBConnectionEvent) => {
      if (cameraRef.current && !cameraRef.current.viaBridge) {
        const currentModel = cameraRef.current.model.toLowerCase();
        const devName = (ev.device?.productName || "").toLowerCase();
        if (devName && currentModel && !currentModel.includes(devName) && ev.device.vendorId !== 0x04cb) {
          return;
        }
        cameraRef.current.client.closeSession().catch(() => {});
        setCamera(null);
        showToast("Камера отключена от USB");
      }
    };
    navigator.usb.addEventListener("disconnect", onDisconnect);
    return () => {
      navigator.usb.removeEventListener("disconnect", onDisconnect);
      cameraRef.current?.client.closeSession().catch(() => {});
    };
  }, []);

  const [qrExportRecipe, setQrExportRecipe] = useState<Recipe | null>(null);
  const [showQrImport, setShowQrImport] = useState(false);
  const [updateAvailable, setUpdateAvailable] = useState(false);
  const [updatingApp, setUpdatingApp] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const toastTimerRef = useRef<number | null>(null);
  const [photoMatchNotice, setPhotoMatchNotice] = useState<string | null>(null);
  const [analyzingMyPhoto, setAnalyzingMyPhoto] = useState(false);

  const showToast = useCallback((msg: string) => {
    setToast(msg);
    if (toastTimerRef.current !== null) clearTimeout(toastTimerRef.current);
    toastTimerRef.current = window.setTimeout(() => setToast(null), 3000);
  }, []);

  useEffect(() => {
    document.documentElement.setAttribute("data-theme", theme);
    const metaTheme = document.querySelector('meta[name="theme-color"]');
    if (metaTheme) {
      metaTheme.setAttribute("content", theme === "light" ? "#f4f5f7" : "#121417");
    }
    saveTheme(theme);
  }, [theme]);

  useEffect(() => {
    saveViewMode(viewMode);
  }, [viewMode]);

  useEffect(() => {
    saveUserRecipes(userRecipes);
  }, [userRecipes]);

  useEffect(() => {
    saveFavorites(favorites);
  }, [favorites]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== "Escape") return;
      if (qrExportRecipe) setQrExportRecipe(null);
      else if (showQrImport) setShowQrImport(false);
      else if (detailRecipe) setDetailRecipe(null);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [qrExportRecipe, showQrImport, detailRecipe]);

  const qrHandledRef = React.useRef(false);

  // Check for QR link ?r=... on startup
  useEffect(() => {
    if (qrHandledRef.current) return;
    const params = new URLSearchParams(window.location.search);
    if (params.has("r")) {
      qrHandledRef.current = true;
      const decoded = decodeRecipeFromString(window.location.href);
      if (decoded) {
        setUserRecipes((prev) => [decoded, ...prev]);
        setDetailRecipe(decoded);
        showToast(`Рецепт «${decoded.name}» импортирован из QR/ссылки`);
      } else {
        showToast("Ссылка не содержит корректный рецепт");
      }
      window.history.replaceState({}, "", window.location.pathname);
    } else if (params.has("_v")) {
      window.history.replaceState({}, "", window.location.pathname);
    }
  }, [showToast]);

  // Load recipe catalog from recipes/index.json
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const res = await fetch(`${BASE_URL}recipes/index.json?v=${encodeURIComponent(__APP_VERSION__)}`, { cache: "no-store" });
        if (!res.ok) throw new Error("index fetch failed");
        const index = (await res.json()) as RecipeIndex;
        const loaded = await Promise.all(
          index.recipes.map(async (entry) => {
            try {
              const r = await fetch(`${BASE_URL}${entry.path}?v=${entry.version}`, { cache: "no-store" });
              if (!r.ok) return null;
              const data = (await r.json()) as Recipe;
              const recipe: Recipe = { ...data, preview: entry.preview || data.preview };
              return recipe;
            } catch {
              return null;
            }
          })
        );
        if (!cancelled) {
          const valid = loaded.filter((x): x is Recipe => x !== null);
          setCatalogRecipes(valid);
          if (valid.length > 0) setCameraRecipe((prev) => prev ?? valid[0]);
        }
      } catch {
        // offline fallback
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  // Check remote version.json for GitHub Pages updates
  useEffect(() => {
    if (__APP_VERSION__ === "dev") return;
    const check = async () => {
      const remote = await checkRemoteVersion(BASE_URL);
      if (remote && remote.version && remote.version !== __APP_VERSION__) {
        setUpdateAvailable(true);
      }
    };
    check();
    const timer = setInterval(check, 5 * 60 * 1000);
    return () => clearInterval(timer);
  }, []);

  const allRecipes = useMemo(
    () => [...userRecipes, ...catalogRecipes],
    [userRecipes, catalogRecipes]
  );

  const filteredCatalog = useMemo(() => {
    const q = search.trim().toLowerCase();
    return catalogRecipes.filter((r) => {
      if (selectedCat !== "all" && r.category !== selectedCat) return false;
      if (onlyFavs && !favorites.has(r.id)) return false;
      if (q) {
        const sim = getSimInfo(r.simulation).displayName.toLowerCase();
        return (
          r.name.toLowerCase().includes(q) ||
          sim.includes(q) ||
          (r.description || "").toLowerCase().includes(q)
        );
      }
      return true;
    });
  }, [catalogRecipes, search, selectedCat, onlyFavs, favorites]);

  const toggleFavorite = useCallback((id: string) => {
    setFavorites((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }, []);

  const handleSaveUserRecipe = useCallback((recipe: Recipe) => {
    setUserRecipes((prev) => {
      const exists = prev.some((r) => r.id === recipe.id);
      return exists
        ? prev.map((r) => (r.id === recipe.id ? recipe : r))
        : [{ ...recipe, isUserCreated: true }, ...prev];
    });
    showToast(`Рецепт «${recipe.name}» сохранён`);
  }, [showToast]);

  const handleDeleteUserRecipe = useCallback((id: string) => {
    setUserRecipes((prev) => prev.filter((r) => r.id !== id));
    setFavorites((prev) => {
      if (!prev.has(id)) return prev;
      const next = new Set(prev);
      next.delete(id);
      return next;
    });
    setCameraRecipe((prev) => (prev?.id === id ? catalogRecipes[0] ?? null : prev));
    showToast("Рецепт удалён");
  }, [catalogRecipes, showToast]);

  const handleImportJsonFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      const parsed = decodeRecipeFromString(text);
      if (!parsed) {
        showToast("Некорректный JSON-файл рецепта");
        return;
      }
      handleSaveUserRecipe(parsed);
    } catch {
      showToast("Ошибка чтения файла");
    }
    e.target.value = "";
  };

  const openInEditor = useCallback((r: Recipe) => {
    setPhotoMatchNotice(null);
    setEditorRecipe({
      ...r,
      id: r.isUserCreated ? r.id : `user-${Date.now().toString(36)}`,
      name: r.isUserCreated ? r.name : `${r.name} (копия)`,
      isUserCreated: true,
    });
    setDetailRecipe(null);
    setTab("editor");
  }, []);

  const openInCamera = (r: Recipe) => {
    setCameraRecipe(r);
    setDetailRecipe(null);
    setTab("camera");
  };

  const handleForceRefresh = async () => {
    if (updatingApp) return;
    setUpdatingApp(true);
    try {
      if (!navigator.onLine) {
        showToast("Нет сети — обновление отложено");
        setUpdatingApp(false);
        return;
      }
      const remote = await checkRemoteVersion(BASE_URL);
      if (!remote) {
        showToast("Нет связи с сервером — кэш сохранён");
        setUpdatingApp(false);
        return;
      }
      if ("serviceWorker" in navigator) {
        const regs = await navigator.serviceWorker.getRegistrations();
        await Promise.all(regs.map((r) => r.update().catch(() => {})));
        for (const r of regs) {
          if (r.waiting) r.waiting.postMessage({ type: "SKIP_WAITING" });
        }
      }
      if ("caches" in window) {
        const keys = await caches.keys();
        await Promise.all(keys.map((k) => caches.delete(k)));
      }
    } catch {
      showToast("Не удалось обновить приложение");
      setUpdatingApp(false);
      return;
    }
    // Never touch localStorage: user recipes, favorites, theme, and viewMode remain intact.
    const nextUrl = `${window.location.pathname}?_v=${Date.now()}`;
    window.location.replace(nextUrl);
  };

  return (
    <div className="app-shell" data-view={viewMode}>
      <header className="topbar">
        <div className="brand">
          <Film size={22} className="brand-icon" />
          <div>
            <strong>FujiRecipe</strong>
            <span className="brand-sub">X-M5 Web</span>
          </div>
        </div>

        <nav className="desktop-nav">
          <NavButton active={tab === "library"} onClick={() => setTab("library")} icon={<Camera size={17} />} label="Библиотека" />
          <NavButton active={tab === "my"} onClick={() => setTab("my")} icon={<FolderHeart size={17} />} label="Мои рецепты" />
          <NavButton active={tab === "editor"} onClick={() => setTab("editor")} icon={<Sliders size={17} />} label="Конструктор" />
          <NavButton active={tab === "camera"} onClick={() => setTab("camera")} icon={<Usb size={17} />} label="Камера" />
        </nav>

        <div className="row-gap">
          <div className="view-switch" role="group" aria-label="Режим отображения">
            <button
              className={`view-switch-btn ${viewMode === "desktop" ? "active" : ""}`}
              onClick={() => setViewMode("desktop")}
              title="Режим ПК"
            >
              <Monitor size={15} />
              <span>ПК</span>
            </button>
            <button
              className={`view-switch-btn ${viewMode === "mobile" ? "active" : ""}`}
              onClick={() => setViewMode("mobile")}
              title="Мобильный режим"
            >
              <Smartphone size={15} />
              <span>Моб.</span>
            </button>
          </div>
          <button
            className={`icon-btn ${updateAvailable ? "has-update" : ""}`}
            onClick={handleForceRefresh}
            disabled={updatingApp}
            title="Обновить приложение (рецепты и настройки сохранятся)"
            aria-label="Обновить приложение"
          >
            <RefreshCw size={17} className={updatingApp ? "spin" : ""} />
          </button>
          <button
            className="icon-btn"
            onClick={() => setTheme(theme === "dark" ? "light" : "dark")}
            title="Сменить тему"
          >
            {theme === "dark" ? <Sun size={18} /> : <Moon size={18} />}
          </button>
        </div>
      </header>

      {updateAvailable && (
        <div className="update-banner">
          <span>Доступна новая версия приложения на GitHub Pages.</span>
          <button className="btn btn-primary btn-sm" onClick={handleForceRefresh} disabled={updatingApp}>
            <RefreshCw size={14} className={updatingApp ? "spin" : ""} /> Обновить
          </button>
        </div>
      )}

      {toast && <div className="toast">{toast}</div>}

      <main className="main-content">
        {tab === "library" && (
          <section>
            <div className="toolbar-row">
              <div className="search-box">
                <Search size={16} />
                <input
                  placeholder="Поиск рецепта или симуляции..."
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                />
                {search && (
                  <button className="search-clear" onClick={() => setSearch("")} title="Очистить">
                    <X size={14} />
                  </button>
                )}
              </div>
              <button
                className={`chip ${onlyFavs ? "active" : ""}`}
                onClick={() => setOnlyFavs(!onlyFavs)}
              >
                <Bookmark size={14} /> Избранное
              </button>
            </div>

            <HorizontalScrollStrip>
              <button
                className={`chip ${selectedCat === "all" ? "active" : ""}`}
                onClick={() => setSelectedCat("all")}
              >
                Все ({catalogRecipes.length})
              </button>
              {RECIPE_CATEGORIES.map((c) => (
                <button
                  key={c.id}
                  className={`chip ${selectedCat === c.id ? "active" : ""}`}
                  onClick={() => setSelectedCat(c.id)}
                >
                  {c.titleRu}
                </button>
              ))}
            </HorizontalScrollStrip>

            {loading ? (
              <div className="empty-state">Загрузка библиотеки рецептов…</div>
            ) : filteredCatalog.length === 0 ? (
              <div className="empty-state">Рецепты не найдены</div>
            ) : (
              <div className="recipes-grid">
                {filteredCatalog.map((r) => (
                  <RecipeCard
                    key={r.id}
                    recipe={r}
                    baseUrl={BASE_URL}
                    isFavorite={favorites.has(r.id)}
                    onToggleFavorite={toggleFavorite}
                    onSelect={setDetailRecipe}
                  />
                ))}
              </div>
            )}
          </section>
        )}

        {tab === "my" && (
          <section>
            <div className="my-header">
              <div>
                <h2>Мои рецепты</h2>
                <p className="muted small">Хранятся локально в браузере. Используйте QR-код для переноса между iPhone и ПК.</p>
              </div>
              <div className="row-gap wrap">
                <button
                  className="btn btn-primary btn-sm"
                  onClick={() => {
                    setPhotoMatchNotice(null);
                    setEditorRecipe(createNewRecipe());
                    setTab("editor");
                  }}
                >
                  <Plus size={16} /> Создать
                </button>
                <label className="btn btn-secondary btn-sm" style={{ cursor: "pointer" }} title="Загрузите фото (JPEG, PNG, HEIC/HEIF) — подберём рецепт">
                  <Wand2 size={16} /> {analyzingMyPhoto ? "Анализ..." : "Рецепт по фото"}
                  <input
                    type="file"
                    accept="image/*,.heic,.heif,image/heic,image/heif"
                    hidden
                    disabled={analyzingMyPhoto}
                    onChange={async (e) => {
                      const file = e.target.files?.[0];
                      e.target.value = "";
                      if (!file) return;
                      setAnalyzingMyPhoto(true);
                      try {
                        const res = await analyzePhotoFileToRecipe(file);
                        setEditorRecipe(res.recipe);
                        setPhotoMatchNotice(`Подобрано по фото: ${res.reasonRu}`);
                        setTab("editor");
                      } catch {
                        showToast("Не удалось проанализировать фото (поддерживаются JPEG, PNG, WebP, HEIC/HEIF)");
                      } finally {
                        setAnalyzingMyPhoto(false);
                      }
                    }}
                  />
                </label>
                <button className="btn btn-secondary btn-sm" onClick={() => setShowQrImport(true)}>
                  <QrCode size={16} /> Импорт QR
                </button>
                <label className="btn btn-secondary btn-sm" style={{ cursor: "pointer" }}>
                  <Upload size={16} /> Импорт JSON
                  <input type="file" accept=".json,application/json" hidden onChange={handleImportJsonFile} />
                </label>
              </div>
            </div>

            {userRecipes.length === 0 ? (
              <div className="empty-state card">
                <p>У вас пока нет сохранённых рецептов.</p>
                <p className="muted small">Создайте рецепт в Конструкторе, скопируйте из Библиотеки или отсканируйте QR-код.</p>
              </div>
            ) : (
              <div className="recipes-grid">
                {userRecipes.map((r) => (
                  <RecipeCard
                    key={r.id}
                    recipe={r}
                    baseUrl={BASE_URL}
                    isFavorite={favorites.has(r.id)}
                    onToggleFavorite={toggleFavorite}
                    onSelect={setDetailRecipe}
                    onExportQr={setQrExportRecipe}
                    onEdit={openInEditor}
                    onDelete={handleDeleteUserRecipe}
                  />
                ))}
              </div>
            )}
          </section>
        )}

        {tab === "editor" && (
          <RecipeEditorView
            recipe={editorRecipe}
            baseUrl={BASE_URL}
            initialMatchNotice={photoMatchNotice}
            onChange={setEditorRecipe}
            onSave={handleSaveUserRecipe}
            onExportQr={(r) => setQrExportRecipe(r)}
            onSendToCamera={openInCamera}
          />
        )}

        {tab === "camera" && (
          <CameraView
            baseUrl={BASE_URL}
            camera={camera}
            onCameraChange={setCamera}
            recipes={allRecipes}
            selectedRecipeToWrite={cameraRecipe}
            onSelectRecipeToWrite={setCameraRecipe}
            onCopySlotToEditor={openInEditor}
          />
        )}
      </main>

      <nav className="mobile-tabbar">
        <NavButton active={tab === "library"} onClick={() => setTab("library")} icon={<Camera size={20} />} label="Библиотека" />
        <NavButton active={tab === "my"} onClick={() => setTab("my")} icon={<FolderHeart size={20} />} label="Мои" />
        <NavButton active={tab === "editor"} onClick={() => setTab("editor")} icon={<Sliders size={20} />} label="Конструктор" />
        <NavButton active={tab === "camera"} onClick={() => setTab("camera")} icon={<Usb size={20} />} label="Камера" />
      </nav>

      {detailRecipe && (
        <RecipeDetailModal
          recipe={detailRecipe}
          baseUrl={BASE_URL}
          isFavorite={favorites.has(detailRecipe.id)}
          onToggleFavorite={() => toggleFavorite(detailRecipe.id)}
          onEdit={() => openInEditor(detailRecipe)}
          onShowQr={() => setQrExportRecipe(detailRecipe)}
          onSendToCamera={() => openInCamera(detailRecipe)}
          onClose={() => setDetailRecipe(null)}
        />
      )}

      {qrExportRecipe && (
        <QrExportModal recipe={qrExportRecipe} onClose={() => setQrExportRecipe(null)} />
      )}

      {showQrImport && (
        <QrImportModal
          onImport={(r) => handleSaveUserRecipe(r)}
          onClose={() => setShowQrImport(false)}
        />
      )}
    </div>
  );
};

const HorizontalScrollStrip: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const ref = React.useRef<HTMLDivElement | null>(null);
  const dragState = React.useRef<{ down: boolean; startX: number; scrollLeft: number; moved: boolean }>({
    down: false,
    startX: 0,
    scrollLeft: 0,
    moved: false,
  });

  const scrollBy = (delta: number) => {
    ref.current?.scrollBy({ left: delta, behavior: "smooth" });
  };

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    const onWheel = (e: WheelEvent) => {
      if (Math.abs(e.deltaY) > Math.abs(e.deltaX)) {
        e.preventDefault();
        el.scrollLeft += e.deltaY;
      }
    };
    el.addEventListener("wheel", onWheel, { passive: false });
    return () => el.removeEventListener("wheel", onWheel);
  }, []);

  return (
    <div className="chips-strip-wrap">
      <button
        type="button"
        className="strip-arrow desktop-only"
        onClick={() => scrollBy(-240)}
        title="Прокрутить влево"
      >
        <ChevronLeft size={16} />
      </button>
      <div
        ref={ref}
        className="chips-scroll"
        onMouseDown={(e) => {
          if (!ref.current) return;
          dragState.current = {
            down: true,
            startX: e.pageX,
            scrollLeft: ref.current.scrollLeft,
            moved: false,
          };
        }}
        onMouseMove={(e) => {
          if (!dragState.current.down || !ref.current) return;
          const dx = e.pageX - dragState.current.startX;
          if (Math.abs(dx) > 4) dragState.current.moved = true;
          ref.current.scrollLeft = dragState.current.scrollLeft - dx;
        }}
        onMouseUp={() => {
          dragState.current.down = false;
        }}
        onMouseLeave={() => {
          dragState.current.down = false;
          dragState.current.moved = false;
        }}
        onClickCapture={(e) => {
          if (dragState.current.moved) {
            e.stopPropagation();
            dragState.current.moved = false;
          }
        }}
      >
        {children}
      </div>
      <button
        type="button"
        className="strip-arrow desktop-only"
        onClick={() => scrollBy(240)}
        title="Прокрутить вправо"
      >
        <ChevronRight size={16} />
      </button>
    </div>
  );
};

const NavButton: React.FC<{
  active: boolean;
  onClick: () => void;
  icon: React.ReactNode;
  label: string;
}> = ({ active, onClick, icon, label }) => (
  <button className={`nav-btn ${active ? "active" : ""}`} onClick={onClick}>
    {icon}
    <span>{label}</span>
  </button>
);

const RecipeCard: React.FC<{
  recipe: Recipe;
  baseUrl: string;
  isFavorite: boolean;
  onToggleFavorite: (id: string) => void;
  onSelect: (r: Recipe) => void;
  onExportQr?: (r: Recipe) => void;
  onEdit?: (r: Recipe) => void;
  onDelete?: (id: string) => void;
}> = React.memo(({ recipe, baseUrl, isFavorite, onToggleFavorite, onSelect, onExportQr, onEdit, onDelete }) => {
  const sim = getSimInfo(recipe.simulation);
  const imgUrl = `${baseUrl}${recipe.preview || "assets/recipe-previews/universal-01.jpg"}`;
  const cardRef = React.useRef<HTMLElement | null>(null);
  const [thumbSrc, setThumbSrc] = useState<string>(
    () => getCachedThumbnail(imgUrl, recipe.simulation, recipe.settings, true) || imgUrl
  );

  useEffect(() => {
    const cached = getCachedThumbnail(imgUrl, recipe.simulation, recipe.settings, true);
    if (cached) {
      setThumbSrc(cached);
      return;
    }
    setThumbSrc(imgUrl);
    const el = cardRef.current;
    if (!el) return;

    let cancelled = false;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) {
          observer.disconnect();
          renderRecipeThumbnail(imgUrl, recipe.simulation, recipe.settings, true).then((url) => {
            if (!cancelled) setThumbSrc(url);
          });
        }
      },
      { rootMargin: "320px 0px" }
    );
    observer.observe(el);

    return () => {
      cancelled = true;
      observer.disconnect();
    };
  }, [imgUrl, recipe.simulation, recipe.settings]);

  return (
    <article ref={cardRef} className="recipe-card" onClick={() => onSelect(recipe)}>
      <div className="recipe-card-media">
        <div className="preview-stage card-preview">
          <img src={thumbSrc} alt={recipe.name} className="preview-canvas" loading="lazy" />
          <div className="split-divider" style={{ left: "50%" }} />
          <span className="preview-badge left">До</span>
          <span className="preview-badge right">После</span>
        </div>
        <button
          className={`fav-pill ${isFavorite ? "active" : ""}`}
          onClick={(e) => {
            e.stopPropagation();
            onToggleFavorite(recipe.id);
          }}
        >
          <Bookmark size={14} fill={isFavorite ? "currentColor" : "none"} />
        </button>
      </div>
      <div className="recipe-card-body">
        <div className="recipe-card-title">{recipe.name}</div>
        <div className="card-meta-row">
          <span className="sim-pill">{sim.shortName}</span>
          <span className="muted small">{getCategoryTitle(recipe.category)}</span>
        </div>
        <div className="card-specs muted">
          {recipe.settings.dynamic_range} · R{recipe.settings.wb_shift_r >= 0 ? `+${recipe.settings.wb_shift_r}` : recipe.settings.wb_shift_r} B{recipe.settings.wb_shift_b >= 0 ? `+${recipe.settings.wb_shift_b}` : recipe.settings.wb_shift_b} · H{recipe.settings.highlight >= 0 ? `+${recipe.settings.highlight}` : recipe.settings.highlight} S{recipe.settings.shadow >= 0 ? `+${recipe.settings.shadow}` : recipe.settings.shadow}
        </div>
        {(onExportQr || onEdit || onDelete) && (
          <div className="card-footer-actions" onClick={(e) => e.stopPropagation()}>
            {onExportQr && (
              <button className="btn btn-secondary btn-xs" onClick={() => onExportQr(recipe)}>
                <QrCode size={13} /> QR-код
              </button>
            )}
            {onEdit && (
              <button className="btn btn-secondary btn-xs" onClick={() => onEdit(recipe)}>
                Изменить
              </button>
            )}
            {onDelete && (
              <button className="icon-btn danger" onClick={() => onDelete(recipe.id)} title="Удалить">
                <Trash2 size={15} />
              </button>
            )}
          </div>
        )}
      </div>
    </article>
  );
});
