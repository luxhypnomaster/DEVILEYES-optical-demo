# DEVILEYES — MVP-01.1 (T-002, REVIEW)

Android-прототип вертикального игрового экрана. CameraX предоставляет только живой фон; декоративная магическая печать, поля виртуальной сцены и ресурсов располагаются поверх него. Фонарик включается и выключается отдельной экранной кнопкой. Оптическая кнопка прежней демонстрации исключена из этой версии.

## Запуск

1. Скачайте архив `optical-demo-debug-apk` из Artifacts успешного [Android CI](https://github.com/luxhypnomaster/DEVILEYES-optical-demo/actions/workflows/android.yml) для нужного коммита.
2. Распакуйте и установите `app-debug.apk` (например, `adb install -r app-debug.apk`).
3. Разрешите камеру; проверьте фоновый предпросмотр и HUD. Фонарик управляется только вручную. После ухода с экрана он не включается автоматически.

## Сборка

JDK 17, Android SDK Platform 35, Build Tools 35.0.0, Android 6.0+ (API 23).
Существующие Gradle Wrapper 8.11.1, AGP 8.9.2, Kotlin 2.1.21 и CameraX 1.4.2 сохранены.

```sh
./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

[Описание](PROJECT.md) · [Проверки](TESTING.md) · [История](CHANGELOG.md)

Лицензия ожидает решения владельца. Художественные фотографии REF-001 не публикуются в репозитории.
