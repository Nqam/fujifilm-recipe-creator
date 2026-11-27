# Формат JSON, синхронизация рецептов и обновление приложения через GitHub

## 1. Формат хранения рецептов (JSON)
Все рецепты хранятся в едином формате JSON (раздел 10 ТЗ):

```json
{
  "id": "fuji-classic-001",
  "name": "Classic Cinematic",
  "description": "Мягкая кинематографичная цветопередача на базе Classic Chrome с тёплыми светами и глубокими тенями",
  "camera_models": ["Fujifilm X-M5"],
  "category": "cinematic",
  "tags": ["cinematic", "street", "warm"],
  "author": "FujiRecipe Studio",
  "version": 1,
  "simulation": "CLASSIC_CHROME",
  "settings": {
    "dynamic_range": "DR200",
    "d_range_priority": "OFF",
    "white_balance": "DAYLIGHT",
    "wb_color_temp": 5500,
    "wb_shift_r": 2,
    "wb_shift_b": -3,
    "highlight": -1.0,
    "shadow": 2.0,
    "color": -2,
    "sharpness": -1,
    "high_iso_nr": -4,
    "clarity": -2,
    "grain_effect": "WEAK_SMALL",
    "color_chrome_effect": "STRONG",
    "color_chrome_fx_blue": "WEAK",
    "mono_wc": 0,
    "mono_mg": 0
  },
  "preview": "assets/recipe-previews/classic-cinematic.jpg",
  "created_at": "2026-11-27",
  "updated_at": "2026-11-27",
  "checksum": "a84e7c9d112b3f04"
}
```

### Валидация и версионирование
Класс `RecipeValidator` проверяет:
* Обязательные поля (`id`, `name`, `simulation`, `camera_models`).
* Совместимость с `Fujifilm X-M5`.
* Точные диапазоны и шаг параметров X-M5 (`highlight` и `shadow` от `-2.0` до `+4.0` с шагом `0.5`, `wb_shift_r/b` от `-9` до `+9`, `color/sharpness/high_iso_nr` от `-4` до `+4`, `clarity` от `-5` до `+5`, `wb_color_temp` от `2500` до `10000` с шагом `10`).
* Контрольную сумму SHA-256 (`checksum`).

---

## 2. Инструкция по добавлению новых рецептов в GitHub (без обновления APK)
1. Создайте рецепт в разделе **«Конструктор»** приложения и нажмите **«Сохранить»**.
2. В разделе **«Мои рецепты»** нажмите **«Экспорт JSON»** и скопируйте готовый JSON.
3. Сохраните JSON-файл в соответствующую папку репозитория `recipes/<category>/<id>.json`.
4. Поместите фотографию-пример в `assets/recipe-previews/<image>.jpg`.
5. Добавьте или обновите запись в `recipes/index.json` и увеличьте `library_version`.
6. Выполните `git commit` и `git push` в ветку `main`.
7. При следующем запуске или нажатии **«Проверить базу рецептов»** приложения всех пользователей обнаружат и загрузят новый рецепт без обновления APK.

---

## 3. Механизм синхронизации базы рецептов (`:github-sync`)
1. При запуске приложение запрашивает `https://raw.githubusercontent.com/<owner>/<repo>/<branch>/recipes/index.json`.
2. Сравнивает `version` и `checksum` каждой записи с локальной базой Room.
3. Показывает индикатор количества доступных новых рецептов на главном экране.
4. По подтверждению пользователя скачивает JSON и превью-изображения, проверяет их валидность и обновляет каталог.
5. **Личные рецепты пользователя (`isUserCreated = true`) и отметки «Избранное» никогда не перезаписываются и не удаляются.**

---

## 4. Инструкция по обновлению самого приложения (`:app-updater`)
1. Сборка нового релиза выполняется автоматически через GitHub Actions (`.github/workflows/android-release.yml`) при создании тега `vX.Y.Z` или вручную.
2. Опубликуйте подписанный APK в **GitHub Releases** репозитория (в описании релиза можно указать `SHA256: <hash>`).
3. При запуске приложения (или по нажатию кнопки **«Проверить обновления»** в разделе **«Настройки»**) модуль `:app-updater` проверяет последний релиз.
4. При наличии новой версии отображается список изменений (`changelog`).
5. После подтверждения пользователя APK загружается по HTTPS, проверяется его целостность (ZIP-заголовок и SHA-256) и **сверяется цифровая подпись сертификата APK с установленным приложением** (`PackageManager.GET_SIGNING_CERTIFICATES`).
6. Если подпись совпадает, запускается системный установщик Android через `FileProvider`.
