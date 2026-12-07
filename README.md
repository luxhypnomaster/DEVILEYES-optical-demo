# DEVILEYES Optical Button MVP

Автономное демо бесконтактной кнопки для Android. На экране виден предпросмотр задней камеры и круглая зона. При срабатывании круг подсвечивается, а на совместимом смартфоне кратко включается штатный фонарик. Если вспышка недоступна, подтверждение остаётся на экране.

## Запуск

1. Скачайте `optical-demo-debug-apk` из раздела **Artifacts** последнего успешного запуска [Android CI](https://github.com/luxhypnomaster/DEVILEYES-optical-demo/actions/workflows/android.yml). Распакуйте архив.
2. Установите APK через Android Studio или через ADB: `adb install -r app-debug.apk`.
3. Откройте DEVILEYES и разрешите доступ к камере. Направьте заднюю камеру на неподвижный фон.
4. Нажмите **Начать демонстрацию** и оставьте круг свободным на время начальной настройки. Поднесите руку так, чтобы она появилась внутри круга в кадре. Уберите руку перед следующим нажатием.
5. Нажмите **Остановить демонстрацию** или покиньте экран для завершения.

## Сборка

Откройте корень проекта в Android Studio с поддержкой AGP 8.9 и выберите JDK 17 для Gradle. Для сборки нужны Android SDK Platform 35 и Build Tools 35.0.0. Приложение поддерживает Android 6.0 (API 23) и выше. Целевое устройство приёмки — Samsung Galaxy S23 Ultra с Android 16.

```sh
./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

В Windows используется `gradlew.bat`. Локальный путь к собранному APK — `app/build/outputs/apk/debug/app-debug.apk`. Автоматическую сборку, тесты и lint выполняет GitHub Actions.

| Компонент | Версия |
| --- | --- |
| Java | 17 |
| Android Gradle Plugin | 8.9.2 |
| Gradle Wrapper | 8.11.1 |
| Kotlin | 2.1.21 |
| AndroidX Activity | 1.10.1 |
| AndroidX Core | 1.15.0 |
| CameraX | 1.4.2 |
| JUnit | 4.13.2 |

[Описание проекта](PROJECT.md) · [Ручная проверка](TESTING.md) · [История изменений](CHANGELOG.md)

Лицензия проекта ожидает решения владельца. Предложение к согласованию — Apache License 2.0.
