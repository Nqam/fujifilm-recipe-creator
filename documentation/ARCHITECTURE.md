# Архитектура приложения FujiRecipe Manager

## 1. Обзор архитектуры
Приложение построено по принципам **Clean Architecture / MVVM** на стеке **Kotlin + Jetpack Compose + Coroutines / Flow** и разделено на **10 независимых Gradle-модулей** в соответствии с разделом 13 ТЗ:

1. **`:app`** — точка входа (`MainActivity`), единый экран с верхней панелью статуса (`FujiTopDashboardBar`), нижняя панель навигации на 5 разделов (`Рецепты`, `Конструктор`, `Мои рецепты`, `Камера`, `Настройки`), темы оформления (`FujiRecipeTheme` — тёмная графитовая и светлая темы для Samsung Galaxy S26 Ultra).
2. **`:local-storage`** — доменные модели (`Recipe`, `RecipeSettings`, `FilmSimulation`, `RecipeCategory`), валидатор параметров X-M5 (`RecipeValidator`), локальная база данных **Room** (`RecipeDatabase`: таблицы `recipes`, `recipe_versions`, `slot_backups`, `transfer_history`), хранилище настроек **DataStore** (`AppPreferences`) и репозиторий (`RecipeRepository`).
3. **`:recipe-library`** — каталог рецептов с карточками, 12 категориями, фильтрацией по Film Simulation, стилю, назначению и цветовой температуре, поиском и детальной страницей рецепта.
4. **`:recipe-editor`** — конструктор собственных рецептов с поддержкой всех 14 групп параметров Fujifilm X-M5, ползунками с кнопками `+` и `−`, стеком отмены действий (`Undo`), сворачиваемыми группами, сравнением изменений с исходным рецептом и историей версий.
5. **`:recipe-preview`** — аппаратно-ускоренный GPU-предпросмотр на базе **OpenGL ES 2.0** (`GLSurfaceView` + GLSL фрагментный шейдер `FujiRecipeGlRenderer`), эмулирующий все 20 плёночных симуляций X-M5, баланс белого, сдвиги WB R/B, тональную кривую Highlight/Shadow, Color, Monochromatic Color WC/MG, Color Chrome, FX Blue, Clarity и плёночное зерно на 5 встроенных тестовых сценах (`Портрет`, `Пейзаж`, `Улица`, `Город`, `Природа`) с режимом «До / После» и сравнением двух рецептов.
6. **`:camera-connection`** — уровень подключения **Android USB Host API** (`UsbManager`, `UsbDeviceConnection`, `BroadcastReceiver` для отслеживания подключения/отключения USB OTG и запроса разрешений, поиск Bulk IN/OUT эндпоинтов интерфейса `Still Image / PTP Class 0x06`, транспорт `AndroidUsbPtpTransport`).
7. **`:camera-protocol`** — изолированный уровень протокола **Fujifilm PTP (ISO 15740)**: упаковка/распаковка 12-байтных Little-Endian контейнеров (`PtpContainer`), кодек параметров слотов (`BankCodec`), сессия (`FujiXm5CameraSession`) с мьютекс-блокировкой операций и аппаратно-точный симулятор (`SimulatedXm5Transport`).
8. **`:recipe-transfer`** — бизнес-логика и UI переноса рецептов в слоты **C1–C4** (`CameraTransferScreen`): отображение состояния слотов, проверка совместимости, диалог подтверждения со списком записываемых PTP-кодов, автоматическое резервное копирование слота перед записью, обязательная read-back верификация и откат из бэкапа.
9. **`:github-sync`** — независимая синхронизация базы рецептов (`GitHubRecipeSyncManager`) через GitHub Raw HTTPS без токенов записи и без затрагивания личных рецептов пользователя.
10. **`:app-updater`** — независимое обновление APK через GitHub Releases API (`GitHubAppUpdater`) с проверкой контрольной суммы SHA-256 и сверкой цифровой подписи X.509 сертификата APK с установленным приложением.

## 2. Изоляция протокола передачи данных
Модуль `:recipe-transfer` взаимодействует с камерой исключительно через абстракцию `PtpTransport` и `FujiXm5CameraSession` из модуля `:camera-protocol`. Благодаря этому механизм передачи данных может быть заменён или расширен без изменения UI, конструктора, библиотеки или локальной базы данных.
