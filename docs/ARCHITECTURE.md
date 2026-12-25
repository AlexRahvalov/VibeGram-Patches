# Архитектура и границы проекта

**Состояние:** Срез 0 реализован и слит в `main`. CI сборки MPP зелёный; владелец отдельно подтвердил, что Morphe Manager показывает единственный тестовый `VibeGram Build Check`. Это подтверждает упаковку и обнаружение no-op патча, но не патчинг Telegram APK.

## Структура

- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml` — Gradle-конфигурация и каталог зависимостей.
- `patches/` — определения патчей и metadata-only `VibeGram Build Check`.
- `extensions/` — пустой каркас расширения.
- `.github/workflows/build-mpp.yml` — CI-сборка MPP, проверка единственного артефакта, SHA-256 и загрузка artifact.
- `docs/` — контекст, архитектура, roadmap и исследовательские материалы.
- `docs/reports/` — короткие отчёты о проверках и изменениях.

## Сборка и применение

Workflow `Build MPP` использует GitHub-hosted runner, Temurin 21 и Gradle 9.9.4. Он запускает `:patches:buildAndroid`, проверяет, что создан ровно один `patches-*.mpp`, считает SHA-256 и загружает MPP вместе с `SHA256SUMS` как Actions artifact на 14 дней.

MPP — пакет определений патчей. Его сборка и импорт в Manager — отдельные этапы; применение патчей к APK и проверка установленного приложения — отдельные этапы. Успех предыдущего этапа не доказывает следующий.

## CI-триггеры

- `push`: `main` и сохранённая feature-ветка Среза 0.
- `pull_request`: PR, направленные в `main`.
- `workflow_dispatch`: ручной запуск.
- `docs/**` указаны в `paths-ignore` для `push` и `pull_request`. Только документационные изменения пропускают сборку; если в том же push/PR меняются файлы вне `docs/**`, workflow запускается.

## Upstream-контракт Morphe

Проект использует публичный Morphe Patches Gradle Plugin и его документированную модель подпроектов `patches/` и `extensions/`. Источники контракта:

- https://github.com/MorpheApp/morphe-patches-gradle-plugin
- https://github.com/MorpheApp/morphe-patches-template
- https://github.com/MorpheApp/morphe-patcher
- https://github.com/MorpheApp/morphe-manager

Исходный код этих проектов не копировался. Подробности форматов и результаты проверок фиксируются в `docs/research/` и `docs/reports/`.

## Текущие ограничения

- `VibeGram Build Check` — metadata-only no-op patch; он не содержит пользовательской логики и не изменяет целевое приложение.
- Импорт этого патча в Morphe Manager подтверждён владельцем; это не подтверждает совместимость будущих патчей.
- Патчинг Telegram APK, сборка модифицированного APK, установка и работа изменённого клиента не подтверждены.
- Совместимость будущих патчей с конкретными версиями Telegram, Patcher и Manager проверяется отдельно для каждой задачи.

## Лицензирование

Код и материалы репозитория лицензированы по GNU GPL v3.0, если рядом с конкретным компонентом не указано иное. Лицензия репозитория не распространяется автоматически на Telegram, Morphe и сторонние зависимости.
