# Инструкция по установке и сборке проекта FujiRecipe Manager

## 1. Установка готового APK на Samsung Galaxy S26 Ultra
1. Скопируйте собранный файл `releases/FujiRecipeManager-v1.0.0-debug.apk` на смартфон **Samsung Galaxy S26 Ultra** (или установите через ADB):
   ```bash
   adb install -r releases/FujiRecipeManager-v1.0.0-debug.apk
   ```
2. Подключите камеру **Fujifilm X-M5** (в режиме `USB RAW CONV./BACKUP RESTORE`) к смартфону кабелем **USB Type-C (Data)**.
3. Подтвердите системный запрос Android на предоставление доступа к USB-устройству `FUJIFILM X-M5`.

---

## 2. Требования для сборки проекта из исходного кода
* **JDK:** OpenJDK 17 (Temurin 17)
* **Android SDK:** Compile SDK 35 (`android-35`), Build Tools `35.0.0`, Min SDK 28 (Android 9+)
* **Gradle:** 8.10.2 (включён в Gradle Wrapper `./gradlew`)

---

## 3. Сборка проекта из командной строки
Перейдите в каталог `android-app` и выполните сборку:

```powershell
cd android-app
.\gradlew.bat assembleDebug
```

Готовый установочный APK создаётся по пути:
`android-app/app/build/outputs/apk/debug/app-debug.apk`
(и копируется в `releases/FujiRecipeManager-v1.0.0-debug.apk`).

Для запуска модульных проверок всех 10 модулей:
```powershell
.\gradlew.bat testDebugUnitTest
```
