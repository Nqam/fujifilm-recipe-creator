<div align="center">

# 🎞️ GrainDeck — Film Simulation Recipe Studio
### Нативные приложения для **iOS / iPadOS** и **Android**, а также **Веб-версия (GitHub Pages)** для создания, предпросмотра и прямой записи рецептов плёночной симуляции в камеры **Fujifilm X-Series & GFX**

[![Open Web App](https://img.shields.io/badge/Открыть_Веб--версию-GitHub_Pages-E25822?style=for-the-badge&logo=googlechrome&logoColor=white)](https://nqam.github.io/fujifilm-recipe-creator/)
[![iOS & iPadOS](https://img.shields.io/badge/iOS_%2F_iPadOS-16.0%2B_SwiftUI_%2B_Metal-0A84FF?style=for-the-badge&logo=apple&logoColor=white)](ios-app/)
[![Download Latest APK](https://img.shields.io/badge/Скачать_APK-v1.3.26_(Android)-E59849?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Nqam/fujifilm-recipe-creator/releases/latest/download/FujiRecipeManager-latest.apk)

[![iOS Stack](https://img.shields.io/badge/iOS-SwiftUI_•_Metal_GPU_•_ImageCaptureCore-0A84FF?style=flat-square&logo=swift)](ios-app/)
[![Supported Cameras](https://img.shields.io/badge/Камеры-20%2B_Fujifilm_X_%26_GFX_(C1--C7)-181A1E?style=flat-square)](ios-app/GrainDeck/Models/CameraModelProfile.swift)
[![Privacy](https://img.shields.io/badge/Privacy-100%25_Offline_•_Zero_Tracking-2B6348?style=flat-square)](PRIVACY.md)
[![Protocol](https://img.shields.io/badge/USB_PTP-ISO_15740_(0xD18C..0xD1A4)-E59849?style=flat-square)](documentation/FUJIFILM_XM5_PTP_PROTOCOL.md)

</div>

---

## 📱 iOS & iPadOS версия (`GrainDeck`)

Нативное приложение **GrainDeck** на **SwiftUI + Metal GPU + ImageCaptureCore** (`ios-app/`):

* **📚 Каталог из 91 рецепта и 120 CC0/Burst-фото:** 12 категорий, карусель из 5 превью внутри карточки, настраиваемый размер превью в списках, поиск, фильтры, избранное, корзина и восстановление базовых рецептов в Настройках.
* **🎛️ Конструктор с Metal GPU предпросмотром:** все параметры камеры с кнопками сброса на каждом ползунке, сравнением «До / После», сравнением двух рецептов бок о бок, полноэкранным редактором, загрузкой собственных горизонтальных/вертикальных фото и автоподбором рецепта по фото.
* **🔌 Прямая запись в камеру по USB (`ImageCaptureCore` PTP):**
  * Поддержка **20+ моделей Fujifilm X-Series и GFX** (`X-M5`, `X-T5`, `X100VI`, `X-S20`, `X-H2/X-H2S`, `X-T4`, `X100V`, `GFX100 II` и др., слоты `C1–C7`) с проверкой совместимости параметров для конкретной камеры.
  * Автоматический бэкап слота перед перезаписью, откат в 1 нажатие, обязательная read-back верификация, демо-режим без камеры и считывание счётчика затвора из EXIF MakerNotes (`0x1438`).
  * Совместимость: **iOS / iPadOS 16.0+** (iPhone 8+; для iPhone 11–14 с Lightning требуется *Apple Lightning to USB Camera Adapter*; для iPhone 15+ и iPad с USB-C — прямое подключение USB-кабелем).
* **🌍 5 языков и 100% офлайн:** English, Español, 日本語, Русский, 简体中文 (автоопределение по системе + ручной выбор в Настройках), без трекинга и сторонних SDK ([Privacy Policy](PRIVACY.md)).
* **🔗 Обмен рецептами:** экспорт и импорт через QR-код (камера / фотоальбом) и JSON.

---

## 🌐 Веб-версия (iPhone, Android, ПК)

👉 **[Открыть веб-приложение: https://nqam.github.io/fujifilm-recipe-creator/](https://nqam.github.io/fujifilm-recipe-creator/)**

* Работает в браузере на **iPhone (Safari / PWA)**, **Android** и **ПК**.
* Содержит библиотеку рецептов с WebGL-превью «До / После», конструктор рецептов, импорт/экспорт **QR-кодами** и подключение камеры к ПК по USB (WebUSB на macOS/Linux/Android и `FujiBridge.cmd` на Windows).

---

## 🤖 Android-версия (`android-app/`)

* 📦 **Прямая ссылка на актуальный APK:** 👉 **[Скачать `FujiRecipeManager-latest.apk`](https://github.com/Nqam/fujifilm-recipe-creator/raw/main/releases/FujiRecipeManager-latest.apk)**
* 🏷️ **Страница релизов GitHub:** 👉 **[Открыть GitHub Releases](https://github.com/Nqam/fujifilm-recipe-creator/releases/latest)**
* 🔐 **SHA-256:** [`releases/FujiRecipeManager-latest.apk.sha256`](releases/FujiRecipeManager-latest.apk.sha256)

---

## 🎯 Главный принцип работы с камерой

> Приложение **НЕ** является пультом дистанционного управления съёмкой: из него полностью исключены спуск затвора, управление AF, выдержкой, диафрагмой и ISO.  
> **Единственная функция взаимодействия с камерой** — безопасная точечная запись параметров рецепта (`0xD18D`, `0xD190–0xD1A2`) в пользовательские слоты **C1–C7** по USB-кабелю с автоматическим резервным копированием и обязательной проверкой обратным чтением (`GetDevicePropValue`).

---

## 📷 Как подключить камеру по USB-кабелю

1. На камере Fujifilm откройте:  
   **`MENU/OK` → `Network/USB Setting` → `CONNECTION MODE` → `USB RAW CONV./BACKUP RESTORE`**.
2. В том же разделе установите:  
   **`USB POWER SUPPLY/COMM SETTING` → `AUTO`**.
3. Переведите верхний диск **Film Simulation** (если он есть на модели) в положение **`C`**.
4. Подключите камеру к **iPhone / iPad** (USB-C кабелем или через *Apple Lightning to USB Camera Adapter*) либо к **Android** и откройте вкладку **«Камера»**.

---

## 🏗️ Структура репозитория

```text
fujifilm-recipe-creator/
├── ios-app/                      # Нативное iOS / iPadOS приложение GrainDeck (SwiftUI + Metal + ImageCaptureCore)
│   ├── GrainDeck/                # Исходный код, Metal-шейдер, 91 рецепт, 120 CC0/Burst-фото, локализация (5 языков)
│   ├── GrainDeck.xcodeproj/      # Xcode-проект (iOS 16.0+, iPhone & iPad)
│   └── compliance/               # Документация и аудиты для App Store Review (Privacy, лицензии, товарные знаки)
├── android-app/                  # Модульное Android-приложение (Kotlin, Jetpack Compose, OpenGL ES 2.0)
├── recipes/                      # Общая база рецептов (index.json + 91 JSON-рецепт)
├── docs/                         # Веб-приложение (GitHub Pages) и privacy.html
├── documentation/                # Техническая документация (архитектура, USB PTP, формат JSON)
├── releases/                     # Готовые APK для Android и манифест latest.json
├── PRIVACY.md                    # Политика конфиденциальности (EN / RU / ES / JA / ZH-Hans)
└── .github/workflows/            # GitHub Actions CI/CD для iOS и Android
```

---

## 📖 Техническая документация и правовые документы

* 🔒 **[Политика конфиденциальности (`PRIVACY.md`)](PRIVACY.md)**
* 🍏 **[Метаданные и комплаенс App Store (`ios-app/compliance/`)](ios-app/compliance/APP_STORE_METADATA.md)**
* 🏛️ **[Архитектура проекта](documentation/ARCHITECTURE.md)**
* 🔌 **[Протокол USB PTP и результаты тестирования C1–C4](documentation/FUJIFILM_XM5_PTP_PROTOCOL.md)**
* 🛠️ **[Инструкция по установке и сборке](documentation/INSTALLATION_AND_BUILD.md)**

---

## ⚖️ Товарные знаки и дисклеймер

GrainDeck / Fujifilm Recipe Creator — независимый сторонний инструмент, который не связан с корпорацией **FUJIFILM Corporation**, не одобрен и не спонсируется ею. **FUJIFILM**, **X-Series**, **GFX**, **X-M5** и названия симуляций плёнки являются зарегистрированными товарными знаками **FUJIFILM Corporation**.
