<div align="center">

# 🎞️ Fujifilm Recipe Creator
### Веб-приложение (GitHub Pages) и Android-приложение для создания, хранения и прямой записи Film Simulation Recipes на камеру **Fujifilm X-M5**

[![Open Web App](https://img.shields.io/badge/Открыть_Веб--версию-GitHub_Pages-E25822?style=for-the-badge&logo=googlechrome&logoColor=white)](https://nqam.github.io/fujifilm-recipe-creator/)
[![Download Latest APK](https://img.shields.io/badge/Скачать_APK-v1.3.16_(Latest)-E59849?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Nqam/fujifilm-recipe-creator/releases/latest/download/FujiRecipeManager-latest.apk)
[![GitHub Release](https://img.shields.io/badge/GitHub_Releases-v1.3.16-2B6348?style=for-the-badge&logo=github&logoColor=white)](https://github.com/Nqam/fujifilm-recipe-creator/releases/latest)

[![Target Device](https://img.shields.io/badge/Смартфон-Android-181A1E?style=flat-square&logo=android)](https://github.com/Nqam/fujifilm-recipe-creator)
[![Target Camera](https://img.shields.io/badge/Камера-Fujifilm_X--M5_(fw_1.30)-181A1E?style=flat-square)](https://github.com/Nqam/fujifilm-recipe-creator)
[![Protocol](https://img.shields.io/badge/USB_Type--C-PTP_0xD18C..0xD1A4-E59849?style=flat-square)](documentation/FUJIFILM_XM5_PTP_PROTOCOL.md)
[![Stack](https://img.shields.io/badge/Kotlin_2.0-Jetpack_Compose_•_OpenGL_ES_2.0-7F52FF?style=flat-square&logo=kotlin)](documentation/ARCHITECTURE.md)

</div>

---

## 🌐 Веб-версия (iPhone, Android, ПК)

👉 **[Открыть веб-приложение: https://nqam.github.io/fujifilm-recipe-creator/](https://nqam.github.io/fujifilm-recipe-creator/)**

* Работает на **iPhone (Safari / PWA «На экран Домой»)**, **Android** и **ПК** (переключатель режима **«ПК / Моб.»** в верхней панели).
* Содержит библиотеку рецептов с WebGL-превью «До / После», конструктор рецептов, импорт/экспорт **QR-кодами** и подключение камеры к ПК по USB.

### 💻 Как подключить камеру к ПК (в веб-версии)

1. На камере **Fujifilm X-M5** установите:  
   **`MENU/OK` → `Network/USB Setting` → `CONNECTION MODE` → `USB RAW CONV./BACKUP RESTORE`**.
2. Подключите камеру к ПК кабелем **USB Type-C (Data)** и включите её.
3. Выберите способ в зависимости от системы:
   * **Windows (без установки драйверов):** на вкладке **«Камера»** нажмите **«Скачать FujiBridge для Windows»** (`FujiBridge.cmd`), запустите скачанный файл (оставьте окно открытым на время работы) и нажмите **«Подключить через FujiBridge»**.
   * **macOS / Linux / Android (Chrome, Edge):** закройте *Фото / Захват изображений / Fujifilm X RAW Studio* и нажмите **«Подключить Fujifilm по USB»** (WebUSB).
   * **iPhone (Safari):** iOS не поддерживает WebUSB, поэтому созданные на iPhone рецепты удобно передавать на ПК через **QR-код** («Мои рецепты → QR-код») и записывать в камеру с ПК.

---

## 📥 Скачать и установить APK

Актуальный установочный APK-файл хранится непосредственно в этом репозитории и в разделе **Releases**, чтобы им всегда можно было поделиться прямой ссылкой:

* 📦 **Прямая ссылка на актуальный APK (всегда последняя версия):**  
  👉 **[Скачать `FujiRecipeManager-latest.apk`](https://github.com/Nqam/fujifilm-recipe-creator/raw/main/releases/FujiRecipeManager-latest.apk)**
* 🏷️ **Страница релизов GitHub:**  
  👉 **[Открыть GitHub Releases (`v1.0.0`)](https://github.com/Nqam/fujifilm-recipe-creator/releases/latest)**
* 🔐 **Контрольная сумма SHA-256:** [`releases/FujiRecipeManager-latest.apk.sha256`](releases/FujiRecipeManager-latest.apk.sha256)

---

## 🎯 Назначение и главный принцип

**Fujifilm Recipe Creator** — специализированный мобильный инструмент для работы с рецептами цветопередачи **Film Simulation Recipes** на камере **Fujifilm X-M5** (процессор X-Processor 5).

> **Главный принцип:** Приложение НЕ является пультом дистанционного управления камерой. Из него полностью исключены дистанционная съёмка, управление затвором, автофокусом, ISO, выдержкой, диафрагмой и импорт фото.  
> **Единственная функция взаимодействия с камерой** — безопасная прямая запись выбранного рецепта в пользовательский слот **C1, C2, C3 или C4** по кабелю USB Type-C с сохранением резервной копии слота и обязательной проверкой обратным чтением (`GetDevicePropValue` `0x1015`).

---

## ✨ Ключевые возможности

1. **📚 Каталог готовых рецептов (`:recipe-library`)**
   * 12 категорий: *Cinematic, Vintage, Natural, Portrait, Street Photography, Landscape, Urban, Travel, Warm Colors, Cool Colors, Muted Colors, Black & White*.
   * Фильтрация по всем 20 режимам Film Simulation (включая **REALA ACE**, **NOSTALGIC Neg.**, **CLASSIC Neg.**, **CLASSIC CHROME**, **ETERNA**, **ACROS**), цветовой температуре, стилю и популярности.
   * Работает полностью автономно (офлайн) и поддерживает независимое обновление базы из папки [`recipes/`](recipes/) без переустановки APK.
2. **🎛️ Конструктор собственных рецептов (`:recipe-editor`)**
   * Все 14 групп параметров **Fujifilm X-M5** со сверкой допустимых диапазонов:
     * *Film Simulation* (20 режимов), *Dynamic Range* (`AUTO`, `DR100`, `DR200`, `DR400`), *D-Range Priority*, *White Balance* + *Kelvin* (`2500K–10000K`, шаг `10K`), *WB Shift Red / Blue* (`-9..+9`), *Highlight Tone* и *Shadow Tone* (`-2.0..+4.0`, шаг `0.5`), *Color* (`-4..+4`), *Sharpness* (`-4..+4`), *High ISO NR* (`-4..+4`), *Clarity* (`-5..+5`), *Grain Effect* (*Roughness + Size*), *Color Chrome Effect*, *Color Chrome FX Blue*, *Monochromatic Color (WC / MG)*.
   * Крупные ползунки для удобного управления одной рукой на **Android-смартфоне**, кнопки `+` / `−`, сброс отдельных параметров, стек отмены (`Undo`), сравнение изменённых параметров с исходными, история версий, импорт и экспорт JSON и QR-кодов.
3. **🖥️ GPU-предпросмотр в реальном времени (`:recipe-preview`)**
   * Аппаратный шейдер **OpenGL ES 2.0** (`GLSurfaceView`), эмулирующий профиль плёнки, баланс белого, сдвиги WB, тональную кривую, Color Chrome и зерно.
   * 5 встроенных тестовых сцен (*Портрет, Пейзаж, Улица, Город, Природа*), режим **«До / После»**, сравнение двух рецептов бок о бок и полноэкранный режим.
4. **🔌 Прямая запись в слоты C1–C4 Fujifilm X-M5 по USB Type-C (`:camera-connection`, `:camera-protocol`, `:recipe-transfer`)**
   * Подключение к **Fujifilm X-M5** (`VID 0x04CB`, `PID 0x030C`) в режиме `USB RAW CONV./BACKUP RESTORE`.
   * Чтение текущих названий и настроек слотов **C1, C2, C3, C4**.
   * Точечная запись **только** параметров рецепта (`0xD18D` имя слота и `0xD190–0xD1A2`) без затрагивания настроек съёмки (ISO, выдержки, диафрагмы, AF, размера и формата кадра).
   * Автоматический бэкап слота перед перезаписью (с откатом в 1 нажатие) и обязательная **read-back верификация** записанных параметров.
5. **🔄 Независимое обновление базы рецептов и APK через GitHub (`:github-sync`, `:app-updater`)**
   * Синхронизация новых рецептов из [`recipes/index.json`](recipes/index.json) без удаления личных рецептов пользователя.
   * Проверка новых релизов APK через GitHub Releases и [`releases/latest.json`](releases/latest.json) с проверкой SHA-256 и цифровой подписи сертификата APK.

---

## 🖼️ Примеры рецептов из встроенной библиотеки

| Classic Cinematic (`CLASSIC_CHROME`) | Kodachrome 64 Vintage (`CLASSIC_CHROME`) | Reala Ace Everyday (`REALA_ACE`) | Portra 400 Soft Skin (`CLASSIC_NEG`) |
|:---:|:---:|:---:|:---:|
| ![Classic Cinematic](assets/recipe-previews/classic-cinematic.jpg) | ![Kodachrome 64](assets/recipe-previews/kodachrome-vintage.jpg) | ![Reala Ace](assets/recipe-previews/reala-ace-natural.jpg) | ![Portra 400](assets/recipe-previews/portra-portrait.jpg) |
| [`fuji-classic-001.json`](recipes/cinematic/fuji-classic-001.json) | [`fuji-vintage-002.json`](recipes/vintage/fuji-vintage-002.json) | [`fuji-natural-003.json`](recipes/natural/fuji-natural-003.json) | [`fuji-portrait-004.json`](recipes/color/fuji-portrait-004.json) |

---

## 📷 Как подключить Fujifilm X-M5 к смартфону по USB Type-C

1. На камере **Fujifilm X-M5** откройте меню:  
   **`MENU/OK` → вкладка `Network/USB Setting` → `CONNECTION MODE` → `USB RAW CONV./BACKUP RESTORE`**.
2. В том же разделе установите:  
   **`USB POWER SUPPLY/COMM SETTING` → `AUTO`**.
3. Установите верхний физический диск **Film Simulation** на камере в положение **`C`** (чтобы камера использовала симуляцию плёнки из выбранного слота C1–C4).
4. Подключите камеру к **Android-смартфону** кабелем **USB Type-C (Data)**, включите камеру и подтвердите доступ к USB-устройству в приложении.

---

## 🏗️ Модульная архитектура (10 независимых модулей)

```text
fujifilm-recipe-creator/
├── android-app/
│   ├── app/                      # Главный экран, 5 разделов навигации, темы (Dark Graphite / Light)
│   ├── local-storage/            # Room DB, DataStore, модели рецептов, валидатор X-M5, миграции JSON
│   ├── recipe-library/           # Каталог готовых рецептов, 12 категорий, фильтры, поиск
│   ├── recipe-editor/            # Конструктор рецептов (14 групп параметров X-M5, Undo, история версий)
│   ├── recipe-preview/           # GPU-предпросмотр OpenGL ES 2.0, 5 тестовых сцен, режим До/После
│   ├── camera-connection/        # Android USB Host API (VID 0x04CB / PID 0x030C), USB-разрешения
│   ├── camera-protocol/          # Протокол Fujifilm PTP (ISO 15740, свойства слотов 0xD18C–0xD1A4)
│   ├── recipe-transfer/          # Перенос в слоты C1–C4, резервные копии слотов, read-back проверка
│   ├── github-sync/              # Независимая синхронизация базы рецептов через GitHub Raw HTTPS
│   └── app-updater/              # Обновление APK через GitHub Releases с проверкой SHA-256 и подписи
├── recipes/                      # Публичная база рецептов (index.json + 12 рецептов по категориям)
├── assets/recipe-previews/       # Фотографии-примеры рецептов
├── documentation/                # Техническая документация проекта
├── releases/                     # Готовые установочные APK и манифест latest.json
└── .github/workflows/            # GitHub Actions CI/CD для автоматической сборки APK
```

---

## 📖 Техническая документация

* 🏛️ **[Архитектура и модульная структура](documentation/ARCHITECTURE.md)**
* 🔌 **[Протокол USB PTP взаимодействия с Fujifilm X-M5 и результаты тестирования C1–C4](documentation/FUJIFILM_XM5_PTP_PROTOCOL.md)**
* 📄 **[Формат JSON, добавление новых рецептов, синхронизация и обновление APK](documentation/JSON_FORMAT_AND_SYNC.md)**
* 🛠️ **[Инструкция по установке и сборке проекта](documentation/INSTALLATION_AND_BUILD.md)**
